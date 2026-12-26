package com.example.audio

import java.io.EOFException
import java.io.InputStream
import kotlin.math.sqrt

/** Reads the RIFF data chunk end-to-end in fixed-size blocks, preserving time across the file. */
internal object WavEnvelope {
    private fun InputStream.readExactly(bytes: ByteArray, count: Int = bytes.size) {
        var offset = 0
        while (offset < count) {
            val n = read(bytes, offset, count - offset)
            if (n < 0) throw EOFException("Truncated WAV")
            if (n == 0) {
                val value = read()
                if (value < 0) throw EOFException("Truncated WAV")
                bytes[offset++] = value.toByte()
            } else offset += n
        }
    }

    private fun InputStream.skipExactly(count: Long) {
        var remaining = count
        while (remaining > 0) {
            val skipped = skip(remaining)
            if (skipped > 0) remaining -= skipped
            else {
                if (read() < 0) throw EOFException("Truncated WAV chunk")
                remaining--
            }
        }
    }

    private fun u16(b: ByteArray, i: Int): Int =
        (b[i].toInt() and 255) or ((b[i + 1].toInt() and 255) shl 8)

    private fun i32(b: ByteArray, i: Int): Int =
        u16(b, i) or (u16(b, i + 2) shl 16)

    private fun u32(b: ByteArray, i: Int): Long = i32(b, i).toLong() and 0xffffffffL

    private fun pcm(b: ByteArray, offset: Int, format: Int, bits: Int): Double {
        val sample = when {
            format == 3 -> Float.fromBits(i32(b, offset)).toDouble()
            bits == 8 -> ((b[offset].toInt() and 255) - 128) / 128.0
            bits == 16 -> u16(b, offset).toShort() / 32768.0
            bits == 24 -> {
                val value = u16(b, offset) or ((b[offset + 2].toInt() and 255) shl 16)
                ((value shl 8) shr 8) / 8388608.0
            }
            else -> i32(b, offset) / 2147483648.0
        }
        return if (sample.isFinite()) sample.coerceIn(-1.0, 1.0) else 0.0
    }

    fun extract(input: InputStream, barCount: Int, checkCancellation: () -> Unit = {}): List<Float>? {
        require(barCount in 1..4096)
        val header = ByteArray(12)
        input.readExactly(header)
        if (String(header, 0, 4, Charsets.US_ASCII) != "RIFF" ||
            String(header, 8, 4, Charsets.US_ASCII) != "WAVE") return null
        var format = 0
        var channels = 0
        var bits = 0
        var blockAlign = 0
        var remaining = u32(header, 4) - 4L
        val chunk = ByteArray(8)
        while (remaining >= 8) {
            checkCancellation()
            input.readExactly(chunk)
            remaining -= 8
            val id = String(chunk, 0, 4, Charsets.US_ASCII)
            val size = u32(chunk, 4)
            val paddedSize = size + (size and 1L)
            if (paddedSize > remaining) return null
            when (id) {
                "fmt " -> {
                    if (size < 16) return null
                    val fmt = ByteArray(16)
                    input.readExactly(fmt)
                    format = u16(fmt, 0)
                    channels = u16(fmt, 2)
                    blockAlign = u16(fmt, 12)
                    bits = u16(fmt, 14)
                    input.skipExactly(paddedSize - 16)
                }
                "data" -> {
                    val supported = (format == 1 && bits in listOf(8, 16, 24, 32)) || (format == 3 && bits == 32)
                    if (!supported || channels !in 1..32 || blockAlign != channels * (bits / 8)) return null
                    if (size % blockAlign != 0L) return null
                    val frames = size / blockAlign
                    if (frames <= 0) return null
                    val sums = DoubleArray(barCount)
                    val counts = LongArray(barCount)
                    val blockFrames = (65536 / blockAlign).coerceAtLeast(1)
                    val buffer = ByteArray(blockFrames * blockAlign)
                    var frame = 0L
                    while (frame < frames) {
                        checkCancellation()
                        val n = minOf(blockFrames.toLong(), frames - frame).toInt()
                        input.readExactly(buffer, n * blockAlign)
                        for (i in 0 until n) {
                            val bar = ((frame + i) * barCount / frames).toInt().coerceAtMost(barCount - 1)
                            for (channel in 0 until channels) {
                                val v = pcm(buffer, i * blockAlign + channel * (bits / 8), format, bits)
                                sums[bar] += v * v
                            }
                            counts[bar] += channels.toLong()
                        }
                        frame += n
                    }
                    val rms = FloatArray(barCount) { i ->
                        if (counts[i] > 0) sqrt(sums[i] / counts[i]).toFloat() else 0f
                    }
                    val peak = rms.maxOrNull() ?: 0f
                    return rms.map { if (peak > 0f) it / peak else 0f }
                }
                else -> input.skipExactly(paddedSize)
            }
            remaining -= paddedSize
        }
        return null
    }
}
