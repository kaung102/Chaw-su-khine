package com.example

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.ui.RecapViewModel
import com.example.ui.screens.ImportVideoScreen
import com.example.ui.screens.ProjectPipelineScreen
import com.example.ui.screens.ProjectsScreen
import com.example.ui.screens.RenderScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.TranscriptionScreen
import com.example.ui.screens.TranslationScreen
import com.example.ui.screens.VoiceOverScreen
import com.example.ui.theme.RecapStudioTheme

private object Routes {
    const val PROJECTS = "projects"
    const val IMPORT = "import"
    const val SETTINGS = "settings"
    const val PIPELINE = "pipeline/{projectId}"
    const val TRANSCRIPTION = "transcription/{projectId}"
    const val TRANSLATION = "translation/{projectId}"
    const val VOICEOVER = "voiceover/{projectId}"
    const val RENDER = "render/{projectId}"

    fun pipeline(id: Long) = "pipeline/$id"
    fun transcription(id: Long) = "transcription/$id"
    fun translation(id: Long) = "translation/$id"
    fun voiceover(id: Long) = "voiceover/$id"
    fun render(id: Long) = "render/$id"
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        setContent {
            RecapStudioTheme {
                RecapStudioApp()
            }
        }
    }
}

@Composable
private fun RecapStudioApp(viewModel: RecapViewModel = viewModel()) {
    val navController = rememberNavController()
    val projects by viewModel.projects.collectAsStateWithLifecycle()
    val segmentCounts by viewModel.segmentCounts.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val importState by viewModel.importState.collectAsStateWithLifecycle()
    val transcriptionState by viewModel.transcriptionState.collectAsStateWithLifecycle()
    val translationState by viewModel.translationState.collectAsStateWithLifecycle()
    val voiceOverState by viewModel.voiceOverState.collectAsStateWithLifecycle()
    val renderState by viewModel.renderState.collectAsStateWithLifecycle()
    val keyTestState by viewModel.keyTestState.collectAsStateWithLifecycle()

    NavHost(
        navController = navController,
        startDestination = Routes.PROJECTS,
    ) {
        composable(Routes.PROJECTS) {
            ProjectsScreen(
                projects = projects,
                segmentCounts = segmentCounts,
                settings = settings,
                onCreateNew = {
                    viewModel.resetImportState()
                    navController.navigate(Routes.IMPORT)
                },
                onOpenProject = { projectId ->
                    navController.navigate(Routes.pipeline(projectId))
                },
                onDeleteProject = { proj -> viewModel.deleteProject(proj) },
                onOpenSettings = { navController.navigate(Routes.SETTINGS) },
            )
        }

        composable(Routes.IMPORT) {
            ImportVideoScreen(
                state = importState,
                onBack = { navController.popBackStack() },
                onVideoPicked = { uri -> viewModel.onVideoSelected(uri) },
                onProjectNameChange = { name -> viewModel.updateImportProjectName(name) },
                onBetterModeChange = { enabled -> viewModel.updateImportBetterMode(enabled) },
                onCreateProject = {
                    viewModel.createProjectFromImport { newProjectId ->
                        navController.navigate(Routes.pipeline(newProjectId)) {
                            popUpTo(Routes.IMPORT) { inclusive = true }
                        }
                    }
                },
            )
        }

        composable(Routes.SETTINGS) {
            SettingsScreen(
                settings = settings,
                keyTestState = keyTestState,
                voiceOverState = voiceOverState,
                onBack = { navController.popBackStack() },
                onSaveKeys = { assemblyKey, geminiKey ->
                    viewModel.saveApiKeys(assemblyKey, geminiKey)
                },
                onTestAssemblyKey = { key -> viewModel.testAssemblyAiKey(key) },
                onTestGeminiKey = { key -> viewModel.testGeminiKey(key) },
                onDownloadVoice = { voice -> viewModel.downloadVoicePack(voice) },
                onDeleteVoice = { voiceId -> viewModel.deleteVoicePack(voiceId) },
            )
        }

        composable(
            route = Routes.PIPELINE,
            arguments = listOf(navArgument("projectId") { type = NavType.LongType })
        ) { entry ->
            val projectId = entry.arguments?.getLong("projectId") ?: return@composable
            val project by viewModel.observeProject(projectId).collectAsStateWithLifecycle(initialValue = null)
            val segments by viewModel.observeSegments(projectId).collectAsStateWithLifecycle(initialValue = emptyList())

            project?.let { proj ->
                ProjectPipelineScreen(
                    project = proj,
                    segmentCount = segments.size,
                    onBack = { navController.popBackStack() },
                    onOpenTranscription = { navController.navigate(Routes.transcription(projectId)) },
                    onOpenTranslation = { navController.navigate(Routes.translation(projectId)) },
                    onOpenVoiceOver = { navController.navigate(Routes.voiceover(projectId)) },
                    onOpenRender = { navController.navigate(Routes.render(projectId)) },
                    onOpenSettings = { navController.navigate(Routes.SETTINGS) },
                )
            }
        }

        composable(
            route = Routes.TRANSCRIPTION,
            arguments = listOf(navArgument("projectId") { type = NavType.LongType })
        ) { entry ->
            val projectId = entry.arguments?.getLong("projectId") ?: return@composable
            val project by viewModel.observeProject(projectId).collectAsStateWithLifecycle(initialValue = null)
            val segments by viewModel.observeSegments(projectId).collectAsStateWithLifecycle(initialValue = emptyList())

            project?.let { proj ->
                TranscriptionScreen(
                    project = proj,
                    segments = segments,
                    uiState = transcriptionState,
                    hasAssemblyAiKey = settings.hasAssemblyAiKey,
                    onBack = { navController.popBackStack() },
                    onOpenSettings = { navController.navigate(Routes.SETTINGS) },
                    onSelectSourceLanguage = { code -> viewModel.updateSourceLanguage(proj, code) },
                    onStartTranscription = { viewModel.startTranscription(projectId) },
                    onCancelTranscription = { viewModel.cancelTranscription() },
                    onEditSegmentText = { seg, txt -> viewModel.updateSegmentSourceText(seg, txt) },
                )
            }
        }

        composable(
            route = Routes.TRANSLATION,
            arguments = listOf(navArgument("projectId") { type = NavType.LongType })
        ) { entry ->
            val projectId = entry.arguments?.getLong("projectId") ?: return@composable
            val project by viewModel.observeProject(projectId).collectAsStateWithLifecycle(initialValue = null)
            val segments by viewModel.observeSegments(projectId).collectAsStateWithLifecycle(initialValue = emptyList())

            project?.let { proj ->
                TranslationScreen(
                    project = proj,
                    segments = segments,
                    uiState = translationState,
                    hasGeminiKey = settings.hasGeminiKey,
                    onBack = { navController.popBackStack() },
                    onOpenSettings = { navController.navigate(Routes.SETTINGS) },
                    onUpdateTargetLanguage = { lang ->
                        viewModel.updateTranslationConfig(proj, targetLanguage = lang)
                    },
                    onUpdateMode = { mode ->
                        viewModel.updateTranslationConfig(proj, mode = mode)
                    },
                    onSelectModel = { modelId ->
                        viewModel.updateTranslationConfig(proj, modelId = modelId)
                    },
                    onUpdateStyle = { style ->
                        viewModel.updateTranslationConfig(proj, style = style)
                    },
                    onRefreshModels = { viewModel.refreshGeminiModels() },
                    onStartAutoTranslate = { viewModel.startAutoTranslation(projectId) },
                    onBuildManualPrompt = { viewModel.generateManualPrompt(proj, segments) },
                    onApplyManualJson = { raw -> viewModel.applyManualJson(projectId, raw) },
                    onEditTranslatedText = { seg, txt -> viewModel.updateSegmentTranslatedText(seg, txt) },
                    onClearMessages = { viewModel.clearTranslationMessages() },
                )
            }
        }

        composable(
            route = Routes.VOICEOVER,
            arguments = listOf(navArgument("projectId") { type = NavType.LongType })
        ) { entry ->
            val projectId = entry.arguments?.getLong("projectId") ?: return@composable
            val project by viewModel.observeProject(projectId).collectAsStateWithLifecycle(initialValue = null)
            val segments by viewModel.observeSegments(projectId).collectAsStateWithLifecycle(initialValue = emptyList())

            project?.let { proj ->
                VoiceOverScreen(
                    project = proj,
                    segments = segments,
                    uiState = voiceOverState,
                    onBack = {
                        viewModel.stopAudioPlayback()
                        navController.popBackStack()
                    },
                    onSelectVoice = { id -> viewModel.selectVoiceProfile(proj, id) },
                    onDownloadVoice = { voice -> viewModel.downloadVoicePack(voice) },
                    onPreviewVoice = { id -> viewModel.previewVoiceSample(id, proj.voiceSpeed) },
                    onSpeedChange = { speed -> viewModel.updateVoiceSpeed(proj, speed) },
                    onGenerateAll = { viewModel.generateAllVoiceOvers(projectId) },
                    onCancelGenerate = { viewModel.cancelVoiceGeneration() },
                    onTogglePlaySegment = { path -> viewModel.togglePlayAudio(path) },
                    onClearMessages = { viewModel.clearVoiceOverMessages() },
                )
            }
        }

        composable(
            route = Routes.RENDER,
            arguments = listOf(navArgument("projectId") { type = NavType.LongType })
        ) { entry ->
            val projectId = entry.arguments?.getLong("projectId") ?: return@composable
            val project by viewModel.observeProject(projectId).collectAsStateWithLifecycle(initialValue = null)
            val segments by viewModel.observeSegments(projectId).collectAsStateWithLifecycle(initialValue = emptyList())

            project?.let { proj ->
                RenderScreen(
                    project = proj,
                    segments = segments,
                    uiState = renderState,
                    onBack = { navController.popBackStack() },
                    onUpdateSettings = { syncMode, burnSub, origVol ->
                        viewModel.updateRenderSettings(proj, syncMode, burnSub, origVol)
                    },
                    onStartRender = { targetHeight ->
                        viewModel.startOnDeviceRender(projectId, targetHeight)
                    },
                    onCancelRender = { viewModel.cancelRender() },
                    onSaveToGallery = { viewModel.saveRenderedVideoToGallery(proj) },
                    onClearMessages = { viewModel.clearRenderMessages() },
                )
            }
        }
    }
}
