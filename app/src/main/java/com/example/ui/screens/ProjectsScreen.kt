package com.example.ui.screens

import android.graphics.BitmapFactory
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.MovieCreation
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.ApiKeySettings
import com.example.data.local.ProjectEntity
import com.example.data.local.StepStatus
import com.example.media.VideoMetadataHelper
import com.example.ui.components.DarkStudioCard
import com.example.ui.components.EmberGradientButton
import com.example.ui.components.StatusPill
import com.example.ui.components.SuccessStatusPill
import com.example.ui.components.WarningBanner
import com.example.ui.theme.CardSurfaceElevated
import com.example.ui.theme.EmberDeep
import com.example.ui.theme.EmberRed
import com.example.ui.theme.EmberSoft
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.SubtleBorder
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.WarningAmber
import java.io.File

@Composable
fun ProjectsScreen(
    projects: List<ProjectEntity>,
    segmentCounts: Map<Long, Int>,
    settings: ApiKeySettings,
    onCreateNew: () -> Unit,
    onOpenProject: (Long) -> Unit,
    onDeleteProject: (ProjectEntity) -> Unit,
    onOpenSettings: () -> Unit,
) {
    var pendingDelete by remember { mutableStateOf<ProjectEntity?>(null) }

    Scaffold(
        containerColor = ObsidianBg,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Brush.linearGradient(listOf(EmberRed, EmberDeep))),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MovieCreation,
                        contentDescription = null,
                        tint = TextPrimary,
                        modifier = Modifier.size(22.dp),
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Recap Studio",
                        style = MaterialTheme.typography.headlineSmall,
                        color = TextPrimary,
                    )
                    Text(
                        text = "5-Step Local Movie Recap Pipeline",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                    )
                }
                IconButton(
                    onClick = onOpenSettings,
                    modifier = Modifier.testTag("settings_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Settings,
                        contentDescription = "API Keys and Settings",
                        tint = TextPrimary,
                    )
                }
            }
        },
        floatingActionButton = {
            if (projects.isNotEmpty()) {
                ExtendedFloatingActionButton(
                    onClick = onCreateNew,
                    containerColor = EmberRed,
                    contentColor = TextPrimary,
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.testTag("new_project_fab"),
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Import Video", fontWeight = FontWeight.SemiBold)
                }
            }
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
                    .widthIn(max = 640.dp),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                if (!settings.hasAssemblyAiKey || !settings.hasGeminiKey) {
                    item {
                        val missing = buildList {
                            if (!settings.hasAssemblyAiKey) add("AssemblyAI")
                            if (!settings.hasGeminiKey) add("Gemini")
                        }.joinToString(" & ")
                        WarningBanner(
                            message = "$missing API key not configured yet. Add keys in Settings to enable auto transcription & translation.",
                            actionLabel = "Settings",
                            onAction = onOpenSettings,
                        )
                    }
                }

                if (projects.isEmpty()) {
                    item {
                        Spacer(Modifier.height(24.dp))
                        DarkStudioCard(
                            borderColor = SubtleBorder,
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(72.dp)
                                        .clip(CircleShape)
                                        .background(EmberSoft),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.VideoLibrary,
                                        contentDescription = null,
                                        tint = EmberRed,
                                        modifier = Modifier.size(34.dp),
                                    )
                                }
                                Spacer(Modifier.height(18.dp))
                                Text(
                                    text = "Create Your First Movie Recap",
                                    style = MaterialTheme.typography.titleLarge,
                                    color = TextPrimary,
                                )
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    text = "Import a video from your phone, transcribe speech with AssemblyAI, translate or retell with Gemini, generate local 24 kHz Burmese voiceovers with Nara Mini v1, and render directly on your device.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextSecondary,
                                )
                                Spacer(Modifier.height(22.dp))
                                EmberGradientButton(
                                    text = "Import Video",
                                    icon = Icons.Rounded.Add,
                                    onClick = onCreateNew,
                                    testTag = "empty_import_button",
                                )
                            }
                        }
                    }
                } else {
                    items(projects, key = { it.id }) { project ->
                        ProjectRowCard(
                            project = project,
                            segmentCount = segmentCounts[project.id] ?: 0,
                            onClick = { onOpenProject(project.id) },
                            onDeleteClick = { pendingDelete = project },
                        )
                    }
                }
            }
        }
    }

    pendingDelete?.let { proj ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            containerColor = CardSurfaceElevated,
            title = { Text("Delete Project?", color = TextPrimary) },
            text = {
                Text(
                    "Remove \"${proj.name}\" and its copied video, subtitles, and voiceover files from local storage?",
                    color = TextSecondary,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteProject(proj)
                        pendingDelete = null
                    }
                ) {
                    Text("Delete", color = EmberRed, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) {
                    Text("Cancel", color = TextSecondary)
                }
            },
        )
    }
}

@Composable
private fun ProjectRowCard(
    project: ProjectEntity,
    segmentCount: Int,
    onClick: () -> Unit,
    onDeleteClick: () -> Unit,
) {
    val completedSteps = listOf(
        project.step1Status,
        project.step2Status,
        project.step3Status,
        project.step4Status,
        project.step5Status,
    ).count { it == StepStatus.COMPLETED.name }

    val thumbBitmap = remember(project.thumbnailPath) {
        if (project.thumbnailPath.isNotBlank() && File(project.thumbnailPath).exists()) {
            BitmapFactory.decodeFile(project.thumbnailPath)
        } else null
    }

    DarkStudioCard(
        onClick = onClick,
        modifier = Modifier.testTag("project_card_${project.id}"),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(width = 96.dp, height = 66.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(CardSurfaceElevated),
                contentAlignment = Alignment.Center,
            ) {
                if (thumbBitmap != null) {
                    Image(
                        bitmap = thumbBitmap.asImageBitmap(),
                        contentDescription = project.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.MovieCreation,
                        contentDescription = null,
                        tint = TextMuted,
                    )
                }
                Surface(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(4.dp),
                    shape = RoundedCornerShape(6.dp),
                    color = ObsidianBg.copy(alpha = 0.85f),
                ) {
                    Text(
                        text = VideoMetadataHelper.formatDuration(project.durationMs),
                        style = MaterialTheme.typography.labelSmall,
                        color = TextPrimary,
                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                    )
                }
            }

            Spacer(Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = project.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "${project.width}×${project.height} • ${VideoMetadataHelper.formatFileSize(project.fileSizeBytes)}" +
                        if (segmentCount > 0) " • $segmentCount segs" else "",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (completedSteps == 5) {
                        SuccessStatusPill("5/5 Exported")
                    } else {
                        StatusPill(
                            text = "Step $completedSteps/5",
                            color = WarningAmber,
                            backgroundColor = EmberSoft,
                            borderColor = EmberRed.copy(alpha = 0.35f),
                        )
                    }
                    if (project.betterMode) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = CardSurfaceElevated,
                            border = BorderStroke(1.dp, SubtleBorder),
                        ) {
                            Text(
                                text = "Better Mode",
                                style = MaterialTheme.typography.labelSmall,
                                color = WarningAmber,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            )
                        }
                    }
                }
            }

            IconButton(
                onClick = onDeleteClick,
                modifier = Modifier.testTag("delete_project_${project.id}"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = "Delete project",
                    tint = TextMuted,
                )
            }
        }
    }
}
