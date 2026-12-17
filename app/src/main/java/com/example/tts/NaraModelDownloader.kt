package com.example.tts

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

data class VoiceDownloadProgress(
    val voiceId: String,
    val currentFile: String,
    val fileIndex: Int,
    val totalFiles: Int,
    val downloadedBytes: Long,
    val totalBytes: Long,
) {
    val overallFraction: Float
        get() {
            val fileShare = 1f / totalFiles.coerceAtLeast(1)
            val currentFrac = if (totalBytes > 0L) (downloadedBytes.toFloat() / totalBytes).coerceIn(0f, 1f) else 0f
            return (((fileIndex - 1) * fileShare) + (currentFrac * fileShare)).coerceIn(0f, 1f)
        }
}

class NaraModelDownloader(private val context: Context) {

    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    private val requiredFiles = listOf("voice.json", "encoder.onnx", "decoder.onnx")

    fun voiceDir(voiceId: String): File = File(context.filesDir, "nara_voices/$voiceId")

    fun isVoiceInstalled(voiceId: String): Boolean {
        val dir = voiceDir(voiceId)
        return requiredFiles.all { name ->
            val f = File(dir, name)
            f.exists() && f.length() > 16L
        }
    }

    fun getVoiceDiskSizeBytes(voiceId: String): Long {
        val dir = voiceDir(voiceId)
        if (!dir.exists()) return 0L
        return requiredFiles.sumOf { File(dir, it).takeIf { f -> f.exists() }?.length() ?: 0L }
    }

    fun deleteVoice(voiceId: String) {
        voiceDir(voiceId).deleteRecursively()
    }

    suspend fun downloadVoice(
        profile: VoiceProfile,
        onProgress: (VoiceDownloadProgress) -> Unit,
    ): File = withContext(Dispatchers.IO) {
        val dir = voiceDir(profile.id).apply { mkdirs() }

        requiredFiles.forEachIndexed { idx, fileName ->
            currentCoroutineContext().ensureActive()
            val target = File(dir, fileName)
            if (target.exists() && target.length() > 16L) {
                onProgress(
                    VoiceDownloadProgress(
                        voiceId = profile.id,
                        currentFile = fileName,
                        fileIndex = idx + 1,
                        totalFiles = requiredFiles.size,
                        downloadedBytes = target.length(),
                        totalBytes = target.length(),
                    )
                )
                return@forEachIndexed
            }

            val partFile = File(dir, "$fileName.part")
            if (partFile.exists()) partFile.delete()

            val request = Request.Builder()
                .url(profile.fileUrl(fileName))
                .header("User-Agent", "RecapStudioAndroid/1.0")
                .get()
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    error("Failed to download $fileName for ${profile.displayName} (HTTP ${response.code})")
                }
                val body = response.body ?: error("Empty download body for $fileName")
                val contentLength = body.contentLength()
                val buf = ByteArray(64 * 1024)
                var downloaded = 0L
                var lastEmitTime = 0L

                body.byteStream().use { input ->
                    FileOutputStream(partFile).use { output ->
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val read = input.read(buf)
                            if (read <= 0) break
                            output.write(buf, 0, read)
                            downloaded += read
                            val now = System.currentTimeMillis()
                            if (now - lastEmitTime >= 120L || downloaded == contentLength) {
                                lastEmitTime = now
                                onProgress(
                                    VoiceDownloadProgress(
                                        voiceId = profile.id,
                                        currentFile = fileName,
                                        fileIndex = idx + 1,
                                        totalFiles = requiredFiles.size,
                                        downloadedBytes = downloaded,
                                        totalBytes = contentLength,
                                    )
                                )
                            }
                        }
                        output.flush()
                    }
                }
            }

            if (target.exists()) target.delete()
            if (!partFile.renameTo(target)) {
                error("Failed to finalize downloaded file $fileName")
            }
        }
        dir
    }
}
