package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.data.local.ApiKeySettings
import com.example.media.VideoMetadataHelper
import com.example.tts.VoiceProfile
import com.example.ui.KeyTestState
import com.example.ui.VoiceOverUiState
import com.example.ui.components.DarkStudioCard
import com.example.ui.components.EmberGradientButton
import com.example.ui.components.SuccessStatusPill
import com.example.ui.components.TopStudioBar
import com.example.ui.theme.CardSurfaceElevated
import com.example.ui.theme.EmberRed
import com.example.ui.theme.ErrorCrimson
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.SubtleBorder
import com.example.ui.theme.SuccessGreen
import com.example.ui.theme.SuccessGreenBg
import com.example.ui.theme.SuccessGreenBorder
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@Composable
fun SettingsScreen(
    settings: ApiKeySettings,
    keyTestState: KeyTestState,
    voiceOverState: VoiceOverUiState,
    onBack: () -> Unit,
    onSaveKeys: (assemblyKey: String, geminiKey: String) -> Unit,
    onTestAssemblyKey: (String) -> Unit,
    onTestGeminiKey: (String) -> Unit,
    onDownloadVoice: (VoiceProfile) -> Unit,
    onDeleteVoice: (String) -> Unit,
) {
    var assemblyInput by remember { mutableStateOf(settings.assemblyAiApiKey) }
    var geminiInput by remember { mutableStateOf(settings.geminiApiKey) }
    var showAssembly by remember { mutableStateOf(false) }
    var showGemini by remember { mutableStateOf(false) }
    var savedBanner by remember { mutableStateOf(false) }

    LaunchedEffect(settings.assemblyAiApiKey, settings.geminiApiKey) {
        if (assemblyInput.isEmpty() && settings.assemblyAiApiKey.isNotEmpty()) {
            assemblyInput = settings.assemblyAiApiKey
        }
        if (geminiInput.isEmpty() && settings.geminiApiKey.isNotEmpty()) {
            geminiInput = settings.geminiApiKey
        }
    }

    Scaffold(
        containerColor = ObsidianBg,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopStudioBar(
                title = "Settings & API Keys",
                onBack = onBack,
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
                item {
                    DarkStudioCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Key, contentDescription = null, tint = EmberRed)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "API Keys (Stored Locally on Device)",
                                style = MaterialTheme.typography.titleMedium,
                                color = TextPrimary,
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "Keys are persisted locally in encrypted app DataStore preferences and never leave your device except when calling AssemblyAI or Gemini.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary,
                        )
                        Spacer(Modifier.height(16.dp))

                        // AssemblyAI Key
                        Text(
                            text = "STEP 2 • ASSEMBLYAI_API_KEY",
                            style = MaterialTheme.typography.labelMedium,
                            color = TextSecondary,
                        )
                        Spacer(Modifier.height(6.dp))
                        OutlinedTextField(
                            value = assemblyInput,
                            onValueChange = {
                                assemblyInput = it
                                savedBanner = false
                            },
                            placeholder = { Text("Paste AssemblyAI API key", color = TextMuted) },
                            singleLine = true,
                            visualTransformation = if (showAssembly) VisualTransformation.None else PasswordVisualTransformation(),
                            trailingIcon = {
                                IconButton(
                                    onClick = { showAssembly = !showAssembly },
                                    modifier = Modifier.testTag("toggle_assembly_visibility"),
                                ) {
                                    Icon(
                                        imageVector = if (showAssembly) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                        contentDescription = "Toggle AssemblyAI key visibility",
                                        tint = TextSecondary,
                                    )
                                }
                            },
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
                                .testTag("assembly_key_input"),
                        )
                        Spacer(Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = CardSurfaceElevated,
                                border = BorderStroke(1.dp, SubtleBorder),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable(enabled = !keyTestState.assemblyTesting) {
                                        onTestAssemblyKey(assemblyInput)
                                    }
                                    .testTag("test_assembly_key_button"),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    if (keyTestState.assemblyTesting) {
                                        CircularProgressIndicator(
                                            color = EmberRed,
                                            modifier = Modifier.size(16.dp),
                                            strokeWidth = 2.dp,
                                        )
                                        Spacer(Modifier.width(6.dp))
                                    }
                                    Text(
                                        text = "Verify AssemblyAI Key",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = TextPrimary,
                                    )
                                }
                            }
                            keyTestState.assemblyResult?.let { msg ->
                                Text(
                                    text = msg,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (keyTestState.assemblySuccess == true) SuccessGreen else ErrorCrimson,
                                    modifier = Modifier.padding(start = 10.dp),
                                )
                            }
                        }

                        Spacer(Modifier.height(18.dp))

                        // Gemini Key
                        Text(
                            text = "STEP 3 • GEMINI_API_KEY",
                            style = MaterialTheme.typography.labelMedium,
                            color = TextSecondary,
                        )
                        Spacer(Modifier.height(6.dp))
                        OutlinedTextField(
                            value = geminiInput,
                            onValueChange = {
                                geminiInput = it
                                savedBanner = false
                            },
                            placeholder = { Text("Paste Gemini API key (AIza...)", color = TextMuted) },
                            singleLine = true,
                            visualTransformation = if (showGemini) VisualTransformation.None else PasswordVisualTransformation(),
                            trailingIcon = {
                                IconButton(
                                    onClick = { showGemini = !showGemini },
                                    modifier = Modifier.testTag("toggle_gemini_visibility"),
                                ) {
                                    Icon(
                                        imageVector = if (showGemini) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                        contentDescription = "Toggle Gemini key visibility",
                                        tint = TextSecondary,
                                    )
                                }
                            },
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
                                .testTag("gemini_key_input"),
                        )
                        Spacer(Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = CardSurfaceElevated,
                                border = BorderStroke(1.dp, SubtleBorder),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable(enabled = !keyTestState.geminiTesting) {
                                        onTestGeminiKey(geminiInput)
                                    }
                                    .testTag("test_gemini_key_button"),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    if (keyTestState.geminiTesting) {
                                        CircularProgressIndicator(
                                            color = EmberRed,
                                            modifier = Modifier.size(16.dp),
                                            strokeWidth = 2.dp,
                                        )
                                        Spacer(Modifier.width(6.dp))
                                    }
                                    Text(
                                        text = "Verify Gemini Key",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = TextPrimary,
                                    )
                                }
                            }
                            keyTestState.geminiResult?.let { msg ->
                                Text(
                                    text = msg,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (keyTestState.geminiSuccess == true) SuccessGreen else ErrorCrimson,
                                    modifier = Modifier.padding(start = 10.dp),
                                )
                            }
                        }

                        Spacer(Modifier.height(18.dp))

                        EmberGradientButton(
                            text = "Save API Keys",
                            icon = Icons.Rounded.Save,
                            onClick = {
                                onSaveKeys(assemblyInput, geminiInput)
                                savedBanner = true
                            },
                            testTag = "save_api_keys_button",
                        )

                        if (savedBanner) {
                            Spacer(Modifier.height(10.dp))
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = SuccessGreenBg,
                                border = BorderStroke(1.dp, SuccessGreenBorder),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = SuccessGreen)
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = "API keys saved locally.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = SuccessGreen,
                                    )
                                }
                            }
                        }
                    }
                }

                // Nara Mini v1 ONNX Voice Pack Manager
                item {
                    Text(
                        text = "NARA MINI V1 ONNX VOICE PACKS (24 KHZ MONO)",
                        style = MaterialTheme.typography.labelMedium,
                        color = TextSecondary,
                    )
                }

                items(VoiceProfile.ALL_VOICES, key = { it.id }) { voice ->
                    val installed = voiceOverState.installedVoiceIds.contains(voice.id)
                    val diskSize = voiceOverState.voiceSizes[voice.id] ?: 0L
                    val dlProgress = voiceOverState.downloadProgress?.takeIf { it.voiceId == voice.id }

                    DarkStudioCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${voice.displayName} (${voice.id})",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = TextPrimary,
                                )
                                Text(
                                    text = if (installed) {
                                        "Installed • ${VideoMetadataHelper.formatFileSize(diskSize)}"
                                    } else {
                                        voice.description
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextSecondary,
                                )
                            }
                            if (installed) {
                                SuccessStatusPill("Ready")
                                Spacer(Modifier.width(4.dp))
                                IconButton(
                                    onClick = { onDeleteVoice(voice.id) },
                                    modifier = Modifier.testTag("settings_delete_voice_${voice.id}"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.DeleteOutline,
                                        contentDescription = "Delete ${voice.displayName}",
                                        tint = TextMuted,
                                    )
                                }
                            } else if (dlProgress == null) {
                                IconButton(
                                    onClick = { onDownloadVoice(voice) },
                                    modifier = Modifier.testTag("settings_download_voice_${voice.id}"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Download,
                                        contentDescription = "Download ${voice.displayName}",
                                        tint = EmberRed,
                                    )
                                }
                            }
                        }

                        if (dlProgress != null) {
                            Spacer(Modifier.height(8.dp))
                            LinearProgressIndicator(
                                progress = { dlProgress.overallFraction },
                                color = EmberRed,
                                trackColor = CardSurfaceElevated,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(5.dp)
                                    .clip(RoundedCornerShape(4.dp)),
                            )
                        }
                    }
                }
            }
        }
    }
}
