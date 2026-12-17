package com.example.ui.screens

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.local.ProjectEntity
import com.example.data.local.SegmentEntity
import com.example.media.VideoMetadataHelper
import com.example.tts.VoiceProfile
import com.example.ui.VoiceOverUiState
import com.example.ui.components.DarkStudioCard
import com.example.ui.components.EmberGradientButton
import com.example.ui.components.ErrorBanner
import com.example.ui.components.StatusPill
import com.example.ui.components.SuccessStatusPill
import com.example.ui.components.TopStudioBar
import com.example.ui.theme.CardSurface
import com.example.ui.theme.CardSurfaceElevated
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
import java.io.File
import java.util.Locale

@Composable
fun VoiceOverScreen(
    project: ProjectEntity,
    segments: List<SegmentEntity>,
    uiState: VoiceOverUiState,
    onBack: () -> Unit,
    onSelectVoice: (String) -> Unit,
    onDownloadVoice: (VoiceProfile) -> Unit,
    onPreviewVoice: (String) -> Unit,
    onSpeedChange: (Float) -> Unit,
    onGenerateAll: () -> Unit,
    onCancelGenerate: () -> Unit,
    onTogglePlaySegment: (String) -> Unit,
    onClearMessages: () -> Unit,
) {
    val selectedVoiceInstalled = uiState.installedVoiceIds.contains(project.selectedVoiceId)
    val generatedCount = segments.count { it.voiceAudioPath.isNotBlank() && File(it.voiceAudioPath).exists() }

    Scaffold(
        containerColor = ObsidianBg,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopStudioBar(
                title = "Step 4 · Voice Over",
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
                // Nara Mini v1 Model Card
                item {
                    DarkStudioCard(
                        containerColor = CardSurfaceElevated,
                        borderColor = EmberRed.copy(alpha = 0.35f),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(EmberSoft),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.GraphicEq,
                                    contentDescription = null,
                                    tint = EmberRed,
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Nara Mini v1 • Kokoro TTS",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = TextPrimary,
                                )
                                Text(
                                    text = "ONNX Runtime • Local CPU • 24 kHz Mono • Long-text chunking",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextSecondary,
                                )
                            }
                        }
                    }
                }

                // 4 Voice Profiles: Shoon, Thazin, Ko Banyar, Htet Myat
                item {
                    Text(
                        text = "SELECT VOICE PROFILE",
                        style = MaterialTheme.typography.labelMedium,
                        color = TextSecondary,
                    )
                }

                itemsIndexed(VoiceProfile.ALL_VOICES, key = { _, v -> v.id }) { _, voice ->
                    val isSelected = project.selectedVoiceId == voice.id
                    val isInstalled = uiState.installedVoiceIds.contains(voice.id)
                    val diskBytes = uiState.voiceSizes[voice.id] ?: 0L
                    val activeDownload = uiState.downloadProgress?.takeIf { it.voiceId == voice.id }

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
                            .clickable { onSelectVoice(voice.id) }
                            .testTag("voice_card_${voice.id}"),
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(24.dp)
                                        .clip(CircleShape)
                                        .background(if (isSelected) EmberRed else CardSurfaceElevated),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (isSelected) {
                                        Icon(
                                            imageVector = Icons.Rounded.Check,
                                            contentDescription = "Selected voice",
                                            tint = TextPrimary,
                                            modifier = Modifier.size(14.dp),
                                        )
                                    }
                                }
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Text(
                                            text = "${voice.displayName} — ${voice.id}",
                                            style = MaterialTheme.typography.titleMedium,
                                            color = TextPrimary,
                                        )
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = CardSurfaceElevated,
                                        ) {
                                            Text(
                                                text = voice.genderLabel,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = TextSecondary,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                            )
                                        }
                                    }
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        text = voice.description,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = TextSecondary,
                                    )
                                }

                                if (isInstalled) {
                                    IconButton(
                                        onClick = { onPreviewVoice(voice.id) },
                                        modifier = Modifier.testTag("preview_voice_${voice.id}"),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.PlayArrow,
                                            contentDescription = "Preview ${voice.displayName}",
                                            tint = EmberRed,
                                        )
                                    }
                                }
                            }

                            Spacer(Modifier.height(10.dp))

                            if (activeDownload != null) {
                                val pct = (activeDownload.overallFraction * 100).toInt()
                                Text(
                                    text = "Downloading ${activeDownload.currentFile} (${activeDownload.fileIndex}/${activeDownload.totalFiles}) • $pct%",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = TextSecondary,
                                )
                                Spacer(Modifier.height(6.dp))
                                LinearProgressIndicator(
                                    progress = { activeDownload.overallFraction },
                                    color = EmberRed,
                                    trackColor = CardSurfaceElevated,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .clip(RoundedCornerShape(4.dp)),
                                )
                            } else if (isInstalled) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    SuccessStatusPill("ONNX Ready")
                                    Text(
                                        text = "${VideoMetadataHelper.formatFileSize(diskBytes)} • CPU Local",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = TextMuted,
                                    )
                                }
                            } else {
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = CardSurfaceElevated,
                                    border = BorderStroke(1.dp, EmberRed.copy(alpha = 0.5f)),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable(enabled = uiState.downloadProgress == null) {
                                            onDownloadVoice(voice)
                                        }
                                        .testTag("download_voice_${voice.id}"),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Download,
                                            contentDescription = null,
                                            tint = EmberRed,
                                            modifier = Modifier.size(16.dp),
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            text = "Download ONNX Pack (${voice.id})",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = TextPrimary,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Speed & Synthesis Card
                item {
                    DarkStudioCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "Speaking Speed",
                                style = MaterialTheme.typography.titleMedium,
                                color = TextPrimary,
                            )
                            Text(
                                text = String.format(Locale.US, "%.2fx", project.voiceSpeed),
                                style = MaterialTheme.typography.labelMedium,
                                color = EmberRed,
                            )
                        }
                        Slider(
                            value = project.voiceSpeed,
                            onValueChange = onSpeedChange,
                            valueRange = 0.75f..1.45f,
                            colors = SliderDefaults.colors(
                                thumbColor = EmberRed,
                                activeTrackColor = EmberRed,
                                inactiveTrackColor = CardSurfaceElevated,
                            ),
                            modifier = Modifier.testTag("voice_speed_slider"),
                        )
                        Spacer(Modifier.height(8.dp))

                        if (uiState.isGenerating) {
                            Text(
                                text = uiState.generationProgressText,
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextPrimary,
                            )
                            Spacer(Modifier.height(8.dp))
                            val frac = if (uiState.totalSegments > 0) {
                                uiState.currentSegmentIndex.toFloat() / uiState.totalSegments.toFloat()
                            } else 0f
                            LinearProgressIndicator(
                                progress = { frac },
                                color = EmberRed,
                                trackColor = CardSurfaceElevated,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(4.dp)),
                            )
                            Spacer(Modifier.height(12.dp))
                            EmberGradientButton(
                                text = "Cancel Synthesis",
                                onClick = onCancelGenerate,
                                testTag = "cancel_voice_gen_button",
                            )
                        } else {
                            EmberGradientButton(
                                text = if (generatedCount > 0) {
                                    "Regenerate All Voice Overs (24 kHz)"
                                } else {
                                    "Generate All Voice Overs (Local CPU)"
                                },
                                icon = Icons.Rounded.RecordVoiceOver,
                                enabled = selectedVoiceInstalled && segments.isNotEmpty(),
                                onClick = onGenerateAll,
                                testTag = "generate_voiceover_button",
                            )
                            if (!selectedVoiceInstalled) {
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    text = "Download the selected ONNX voice pack above to synthesize locally on your CPU.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextSecondary,
                                )
                            }
                        }
                    }
                }

                uiState.errorMessage?.let { err ->
                    item { ErrorBanner(message = err, onDismiss = onClearMessages) }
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

                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Generated Audio Clips",
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary,
                        )
                        Text(
                            text = "$generatedCount / ${segments.size} ready",
                            style = MaterialTheme.typography.labelMedium,
                            color = TextSecondary,
                        )
                    }
                }

                itemsIndexed(segments, key = { _, seg -> seg.id }) { idx, seg ->
                    val hasAudio = seg.voiceAudioPath.isNotBlank() && File(seg.voiceAudioPath).exists()
                    val isPlaying = uiState.playingAudioPath == seg.voiceAudioPath
                    val videoSlotMs = (seg.endMs - seg.startMs).coerceAtLeast(500L)
                    val ratio = if (seg.voiceDurationMs > 0L) {
                        (videoSlotMs.toFloat() / seg.voiceDurationMs.toFloat()).coerceIn(0.45f, 2.2f)
                    } else 1.0f

                    DarkStudioCard(
                        modifier = Modifier.testTag("voice_segment_$idx"),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(
                                        text = "#${idx + 1}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = EmberRed,
                                    )
                                    if (hasAudio) {
                                        StatusPill(
                                            text = String.format(
                                                Locale.US,
                                                "%.1fs • Video %.2fx",
                                                seg.voiceDurationMs / 1000f,
                                                ratio
                                            ),
                                            color = SuccessGreen,
                                            backgroundColor = SuccessGreenBg,
                                            borderColor = SuccessGreenBorder,
                                        )
                                    }
                                }
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = seg.translatedText.ifBlank { seg.sourceText },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextPrimary,
                                )
                            }
                            if (hasAudio) {
                                IconButton(
                                    onClick = { onTogglePlaySegment(seg.voiceAudioPath) },
                                    modifier = Modifier.testTag("play_voice_seg_$idx"),
                                ) {
                                    Icon(
                                        imageVector = if (isPlaying) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                                        contentDescription = if (isPlaying) "Stop clip" else "Play clip",
                                        tint = EmberRed,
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
