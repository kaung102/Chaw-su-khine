package com.example.tts

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.LongBuffer
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Local CPU Kokoro-based TTS engine powered by ONNX Runtime (Nara Mini v1, 24 kHz Mono).
 *
 * Supports:
 * - Long text chunking at Burmese/English sentence & clause boundaries
 * - Burmese & Arabic numeral normalization
 * - `encoder.onnx` (tokens, style -> durations, prosody, text)
 * - Duration-to-frame expansion + `decoder.onnx` -> 24 kHz Mono 16-bit PCM WAV
 */
class NaraOnnxTtsEngine(private val downloader: NaraModelDownloader) {

    companion object {
        const val SAMPLE_RATE_HZ = 24_000
        private const val CHANNELS = 1
        private const val BITS_PER_SAMPLE = 16
        private const val MAX_CHUNK_CHARS = 140
        private const val INTER_CHUNK_SILENCE_SAMPLES = 2400 // 100ms at 24 kHz
    }

    private data class VoiceMetadata(
        val symbolToId: Map<String, Long>,
        val styles: List<FloatArray>,
        val lengthBins: List<Float>,
    )

    private data class LoadedVoiceSession(
        val voiceId: String,
        val env: OrtEnvironment,
        val encoder: OrtSession,
        val decoder: OrtSession,
        val metadata: VoiceMetadata,
    ) : AutoCloseable {
        override fun close() {
            runCatching { encoder.close() }
            runCatching { decoder.close() }
        }
    }

    private var cachedSession: LoadedVoiceSession? = null

    @Synchronized
    private fun getOrLoadSession(voiceId: String): LoadedVoiceSession {
        cachedSession?.let {
            if (it.voiceId == voiceId) return it
            it.close()
            cachedSession = null
        }

        val dir = downloader.voiceDir(voiceId)
        val voiceJsonFile = File(dir, "voice.json")
        val encoderFile = File(dir, "encoder.onnx")
        val decoderFile = File(dir, "decoder.onnx")
        if (!voiceJsonFile.exists() || !encoderFile.exists() || !decoderFile.exists()) {
            error("Voice pack '$voiceId' is not downloaded yet. Tap Download Voice first.")
        }

        val metadata = parseVoiceMetadata(voiceJsonFile.readText())
        val env = OrtEnvironment.getEnvironment()
        val threads = Runtime.getRuntime().availableProcessors().coerceIn(2, 4)
        val opts = OrtSession.SessionOptions().apply {
            setIntraOpNumThreads(threads)
            setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
        }
        val encoder = env.createSession(encoderFile.absolutePath, opts)
        val decoder = env.createSession(decoderFile.absolutePath, opts)

        return LoadedVoiceSession(voiceId, env, encoder, decoder, metadata).also {
            cachedSession = it
        }
    }

    @Synchronized
    fun release() {
        cachedSession?.close()
        cachedSession = null
    }

    /**
     * Synthesizes arbitrary-length Myanmar/English text into a 24 kHz Mono WAV file on local CPU.
     * Long text is split into safe chunks and seamlessly stitched with natural pauses.
     */
    suspend fun synthesizeToWav(
        text: String,
        voiceId: String,
        speed: Float,
        outputWavFile: File,
        onChunkProgress: (chunkIndex: Int, totalChunks: Int) -> Unit = { _, _ -> },
    ): Long = withContext(Dispatchers.Default) {
        val clean = text.trim()
        if (clean.isEmpty()) error("Cannot synthesize empty text.")

        val session = getOrLoadSession(voiceId)
        val normalized = normalizeNumbers(clean)
        val chunks = splitIntoChunks(normalized, MAX_CHUNK_CHARS)
        val allSamples = mutableListOf<FloatArray>()

        chunks.forEachIndexed { idx, chunk ->
            currentCoroutineContext().ensureActive()
            onChunkProgress(idx + 1, chunks.size)
            val pcm = synthesizeChunk(session, chunk, speed.coerceIn(0.6f, 1.6f))
            if (pcm.isNotEmpty()) {
                allSamples.add(pcm)
                if (idx < chunks.lastIndex) {
                    allSamples.add(FloatArray(INTER_CHUNK_SILENCE_SAMPLES))
                }
            }
        }

        val totalSamples = allSamples.sumOf { it.size }
        if (totalSamples == 0) {
            error("Model produced empty audio for text chunk.")
        }

        val merged = FloatArray(totalSamples)
        var offset = 0
        for (arr in allSamples) {
            arr.copyInto(merged, offset)
            offset += arr.size
        }

        normalizePeak(merged)
        outputWavFile.parentFile?.mkdirs()
        write24kMonoWav(merged, outputWavFile)

        // Return duration in milliseconds
        ((totalSamples.toLong() * 1000L) / SAMPLE_RATE_HZ).coerceAtLeast(200L)
    }

    private fun synthesizeChunk(
        session: LoadedVoiceSession,
        chunkText: String,
        speed: Float,
    ): FloatArray {
        val tokens = tokenizeText(chunkText, session.metadata.symbolToId)
        if (tokens.size <= 2) return FloatArray(0)

        val styleVector = pickStyleVector(session.metadata, tokens.size)
        val tLen = tokens.size

        val tokensTensor = OnnxTensor.createTensor(
            session.env,
            LongBuffer.wrap(tokens),
            longArrayOf(1L, tLen.toLong())
        )
        val styleTensor = OnnxTensor.createTensor(
            session.env,
            FloatBuffer.wrap(styleVector),
            longArrayOf(1L, styleVector.size.toLong())
        )

        val encInputs = mutableMapOf<String, OnnxTensor>()
        val encInputNames = session.encoder.inputNames.toList()
        for (name in encInputNames) {
            when {
                name.contains("style", ignoreCase = true) -> encInputs[name] = styleTensor
                name.contains("speed", ignoreCase = true) -> {
                    encInputs[name] = OnnxTensor.createTensor(
                        session.env,
                        FloatBuffer.wrap(floatArrayOf(speed)),
                        longArrayOf(1L)
                    )
                }
                else -> encInputs[name] = tokensTensor
            }
        }

        var durationsRaw: FloatArray? = null
        var prosodyFlat: FloatArray? = null
        var prosodyDim = 640
        var textFlat: FloatArray? = null
        var textDim = 512

        try {
            session.encoder.run(encInputs).use { encResult ->
                for ((outName, onnxValue) in encResult) {
                    val tensor = onnxValue as? OnnxTensor ?: continue
                    val shape = tensor.info.shape
                    val fb = tensor.floatBuffer
                    val arr = FloatArray(fb.remaining())
                    fb.get(arr)

                    when {
                        outName.contains("dur", ignoreCase = true) || shape.size == 1 ||
                            (shape.size == 2 && shape[0] == 1L && shape[1] == tLen.toLong()) -> {
                            durationsRaw = arr
                        }
                        outName.contains("prosody", ignoreCase = true) ||
                            (shape.size == 3 && shape[1] == 640L) -> {
                            prosodyDim = shape[1].toInt()
                            prosodyFlat = arr
                        }
                        outName.contains("text", ignoreCase = true) ||
                            (shape.size == 3 && shape[1] == 512L) -> {
                            textDim = shape[1].toInt()
                            textFlat = arr
                        }
                        else -> {
                            if (durationsRaw == null && arr.size == tLen) {
                                durationsRaw = arr
                            } else if (prosodyFlat == null && shape.size == 3) {
                                prosodyDim = shape[1].toInt()
                                prosodyFlat = arr
                            } else if (textFlat == null && shape.size == 3) {
                                textDim = shape[1].toInt()
                                textFlat = arr
                            }
                        }
                    }
                }
            }
        } finally {
            encInputs.values.distinct().forEach { runCatching { it.close() } }
        }

        val durations = durationsRaw ?: FloatArray(tLen) { 2f }
        val prosody = prosodyFlat ?: error("Encoder did not output prosody tensor.")
        val textEnc = textFlat ?: error("Encoder did not output text tensor.")

        // Convert predicted durations to integer frame counts scaled by 1/speed
        val frameCounts = IntArray(tLen) { i ->
            val d = durations.getOrElse(i) { 1f } / speed
            d.roundToInt().coerceIn(1, 50)
        }
        val totalFrames = frameCounts.sum().coerceAtLeast(1)

        // Expand [1, D, T] -> [1, D, F] (channel-major layout)
        val expandedProsody = expandAlongFrames(prosody, prosodyDim, tLen, frameCounts, totalFrames)
        val expandedText = expandAlongFrames(textEnc, textDim, tLen, frameCounts, totalFrames)

        val decStyleTensor = OnnxTensor.createTensor(
            session.env,
            FloatBuffer.wrap(styleVector),
            longArrayOf(1L, styleVector.size.toLong())
        )
        val prosodyTensor = OnnxTensor.createTensor(
            session.env,
            FloatBuffer.wrap(expandedProsody),
            longArrayOf(1L, prosodyDim.toLong(), totalFrames.toLong())
        )
        val textTensor = OnnxTensor.createTensor(
            session.env,
            FloatBuffer.wrap(expandedText),
            longArrayOf(1L, textDim.toLong(), totalFrames.toLong())
        )

        val decInputs = mutableMapOf<String, OnnxTensor>()
        for (name in session.decoder.inputNames) {
            when {
                name.contains("style", ignoreCase = true) -> decInputs[name] = decStyleTensor
                name.contains("prosody", ignoreCase = true) -> decInputs[name] = prosodyTensor
                else -> decInputs[name] = textTensor
            }
        }

        return try {
            session.decoder.run(decInputs).use { decResult ->
                val outTensor = decResult.firstOrNull()?.value as? OnnxTensor
                    ?: error("Decoder produced no output tensor.")
                val fb = outTensor.floatBuffer
                val audio = FloatArray(fb.remaining())
                fb.get(audio)
                audio
            }
        } finally {
            decInputs.values.distinct().forEach { runCatching { it.close() } }
        }
    }

    private fun expandAlongFrames(
        src: FloatArray,
        dim: Int,
        tLen: Int,
        frameCounts: IntArray,
        totalFrames: Int,
    ): FloatArray {
        val out = FloatArray(dim * totalFrames)
        for (c in 0 until dim) {
            val srcRowOffset = c * tLen
            var outIdx = c * totalFrames
            for (t in 0 until tLen) {
                val valAtT = src.getOrElse(srcRowOffset + t) { 0f }
                val repeat = frameCounts[t]
                for (r in 0 until repeat) {
                    out[outIdx++] = valAtT
                }
            }
        }
        return out
    }

    private fun parseVoiceMetadata(rawJson: String): VoiceMetadata {
        val json = JSONObject(rawJson)

        val symbolMap = mutableMapOf<String, Long>()
        when {
            json.has("symbols") -> {
                val syms = json.get("symbols")
                when (syms) {
                    is JSONArray -> {
                        for (i in 0 until syms.length()) {
                            symbolMap[syms.getString(i)] = i.toLong()
                        }
                    }
                    is JSONObject -> {
                        val keys = syms.keys()
                        while (keys.hasNext()) {
                            val k = keys.next()
                            symbolMap[k] = syms.optLong(k, 0L)
                        }
                    }
                }
            }
            json.has("vocab") -> {
                val vocab = json.getJSONObject("vocab")
                val keys = vocab.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    symbolMap[k] = vocab.optLong(k, 0L)
                }
            }
        }

        val styles = mutableListOf<FloatArray>()
        val styleNode = json.opt("style") ?: json.opt("styles") ?: json.opt("style_vectors")
        if (styleNode is JSONArray && styleNode.length() > 0) {
            val first = styleNode.opt(0)
            if (first is JSONArray) {
                for (i in 0 until styleNode.length()) {
                    val vecArr = styleNode.getJSONArray(i)
                    styles.add(FloatArray(vecArr.length()) { j -> vecArr.optDouble(j, 0.0).toFloat() })
                }
            } else {
                styles.add(FloatArray(styleNode.length()) { j -> styleNode.optDouble(j, 0.0).toFloat() })
            }
        }
        if (styles.isEmpty()) {
            styles.add(FloatArray(256))
        }

        val lengthBins = mutableListOf<Float>()
        val binsNode = json.optJSONArray("length_bin")
            ?: json.optJSONArray("length_bins")
            ?: json.optJSONArray("bin_centers")
        if (binsNode != null) {
            for (i in 0 until binsNode.length()) {
                lengthBins.add(binsNode.optDouble(i, 0.0).toFloat())
            }
        }

        return VoiceMetadata(symbolMap, styles, lengthBins)
    }

    private fun pickStyleVector(metadata: VoiceMetadata, tokenLength: Int): FloatArray {
        if (metadata.styles.size == 1 || metadata.lengthBins.isEmpty()) {
            return metadata.styles.first()
        }
        var bestIdx = 0
        var bestDist = Float.MAX_VALUE
        val count = minOf(metadata.styles.size, metadata.lengthBins.size)
        for (i in 0 until count) {
            val dist = abs(metadata.lengthBins[i] - tokenLength.toFloat())
            if (dist < bestDist) {
                bestDist = dist
                bestIdx = i
            }
        }
        return metadata.styles[bestIdx]
    }

    private fun tokenizeText(text: String, symbolToId: Map<String, Long>): LongArray {
        val ids = mutableListOf<Long>()
        val padId = symbolToId["<pad>"] ?: symbolToId["_"] ?: 0L
        val spaceId = symbolToId[" "] ?: padId

        ids.add(padId)
        for (ch in text) {
            val key = ch.toString()
            val mapped = symbolToId[key]
                ?: symbolToId[key.lowercase()]
                ?: if (ch.isWhitespace()) spaceId else null
            if (mapped != null) {
                ids.add(mapped)
            }
        }
        ids.add(padId)
        return ids.toLongArray()
    }

    fun splitIntoChunks(text: String, maxChars: Int = MAX_CHUNK_CHARS): List<String> {
        val sentences = text.split(Regex("(?<=[။.!?\\n])\\s*"))
            .map { it.trim() }
            .filter { it.isNotEmpty() }

        val chunks = mutableListOf<String>()
        val current = StringBuilder()

        for (sentence in sentences) {
            if (sentence.length > maxChars) {
                if (current.isNotEmpty()) {
                    chunks.add(current.toString().trim())
                    current.clear()
                }
                // Split long sentence at clause commas/spaces
                val clauses = sentence.split(Regex("(?<=[၊,;:])\\s*|(?<=\\s)"))
                val sub = StringBuilder()
                for (part in clauses) {
                    if (sub.length + part.length + 1 > maxChars && sub.isNotEmpty()) {
                        chunks.add(sub.toString().trim())
                        sub.clear()
                    }
                    if (part.length > maxChars) {
                        part.chunked(maxChars).forEach { chunks.add(it) }
                    } else {
                        if (sub.isNotEmpty()) sub.append(' ')
                        sub.append(part)
                    }
                }
                if (sub.isNotEmpty()) chunks.add(sub.toString().trim())
            } else {
                if (current.length + sentence.length + 1 > maxChars && current.isNotEmpty()) {
                    chunks.add(current.toString().trim())
                    current.clear()
                }
                if (current.isNotEmpty()) current.append(' ')
                current.append(sentence)
            }
        }
        if (current.isNotEmpty()) {
            chunks.add(current.toString().trim())
        }
        return chunks
    }

    private fun normalizeNumbers(input: String): String {
        val burmeseToAscii = mapOf(
            '၀' to '0', '၁' to '1', '၂' to '2', '၃' to '3', '၄' to '4',
            '၅' to '5', '၆' to '6', '၇' to '7', '၈' to '8', '၉' to '9'
        )
        val asciiNormalized = buildString {
            for (c in input) {
                append(burmeseToAscii[c] ?: c)
            }
        }
        return Regex("\\d+").replace(asciiNormalized) { match ->
            val num = match.value.toLongOrNull() ?: return@replace match.value
            numberToBurmeseWords(num)
        }
    }

    private fun numberToBurmeseWords(n: Long): String {
        if (n == 0L) return "သုည"
        if (n > 99_999_999L) return n.toString()
        val digits = arrayOf("", "တစ်", "နှစ်", "သုံး", "လေး", "ငါး", "ခြောက်", "ခုနစ်", "ရှစ်", "ကိုး")
        val sb = StringBuilder()
        var rem = n

        val units = listOf(100_000L to "သိန်း", 10_000L to "သောင်း", 1_000L to "ထောင်", 100L to "ရာ", 10L to "ဆယ်")
        for ((unitVal, unitName) in units) {
            if (rem >= unitVal) {
                val q = (rem / unitVal).toInt().coerceIn(1, 9)
                sb.append(digits[q]).append(unitName)
                rem %= unitVal
            }
        }
        if (rem in 1..9) {
            sb.append(digits[rem.toInt()])
        }
        return sb.toString()
    }

    private fun normalizePeak(samples: FloatArray) {
        var peak = 0f
        for (s in samples) {
            val a = abs(s)
            if (a > peak) peak = a
        }
        if (peak > 0.96f) {
            val gain = 0.95f / peak
            for (i in samples.indices) {
                samples[i] *= gain
            }
        }
    }

    private fun write24kMonoWav(samples: FloatArray, outFile: File) {
        val dataBytes = samples.size * 2
        val byteRate = SAMPLE_RATE_HZ * CHANNELS * (BITS_PER_SAMPLE / 8)
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray())
            putInt(36 + dataBytes)
            put("WAVE".toByteArray())
            put("fmt ".toByteArray())
            putInt(16)
            putShort(1) // PCM
            putShort(CHANNELS.toShort())
            putInt(SAMPLE_RATE_HZ)
            putInt(byteRate)
            putShort((CHANNELS * 2).toShort())
            putShort(BITS_PER_SAMPLE.toShort())
            put("data".toByteArray())
            putInt(dataBytes)
        }.array()

        val pcmBuffer = ByteBuffer.allocate(dataBytes).order(ByteOrder.LITTLE_ENDIAN)
        for (sample in samples) {
            val clamped = sample.coerceIn(-1f, 1f)
            pcmBuffer.putShort((clamped * 32767f).toInt().toShort())
        }

        FileOutputStream(outFile).use { out ->
            out.write(header)
            out.write(pcmBuffer.array())
            out.flush()
        }
    }
}
