package com.example.ui

import android.app.Application
import android.media.MediaPlayer
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.ApiKeySettings
import com.example.data.local.ProjectEntity
import com.example.data.local.ProjectSegmentCount
import com.example.data.local.RecapDatabase
import com.example.data.local.SegmentEntity
import com.example.data.local.SettingsRepository
import com.example.data.local.StepStatus
import com.example.data.local.SyncMode
import com.example.data.local.TargetLanguage
import com.example.data.local.TranslationMode
import com.example.data.local.TranslationStyle
import com.example.data.remote.AssemblyAiService
import com.example.data.remote.GeminiModelOption
import com.example.data.remote.GeminiTranslationService
import com.example.media.AudioExtractor
import com.example.media.OnDeviceVideoRenderer
import com.example.media.RenderProgress
import com.example.media.VideoMetadataHelper
import com.example.media.VideoProbeResult
import com.example.tts.NaraModelDownloader
import com.example.tts.NaraOnnxTtsEngine
import com.example.tts.VoiceDownloadProgress
import com.example.tts.VoiceProfile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

enum class TranscriptionStage(val label: String) {
    EXTRACT("Extract"),
    PLAN("Plan"),
    TRANSCRIBE("Transcribe"),
    MERGE("Merge"),
}

data class ImportUiState(
    val isProbing: Boolean = false,
    val probeResult: VideoProbeResult? = null,
    val projectName: String = "",
    val betterMode: Boolean = false,
    val isCopying: Boolean = false,
    val copyProgress: Int = 0,
    val errorMessage: String? = null,
)

data class TranscriptionUiState(
    val isRunning: Boolean = false,
    val activeStage: TranscriptionStage = TranscriptionStage.EXTRACT,
    val statusMessage: String = "",
    val elapsedSeconds: Int = 0,
    val errorMessage: String? = null,
)

data class TranslationUiState(
    val isRunning: Boolean = false,
    val progressText: String = "",
    val availableModels: List<GeminiModelOption> = emptyList(),
    val isRefreshingModels: Boolean = false,
    val manualPromptPreview: String = "",
    val errorMessage: String? = null,
    val infoMessage: String? = null,
)

data class VoiceOverUiState(
    val installedVoiceIds: Set<String> = emptySet(),
    val voiceSizes: Map<String, Long> = emptyMap(),
    val downloadProgress: VoiceDownloadProgress? = null,
    val isGenerating: Boolean = false,
    val generationProgressText: String = "",
    val currentSegmentIndex: Int = 0,
    val totalSegments: Int = 0,
    val playingAudioPath: String? = null,
    val errorMessage: String? = null,
    val infoMessage: String? = null,
)

data class RenderUiState(
    val isRendering: Boolean = false,
    val progress: RenderProgress = RenderProgress(0, ""),
    val errorMessage: String? = null,
    val infoMessage: String? = null,
)

data class KeyTestState(
    val assemblyTesting: Boolean = false,
    val assemblyResult: String? = null,
    val assemblySuccess: Boolean? = null,
    val geminiTesting: Boolean = false,
    val geminiResult: String? = null,
    val geminiSuccess: Boolean? = null,
)

class RecapViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val dao = RecapDatabase.getInstance(appContext).recapDao()
    val settingsRepo = SettingsRepository(appContext)
    private val assemblyAiService = AssemblyAiService()
    private val geminiService = GeminiTranslationService()
    private val modelDownloader = NaraModelDownloader(appContext)
    private val ttsEngine = NaraOnnxTtsEngine(modelDownloader)
    private val videoRenderer = OnDeviceVideoRenderer(appContext)

    val projects: StateFlow<List<ProjectEntity>> = dao.observeAllProjects()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val segmentCounts: StateFlow<Map<Long, Int>> = dao.observeSegmentCounts()
        .combine(MutableStateFlow(Unit)) { list: List<ProjectSegmentCount>, _ ->
            list.associate { it.projectId to it.count }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    val settings: StateFlow<ApiKeySettings> = settingsRepo.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ApiKeySettings())

    private val _importState = MutableStateFlow(ImportUiState())
    val importState: StateFlow<ImportUiState> = _importState.asStateFlow()

    private val _transcriptionState = MutableStateFlow(TranscriptionUiState())
    val transcriptionState: StateFlow<TranscriptionUiState> = _transcriptionState.asStateFlow()

    private val _translationState = MutableStateFlow(
        TranslationUiState(availableModels = geminiService.defaultModels)
    )
    val translationState: StateFlow<TranslationUiState> = _translationState.asStateFlow()

    private val _voiceOverState = MutableStateFlow(VoiceOverUiState())
    val voiceOverState: StateFlow<VoiceOverUiState> = _voiceOverState.asStateFlow()

    private val _renderState = MutableStateFlow(RenderUiState())
    val renderState: StateFlow<RenderUiState> = _renderState.asStateFlow()

    private val _keyTestState = MutableStateFlow(KeyTestState())
    val keyTestState: StateFlow<KeyTestState> = _keyTestState.asStateFlow()

    private var transcriptionJob: Job? = null
    private var translationJob: Job? = null
    private var voiceJob: Job? = null
    private var renderJob: Job? = null
    private var mediaPlayer: MediaPlayer? = null

    init {
        refreshInstalledVoices()
    }

    fun observeProject(projectId: Long) = dao.observeProject(projectId)
    fun observeSegments(projectId: Long) = dao.observeSegments(projectId)

    // ==================== Settings & Keys ====================

    fun saveApiKeys(assemblyKey: String, geminiKey: String) {
        viewModelScope.launch {
            settingsRepo.saveApiKeys(assemblyKey, geminiKey)
        }
    }

    fun testAssemblyAiKey(key: String) {
        viewModelScope.launch {
            _keyTestState.update { it.copy(assemblyTesting = true, assemblyResult = null, assemblySuccess = null) }
            val res = assemblyAiService.verifyApiKey(key)
            _keyTestState.update {
                it.copy(
                    assemblyTesting = false,
                    assemblySuccess = res.isSuccess,
                    assemblyResult = res.getOrElse { err -> err.localizedMessage ?: "Verification failed" }
                )
            }
        }
    }

    fun testGeminiKey(key: String) {
        viewModelScope.launch {
            _keyTestState.update { it.copy(geminiTesting = true, geminiResult = null, geminiSuccess = null) }
            val res = geminiService.verifyAndFetchModels(key)
            res.onSuccess { models ->
                _translationState.update { it.copy(availableModels = models) }
            }
            _keyTestState.update {
                it.copy(
                    geminiTesting = false,
                    geminiSuccess = res.isSuccess,
                    geminiResult = res.fold(
                        onSuccess = { models -> "Verified (${models.size} models available)" },
                        onFailure = { err -> err.localizedMessage ?: "Verification failed" }
                    )
                )
            }
        }
    }

    // ==================== Step 1: Video Import ====================

    fun resetImportState() {
        _importState.value = ImportUiState()
    }

    fun onVideoSelected(uri: Uri) {
        viewModelScope.launch {
            _importState.update { it.copy(isProbing = true, errorMessage = null) }
            try {
                val probe = VideoMetadataHelper.probeVideo(appContext, uri)
                _importState.update { current ->
                    current.copy(
                        isProbing = false,
                        probeResult = probe,
                        projectName = current.projectName.ifBlank { probe.displayName },
                    )
                }
            } catch (e: Exception) {
                _importState.update {
                    it.copy(isProbing = false, errorMessage = e.localizedMessage ?: "Failed to read video metadata.")
                }
            }
        }
    }

    fun updateImportProjectName(name: String) {
        _importState.update { it.copy(projectName = name) }
    }

    fun updateImportBetterMode(enabled: Boolean) {
        _importState.update { it.copy(betterMode = enabled) }
    }

    fun createProjectFromImport(onCreated: (Long) -> Unit) {
        val state = _importState.value
        val probe = state.probeResult ?: return
        val cleanName = state.projectName.trim().ifBlank { probe.displayName }

        viewModelScope.launch {
            _importState.update { it.copy(isCopying = true, copyProgress = 0, errorMessage = null) }
            try {
                val folderKey = "proj_${System.currentTimeMillis()}"
                val (videoFile, thumbFile) = VideoMetadataHelper.copyVideoToWorkspace(
                    context = appContext,
                    sourceUri = probe.uri,
                    projectFolderName = folderKey,
                    totalBytesHint = probe.fileSizeBytes,
                    thumbnail = probe.previewThumbnail,
                ) { pct ->
                    _importState.update { it.copy(copyProgress = pct) }
                }

                val defaults = settingsRepo.getCurrentSettings()
                val newProject = ProjectEntity(
                    name = cleanName,
                    videoPath = videoFile.absolutePath,
                    thumbnailPath = thumbFile?.absolutePath.orEmpty(),
                    durationMs = probe.durationMs,
                    width = probe.width,
                    height = probe.height,
                    fileSizeBytes = videoFile.length(),
                    hasAudio = probe.hasAudio,
                    betterMode = state.betterMode,
                    selectedVoiceId = defaults.preferredVoiceId,
                    voiceSpeed = defaults.preferredSpeechSpeed,
                )
                val id = dao.insertProject(newProject)
                _importState.update { it.copy(isCopying = false, copyProgress = 100) }
                onCreated(id)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _importState.update {
                    it.copy(isCopying = false, errorMessage = e.localizedMessage ?: "Failed to copy video.")
                }
            }
        }
    }

    fun deleteProject(project: ProjectEntity) {
        viewModelScope.launch {
            dao.deleteProjectById(project.id)
            runCatching {
                File(project.videoPath).parentFile?.deleteRecursively()
            }
        }
    }

    fun renameProject(project: ProjectEntity, newName: String) {
        val trimmed = newName.trim()
        if (trimmed.isBlank()) return
        viewModelScope.launch {
            dao.updateProject(project.copy(name = trimmed, updatedAt = System.currentTimeMillis()))
        }
    }

    // ==================== Step 2: Transcription ====================

    fun updateSourceLanguage(project: ProjectEntity, langCode: String) {
        viewModelScope.launch {
            dao.updateProject(project.copy(sourceLanguage = langCode, updatedAt = System.currentTimeMillis()))
        }
    }

    fun startTranscription(projectId: Long) {
        if (transcriptionJob?.isActive == true) return
        transcriptionJob = viewModelScope.launch {
            val timerJob = launch {
                var sec = 0
                while (true) {
                    _transcriptionState.update { it.copy(elapsedSeconds = sec) }
                    delay(1000L)
                    sec++
                }
            }

            try {
                val project = dao.getProject(projectId) ?: error("Project not found.")
                val apiKey = settingsRepo.getCurrentSettings().assemblyAiApiKey
                if (apiKey.isBlank()) {
                    error("ASSEMBLYAI_API_KEY is missing. Please add it in Settings.")
                }

                dao.updateProject(project.copy(step2Status = StepStatus.IN_PROGRESS.name))
                _transcriptionState.value = TranscriptionUiState(
                    isRunning = true,
                    activeStage = TranscriptionStage.EXTRACT,
                    statusMessage = "Extracting audio track locally...",
                )

                val projectDir = File(project.videoPath).parentFile ?: appContext.filesDir
                val audioFile = AudioExtractor.extractAudio(
                    videoFile = File(project.videoPath),
                    outputDir = projectDir,
                ) { pct ->
                    _transcriptionState.update {
                        it.copy(statusMessage = "Extracting audio... $pct%")
                    }
                }

                _transcriptionState.update {
                    it.copy(
                        activeStage = TranscriptionStage.PLAN,
                        statusMessage = "Uploading audio to AssemblyAI...",
                    )
                }

                val uploadUrl = assemblyAiService.uploadAudio(apiKey, audioFile) { pct ->
                    _transcriptionState.update {
                        it.copy(statusMessage = "Uploading audio... $pct%")
                    }
                }

                _transcriptionState.update {
                    it.copy(
                        activeStage = TranscriptionStage.TRANSCRIBE,
                        statusMessage = "Transcribing speech with AssemblyAI...",
                    )
                }

                val rawSegments = assemblyAiService.transcribeAudio(
                    apiKey = apiKey,
                    uploadUrl = uploadUrl,
                    sourceLanguage = project.sourceLanguage,
                    betterMode = project.betterMode,
                ) { statusMsg ->
                    _transcriptionState.update { it.copy(statusMessage = statusMsg) }
                }

                _transcriptionState.update {
                    it.copy(
                        activeStage = TranscriptionStage.MERGE,
                        statusMessage = "Merging ${rawSegments.size} subtitle segments...",
                    )
                }

                val entities = rawSegments.mapIndexed { idx, seg ->
                    SegmentEntity(
                        projectId = projectId,
                        orderIndex = idx,
                        startMs = seg.startMs,
                        endMs = seg.endMs,
                        sourceText = seg.text,
                    )
                }

                dao.deleteSegmentsForProject(projectId)
                dao.insertSegments(entities)
                val latest = dao.getProject(projectId) ?: project
                dao.updateProject(
                    latest.copy(
                        extractedAudioPath = audioFile.absolutePath,
                        step2Status = StepStatus.COMPLETED.name,
                        step3Status = if (latest.step3Status == StepStatus.LOCKED.name) StepStatus.READY.name else latest.step3Status,
                        updatedAt = System.currentTimeMillis(),
                    )
                )

                _transcriptionState.update {
                    it.copy(
                        isRunning = false,
                        statusMessage = "Completed (${entities.size} segments)",
                        errorMessage = null,
                    )
                }
            } catch (e: CancellationException) {
                dao.getProject(projectId)?.let { p ->
                    if (p.step2Status == StepStatus.IN_PROGRESS.name) {
                        dao.updateProject(p.copy(step2Status = StepStatus.READY.name))
                    }
                }
                _transcriptionState.update {
                    it.copy(isRunning = false, statusMessage = "Cancelled")
                }
                throw e
            } catch (e: Exception) {
                dao.getProject(projectId)?.let { p ->
                    dao.updateProject(p.copy(step2Status = StepStatus.ERROR.name))
                }
                _transcriptionState.update {
                    it.copy(
                        isRunning = false,
                        errorMessage = e.localizedMessage ?: "Transcription failed.",
                    )
                }
            } finally {
                timerJob.cancel()
            }
        }
    }

    fun cancelTranscription() {
        transcriptionJob?.cancel()
        transcriptionJob = null
    }

    fun updateSegmentSourceText(segment: SegmentEntity, newText: String) {
        viewModelScope.launch {
            dao.updateSegment(segment.copy(sourceText = newText))
        }
    }

    // ==================== Step 3: Translation ====================

    fun updateTranslationConfig(
        project: ProjectEntity,
        targetLanguage: TargetLanguage = TargetLanguage.valueOf(project.targetLanguage),
        mode: TranslationMode = TranslationMode.valueOf(project.translationMode),
        modelId: String = project.translationModel,
        style: TranslationStyle = TranslationStyle.valueOf(project.translationStyle),
    ) {
        viewModelScope.launch {
            dao.updateProject(
                project.copy(
                    targetLanguage = targetLanguage.name,
                    translationMode = mode.name,
                    translationModel = modelId,
                    translationStyle = style.name,
                    updatedAt = System.currentTimeMillis(),
                )
            )
        }
    }

    fun refreshGeminiModels() {
        viewModelScope.launch {
            val apiKey = settingsRepo.getCurrentSettings().geminiApiKey
            if (apiKey.isBlank()) {
                _translationState.update {
                    it.copy(errorMessage = "Enter your GEMINI_API_KEY in Settings to refresh live models.")
                }
                return@launch
            }
            _translationState.update { it.copy(isRefreshingModels = true, errorMessage = null) }
            val result = geminiService.verifyAndFetchModels(apiKey)
            result.fold(
                onSuccess = { list ->
                    _translationState.update {
                        it.copy(
                            isRefreshingModels = false,
                            availableModels = list,
                            infoMessage = "Refreshed ${list.size} Gemini models",
                        )
                    }
                },
                onFailure = { err ->
                    _translationState.update {
                        it.copy(
                            isRefreshingModels = false,
                            errorMessage = err.localizedMessage ?: "Could not fetch Gemini models.",
                        )
                    }
                }
            )
        }
    }

    fun generateManualPrompt(project: ProjectEntity, segments: List<SegmentEntity>): String {
        val lang = TargetLanguage.valueOf(project.targetLanguage)
        val style = TranslationStyle.valueOf(project.translationStyle)
        val prompt = geminiService.buildManualPrompt(segments, lang, style)
        _translationState.update { it.copy(manualPromptPreview = prompt) }
        return prompt
    }

    fun applyManualJson(projectId: Long, rawJson: String) {
        viewModelScope.launch {
            try {
                val segments = dao.getSegments(projectId)
                if (segments.isEmpty()) error("No transcript segments available.")
                val parsed = geminiService.parseTranslatedJson(rawJson, 0, segments.size)
                if (parsed.isEmpty()) error("Could not recognize translated items in JSON.")

                segments.forEachIndexed { idx, seg ->
                    val translated = parsed[idx + 1]
                    if (!translated.isNullOrBlank()) {
                        dao.updateSegment(seg.copy(translatedText = translated))
                    }
                }
                val project = dao.getProject(projectId)
                if (project != null) {
                    dao.updateProject(
                        project.copy(
                            step3Status = StepStatus.COMPLETED.name,
                            step4Status = if (project.step4Status == StepStatus.LOCKED.name) StepStatus.READY.name else project.step4Status,
                            updatedAt = System.currentTimeMillis(),
                        )
                    )
                }
                _translationState.update {
                    it.copy(
                        errorMessage = null,
                        infoMessage = "Applied ${parsed.size} manual translations.",
                    )
                }
            } catch (e: Exception) {
                _translationState.update {
                    it.copy(errorMessage = e.localizedMessage ?: "Invalid JSON format.")
                }
            }
        }
    }

    fun startAutoTranslation(projectId: Long) {
        if (translationJob?.isActive == true) return
        translationJob = viewModelScope.launch {
            try {
                val project = dao.getProject(projectId) ?: error("Project not found.")
                val segments = dao.getSegments(projectId)
                if (segments.isEmpty()) error("No transcript segments to translate.")

                val apiKey = settingsRepo.getCurrentSettings().geminiApiKey
                if (apiKey.isBlank()) {
                    error("GEMINI_API_KEY is missing. Please add it in Settings.")
                }

                dao.updateProject(project.copy(step3Status = StepStatus.IN_PROGRESS.name))
                val targetLang = TargetLanguage.valueOf(project.targetLanguage)
                val style = TranslationStyle.valueOf(project.translationStyle)
                val batchSize = 20
                var doneCount = 0

                _translationState.update {
                    it.copy(
                        isRunning = true,
                        progressText = "Translating 0 / ${segments.size} segments...",
                        errorMessage = null,
                        infoMessage = null,
                    )
                }

                val batches = segments.chunked(batchSize)
                var offset = 0
                for (batch in batches) {
                    val map = geminiService.translateBatch(
                        apiKey = apiKey,
                        segments = batch,
                        startIndexOffset = offset,
                        targetLanguage = targetLang,
                        style = style,
                        selectedModelId = project.translationModel,
                        availableModels = _translationState.value.availableModels,
                    )

                    batch.forEachIndexed { localIdx, seg ->
                        val oneBased = offset + localIdx + 1
                        val translated = map[oneBased]
                        if (!translated.isNullOrBlank()) {
                            dao.updateSegment(seg.copy(translatedText = translated))
                        }
                    }
                    offset += batch.size
                    doneCount += batch.size
                    _translationState.update {
                        it.copy(progressText = "Translated $doneCount / ${segments.size} segments...")
                    }
                }

                val latest = dao.getProject(projectId) ?: project
                dao.updateProject(
                    latest.copy(
                        step3Status = StepStatus.COMPLETED.name,
                        step4Status = if (latest.step4Status == StepStatus.LOCKED.name) StepStatus.READY.name else latest.step4Status,
                        updatedAt = System.currentTimeMillis(),
                    )
                )

                _translationState.update {
                    it.copy(
                        isRunning = false,
                        progressText = "Completed (${segments.size} segments)",
                        infoMessage = "Translation completed with Gemini.",
                    )
                }
            } catch (e: CancellationException) {
                dao.getProject(projectId)?.let { p ->
                    if (p.step3Status == StepStatus.IN_PROGRESS.name) {
                        dao.updateProject(p.copy(step3Status = StepStatus.READY.name))
                    }
                }
                _translationState.update { it.copy(isRunning = false, progressText = "Cancelled") }
                throw e
            } catch (e: Exception) {
                dao.getProject(projectId)?.let { p ->
                    dao.updateProject(p.copy(step3Status = StepStatus.ERROR.name))
                }
                _translationState.update {
                    it.copy(
                        isRunning = false,
                        errorMessage = e.localizedMessage ?: "Translation failed.",
                    )
                }
            }
        }
    }

    fun updateSegmentTranslatedText(segment: SegmentEntity, newText: String) {
        viewModelScope.launch {
            dao.updateSegment(segment.copy(translatedText = newText))
        }
    }

    fun clearTranslationMessages() {
        _translationState.update { it.copy(errorMessage = null, infoMessage = null) }
    }

    // ==================== Step 4: Voice Over (Kokoro ONNX Nara Mini v1) ====================

    fun refreshInstalledVoices() {
        val installed = mutableSetOf<String>()
        val sizes = mutableMapOf<String, Long>()
        for (v in VoiceProfile.ALL_VOICES) {
            if (modelDownloader.isVoiceInstalled(v.id)) {
                installed.add(v.id)
            }
            sizes[v.id] = modelDownloader.getVoiceDiskSizeBytes(v.id)
        }
        _voiceOverState.update {
            it.copy(installedVoiceIds = installed, voiceSizes = sizes)
        }
    }

    fun downloadVoicePack(profile: VoiceProfile) {
        viewModelScope.launch {
            _voiceOverState.update { it.copy(errorMessage = null, infoMessage = null) }
            try {
                modelDownloader.downloadVoice(profile) { progress ->
                    _voiceOverState.update { it.copy(downloadProgress = progress) }
                }
                refreshInstalledVoices()
                _voiceOverState.update {
                    it.copy(
                        downloadProgress = null,
                        infoMessage = "${profile.displayName} (${profile.id}) ONNX voice pack ready.",
                    )
                }
            } catch (e: CancellationException) {
                _voiceOverState.update { it.copy(downloadProgress = null) }
                throw e
            } catch (e: Exception) {
                _voiceOverState.update {
                    it.copy(
                        downloadProgress = null,
                        errorMessage = e.localizedMessage ?: "Voice download failed.",
                    )
                }
            }
        }
    }

    fun deleteVoicePack(voiceId: String) {
        viewModelScope.launch {
            ttsEngine.release()
            modelDownloader.deleteVoice(voiceId)
            refreshInstalledVoices()
        }
    }

    fun selectVoiceProfile(project: ProjectEntity, voiceId: String) {
        viewModelScope.launch {
            dao.updateProject(project.copy(selectedVoiceId = voiceId, updatedAt = System.currentTimeMillis()))
            settingsRepo.saveVoiceDefaults(voiceId, project.voiceSpeed)
        }
    }

    fun updateVoiceSpeed(project: ProjectEntity, speed: Float) {
        viewModelScope.launch {
            dao.updateProject(project.copy(voiceSpeed = speed, updatedAt = System.currentTimeMillis()))
            settingsRepo.saveVoiceDefaults(project.selectedVoiceId, speed)
        }
    }

    fun previewVoiceSample(voiceId: String, speed: Float) {
        viewModelScope.launch {
            try {
                if (!modelDownloader.isVoiceInstalled(voiceId)) {
                    error("Download ${VoiceProfile.byId(voiceId).displayName} ONNX pack first.")
                }
                val sampleFile = File(appContext.cacheDir, "preview_${voiceId}.wav")
                val sampleText = "မင်္ဂလာပါ။ ကျွန်တော်တို့ ရုပ်ရှင်ဇာတ်လမ်းအကျဉ်းကို စတင်ကြည့်ရှုကြပါစို့။"
                _voiceOverState.update {
                    it.copy(generationProgressText = "Synthesizing preview on CPU...", errorMessage = null)
                }
                ttsEngine.synthesizeToWav(sampleText, voiceId, speed, sampleFile)
                _voiceOverState.update { it.copy(generationProgressText = "") }
                togglePlayAudio(sampleFile.absolutePath)
            } catch (e: Exception) {
                _voiceOverState.update {
                    it.copy(
                        generationProgressText = "",
                        errorMessage = e.localizedMessage ?: "Preview failed.",
                    )
                }
            }
        }
    }

    fun generateAllVoiceOvers(projectId: Long) {
        if (voiceJob?.isActive == true) return
        voiceJob = viewModelScope.launch {
            try {
                val project = dao.getProject(projectId) ?: error("Project not found.")
                val segments = dao.getSegments(projectId)
                if (segments.isEmpty()) error("No segments found.")
                if (!modelDownloader.isVoiceInstalled(project.selectedVoiceId)) {
                    error("Please download the ${VoiceProfile.byId(project.selectedVoiceId).displayName} ONNX model pack first.")
                }

                dao.updateProject(project.copy(step4Status = StepStatus.IN_PROGRESS.name))
                val voiceDir = File(File(project.videoPath).parentFile ?: appContext.filesDir, "voiceovers").apply {
                    mkdirs()
                }

                _voiceOverState.update {
                    it.copy(
                        isGenerating = true,
                        currentSegmentIndex = 0,
                        totalSegments = segments.size,
                        generationProgressText = "Initializing Nara Mini v1 ONNX Runtime...",
                        errorMessage = null,
                        infoMessage = null,
                    )
                }

                segments.forEachIndexed { idx, seg ->
                    val textToSpeak = seg.translatedText.ifBlank { seg.sourceText }.trim()
                    if (textToSpeak.isNotBlank()) {
                        val wavFile = File(voiceDir, "seg_${seg.id}_${project.selectedVoiceId}.wav")
                        val durationMs = ttsEngine.synthesizeToWav(
                            text = textToSpeak,
                            voiceId = project.selectedVoiceId,
                            speed = project.voiceSpeed,
                            outputWavFile = wavFile,
                        ) { chunkIdx, chunkTotal ->
                            _voiceOverState.update {
                                it.copy(
                                    currentSegmentIndex = idx + 1,
                                    totalSegments = segments.size,
                                    generationProgressText =
                                        "Segment ${idx + 1}/${segments.size} (chunk $chunkIdx/$chunkTotal) • 24kHz Mono",
                                )
                            }
                        }
                        dao.updateSegment(
                            seg.copy(
                                voiceAudioPath = wavFile.absolutePath,
                                voiceDurationMs = durationMs,
                                voiceIdUsed = project.selectedVoiceId,
                            )
                        )
                    }
                }

                val latest = dao.getProject(projectId) ?: project
                dao.updateProject(
                    latest.copy(
                        step4Status = StepStatus.COMPLETED.name,
                        step5Status = if (latest.step5Status == StepStatus.LOCKED.name) StepStatus.READY.name else latest.step5Status,
                        updatedAt = System.currentTimeMillis(),
                    )
                )

                _voiceOverState.update {
                    it.copy(
                        isGenerating = false,
                        generationProgressText = "Generated ${segments.size} voiceover clips (24 kHz Mono)",
                        infoMessage = "All voiceovers generated locally on CPU.",
                    )
                }
            } catch (e: CancellationException) {
                dao.getProject(projectId)?.let { p ->
                    if (p.step4Status == StepStatus.IN_PROGRESS.name) {
                        dao.updateProject(p.copy(step4Status = StepStatus.READY.name))
                    }
                }
                _voiceOverState.update { it.copy(isGenerating = false, generationProgressText = "Cancelled") }
                throw e
            } catch (e: Exception) {
                dao.getProject(projectId)?.let { p ->
                    dao.updateProject(p.copy(step4Status = StepStatus.ERROR.name))
                }
                _voiceOverState.update {
                    it.copy(
                        isGenerating = false,
                        errorMessage = e.localizedMessage ?: "Voiceover synthesis failed.",
                    )
                }
            }
        }
    }

    fun cancelVoiceGeneration() {
        voiceJob?.cancel()
        voiceJob = null
    }

    fun togglePlayAudio(path: String) {
        if (_voiceOverState.value.playingAudioPath == path) {
            stopAudioPlayback()
            return
        }
        stopAudioPlayback()
        runCatching {
            val mp = MediaPlayer().apply {
                setDataSource(path)
                setOnCompletionListener {
                    _voiceOverState.update { it.copy(playingAudioPath = null) }
                    it.release()
                    if (mediaPlayer === it) mediaPlayer = null
                }
                prepare()
                start()
            }
            mediaPlayer = mp
            _voiceOverState.update { it.copy(playingAudioPath = path) }
        }.onFailure { err ->
            _voiceOverState.update {
                it.copy(errorMessage = err.localizedMessage ?: "Cannot play audio file.")
            }
        }
    }

    fun stopAudioPlayback() {
        runCatching {
            mediaPlayer?.stop()
            mediaPlayer?.release()
        }
        mediaPlayer = null
        _voiceOverState.update { it.copy(playingAudioPath = null) }
    }

    // ==================== Step 5: On-Device Audio-Synced Video Render ====================

    fun updateRenderSettings(
        project: ProjectEntity,
        syncMode: SyncMode = SyncMode.valueOf(project.syncMode),
        burnSubtitles: Boolean = project.burnSubtitles,
        originalAudioVolume: Float = project.originalAudioVolume,
    ) {
        viewModelScope.launch {
            dao.updateProject(
                project.copy(
                    syncMode = syncMode.name,
                    burnSubtitles = burnSubtitles,
                    originalAudioVolume = originalAudioVolume,
                    updatedAt = System.currentTimeMillis(),
                )
            )
        }
    }

    fun startOnDeviceRender(projectId: Long, targetHeight: Int?) {
        if (renderJob?.isActive == true) return
        renderJob = viewModelScope.launch {
            try {
                val project = dao.getProject(projectId) ?: error("Project not found.")
                val segments = dao.getSegments(projectId)
                val syncMode = SyncMode.valueOf(project.syncMode)

                dao.updateProject(project.copy(step5Status = StepStatus.IN_PROGRESS.name))
                _renderState.value = RenderUiState(
                    isRendering = true,
                    progress = RenderProgress(2, "Preparing local composition..."),
                )

                val exportDir = File(appContext.filesDir, "exports").apply { mkdirs() }
                val outFile = File(exportDir, "recap_${project.id}_${System.currentTimeMillis()}.mp4")

                videoRenderer.renderRecapVideo(
                    project = project,
                    segments = segments,
                    syncMode = syncMode,
                    burnSubtitles = project.burnSubtitles,
                    originalAudioVolume = project.originalAudioVolume,
                    targetHeight = targetHeight,
                    outputFile = outFile,
                ) { prog ->
                    _renderState.update { it.copy(progress = prog) }
                }

                val latest = dao.getProject(projectId) ?: project
                dao.updateProject(
                    latest.copy(
                        step5Status = StepStatus.COMPLETED.name,
                        exportedVideoPath = outFile.absolutePath,
                        updatedAt = System.currentTimeMillis(),
                    )
                )

                _renderState.update {
                    it.copy(
                        isRendering = false,
                        progress = RenderProgress(100, "Rendered locally on device"),
                        infoMessage = "Video rendered on device successfully.",
                        errorMessage = null,
                    )
                }
            } catch (e: CancellationException) {
                videoRenderer.cancelRender()
                dao.getProject(projectId)?.let { p ->
                    if (p.step5Status == StepStatus.IN_PROGRESS.name) {
                        dao.updateProject(p.copy(step5Status = StepStatus.READY.name))
                    }
                }
                _renderState.update { it.copy(isRendering = false) }
                throw e
            } catch (e: Exception) {
                dao.getProject(projectId)?.let { p ->
                    dao.updateProject(p.copy(step5Status = StepStatus.ERROR.name))
                }
                _renderState.update {
                    it.copy(
                        isRendering = false,
                        errorMessage = e.localizedMessage ?: "On-device rendering failed.",
                    )
                }
            }
        }
    }

    fun cancelRender() {
        videoRenderer.cancelRender()
        renderJob?.cancel()
        renderJob = null
    }

    fun saveRenderedVideoToGallery(project: ProjectEntity) {
        viewModelScope.launch {
            try {
                val file = File(project.exportedVideoPath)
                if (!file.exists()) error("Rendered MP4 file not found.")
                VideoMetadataHelper.saveVideoToGallery(appContext, file, project.name)
                _renderState.update {
                    it.copy(infoMessage = "Saved to Movies/RecapStudio in your Gallery.")
                }
            } catch (e: Exception) {
                _renderState.update {
                    it.copy(errorMessage = e.localizedMessage ?: "Failed to save to gallery.")
                }
            }
        }
    }

    fun clearRenderMessages() {
        _renderState.update { it.copy(errorMessage = null, infoMessage = null) }
    }

    fun clearVoiceOverMessages() {
        _voiceOverState.update { it.copy(errorMessage = null, infoMessage = null) }
    }

    override fun onCleared() {
        super.onCleared()
        stopAudioPlayback()
        ttsEngine.release()
    }
}
