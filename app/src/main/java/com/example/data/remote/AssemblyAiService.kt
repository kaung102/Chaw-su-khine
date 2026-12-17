package com.example.data.remote

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okio.BufferedSink
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.util.concurrent.TimeUnit

data class TranscribedSegment(
    val startMs: Long,
    val endMs: Long,
    val text: String,
)

class AssemblyAiService {

    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(180, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .build()

    suspend fun verifyApiKey(apiKey: String): Result<String> = withContext(Dispatchers.IO) {
        val clean = apiKey.trim()
        if (clean.isBlank()) return@withContext Result.failure(IllegalArgumentException("API key is empty."))

        runCatching {
            val request = Request.Builder()
                .url("https://api.assemblyai.com/v2/transcript?limit=1")
                .header("Authorization", clean)
                .get()
                .build()

            client.newCall(request).execute().use { response ->
                when (response.code) {
                    in 200..299 -> "AssemblyAI key verified"
                    401 -> error("Invalid AssemblyAI API key (401 Unauthorized).")
                    else -> error("AssemblyAI returned HTTP ${response.code}")
                }
            }
        }
    }

    suspend fun uploadAudio(
        apiKey: String,
        audioFile: File,
        onProgress: (Int) -> Unit = {},
    ): String = withContext(Dispatchers.IO) {
        val totalBytes = audioFile.length().coerceAtLeast(1L)
        val body = object : RequestBody() {
            override fun contentType() = "application/octet-stream".toMediaType()
            override fun contentLength() = totalBytes

            override fun writeTo(sink: BufferedSink) {
                val buf = ByteArray(64 * 1024)
                var uploaded = 0L
                var lastPct = -1
                FileInputStream(audioFile).use { input ->
                    while (true) {
                        val read = input.read(buf)
                        if (read <= 0) break
                        sink.write(buf, 0, read)
                        uploaded += read
                        val pct = ((uploaded * 100L) / totalBytes).toInt().coerceIn(0, 100)
                        if (pct != lastPct) {
                            lastPct = pct
                            onProgress(pct)
                        }
                    }
                }
            }
        }

        val request = Request.Builder()
            .url("https://api.assemblyai.com/v2/upload")
            .header("Authorization", apiKey.trim())
            .post(body)
            .build()

        client.newCall(request).execute().use { response ->
            val raw = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                val errMsg = runCatching { JSONObject(raw).optString("error") }.getOrNull()
                error("Upload failed (${response.code}): ${errMsg.orEmpty().ifBlank { raw }}")
            }
            JSONObject(raw).getString("upload_url")
        }
    }

    suspend fun transcribeAudio(
        apiKey: String,
        uploadUrl: String,
        sourceLanguage: String,
        betterMode: Boolean,
        onStatusUpdate: (String) -> Unit,
    ): List<TranscribedSegment> = withContext(Dispatchers.IO) {
        val payload = JSONObject().apply {
            put("audio_url", uploadUrl)
            put("punctuate", true)
            put("format_text", true)
            if (betterMode) {
                put("speech_model", "best")
            }
            if (sourceLanguage == "auto" || sourceLanguage.isBlank()) {
                put("language_detection", true)
            } else {
                put("language_code", sourceLanguage)
            }
        }

        val createRequest = Request.Builder()
            .url("https://api.assemblyai.com/v2/transcript")
            .header("Authorization", apiKey.trim())
            .post(payload.toString().toRequestBody("application/json".toMediaType()))
            .build()

        val transcriptId = client.newCall(createRequest).execute().use { response ->
            val raw = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                val errMsg = runCatching { JSONObject(raw).optString("error") }.getOrNull()
                error("Transcription start failed (${response.code}): ${errMsg.orEmpty().ifBlank { raw }}")
            }
            JSONObject(raw).getString("id")
        }

        // Poll until completed
        var completedJson: JSONObject? = null
        while (true) {
            currentCoroutineContext().ensureActive()
            val pollReq = Request.Builder()
                .url("https://api.assemblyai.com/v2/transcript/$transcriptId")
                .header("Authorization", apiKey.trim())
                .get()
                .build()

            val json = client.newCall(pollReq).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    error("Polling transcript failed (${response.code}): $raw")
                }
                JSONObject(raw)
            }

            when (val status = json.optString("status")) {
                "completed" -> {
                    completedJson = json
                    break
                }
                "error" -> {
                    error("AssemblyAI transcription error: ${json.optString("error", "Unknown error")}")
                }
                else -> {
                    onStatusUpdate("AssemblyAI status: $status")
                    delay(2500L)
                }
            }
        }

        onStatusUpdate("Fetching timestamped sentences...")
        val sentences = fetchSentences(apiKey.trim(), transcriptId)
        if (sentences.isNotEmpty()) {
            return@withContext mergeShortSegments(sentences)
        }

        // Fallback: build segments from words array in completed transcript response
        val words = completedJson?.optJSONArray("words")
        if (words != null && words.length() > 0) {
            return@withContext buildSegmentsFromWords(words)
        }

        val fallbackText = completedJson?.optString("text").orEmpty().trim()
        val audioDurationSec = completedJson?.optDouble("audio_duration", 10.0) ?: 10.0
        if (fallbackText.isNotBlank()) {
            listOf(
                TranscribedSegment(
                    startMs = 0L,
                    endMs = (audioDurationSec * 1000.0).toLong().coerceAtLeast(2000L),
                    text = fallbackText,
                )
            )
        } else {
            emptyList()
        }
    }

    private fun fetchSentences(apiKey: String, transcriptId: String): List<TranscribedSegment> {
        val req = Request.Builder()
            .url("https://api.assemblyai.com/v2/transcript/$transcriptId/sentences")
            .header("Authorization", apiKey)
            .get()
            .build()

        return runCatching {
            client.newCall(req).execute().use { response ->
                if (!response.isSuccessful) return emptyList()
                val raw = response.body?.string().orEmpty()
                val arr = JSONObject(raw).optJSONArray("sentences") ?: return emptyList()
                buildList {
                    for (i in 0 until arr.length()) {
                        val obj = arr.getJSONObject(i)
                        val text = obj.optString("text").trim()
                        val start = obj.optLong("start", 0L)
                        val end = obj.optLong("end", start + 1500L)
                        if (text.isNotBlank()) {
                            add(TranscribedSegment(startMs = start, endMs = end.coerceAtLeast(start + 500L), text = text))
                        }
                    }
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun buildSegmentsFromWords(words: JSONArray): List<TranscribedSegment> {
        val result = mutableListOf<TranscribedSegment>()
        val buf = StringBuilder()
        var segStart = 0L
        var segEnd = 0L

        for (i in 0 until words.length()) {
            val w = words.getJSONObject(i)
            val wordText = w.optString("text").trim()
            val start = w.optLong("start", 0L)
            val end = w.optLong("end", start + 300L)
            if (wordText.isBlank()) continue

            if (buf.isEmpty()) {
                segStart = start
            } else if (!wordText.matches(Regex("^[\\p{Punct}]+$"))) {
                // Add space between Latin words; keep CJK compact
                val lastChar = buf.last()
                val firstChar = wordText.first()
                if (lastChar.code < 0x2E80 && firstChar.code < 0x2E80) {
                    buf.append(' ')
                }
            }
            buf.append(wordText)
            segEnd = end

            val endsSentence = wordText.endsWith("。") || wordText.endsWith(".") ||
                wordText.endsWith("!") || wordText.endsWith("?") ||
                wordText.endsWith("！") || wordText.endsWith("？")
            val tooLong = (segEnd - segStart) >= 8500L || buf.length >= 65

            if (endsSentence || tooLong) {
                result.add(TranscribedSegment(segStart, segEnd.coerceAtLeast(segStart + 500L), buf.toString().trim()))
                buf.clear()
            }
        }
        if (buf.isNotEmpty()) {
            result.add(TranscribedSegment(segStart, segEnd.coerceAtLeast(segStart + 500L), buf.toString().trim()))
        }
        return mergeShortSegments(result)
    }

    /**
     * Merges ultra-short utterances (< 1.2s and < 12 chars) into natural recap cue blocks.
     */
    private fun mergeShortSegments(raw: List<TranscribedSegment>): List<TranscribedSegment> {
        if (raw.size <= 1) return raw
        val merged = mutableListOf<TranscribedSegment>()
        var current = raw.first()

        for (i in 1 until raw.size) {
            val next = raw[i]
            val gap = next.startMs - current.endMs
            val currentDuration = current.endMs - current.startMs
            val shouldMerge = gap in 0..700L && currentDuration < 1800L && current.text.length < 18 &&
                (next.endMs - current.startMs) <= 9500L

            current = if (shouldMerge) {
                TranscribedSegment(
                    startMs = current.startMs,
                    endMs = next.endMs,
                    text = "${current.text} ${next.text}".trim()
                )
            } else {
                merged.add(current)
                next
            }
        }
        merged.add(current)
        return merged
    }
}
