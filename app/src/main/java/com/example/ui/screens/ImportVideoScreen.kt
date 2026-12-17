package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.media.VideoMetadataHelper
import com.example.ui.ImportUiState
import com.example.ui.components.DarkStudioCard
import com.example.ui.components.EmberGradientButton
import com.example.ui.components.ErrorBanner
import com.example.ui.components.StatusPill
import com.example.ui.components.SuccessStatusPill
import com.example.ui.components.TopStudioBar
import com.example.ui.theme.CardSurface
import com.example.ui.theme.CardSurfaceElevated
import com.example.ui.theme.EmberDeep
import com.example.ui.theme.EmberRed
import com.example.ui.theme.EmberSoft
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.SubtleBorder
import com.example.ui.theme.SuccessGreen
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.WarningAmber

@Composable
fun ImportVideoScreen(
    state: ImportUiState,
    onBack: () -> Unit,
    onVideoPicked: (android.net.Uri) -> Unit,
    onProjectNameChange: (String) -> Unit,
    onBetterModeChange: (Boolean) -> Unit,
    onCreateProject: () -> Unit,
) {
    // Zero-permission Android Photo Picker for videos (Google Play compliant)
    val videoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) onVideoPicked(uri)
    }

    // Fallback SAF picker for MKV/MOV files not indexed in Photo Picker
    val documentVideoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) onVideoPicked(uri)
    }

    Scaffold(
        containerColor = ObsidianBg,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopStudioBar(
                title = "Import Video",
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
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 600.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text(
                    text = "VIDEO",
                    style = MaterialTheme.typography.labelMedium,
                    color = TextSecondary,
                )

                val probe = state.probeResult
                if (probe == null) {
                    DarkStudioCard {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 18.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(72.dp)
                                    .clip(CircleShape)
                                    .background(Brush.linearGradient(listOf(EmberRed, EmberDeep)))
                                    .clickable(enabled = !state.isProbing) {
                                        videoPickerLauncher.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
                                        )
                                    }
                                    .testTag("select_video_button"),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (state.isProbing) {
                                    CircularProgressIndicator(
                                        color = TextPrimary,
                                        modifier = Modifier.size(28.dp),
                                        strokeWidth = 2.5.dp,
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Rounded.Upload,
                                        contentDescription = "Select Video",
                                        tint = TextPrimary,
                                        modifier = Modifier.size(32.dp),
                                    )
                                }
                            }
                            Spacer(Modifier.height(14.dp))
                            Text(
                                text = "Select Video",
                                style = MaterialTheme.typography.titleLarge,
                                color = TextPrimary,
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "MP4, MOV, MKV",
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextSecondary,
                            )
                            Spacer(Modifier.height(10.dp))
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = CardSurfaceElevated,
                                border = BorderStroke(1.dp, SubtleBorder),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        documentVideoPicker.launch(arrayOf("video/*"))
                                    }
                                    .testTag("browse_files_button"),
                            ) {
                                Text(
                                    text = "Or Browse Device Folders (MKV/MOV)",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = TextSecondary,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                )
                            }
                        }
                    }

                    DarkStudioCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            StatusPill(
                                text = if (state.isProbing) "Reading" else "Waiting",
                                color = WarningAmber,
                                backgroundColor = EmberSoft,
                            )
                            Spacer(Modifier.width(12.dp))
                            Text(
                                text = if (state.isProbing) "Reading video metadata..." else "Pick a video to see its details",
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextSecondary,
                            )
                        }
                    }
                } else {
                    // Video Ready Card matching Screenrecorder 0:09
                    DarkStudioCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                SuccessStatusPill("Ready")
                                Text(
                                    text = probe.extension,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = TextSecondary,
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = CardSurfaceElevated,
                                border = BorderStroke(1.dp, SubtleBorder),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable(enabled = !state.isCopying) {
                                        videoPickerLauncher.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
                                        )
                                    }
                                    .testTag("change_video_button"),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Refresh,
                                        contentDescription = null,
                                        tint = TextSecondary,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = "Change Video",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = TextPrimary,
                                    )
                                }
                            }
                        }

                        Spacer(Modifier.height(14.dp))

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(164.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color.Black)
                                .border(1.dp, SubtleBorder, RoundedCornerShape(14.dp)),
                            contentAlignment = Alignment.Center,
                        ) {
                            probe.previewThumbnail?.let { bmp ->
                                Image(
                                    bitmap = bmp.asImageBitmap(),
                                    contentDescription = "Selected video frame",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .background(EmberRed),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PlayArrow,
                                    contentDescription = null,
                                    tint = TextPrimary,
                                    modifier = Modifier.size(28.dp),
                                )
                            }
                        }

                        Spacer(Modifier.height(14.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            MetadataCol("DURATION", VideoMetadataHelper.formatDuration(probe.durationMs))
                            MetadataCol("RESOLUTION", "${probe.width}×${probe.height}")
                            MetadataCol("SIZE", VideoMetadataHelper.formatFileSize(probe.fileSizeBytes))
                            MetadataCol(
                                "AUDIO",
                                if (probe.hasAudio) "Yes" else "No",
                                valueColor = if (probe.hasAudio) SuccessGreen else WarningAmber,
                            )
                        }

                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = "Audio track will be extracted locally for Step 2 transcription.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary,
                        )
                    }
                }

                // Project Name Input
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "PROJECT NAME",
                        style = MaterialTheme.typography.labelMedium,
                        color = TextSecondary,
                    )
                    OutlinedTextField(
                        value = state.projectName,
                        onValueChange = onProjectNameChange,
                        enabled = !state.isCopying,
                        placeholder = { Text("e.g. Action Movie Recap", color = TextMuted) },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = CardSurface,
                            unfocusedContainerColor = CardSurface,
                            focusedBorderColor = EmberRed,
                            unfocusedBorderColor = SubtleBorder,
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("project_name_input"),
                    )
                }

                // Better Mode Toggle
                DarkStudioCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Bolt,
                            contentDescription = null,
                            tint = WarningAmber,
                            modifier = Modifier.size(22.dp),
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Better Mode",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = TextPrimary,
                            )
                            Text(
                                text = "High-accuracy AssemblyAI speech model",
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextSecondary,
                            )
                        }
                        Switch(
                            checked = state.betterMode,
                            onCheckedChange = onBetterModeChange,
                            enabled = !state.isCopying,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = TextPrimary,
                                checkedTrackColor = EmberRed,
                                uncheckedThumbColor = TextSecondary,
                                uncheckedTrackColor = CardSurfaceElevated,
                            ),
                            modifier = Modifier.testTag("better_mode_switch"),
                        )
                    }
                }

                state.errorMessage?.let { err ->
                    ErrorBanner(message = err, onDismiss = {})
                }

                if (state.isCopying) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        LinearProgressIndicator(
                            progress = { state.copyProgress / 100f },
                            color = EmberRed,
                            trackColor = CardSurfaceElevated,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(4.dp)),
                        )
                        EmberGradientButton(
                            text = "Copying video... ${state.copyProgress}%",
                            enabled = false,
                            onClick = {},
                            testTag = "copying_progress_button",
                        )
                    }
                } else {
                    EmberGradientButton(
                        text = "Create Project",
                        icon = Icons.AutoMirrored.Rounded.ArrowForward,
                        enabled = probe != null,
                        onClick = onCreateProject,
                        testTag = "create_project_button",
                    )
                }

                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun MetadataCol(
    label: String,
    value: String,
    valueColor: Color = TextPrimary,
) {
    Column {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = TextMuted,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.SemiBold,
            color = valueColor,
        )
    }
}
