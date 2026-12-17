package com.example.media

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import com.example.data.local.SegmentEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.Locale

data class VideoProbeResult(
    val uri: Uri,
    val displayName: String,
    val extension: String,
    val durationMs: Long,
    val width: Int,
    val height: Int,
    val fileSizeBytes: Long,
    val hasAudio: Boolean,
    val previewThumbnail: Bitmap?,
)

object VideoMetadataHelper {

    suspend fun probeVideo(context: Context, uri: Uri): VideoProbeResult = withContext(Dispatchers.IO) {
        var displayName = "recap_video.mp4"
        var sizeBytes = 0L

        context.contentResolver.query(
            uri,
            arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
            null,
            null,
            null
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (nameIdx >= 0) {
                    displayName = cursor.getString(nameIdx) ?: displayName
                }
                if (sizeIdx >= 0) {
                    sizeBytes = cursor.getLong(sizeIdx)
                }
            }
        }

        if (sizeBytes <= 0L) {
            context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { afd ->
                if (afd.length > 0L) sizeBytes = afd.length
            }
        }

        val retriever = MediaMetadataRetriever()
        var durationMs = 0L
        var width = 0
        var height = 0
        var hasAudio = false
        var thumb: Bitmap? = null

        try {
            retriever.setDataSource(context, uri)
            durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L
            width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                ?.toIntOrNull() ?: 0
            height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                ?.toIntOrNull() ?: 0
            val audioMeta = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO)
            hasAudio = audioMeta == "yes" || audioMeta == "true"

            val frameTimeUs = (durationMs.coerceAtLeast(1000L) * 1000L / 4L).coerceAtMost(10_000_000L)
            thumb = retriever.getFrameAtTime(frameTimeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?: retriever.frameAtTime
        } finally {
            runCatching { retriever.release() }
        }

        val ext = displayName.substringAfterLast('.', "mp4").uppercase(Locale.US)
        val cleanName = displayName.substringBeforeLast('.')

        VideoProbeResult(
            uri = uri,
            displayName = cleanName,
            extension = ext,
            durationMs = durationMs,
            width = width,
            height = height,
            fileSizeBytes = sizeBytes,
            hasAudio = hasAudio,
            previewThumbnail = thumb,
        )
    }

    suspend fun copyVideoToWorkspace(
        context: Context,
        sourceUri: Uri,
        projectFolderName: String,
        totalBytesHint: Long,
        thumbnail: Bitmap?,
        onProgress: (Int) -> Unit,
    ): Pair<File, File?> = withContext(Dispatchers.IO) {
        val projectDir = File(context.filesDir, "projects/$projectFolderName").apply { mkdirs() }
        val videoFile = File(projectDir, "source.mp4")

        val totalSize = if (totalBytesHint > 0L) totalBytesHint else {
            context.contentResolver.openAssetFileDescriptor(sourceUri, "r")?.use { it.length } ?: 0L
        }

        context.contentResolver.openInputStream(sourceUri)?.use { input ->
            FileOutputStream(videoFile).use { output ->
                val buffer = ByteArray(256 * 1024)
                var copied = 0L
                var lastPct = -1
                while (true) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    output.write(buffer, 0, read)
                    copied += read
                    if (totalSize > 0L) {
                        val pct = ((copied * 100L) / totalSize).toInt().coerceIn(0, 99)
                        if (pct != lastPct) {
                            lastPct = pct
                            onProgress(pct)
                        }
                    }
                }
                output.flush()
            }
        } ?: error("Unable to open selected video file.")

        var thumbFile: File? = null
        if (thumbnail != null) {
            thumbFile = File(projectDir, "thumb.jpg")
            FileOutputStream(thumbFile).use { out ->
                thumbnail.compress(Bitmap.CompressFormat.JPEG, 88, out)
            }
        }
        onProgress(100)
        videoFile to thumbFile
    }

    fun buildSrtContent(segments: List<SegmentEntity>, useTranslated: Boolean = true): String {
        val sb = StringBuilder()
        segments.forEachIndexed { idx, seg ->
            val text = if (useTranslated && seg.translatedText.isNotBlank()) {
                seg.translatedText
            } else {
                seg.sourceText
            }
            if (text.isNotBlank()) {
                sb.append(idx + 1).append('\n')
                sb.append(formatSrtTimestamp(seg.startMs))
                    .append(" --> ")
                    .append(formatSrtTimestamp(seg.endMs))
                    .append('\n')
                sb.append(text.trim()).append("\n\n")
            }
        }
        return sb.toString()
    }

    suspend fun saveVideoToGallery(
        context: Context,
        videoFile: File,
        displayTitle: String,
    ): Uri = withContext(Dispatchers.IO) {
        val safeName = displayTitle.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").ifBlank { "recap" }
        val fileName = "${safeName}_${System.currentTimeMillis()}.mp4"

        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, fileName)
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/RecapStudio")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
        }

        val resolver = context.contentResolver
        val itemUri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
            ?: error("Could not create MediaStore entry for exported video.")

        try {
            resolver.openOutputStream(itemUri)?.use { out ->
                FileInputStream(videoFile).use { input ->
                    input.copyTo(out, bufferSize = 256 * 1024)
                }
            } ?: error("Failed to open gallery output stream.")

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val updateValues = ContentValues().apply {
                    put(MediaStore.Video.Media.IS_PENDING, 0)
                }
                resolver.update(itemUri, updateValues, null, null)
            }
            itemUri
        } catch (e: Exception) {
            resolver.delete(itemUri, null, null)
            throw e
        }
    }

    fun formatDuration(ms: Long): String {
        if (ms <= 0L) return "0:00"
        val totalSec = ms / 1000L
        val h = totalSec / 3600L
        val m = (totalSec % 3600L) / 60L
        val s = totalSec % 60L
        return if (h > 0L) {
            String.format(Locale.US, "%d:%02d:%02d", h, m, s)
        } else {
            String.format(Locale.US, "%d:%02d", m, s)
        }
    }

    fun formatSegmentTime(ms: Long): String {
        val totalSec = ms / 1000L
        val m = totalSec / 60L
        val s = totalSec % 60L
        val tenths = (ms % 1000L) / 100L
        return String.format(Locale.US, "%02d:%02d.%d", m, s, tenths)
    }

    fun formatFileSize(bytes: Long): String {
        if (bytes <= 0L) return "0 MB"
        val mb = bytes / (1024.0 * 1024.0)
        return if (mb >= 1024.0) {
            String.format(Locale.US, "%.2f GB", mb / 1024.0)
        } else {
            String.format(Locale.US, "%.1f MB", mb)
        }
    }

    private fun formatSrtTimestamp(ms: Long): String {
        val safe = ms.coerceAtLeast(0L)
        val hours = safe / 3_600_000L
        val minutes = (safe % 3_600_000L) / 60_000L
        val seconds = (safe % 60_000L) / 1000L
        val millis = safe % 1000L
        return String.format(Locale.US, "%02d:%02d:%02d,%03d", hours, minutes, seconds, millis)
    }
}
