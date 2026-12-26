package com.example.audio

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.sqrt

data class ExtractedAudioMetadata(
    val title: String,
    val artist: String,
    val format: String,
    val durationMs: Long,
    val waveform: List<Float>,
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

        val waveform = when (formatLabel) {
            "WAV" -> extractWavWaveform(context, uri, barCount)
                ?: extractCompressedWaveform(context, uri, durationMs, barCount)
            else -> extractCompressedWaveform(context, uri, durationMs, barCount)
        } ?: buildFallbackEnvelope(barCount)

        ExtractedAudioMetadata(
            title = title,
            artist = artist,
            format = formatLabel,
            durationMs = durationMs.coerceAtLeast(1_000L),
            waveform = waveform,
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
    ): List<Float>? {
        var input: InputStream? = null
        return try {
            input = context.contentResolver.openInputStream(uri) ?: return null
            val header = ByteArray(12)
            if (input.read(header) < 12) return null
            val riff = String(header, 0, 4)
            val wave = String(header, 8, 4)
            if (riff != "RIFF" || wave != "WAVE") return null

            var audioFormat = 0
            var channels = 1
            var bitsPerSample = 16
            var foundData = false
            val chunkHeader = ByteArray(8)

            // Walk RIFF subchunks so WAV files with LIST/JUNK/bext metadata decode cleanly
            while (input.read(chunkHeader) == 8) {
                val chunkId = String(chunkHeader, 0, 4)
                val chunkSize = ByteBuffer.wrap(chunkHeader, 4, 4)
                    .order(ByteOrder.LITTLE_ENDIAN).int.coerceAtLeast(0)
                if (chunkId == "fmt ") {
                    val fmtBytes = ByteArray(minOf(chunkSize, 40).coerceAtLeast(16))
                    val fmtRead = input.read(fmtBytes)
                    if (fmtRead < 16) return null
                    val fmtBuf = ByteBuffer.wrap(fmtBytes, 0, fmtRead).order(ByteOrder.LITTLE_ENDIAN)
                    audioFormat = fmtBuf.getShort(0).toInt() and 0xFFFF
                    channels = fmtBuf.getShort(2).toInt().coerceAtLeast(1)
                    bitsPerSample = fmtBuf.getShort(14).toInt().coerceAtLeast(8)
                    val remaining = chunkSize - fmtRead
                    if (remaining > 0) input.skip(remaining.toLong())
                } else if (chunkId == "data") {
                    foundData = true
                    break
                } else {
                    if (chunkSize > 0) {
                        val pad = if (chunkSize % 2 == 1) 1L else 0L
                        input.skip(chunkSize.toLong() + pad)
                    }
                }
            }

            if (!foundData || (audioFormat != 1 && audioFormat != 3)) return null // PCM or IEEE float

            val bytesPerSample = (bitsPerSample / 8).coerceAtLeast(1)
            val maxBytesToRead = 4 * 1024 * 1024 // Cap at 4 MB sampling window for speed
            val pcm = ByteArray(maxBytesToRead)
            var totalRead = 0
            while (totalRead < maxBytesToRead) {
                val chunk = input.read(pcm, totalRead, maxBytesToRead - totalRead)
                if (chunk <= 0) break
                totalRead += chunk
            }
            if (totalRead < bytesPerSample * barCount) return null

            val sampleCount = totalRead / (bytesPerSample * channels)
            if (sampleCount <= 0) return null
            val stride = (sampleCount / barCount).coerceAtLeast(1)
            val peaks = FloatArray(barCount)

            val pcmBuf = ByteBuffer.wrap(pcm, 0, totalRead).order(ByteOrder.LITTLE_ENDIAN)
            for (bar in 0 until barCount) {
                val startSample = bar * stride
                val endSample = minOf(startSample + stride, sampleCount)
                var sumSq = 0.0
                var count = 0
                val innerStep = ((endSample - startSample) / 64).coerceAtLeast(1)
                var s = startSample
                while (s < endSample) {
                    val byteOffset = s * channels * bytesPerSample
                    if (byteOffset + bytesPerSample <= totalRead) {
                        val normalized = when (bitsPerSample) {
                            8 -> ((pcm[byteOffset].toInt() and 0xFF) - 128) / 128.0
                            16 -> pcmBuf.getShort(byteOffset).toDouble() / 32768.0
                            else -> 0.0
                        }
                        sumSq += normalized * normalized
                        count++
                    }
                    s += innerStep
                }
                peaks[bar] = if (count > 0) sqrt(sumSq / count).toFloat() else 0f
            }
            normalizePeaks(peaks)
        } catch (_: Exception) {
            null
        } finally {
            try {
                input?.close()
            } catch (_: Exception) {
            }
        }
    }

    private fun extractCompressedWaveform(
        context: Context,
        uri: Uri,
        durationMs: Long,
        barCount: Int,
    ): List<Float>? {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        return try {
            extractor.setDataSource(context, uri, null)
            var audioTrackIndex = -1
            var format: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val trackFormat = extractor.getTrackFormat(i)
                val trackMime = trackFormat.getString(MediaFormat.KEY_MIME).orEmpty()
                if (trackMime.startsWith("audio/")) {
                    audioTrackIndex = i
                    format = trackFormat
                    break
                }
            }
            if (audioTrackIndex < 0 || format == null) return null

            val totalUs = if (format.containsKey(MediaFormat.KEY_DURATION)) {
                format.getLong(MediaFormat.KEY_DURATION)
            } else {
                durationMs * 1_000L
            }.coerceAtLeast(1_000_000L)

            val trackMime = format.getString(MediaFormat.KEY_MIME) ?: return null
            extractor.selectTrack(audioTrackIndex)
            codec = MediaCodec.createDecoderByType(trackMime)
            codec.configure(format, null, null, 0)
            codec.start()

            val info = MediaCodec.BufferInfo()
            val peaks = FloatArray(barCount)
            val counts = IntArray(barCount)

            // Sample evenly distributed windows across the song for fast decoding
            val stepUs = (totalUs / barCount).coerceAtLeast(50_000L)
            for (bar in 0 until barCount) {
                val targetUs = bar * stepUs
                extractor.seekTo(targetUs, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
                codec.flush()

                val inputIndex = codec.dequeueInputBuffer(8_000L)
                if (inputIndex >= 0) {
                    val inputBuf = codec.getInputBuffer(inputIndex)
                    if (inputBuf != null) {
                        val size = extractor.readSampleData(inputBuf, 0)
                        if (size >= 0) {
                            codec.queueInputBuffer(inputIndex, 0, size, extractor.sampleTime, 0)
                        } else {
                            codec.queueInputBuffer(inputIndex, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        }
                    }
                }

                val outIndex = codec.dequeueOutputBuffer(info, 12_000L)
                if (outIndex >= 0) {
                    val outBuf = codec.getOutputBuffer(outIndex)
                    if (outBuf != null && info.size >= 2) {
                        outBuf.position(info.offset)
                        outBuf.limit(info.offset + info.size)
                        val shortBuf = outBuf.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                        var sumSq = 0.0
                        val n = minOf(shortBuf.remaining(), 512)
                        for (j in 0 until n) {
                            val v = shortBuf.get(j).toDouble() / 32768.0
                            sumSq += v * v
                        }
                        if (n > 0) {
                            peaks[bar] += sqrt(sumSq / n).toFloat()
                            counts[bar]++
                        }
                    }
                    codec.releaseOutputBuffer(outIndex, false)
                }
            }

            for (bar in 0 until barCount) {
                if (counts[bar] > 0) peaks[bar] /= counts[bar]
            }
            val maxPeak = peaks.maxOrNull() ?: 0f
            if (maxPeak < 0.01f) null else normalizePeaks(peaks)
        } catch (_: Exception) {
            null
        } finally {
            try {
                codec?.stop()
                codec?.release()
            } catch (_: Exception) {
            }
            try {
                extractor.release()
            } catch (_: Exception) {
            }
        }
    }

    private fun normalizePeaks(raw: FloatArray): List<Float> {
        val maxVal = raw.maxOrNull()?.coerceAtLeast(0.01f) ?: 1f
        return raw.map { v ->
            (abs(v) / maxVal).coerceIn(0.08f, 1f)
        }
    }

    private fun buildFallbackEnvelope(barCount: Int): List<Float> {
        return List(barCount) { i ->
            val t = i.toFloat() / (barCount - 1).coerceAtLeast(1)
            val base = 0.25f + 0.55f * kotlin.math.sin(t * kotlin.math.PI).toFloat()
            (base * (0.75f + 0.25f * abs(kotlin.math.sin(t * 19f)))).coerceIn(0.14f, 0.94f)
        }
    }
}
