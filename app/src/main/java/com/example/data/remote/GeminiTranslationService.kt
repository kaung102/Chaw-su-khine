package com.example.data.remote

import com.example.data.local.SegmentEntity
import com.example.data.local.TargetLanguage
import com.example.data.local.TranslationStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class GeminiModelOption(
    val id: String,
    val displayName: String,
    val subtitle: String = "",
    val provider: String = "Gemini",
    val tierLabel: String = "Free",
)

class GeminiTranslationService {

    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    val defaultModels: List<GeminiModelOption> = listOf(
        GeminiModelOption(
            id = "auto",
            displayName = "Auto (အကောင်းဆုံး model ကို အလိုလို ရွေးမယ်)",
            subtitle = "Automatically chooses best available Gemini model with failover",
        ),
        GeminiModelOption(id = "gemini-2.5-flash", displayName = "gemini-2.5-flash"),
        GeminiModelOption(id = "gemini-2.5-flash-lite", displayName = "gemini-2.5-flash-lite"),
        GeminiModelOption(id = "gemini-2.5-pro", displayName = "gemini-2.5-pro", tierLabel = "Pro"),
        GeminiModelOption(id = "gemini-3-flash-preview", displayName = "gemini-3-flash-preview"),
        GeminiModelOption(id = "gemini-4-hydrogen", displayName = "gemini-4-hydrogen"),
        GeminiModelOption(id = "gemini-3.8-flash", displayName = "gemini-3.8-flash"),
        GeminiModelOption(id = "gemini-3.5-flash-lite", displayName = "gemini-3.5-flash-lite"),
    )

    suspend fun verifyAndFetchModels(apiKey: String): Result<List<GeminiModelOption>> =
        withContext(Dispatchers.IO) {
            val clean = apiKey.trim()
            if (clean.isBlank()) {
                return@withContext Result.failure(IllegalArgumentException("Gemini API key is empty."))
            }

            runCatching {
                val request = Request.Builder()
                    .url("https://generativelanguage.googleapis.com/v1beta/models?key=$clean")
                    .get()
                    .build()

                client.newCall(request).execute().use { response ->
                    val raw = response.body?.string().orEmpty()
                    if (!response.isSuccessful) {
                        val msg = runCatching {
                            JSONObject(raw).optJSONObject("error")?.optString("message")
                        }.getOrNull()
                        error("Gemini API error (${response.code}): ${msg.orEmpty().ifBlank { raw }}")
                    }

                    val json = JSONObject(raw)
                    val arr = json.optJSONArray("models") ?: JSONArray()
                    val fetched = mutableListOf<GeminiModelOption>()
                    fetched.add(defaultModels.first())

                    val seen = mutableSetOf("auto")
                    for (i in 0 until arr.length()) {
                        val obj = arr.getJSONObject(i)
                        val name = obj.optString("name").removePrefix("models/")
                        val methods = obj.optJSONArray("supportedGenerationMethods")
                        val supportsGenerate = (0 until (methods?.length() ?: 0)).any {
                            methods?.optString(it) == "generateContent"
                        }
                        if (supportsGenerate && name.contains("gemini", ignoreCase = true) &&
                            !name.contains("embedding", ignoreCase = true) &&
                            !name.contains("tts", ignoreCase = true) &&
                            !name.contains("image", ignoreCase = true) &&
                            seen.add(name)
                        ) {
                            val tier = if (name.contains("pro", ignoreCase = true)) "Pro" else "Free"
                            fetched.add(
                                GeminiModelOption(
                                    id = name,
                                    displayName = name,
                                    tierLabel = tier,
                                )
                            )
                        }
                    }
                    if (fetched.size <= 1) defaultModels else fetched
                }
            }
        }

    fun buildManualPrompt(
        segments: List<SegmentEntity>,
        targetLanguage: TargetLanguage,
        style: TranslationStyle,
    ): String {
        val styleInstruction = when (style) {
            TranslationStyle.TRANSLATE ->
                "Translate each line faithfully and naturally into ${targetLanguage.displayName}. Keep meanings accurate and concise for subtitles."
            TranslationStyle.RETELL ->
                if (targetLanguage == TargetLanguage.MYANMAR) {
                    "Rewrite and retell each segment as an engaging, natural spoken Burmese movie recap narration (ရုပ်ရှင်ဇာတ်လမ်းပြန်ပြောဟန်). Keep sentences vivid, conversational, easy to read aloud for TTS voiceover, and concise enough to match the scene pacing."
                } else {
                    "Rewrite and retell each segment as an engaging, natural spoken ${targetLanguage.displayName} movie recap narration suitable for TTS voiceover."
                }
        }

        val itemsArray = JSONArray()
        segments.forEachIndexed { idx, seg ->
            itemsArray.put(
                JSONObject().apply {
                    put("index", idx + 1)
                    put("text", seg.sourceText)
                }
            )
        }

        return buildString {
            appendLine("You are an expert movie recap translator and scriptwriter.")
            appendLine(styleInstruction)
            appendLine()
            appendLine("Return ONLY a valid JSON object with this exact shape:")
            appendLine("{\"items\": [{\"index\": 1, \"translated\": \"...\"}]}")
            appendLine("Keep the exact same index numbers and return one item per input segment.")
            appendLine()
            appendLine("INPUT_SEGMENTS:")
            append(itemsArray.toString(2))
        }
    }

    suspend fun translateBatch(
        apiKey: String,
        segments: List<SegmentEntity>,
        startIndexOffset: Int,
        targetLanguage: TargetLanguage,
        style: TranslationStyle,
        selectedModelId: String,
        availableModels: List<GeminiModelOption>,
    ): Map<Int, String> = withContext(Dispatchers.IO) {
        val cleanKey = apiKey.trim()
        if (cleanKey.isBlank()) error("Please enter your GEMINI_API_KEY in Settings first.")

        val candidateModels = resolveCandidateModels(selectedModelId, availableModels)
        val promptText = buildBatchPrompt(segments, startIndexOffset, targetLanguage, style)

        var lastError: Throwable? = null
        for (modelId in candidateModels) {
            currentCoroutineContext().ensureActive()
            try {
                val rawResponse = callGenerateContent(cleanKey, modelId, promptText)
                val parsed = parseTranslatedJson(rawResponse, startIndexOffset, segments.size)
                if (parsed.isNotEmpty()) {
                    return@withContext parsed
                }
                lastError = IllegalStateException("Model $modelId returned empty translations.")
            } catch (e: Exception) {
                lastError = e
                val msg = e.message.orEmpty()
                // Only abort immediately on invalid API key (400/401/403 API_KEY_INVALID)
                if (msg.contains("API_KEY_INVALID", ignoreCase = true) ||
                    msg.contains("API key not valid", ignoreCase = true) ||
                    msg.contains("HTTP 401")
                ) {
                    throw e
                }
                // Otherwise (404 model unavailable, 429 rate limit, 503 overload), try next candidate in Auto mode
                if (selectedModelId != "auto" && candidateModels.size == 1) {
                    throw e
                }
            }
        }
        throw lastError ?: IllegalStateException("Translation failed across available Gemini models.")
    }

    private fun resolveCandidateModels(
        selectedModelId: String,
        availableModels: List<GeminiModelOption>,
    ): List<String> {
        if (selectedModelId != "auto" && selectedModelId.isNotBlank()) {
            return listOf(selectedModelId)
        }
        val availableIds = availableModels.map { it.id }.filter { it != "auto" }
        val preferredOrder = listOf(
            "gemini-2.5-flash",
            "gemini-3-flash-preview",
            "gemini-4-hydrogen",
            "gemini-3.8-flash",
            "gemini-2.5-flash-lite",
            "gemini-3.5-flash-lite",
        )
        val ordered = mutableListOf<String>()
        for (pref in preferredOrder) {
            if (availableIds.contains(pref)) ordered.add(pref)
        }
        for (id in availableIds) {
            if (!ordered.contains(id) && !id.contains("pro")) ordered.add(id)
        }
        return if (ordered.isNotEmpty()) ordered else listOf("gemini-2.5-flash", "gemini-2.5-flash-lite")
    }

    private fun buildBatchPrompt(
        segments: List<SegmentEntity>,
        startIndexOffset: Int,
        targetLanguage: TargetLanguage,
        style: TranslationStyle,
    ): String {
        val styleDesc = when (style) {
            TranslationStyle.TRANSLATE ->
                "Translate each line faithfully and naturally into ${targetLanguage.displayName}."
            TranslationStyle.RETELL ->
                if (targetLanguage == TargetLanguage.MYANMAR) {
                    "Retell each segment as a vivid, natural spoken Burmese movie-recap narration (ရုပ်ရှင်ဇာတ်လမ်းပြန်ပြောဟန်) optimized for TTS voiceover."
                } else {
                    "Retell each segment as an engaging, natural spoken ${targetLanguage.displayName} movie-recap narration optimized for TTS voiceover."
                }
        }

        val inputArr = JSONArray()
        segments.forEachIndexed { localIdx, seg ->
            inputArr.put(
                JSONObject().apply {
                    put("index", startIndexOffset + localIdx + 1)
                    put("text", seg.sourceText)
                }
            )
        }

        return buildString {
            appendLine(styleDesc)
            appendLine("Output ONLY valid JSON matching {\"items\": [{\"index\": <number>, \"translated\": \"<string>\"}]}.")
            appendLine("Preserve every index number 1-to-1.")
            appendLine()
            append(inputArr.toString())
        }
    }

    private fun callGenerateContent(apiKey: String, modelId: String, prompt: String): String {
        val bodyJson = JSONObject().apply {
            put(
                "contents",
                JSONArray().put(
                    JSONObject().apply {
                        put("role", "user")
                        put("parts", JSONArray().put(JSONObject().put("text", prompt)))
                    }
                )
            )
            put(
                "generationConfig",
                JSONObject().apply {
                    put("responseMimeType", "application/json")
                    put("temperature", 0.35)
                }
            )
        }

        val request = Request.Builder()
            .url("https://generativelanguage.googleapis.com/v1beta/models/$modelId:generateContent?key=$apiKey")
            .post(bodyJson.toString().toRequestBody("application/json".toMediaType()))
            .build()

        client.newCall(request).execute().use { response ->
            val raw = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                val errMsg = runCatching {
                    JSONObject(raw).optJSONObject("error")?.optString("message")
                }.getOrNull()
                error("Gemini HTTP ${response.code} ($modelId): ${errMsg.orEmpty().ifBlank { raw }}")
            }
            val root = JSONObject(raw)
            val candidates = root.optJSONArray("candidates") ?: error("No candidates returned by $modelId")
            if (candidates.length() == 0) error("Empty candidates from $modelId")
            val parts = candidates.getJSONObject(0)
                .optJSONObject("content")
                ?.optJSONArray("parts")
                ?: error("Missing content parts from $modelId")
            val sb = StringBuilder()
            for (i in 0 until parts.length()) {
                sb.append(parts.getJSONObject(i).optString("text"))
            }
            return sb.toString()
        }
    }

    fun parseTranslatedJson(
        rawInput: String,
        expectedStartIndex: Int = 0,
        expectedCount: Int = Int.MAX_VALUE,
    ): Map<Int, String> {
        var cleaned = rawInput.trim()
        if (cleaned.startsWith("```")) {
            cleaned = cleaned
                .removePrefix("```json")
                .removePrefix("```JSON")
                .removePrefix("```")
                .removeSuffix("```")
                .trim()
        }

        val result = mutableMapOf<Int, String>()

        if (cleaned.startsWith("{")) {
            val obj = JSONObject(cleaned)
            val items = obj.optJSONArray("items")
                ?: obj.optJSONArray("translations")
                ?: obj.optJSONArray("segments")
            if (items != null) {
                parseJsonArray(items, result, expectedStartIndex)
                return result
            }
            // Handle {"1": "...", "2": "..."} map format
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val idx = k.toIntOrNull()
                val value = obj.optString(k).trim()
                if (idx != null && value.isNotBlank()) {
                    result[idx] = value
                }
            }
            return result
        }

        if (cleaned.startsWith("[")) {
            val arr = JSONArray(cleaned)
            parseJsonArray(arr, result, expectedStartIndex, expectedCount)
        }
        return result
    }

    private fun parseJsonArray(
        arr: JSONArray,
        out: MutableMap<Int, String>,
        expectedStartIndex: Int,
        expectedCount: Int = Int.MAX_VALUE,
    ) {
        for (i in 0 until arr.length()) {
            val elem = arr.opt(i)
            when (elem) {
                is JSONObject -> {
                    val idx = when {
                        elem.has("index") -> elem.optInt("index", expectedStartIndex + i + 1)
                        elem.has("id") -> elem.optInt("id", expectedStartIndex + i + 1)
                        else -> expectedStartIndex + i + 1
                    }
                    val text = elem.optString("translated")
                        .ifBlank { elem.optString("text") }
                        .ifBlank { elem.optString("translation") }
                        .trim()
                    if (text.isNotBlank()) {
                        out[idx] = text
                    }
                }
                is String -> {
                    if (i < expectedCount && elem.isNotBlank()) {
                        out[expectedStartIndex + i + 1] = elem.trim()
                    }
                }
            }
        }
    }
}
