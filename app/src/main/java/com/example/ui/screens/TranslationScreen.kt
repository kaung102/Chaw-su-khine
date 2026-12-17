package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.example.data.local.ProjectEntity
import com.example.data.local.SegmentEntity
import com.example.data.local.StepStatus
import com.example.data.local.TargetLanguage
import com.example.data.local.TranslationMode
import com.example.data.local.TranslationStyle
import com.example.data.remote.GeminiModelOption
import com.example.media.VideoMetadataHelper
import com.example.ui.TranslationUiState
import com.example.ui.components.DarkStudioCard
import com.example.ui.components.EmberGradientButton
import com.example.ui.components.ErrorBanner
import com.example.ui.components.SegmentedToggle
import com.example.ui.components.SuccessStatusPill
import com.example.ui.components.TopStudioBar
import com.example.ui.theme.CardSurface
import com.example.ui.theme.CardSurfaceElevated
import com.example.ui.theme.CardSurfaceModal
import com.example.ui.theme.EmberRed
import com.example.ui.theme.EmberSoft
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.SubtleBorder
import com.example.ui.theme.SuccessGreen
import com.example.ui.theme.SuccessGreenBg
import com.example.ui.theme.SuccessGreenBorder
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@Composable
fun TranslationScreen(
    project: ProjectEntity,
    segments: List<SegmentEntity>,
    uiState: TranslationUiState,
    hasGeminiKey: Boolean,
    onBack: () -> Unit,
    onOpenSettings: () -> Unit,
    onUpdateTargetLanguage: (TargetLanguage) -> Unit,
    onUpdateMode: (TranslationMode) -> Unit,
    onSelectModel: (String) -> Unit,
    onUpdateStyle: (TranslationStyle) -> Unit,
    onRefreshModels: () -> Unit,
    onStartAutoTranslate: () -> Unit,
    onBuildManualPrompt: () -> String,
    onApplyManualJson: (String) -> Unit,
    onEditTranslatedText: (SegmentEntity, String) -> Unit,
    onClearMessages: () -> Unit,
) {
    val context = LocalContext.current
    var showModelDialog by remember { mutableStateOf(false) }
    var manualJsonInput by remember { mutableStateOf("") }
    var copiedNotice by remember { mutableStateOf(false) }
    var editingSegment by remember { mutableStateOf<SegmentEntity?>(null) }
    var editedTranslation by remember { mutableStateOf("") }

    val srtSaveLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/x-subrip")
    ) { uri ->
        if (uri != null) {
            val content = VideoMetadataHelper.buildSrtContent(segments, useTranslated = true)
            context.contentResolver.openOutputStream(uri)?.use { out ->
                out.write(content.toByteArray(Charsets.UTF_8))
            }
        }
    }

    val targetLang = TargetLanguage.valueOf(project.targetLanguage)
    val mode = TranslationMode.valueOf(project.translationMode)
    val style = TranslationStyle.valueOf(project.translationStyle)
    val selectedModelObj = uiState.availableModels.firstOrNull { it.id == project.translationModel }
        ?: uiState.availableModels.firstOrNull()
        ?: GeminiModelOption("auto", "Auto (အကောင်းဆုံး model ကို အလိုလို ရွေးမယ်)")

    val translatedCount = segments.count { it.translatedText.isNotBlank() }

    Scaffold(
        containerColor = ObsidianBg,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopStudioBar(
                title = "Step 3 · Translation",
                onBack = onBack,
                actions = {
                    IconButton(
                        onClick = onOpenSettings,
                        modifier = Modifier.testTag("translation_settings_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Settings,
                            contentDescription = "Settings",
                            tint = TextPrimary,
                        )
                    }
                },
            )
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter,
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 620.dp),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                // Top Download SRT button (matching Screenshot 2)
                item {
                    EmberGradientButton(
                        text = "Download SRT",
                        icon = Icons.Rounded.Download,
                        enabled = segments.isNotEmpty(),
                        onClick = {
                            val fileName = "${project.name.replace(" ", "_")}_${targetLang.code}.srt"
                            srtSaveLauncher.launch(fileName)
                        },
                        testTag = "download_srt_button",
                    )
                }

                // Target language card
                item {
                    DarkStudioCard {
                        Text(
                            text = "Target language",
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary,
                        )
                        Spacer(Modifier.height(12.dp))
                        SegmentedToggle(
                            options = listOf("Myanmar", "Thai"),
                            selectedIndex = if (targetLang == TargetLanguage.MYANMAR) 0 else 1,
                            onSelect = { idx ->
                                onUpdateTargetLanguage(
                                    if (idx == 0) TargetLanguage.MYANMAR else TargetLanguage.THAI
                                )
                            },
                            testTagPrefix = "target_lang_toggle",
                        )
                    }
                }

                // Mode card (Auto | Manual)
                item {
                    DarkStudioCard {
                        Text(
                            text = "Mode",
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Auto translates with your API key. Manual: copy the prompt, translate elsewhere, paste the JSON back.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary,
                        )
                        Spacer(Modifier.height(12.dp))
                        SegmentedToggle(
                            options = listOf("Auto", "Manual"),
                            selectedIndex = if (mode == TranslationMode.AUTO) 0 else 1,
                            onSelect = { idx ->
                                onUpdateMode(
                                    if (idx == 0) TranslationMode.AUTO else TranslationMode.MANUAL
                                )
                            },
                            testTagPrefix = "translation_mode_toggle",
                        )
                    }
                }

                // Model selector card (shown in Auto mode, matching Screenshot 2)
                if (mode == TranslationMode.AUTO) {
                    item {
                        DarkStudioCard {
                            Text(
                                text = "Model",
                                style = MaterialTheme.typography.titleMedium,
                                color = TextPrimary,
                            )
                            Spacer(Modifier.height(12.dp))
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = ObsidianBg,
                                border = BorderStroke(1.dp, SubtleBorder),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable { showModelDialog = true }
                                    .testTag("open_model_selector"),
                            ) {
                                Column(modifier = Modifier.padding(14.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = EmberRed,
                                        ) {
                                            Text(
                                                text = "Gemini",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = TextPrimary,
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                            )
                                        }
                                        IconButton(
                                            onClick = onRefreshModels,
                                            modifier = Modifier.testTag("refresh_models_button"),
                                        ) {
                                            if (uiState.isRefreshingModels) {
                                                CircularProgressIndicator(
                                                    color = EmberRed,
                                                    modifier = Modifier.size(18.dp),
                                                    strokeWidth = 2.dp,
                                                )
                                            } else {
                                                Icon(
                                                    imageVector = Icons.Rounded.Refresh,
                                                    contentDescription = "Refresh Gemini models",
                                                    tint = TextSecondary,
                                                )
                                            }
                                        }
                                    }
                                    Spacer(Modifier.height(8.dp))
                                    Text(
                                        text = selectedModelObj.displayName,
                                        style = MaterialTheme.typography.bodyLarge,
                                        fontWeight = FontWeight.Medium,
                                        color = TextPrimary,
                                    )
                                }
                            }
                        }
                    }
                }

                // Style card (Translate | Retell)
                item {
                    DarkStudioCard {
                        Text(
                            text = "Style",
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Same prompts as Manual copy.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary,
                        )
                        Spacer(Modifier.height(12.dp))
                        SegmentedToggle(
                            options = listOf("Translate", "Retell"),
                            selectedIndex = if (style == TranslationStyle.TRANSLATE) 0 else 1,
                            onSelect = { idx ->
                                onUpdateStyle(
                                    if (idx == 0) TranslationStyle.TRANSLATE else TranslationStyle.RETELL
                                )
                            },
                            testTagPrefix = "translation_style_toggle",
                        )
                    }
                }

                // Manual Mode Copy/Paste JSON card OR Auto Translate CTA
                if (mode == TranslationMode.MANUAL) {
                    item {
                        DarkStudioCard {
                            Text(
                                text = "Manual Translation Workflow",
                                style = MaterialTheme.typography.titleMedium,
                                color = TextPrimary,
                            )
                            Spacer(Modifier.height(10.dp))
                            EmberGradientButton(
                                text = if (copiedNotice) "Prompt Copied!" else "Copy Translation Prompt",
                                icon = Icons.Rounded.ContentCopy,
                                onClick = {
                                    val prompt = onBuildManualPrompt()
                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    cm.setPrimaryClip(ClipData.newPlainText("Recap Prompt", prompt))
                                    copiedNotice = true
                                },
                                testTag = "copy_manual_prompt_button",
                            )
                            Spacer(Modifier.height(14.dp))
                            OutlinedTextField(
                                value = manualJsonInput,
                                onValueChange = { manualJsonInput = it },
                                label = { Text("Paste translated JSON here", color = TextSecondary) },
                                minLines = 4,
                                maxLines = 8,
                                shape = RoundedCornerShape(14.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedContainerColor = ObsidianBg,
                                    unfocusedContainerColor = ObsidianBg,
                                    focusedBorderColor = EmberRed,
                                    unfocusedBorderColor = SubtleBorder,
                                    focusedTextColor = TextPrimary,
                                    unfocusedTextColor = TextPrimary,
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("manual_json_input"),
                            )
                            Spacer(Modifier.height(12.dp))
                            EmberGradientButton(
                                text = "Apply Translated JSON",
                                enabled = manualJsonInput.isNotBlank(),
                                onClick = { onApplyManualJson(manualJsonInput) },
                                testTag = "apply_manual_json_button",
                            )
                        }
                    }
                } else {
                    item {
                        if (uiState.isRunning) {
                            DarkStudioCard {
                                Text(
                                    text = uiState.progressText.ifBlank { "Translating with Gemini..." },
                                    style = MaterialTheme.typography.titleMedium,
                                    color = TextPrimary,
                                )
                                Spacer(Modifier.height(10.dp))
                                LinearProgressIndicator(
                                    color = EmberRed,
                                    trackColor = CardSurfaceElevated,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .clip(RoundedCornerShape(4.dp)),
                                )
                            }
                        } else if (!hasGeminiKey) {
                            EmberGradientButton(
                                text = "Enter GEMINI_API_KEY in Settings",
                                icon = Icons.Rounded.Settings,
                                onClick = onOpenSettings,
                                testTag = "open_settings_from_translation",
                            )
                        } else {
                            EmberGradientButton(
                                text = if (translatedCount > 0) "Re-translate" else "Translate with Gemini",
                                onClick = onStartAutoTranslate,
                                testTag = "translate_cta_button",
                            )
                        }
                    }
                }

                uiState.errorMessage?.let { err ->
                    item {
                        ErrorBanner(message = err, onDismiss = onClearMessages)
                    }
                }

                uiState.infoMessage?.let { info ->
                    item {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(onClick = onClearMessages),
                            shape = RoundedCornerShape(14.dp),
                            color = SuccessGreenBg,
                            border = BorderStroke(1.dp, SuccessGreenBorder),
                        ) {
                            Text(
                                text = info,
                                style = MaterialTheme.typography.bodyMedium,
                                color = SuccessGreen,
                                modifier = Modifier.padding(14.dp),
                            )
                        }
                    }
                }

                // Bottom Status Pill Row (matching Screenshot 2: Completed | 394 segments)
                item {
                    DarkStudioCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            if (project.step3Status == StepStatus.COMPLETED.name || translatedCount == segments.size && segments.isNotEmpty()) {
                                SuccessStatusPill("Completed")
                            } else {
                                Text(
                                    text = "$translatedCount / ${segments.size} translated",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = TextSecondary,
                                )
                            }
                            Text(
                                text = "${segments.size} segments",
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextSecondary,
                            )
                        }
                    }
                }

                itemsIndexed(segments, key = { _, seg -> seg.id }) { idx, seg ->
                    DarkStudioCard(
                        modifier = Modifier.testTag("translated_segment_$idx"),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = "#${idx + 1}  ${VideoMetadataHelper.formatSegmentTime(seg.startMs)}",
                                style = MaterialTheme.typography.labelMedium,
                                color = EmberRed,
                            )
                            IconButton(
                                onClick = {
                                    editingSegment = seg
                                    editedTranslation = seg.translatedText.ifBlank { seg.sourceText }
                                },
                                modifier = Modifier.testTag("edit_translation_seg_$idx"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Edit,
                                    contentDescription = "Edit translation",
                                    tint = TextSecondary,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                        Text(
                            text = seg.sourceText,
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary,
                        )
                        if (seg.translatedText.isNotBlank()) {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = seg.translatedText,
                                style = MaterialTheme.typography.bodyLarge,
                                color = TextPrimary,
                            )
                        }
                    }
                }
            }
        }
    }

    // Select Model Modal (matching Screenshot 1)
    if (showModelDialog) {
        SelectGeminiModelDialog(
            models = uiState.availableModels,
            selectedModelId = project.translationModel,
            onSelect = { modelId ->
                onSelectModel(modelId)
                showModelDialog = false
            },
            onDismiss = { showModelDialog = false },
        )
    }

    editingSegment?.let { seg ->
        AlertDialog(
            onDismissRequest = { editingSegment = null },
            containerColor = CardSurfaceElevated,
            title = { Text("Edit Translation", color = TextPrimary) },
            text = {
                OutlinedTextField(
                    value = editedTranslation,
                    onValueChange = { editedTranslation = it },
                    minLines = 3,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = EmberRed,
                        unfocusedBorderColor = SubtleBorder,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onEditTranslatedText(seg, editedTranslation.trim())
                        editingSegment = null
                    }
                ) {
                    Text("Save", color = EmberRed, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { editingSegment = null }) {
                    Text("Cancel", color = TextSecondary)
                }
            },
        )
    }
}

@Composable
private fun SelectGeminiModelDialog(
    models: List<GeminiModelOption>,
    selectedModelId: String,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var searchQuery by remember { mutableStateOf("") }
    val filtered = remember(models, searchQuery) {
        if (searchQuery.isBlank()) models
        else models.filter {
            it.displayName.contains(searchQuery, ignoreCase = true) ||
                it.id.contains(searchQuery, ignoreCase = true)
        }
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = CardSurfaceModal,
            border = BorderStroke(1.dp, SubtleBorder),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 580.dp),
        ) {
            Column(modifier = Modifier.padding(18.dp)) {
                Text(
                    text = "Select model",
                    style = MaterialTheme.typography.headlineSmall,
                    color = TextPrimary,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "${models.size} models available",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                )
                Spacer(Modifier.height(14.dp))
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search models", color = TextMuted) },
                    leadingIcon = {
                        Icon(Icons.Rounded.Search, contentDescription = null, tint = TextMuted)
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = ObsidianBg,
                        unfocusedContainerColor = ObsidianBg,
                        focusedBorderColor = EmberRed,
                        unfocusedBorderColor = SubtleBorder,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("search_models_input"),
                )
                Spacer(Modifier.height(14.dp))

                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f, fill = false),
                ) {
                    items(filtered, key = { it.id }) { model ->
                        val isSelected = model.id == selectedModelId
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = if (isSelected) EmberSoft else CardSurface,
                            border = BorderStroke(
                                1.5.dp,
                                if (isSelected) EmberRed else SubtleBorder
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .clickable { onSelect(model.id) }
                                .testTag("model_option_${model.id}"),
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(22.dp)
                                        .clip(CircleShape)
                                        .background(if (isSelected) EmberRed else CardSurfaceElevated),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (isSelected) {
                                        Icon(
                                            imageVector = Icons.Rounded.Check,
                                            contentDescription = "Selected",
                                            tint = TextPrimary,
                                            modifier = Modifier.size(14.dp),
                                        )
                                    }
                                }
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = model.displayName,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = TextPrimary,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Spacer(Modifier.height(6.dp))
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = model.provider,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = TextSecondary,
                                        )
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = SuccessGreenBg,
                                            border = BorderStroke(1.dp, SuccessGreenBorder),
                                        ) {
                                            Text(
                                                text = model.tierLabel,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = SuccessGreen,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
