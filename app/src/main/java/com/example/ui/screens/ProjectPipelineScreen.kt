package com.example.ui.screens

import android.net.Uri
import android.view.ViewGroup
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.example.data.local.ProjectEntity
import com.example.data.local.StepStatus
import com.example.media.VideoMetadataHelper
import com.example.tts.VoiceProfile
import com.example.ui.components.DarkStudioCard
import com.example.ui.components.StatusPill
import com.example.ui.components.SuccessStatusPill
import com.example.ui.components.TopStudioBar
import com.example.ui.components.VideoThumbnailCard
import com.example.ui.theme.CardSurface
import com.example.ui.theme.CardSurfaceElevated
import com.example.ui.theme.EmberRed
import com.example.ui.theme.EmberSoft
import com.example.ui.theme.ErrorCrimson
import com.example.ui.theme.ErrorCrimsonBg
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.SubtleBorder
import com.example.ui.theme.SuccessGreen
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.WarningAmber
import com.example.ui.theme.WarningAmberBg
import java.io.File

@Composable
fun ProjectPipelineScreen(
    project: ProjectEntity,
    segmentCount: Int,
    onBack: () -> Unit,
    onOpenTranscription: () -> Unit,
    onOpenTranslation: () -> Unit,
    onOpenVoiceOver: () -> Unit,
    onOpenRender: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    var showInlinePlayer by remember { mutableStateOf(false) }

    Scaffold(
        containerColor = ObsidianBg,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopStudioBar(
                title = project.name,
                onBack = onBack,
                actions = {
                    Box {
                        IconButton(
                            onClick = { menuExpanded = true },
                            modifier = Modifier.testTag("pipeline_menu_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.MoreVert,
                                contentDescription = "Project menu",
                                tint = TextPrimary,
                            )
                        }
                        DropdownMenu(
                            expanded = menuExpanded,
                            onDismissRequest = { menuExpanded = false },
                            containerColor = CardSurfaceElevated,
                        ) {
                            DropdownMenuItem(
                                text = { Text("API Keys & Settings", color = TextPrimary) },
                                leadingIcon = {
                                    Icon(Icons.Rounded.Settings, contentDescription = null, tint = EmberRed)
                                },
                                onClick = {
                                    menuExpanded = false
                                    onOpenSettings()
                                },
                            )
                        }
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
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 600.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (showInlinePlayer && File(project.videoPath).exists()) {
                    InlineExoPreviewPlayer(
                        videoFile = File(project.videoPath),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(210.dp)
                            .clip(RoundedCornerShape(16.dp)),
                    )
                } else {
                    VideoThumbnailCard(
                        thumbnailPath = project.thumbnailPath,
                        durationLabel = VideoMetadataHelper.formatDuration(project.durationMs),
                        onPlayClick = { showInlinePlayer = true },
                        modifier = Modifier.testTag("pipeline_video_preview"),
                    )
                }

                Spacer(Modifier.height(2.dp))

                // Step 1: Video Import
                PipelineStepCard(
                    stepNumber = 1,
                    title = "Video Import",
                    status = StepStatus.valueOf(project.step1Status),
                    subtitle = "${project.width} × ${project.height} • ${if (project.hasAudio) "Audio Ready" else "No Audio"}",
                    enabled = true,
                    onClick = {},
                    testTag = "step_card_1",
                )

                // Step 2: Transcription
                PipelineStepCard(
                    stepNumber = 2,
                    title = "Transcription",
                    status = StepStatus.valueOf(project.step2Status),
                    subtitle = if (segmentCount > 0) "$segmentCount segments • AssemblyAI" else "AssemblyAI speech-to-text",
                    enabled = true,
                    onClick = onOpenTranscription,
                    testTag = "step_card_2",
                )

                // Step 3: Translation
                val step3Status = StepStatus.valueOf(project.step3Status)
                PipelineStepCard(
                    stepNumber = 3,
                    title = "Translation",
                    status = step3Status,
                    subtitle = "${project.targetLanguage.lowercase().replaceFirstChar { it.uppercase() }} • Gemini / Manual",
                    enabled = step3Status != StepStatus.LOCKED,
                    onClick = onOpenTranslation,
                    testTag = "step_card_3",
                )

                // Step 4: Voice Over
                val step4Status = StepStatus.valueOf(project.step4Status)
                val voiceName = VoiceProfile.byId(project.selectedVoiceId).displayName
                PipelineStepCard(
                    stepNumber = 4,
                    title = "Voice Over",
                    status = step4Status,
                    subtitle = "4 voices • $voiceName (Nara Mini v1 • 24 kHz)",
                    enabled = step4Status != StepStatus.LOCKED,
                    onClick = onOpenVoiceOver,
                    testTag = "step_card_4",
                )

                // Step 5: Render
                val step5Status = StepStatus.valueOf(project.step5Status)
                PipelineStepCard(
                    stepNumber = 5,
                    title = "Render",
                    status = step5Status,
                    subtitle = "On-device Media3 • Audio-synced video",
                    enabled = step5Status != StepStatus.LOCKED,
                    onClick = onOpenRender,
                    testTag = "step_card_5",
                )

                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun PipelineStepCard(
    stepNumber: Int,
    title: String,
    status: StepStatus,
    subtitle: String,
    enabled: Boolean,
    onClick: () -> Unit,
    testTag: String,
) {
    val borderColor = when (status) {
        StepStatus.IN_PROGRESS -> EmberRed.copy(alpha = 0.6f)
        StepStatus.COMPLETED -> SubtleBorder
        else -> SubtleBorder
    }

    DarkStudioCard(
        containerColor = if (enabled) CardSurface else CardSurface.copy(alpha = 0.6f),
        borderColor = borderColor,
        onClick = if (enabled) onClick else null,
        modifier = Modifier.testTag(testTag),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Leading step icon/circle
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(
                        when (status) {
                            StepStatus.COMPLETED -> EmberRed
                            StepStatus.IN_PROGRESS -> EmberRed
                            StepStatus.READY -> CardSurfaceElevated
                            StepStatus.ERROR -> ErrorCrimsonBg
                            StepStatus.LOCKED -> CardSurfaceElevated
                        }
                    ),
                contentAlignment = Alignment.Center,
            ) {
                when (status) {
                    StepStatus.COMPLETED -> Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = "Completed",
                        tint = TextPrimary,
                        modifier = Modifier.size(20.dp),
                    )
                    StepStatus.LOCKED -> Icon(
                        imageVector = Icons.Rounded.Lock,
                        contentDescription = "Locked",
                        tint = TextMuted,
                        modifier = Modifier.size(18.dp),
                    )
                    else -> Text(
                        text = stepNumber.toString(),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = if (status == StepStatus.IN_PROGRESS) TextPrimary else TextSecondary,
                    )
                }
            }

            Spacer(Modifier.width(14.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = if (enabled) TextPrimary else TextMuted,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (enabled) TextSecondary else TextMuted,
                )
            }

            Spacer(Modifier.width(8.dp))

            when (status) {
                StepStatus.COMPLETED -> SuccessStatusPill("Completed")
                StepStatus.IN_PROGRESS -> StatusPill(
                    text = "In Progress",
                    color = EmberRed,
                    backgroundColor = EmberSoft,
                )
                StepStatus.READY -> Surface(
                    shape = RoundedCornerShape(50),
                    color = CardSurfaceElevated,
                    border = BorderStroke(1.dp, SubtleBorder),
                ) {
                    Text(
                        text = "Open",
                        style = MaterialTheme.typography.labelMedium,
                        color = TextPrimary,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
                StepStatus.ERROR -> StatusPill(
                    text = "Error",
                    color = ErrorCrimson,
                    backgroundColor = ErrorCrimsonBg,
                )
                StepStatus.LOCKED -> Surface(
                    shape = RoundedCornerShape(50),
                    color = CardSurfaceElevated,
                ) {
                    Text(
                        text = "Locked",
                        style = MaterialTheme.typography.labelMedium,
                        color = TextMuted,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }
        }
    }
}

@Composable
fun InlineExoPreviewPlayer(
    videoFile: File,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val player = remember(videoFile.absolutePath) {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(MediaItem.fromUri(Uri.fromFile(videoFile)))
            prepare()
            playWhenReady = true
        }
    }

    DisposableEffect(player) {
        onDispose {
            player.release()
        }
    }

    AndroidView(
        factory = { ctx ->
            PlayerView(ctx).apply {
                this.player = player
                useController = true
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                )
            }
        },
        modifier = modifier.background(Color.Black),
    )
}
