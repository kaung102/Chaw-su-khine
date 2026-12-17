package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

enum class StepStatus {
    LOCKED,
    READY,
    IN_PROGRESS,
    COMPLETED,
    ERROR
}

enum class TargetLanguage(val displayName: String, val code: String) {
    MYANMAR("Myanmar", "my"),
    THAI("Thai", "th")
}

enum class TranslationMode(val displayName: String) {
    AUTO("Auto"),
    MANUAL("Manual")
}

enum class TranslationStyle(val displayName: String) {
    TRANSLATE("Translate"),
    RETELL("Retell")
}

enum class SyncMode(val displayName: String, val description: String) {
    SMART_SPEED(
        "Smart Speed Sync",
        "Adjusts each video clip speed so picture matches narration timing"
    ),
    TRIM_OR_HOLD(
        "Trim / Freeze Sync",
        "Keeps 1.0x speed and trims or holds frame to match voiceover"
    )
}

@Entity(tableName = "projects")
data class ProjectEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val videoPath: String,
    val thumbnailPath: String = "",
    val extractedAudioPath: String = "",
    val durationMs: Long = 0L,
    val width: Int = 0,
    val height: Int = 0,
    val fileSizeBytes: Long = 0L,
    val hasAudio: Boolean = true,
    val betterMode: Boolean = false,
    val sourceLanguage: String = "auto",
    val step1Status: String = StepStatus.COMPLETED.name,
    val step2Status: String = StepStatus.READY.name,
    val step3Status: String = StepStatus.LOCKED.name,
    val step4Status: String = StepStatus.LOCKED.name,
    val step5Status: String = StepStatus.LOCKED.name,
    val targetLanguage: String = TargetLanguage.MYANMAR.name,
    val translationMode: String = TranslationMode.AUTO.name,
    val translationModel: String = "auto",
    val translationStyle: String = TranslationStyle.RETELL.name,
    val selectedVoiceId: String = "shoon",
    val voiceSpeed: Float = 1.0f,
    val syncMode: String = SyncMode.SMART_SPEED.name,
    val burnSubtitles: Boolean = true,
    val originalAudioVolume: Float = 0.12f,
    val exportedVideoPath: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
)
