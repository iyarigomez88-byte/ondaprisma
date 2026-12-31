package com.example.audio

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.nio.ByteOrder
import kotlin.math.sqrt

data class ExtractedAudioMetadata(
    val title: String,
    val artist: String,
    val format: String,
    val durationMs: Long,
    val waveform: List<Float>,
    val waveformEstimated: Boolean,
)

object WaveformExtractor {
    private const val DEFAULT_BAR_COUNT = 96

    suspend fun extractMetadataAndWaveform(
        context: Context,
        uri: Uri,
        barCount: Int = DEFAULT_BAR_COUNT,
    ): ExtractedAudioMetadata = withContext(Dispatchers.IO) {
        val displayName = queryDisplayName(context, uri)
        val cleanFileName = displayName
            .substringBeforeLast('.')
            .replace('_', ' ')
            .trim()
            .ifBlank { "Pista de audio" }

        val extension = displayName.substringAfterLast('.', "").uppercase()
        val mime = context.contentResolver.getType(uri).orEmpty().lowercase()
        val formatLabel = when {
            extension == "WAV" || mime.contains("wav") -> "WAV"
            extension == "MP3" || mime.contains("mpeg") || mime.contains("mp3") -> "MP3"
            extension == "M4A" || mime.contains("mp4") || mime.contains("aac") -> "M4A"
            extension == "OGG" || mime.contains("ogg") -> "OGG"
            extension == "FLAC" || mime.contains("flac") -> "FLAC"
            extension.isNotBlank() -> extension.take(4)
            else -> "AUDIO"
        }

        var title = cleanFileName
        var artist = "Archivo local"
        var durationMs = 0L

        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, uri)
            val metaTitle = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
            val metaArtist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
            val metaDuration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
            if (!metaTitle.isNullOrBlank()) title = metaTitle.trim()
            if (!metaArtist.isNullOrBlank()) artist = metaArtist.trim()
            durationMs = metaDuration?.toLongOrNull() ?: 0L
        } catch (_: Exception) {
            // Keep display name fallback when metadata tags are absent
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
            }
        }

        val coroutineContext = currentCoroutineContext()
        val waveform = when (formatLabel) {
            "WAV" -> extractWavWaveform(context, uri, barCount) { coroutineContext.ensureActive() }
                ?: extractCompressedWaveform(context, uri, durationMs, barCount) { coroutineContext.ensureActive() }
            else -> extractCompressedWaveform(context, uri, durationMs, barCount) { coroutineContext.ensureActive() }
        }

        ExtractedAudioMetadata(
            title = title,
            artist = artist,
            format = formatLabel,
            durationMs = durationMs.coerceAtLeast(1_000L),
            waveform = waveform ?: emptyList(),
            waveformEstimated = waveform == null,
        )
    }

    private fun queryDisplayName(context: Context, uri: Uri): String {
        return try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (idx >= 0) cursor.getString(idx) else null
                    } else {
                        null
                    }
                } ?: uri.lastPathSegment.orEmpty()
        } catch (_: Exception) {
            uri.lastPathSegment.orEmpty()
        }
    }

    private fun extractWavWaveform(
        context: Context,
        uri: Uri,
        barCount: Int,
        checkCancellation: () -> Unit,
    ): List<Float>? = try {
        context.contentResolver.openInputStream(uri)?.buffered()?.use {
            WavEnvelope.extract(it, barCount, checkCancellation)
        }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    /** Decode the whole compressed track on Dispatchers.IO with a bounded PCM buffer. */
    private fun extractCompressedWaveform(
        context: Context,
        uri: Uri,
        durationMs: Long,
        barCount: Int,
        checkCancellation: () -> Unit,
    ): List<Float>? {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        return try {
            extractor.setDataSource(context, uri, null)
            val index = (0 until extractor.trackCount).firstOrNull {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME).orEmpty().startsWith("audio/")
            } ?: return null
            val format = extractor.getTrackFormat(index)
            val durationUs = if (format.containsKey(MediaFormat.KEY_DURATION))
                format.getLong(MediaFormat.KEY_DURATION) else durationMs * 1_000L
            if (durationUs <= 0) return null
            val mime = format.getString(MediaFormat.KEY_MIME) ?: return null
            extractor.selectTrack(index)
            val decoder = MediaCodec.createDecoderByType(mime)
            codec = decoder
            decoder.configure(format, null, null, 0)
            decoder.start()

            val info = MediaCodec.BufferInfo()
            val sums = DoubleArray(barCount)
            val counts = LongArray(barCount)
            var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            var rate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var encoding = AudioFormat.ENCODING_PCM_16BIT
            var inputEnded = false
            var outputEnded = false
            var stalls = 0
            var firstPtsUs: Long? = null
            while (!outputEnded && stalls < 500) {
                checkCancellation()
                var progressed = false
                if (!inputEnded) {
                    val inputIndex = decoder.dequeueInputBuffer(5_000L)
                    if (inputIndex >= 0) {
                        val buffer = decoder.getInputBuffer(inputIndex) ?: return null
                        buffer.clear()
                        val bytes = extractor.readSampleData(buffer, 0)
                        if (bytes < 0) {
                            decoder.queueInputBuffer(inputIndex, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputEnded = true
                        } else {
                            decoder.queueInputBuffer(inputIndex, 0, bytes, extractor.sampleTime.coerceAtLeast(0L), 0)
                            extractor.advance()
                        }
                        progressed = true
                    }
                }
                when (val outputIndex = decoder.dequeueOutputBuffer(info, 10_000L)) {
                    MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val output = decoder.outputFormat
                        channels = output.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                        rate = output.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        encoding = if (output.containsKey(MediaFormat.KEY_PCM_ENCODING))
                            output.getInteger(MediaFormat.KEY_PCM_ENCODING) else AudioFormat.ENCODING_PCM_16BIT
                        progressed = true
                    }
                    else -> if (outputIndex >= 0) {
                        try {
                            val bytesPerSample = when (encoding) {
                                AudioFormat.ENCODING_PCM_16BIT -> 2
                                AudioFormat.ENCODING_PCM_FLOAT -> 4
                                else -> return null
                            }
                            if (channels <= 0 || rate <= 0) return null
                            val buffer = decoder.getOutputBuffer(outputIndex)
                            if (info.size > 0 && buffer != null &&
                                (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                                buffer.position(info.offset)
                                buffer.limit(info.offset + info.size)
                                buffer.order(ByteOrder.LITTLE_ENDIAN)
                                val frames = info.size / (bytesPerSample * channels)
                                val startUs = firstPtsUs ?: info.presentationTimeUs.also { firstPtsUs = it }
                                val elapsedUs = (info.presentationTimeUs - startUs).coerceAtLeast(0L)
                                for (frame in 0 until frames) {
                                    val ptsUs = elapsedUs + frame * 1_000_000L / rate
                                    val bar = ((ptsUs.toDouble() / durationUs) * barCount).toInt().coerceIn(0, barCount - 1)
                                    repeat(channels) {
                                        val raw = if (bytesPerSample == 2) buffer.short / 32768.0 else buffer.float.toDouble()
                                        val value = if (raw.isFinite()) raw.coerceIn(-1.0, 1.0) else 0.0
                                        sums[bar] += value * value
                                    }
                                    counts[bar] += channels.toLong()
                                }
                            }
                            outputEnded = (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
                        } finally {
                            decoder.releaseOutputBuffer(outputIndex, false)
                        }
                        progressed = true
                    }
                }
                stalls = if (progressed) 0 else stalls + 1
            }
            if (!outputEnded || counts.all { it == 0L }) return null
            val rms = FloatArray(barCount) {
                if (counts[it] == 0L) 0f else sqrt(sums[it] / counts[it]).toFloat()
            }
            val max = rms.maxOrNull() ?: 0f
            rms.map { if (max > 0f) it / max else 0f }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        } finally {
            try { codec?.stop() } catch (_: Exception) {}
            try { codec?.release() } catch (_: Exception) {}
            try { extractor.release() } catch (_: Exception) {}
        }
    }
}
