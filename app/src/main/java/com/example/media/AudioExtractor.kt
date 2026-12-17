package com.example.media

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

object AudioExtractor {

    /**
     * Extracts the audio track from [videoFile] directly into an .m4a container using MediaExtractor + MediaMuxer.
     * Falls back to decoding PCM -> WAV if the audio MIME is not directly muxable into MPEG-4.
     */
    suspend fun extractAudio(
        videoFile: File,
        outputDir: File,
        onProgress: (Int) -> Unit = {},
    ): File = withContext(Dispatchers.IO) {
        outputDir.mkdirs()
        val m4aOut = File(outputDir, "extracted_audio.m4a")
        if (m4aOut.exists()) m4aOut.delete()

        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(videoFile.absolutePath)
            var audioTrackIndex = -1
            var audioFormat: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("audio/")) {
                    audioTrackIndex = i
                    audioFormat = fmt
                    break
                }
            }
            if (audioTrackIndex < 0 || audioFormat == null) {
                error("This video does not contain an audio track to transcribe.")
            }

            extractor.selectTrack(audioTrackIndex)
            val mime = audioFormat.getString(MediaFormat.KEY_MIME).orEmpty()
            val durationUs = if (audioFormat.containsKey(MediaFormat.KEY_DURATION)) {
                audioFormat.getLong(MediaFormat.KEY_DURATION)
            } else {
                0L
            }

            if (mime == MediaFormat.MIMETYPE_AUDIO_AAC || mime == "audio/mp4a-latm") {
                muxAudioDirectly(extractor, audioFormat, m4aOut, durationUs, onProgress)
                return@withContext m4aOut
            }

            // Fallback: decode non-AAC audio (e.g. Vorbis/Opus/MP3/AC3) to 16-bit PCM WAV
            val wavOut = File(outputDir, "extracted_audio.wav")
            if (wavOut.exists()) wavOut.delete()
            decodeAudioToWav(extractor, audioFormat, wavOut, durationUs, onProgress)
            wavOut
        } finally {
            runCatching { extractor.release() }
        }
    }

    private suspend fun muxAudioDirectly(
        extractor: MediaExtractor,
        format: MediaFormat,
        outFile: File,
        durationUs: Long,
        onProgress: (Int) -> Unit,
    ) {
        val muxer = MediaMuxer(outFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        var started = false
        try {
            val trackIndex = muxer.addTrack(format)
            muxer.start()
            started = true

            val maxInputSize = if (format.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) {
                format.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE).coerceAtLeast(128 * 1024)
            } else {
                256 * 1024
            }
            val buffer = ByteBuffer.allocate(maxInputSize)
            val bufferInfo = MediaCodec.BufferInfo()
            var lastPct = -1

            while (true) {
                currentCoroutineContext().ensureActive()
                bufferInfo.offset = 0
                bufferInfo.size = extractor.readSampleData(buffer, 0)
                if (bufferInfo.size < 0) break

                bufferInfo.presentationTimeUs = extractor.sampleTime
                bufferInfo.flags = extractor.sampleFlags
                muxer.writeSampleData(trackIndex, buffer, bufferInfo)
                extractor.advance()

                if (durationUs > 0L) {
                    val pct = ((bufferInfo.presentationTimeUs * 100L) / durationUs).toInt().coerceIn(0, 99)
                    if (pct != lastPct) {
                        lastPct = pct
                        onProgress(pct)
                    }
                }
            }
            onProgress(100)
        } finally {
            if (started) runCatching { muxer.stop() }
            runCatching { muxer.release() }
        }
    }

    private suspend fun decodeAudioToWav(
        extractor: MediaExtractor,
        format: MediaFormat,
        outFile: File,
        durationUs: Long,
        onProgress: (Int) -> Unit,
    ) {
        val mime = format.getString(MediaFormat.KEY_MIME) ?: error("Unknown audio MIME type.")
        val codec = MediaCodec.createDecoderByType(mime)
        val rawPcmFile = File(outFile.parentFile, "tmp_pcm.raw")
        if (rawPcmFile.exists()) rawPcmFile.delete()

        var sampleRate = if (format.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
            format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        } else 44100
        var channelCount = if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
            format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
        } else 1

        try {
            codec.configure(format, null, null, 0)
            codec.start()

            val bufferInfo = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            var lastPct = -1

            FileOutputStream(rawPcmFile).use { pcmOut ->
                while (!outputDone) {
                    currentCoroutineContext().ensureActive()
                    if (!inputDone) {
                        val inIdx = codec.dequeueInputBuffer(10_000L)
                        if (inIdx >= 0) {
                            val inputBuf = codec.getInputBuffer(inIdx)
                            if (inputBuf != null) {
                                val sampleSize = extractor.readSampleData(inputBuf, 0)
                                if (sampleSize < 0) {
                                    codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                    inputDone = true
                                } else {
                                    val pts = extractor.sampleTime
                                    codec.queueInputBuffer(inIdx, 0, sampleSize, pts, 0)
                                    extractor.advance()
                                    if (durationUs > 0L) {
                                        val pct = ((pts * 100L) / durationUs).toInt().coerceIn(0, 95)
                                        if (pct != lastPct) {
                                            lastPct = pct
                                            onProgress(pct)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    val outIdx = codec.dequeueOutputBuffer(bufferInfo, 10_000L)
                    when {
                        outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            val newFmt = codec.outputFormat
                            if (newFmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                                sampleRate = newFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                            }
                            if (newFmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                                channelCount = newFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                            }
                        }
                        outIdx >= 0 -> {
                            val outBuf = codec.getOutputBuffer(outIdx)
                            if (outBuf != null && bufferInfo.size > 0) {
                                val chunk = ByteArray(bufferInfo.size)
                                outBuf.position(bufferInfo.offset)
                                outBuf.get(chunk)
                                pcmOut.write(chunk)
                            }
                            codec.releaseOutputBuffer(outIdx, false)
                            if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                                outputDone = true
                            }
                        }
                    }
                }
            }

            writeWavHeaderAndCopy(rawPcmFile, outFile, sampleRate, channelCount)
            onProgress(100)
        } finally {
            runCatching { codec.stop() }
            runCatching { codec.release() }
            rawPcmFile.delete()
        }
    }

    private fun writeWavHeaderAndCopy(rawPcmFile: File, wavFile: File, sampleRate: Int, channels: Int) {
        val dataSize = rawPcmFile.length().toInt()
        val byteRate = sampleRate * channels * 2
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray())
            putInt(36 + dataSize)
            put("WAVE".toByteArray())
            put("fmt ".toByteArray())
            putInt(16)
            putShort(1) // PCM
            putShort(channels.toShort())
            putInt(sampleRate)
            putInt(byteRate)
            putShort((channels * 2).toShort())
            putShort(16)
            put("data".toByteArray())
            putInt(dataSize)
        }.array()

        FileOutputStream(wavFile).use { out ->
            out.write(header)
            rawPcmFile.inputStream().use { input ->
                input.copyTo(out, bufferSize = 64 * 1024)
            }
        }
    }
}
