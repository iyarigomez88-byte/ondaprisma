package com.example.audio

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** Pure DSP helpers. Input is normalized mono PCM, not rendered/auto-gained samples. */
internal object SignalDsp {
    fun rms(samples: FloatArray): Float {
        if (samples.isEmpty()) return 0f
        var sum = 0.0
        for (sample in samples) sum += sample.toDouble() * sample
        return sqrt(sum / samples.size).toFloat().coerceIn(0f, 1f)
    }

    fun rmsDbfs(rms: Float): Float =
        if (rms > 0f && rms.isFinite()) (20.0 * log10(rms.toDouble())).toFloat().coerceIn(-60f, 0f)
        else -60f

    /** Radix-2 FFT with a Hann window and coherent-gain correction; linear frequency bins. */
    fun spectrum(samples: FloatArray, outputSize: Int): FloatArray {
        require(outputSize > 0)
        if (samples.size < 4) return FloatArray(outputSize)
        val n = Integer.highestOneBit(samples.size)
        val re = DoubleArray(n)
        val im = DoubleArray(n)
        var windowSum = 0.0
        var sum = 0.0
        for (i in 0 until n) sum += samples[i]
        val mean = sum / n
        for (i in 0 until n) {
            val window = 0.5 - 0.5 * cos(2.0 * PI * i / (n - 1))
            re[i] = (samples[i] - mean) * window
            windowSum += window
        }
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while ((j and bit) != 0) {
                j = j xor bit
                bit = bit shr 1
            }
            j = j xor bit
            if (i < j) {
                val value = re[i]
                re[i] = re[j]
                re[j] = value
            }
        }
        var len = 2
        while (len <= n) {
            val angle = -2.0 * PI / len
            val stepRe = cos(angle)
            val stepIm = sin(angle)
            for (start in 0 until n step len) {
                var wr = 1.0
                var wi = 0.0
                for (k in 0 until len / 2) {
                    val a = start + k
                    val b = a + len / 2
                    val tr = wr * re[b] - wi * im[b]
                    val ti = wr * im[b] + wi * re[b]
                    re[b] = re[a] - tr
                    im[b] = im[a] - ti
                    re[a] += tr
                    im[a] += ti
                    val nextWr = wr * stepRe - wi * stepIm
                    wi = wr * stepIm + wi * stepRe
                    wr = nextWr
                }
            }
            if (len == n) break
            len *= 2
        }
        val result = FloatArray(outputSize)
        for (bin in 1..n / 2) {
            val group = ((bin - 1).toLong() * outputSize / (n / 2)).toInt().coerceAtMost(outputSize - 1)
            val factor = if (bin == n / 2) 1.0 else 2.0
            val magnitude = (factor * sqrt(re[bin] * re[bin] + im[bin] * im[bin]) / windowSum)
                .toFloat().coerceIn(0f, 1f)
            result[group] = max(result[group], magnitude)
        }
        return result
    }

    /**
     * YIN-style cumulative mean normalized difference. Returns 0 for silence or low-confidence
     * input instead of clamping noise to a musical note. Intended for monophonic voice/tones.
     */
    fun monophonicPitch(samples: FloatArray, sampleRate: Int, minHz: Int = 65, maxHz: Int = 1200): Float {
        if (sampleRate <= 0 || minHz <= 0 || maxHz <= minHz || rms(samples) < 0.015f) return 0f
        val minLag = (sampleRate / maxHz).coerceAtLeast(2)
        val maxLag = (sampleRate / minHz).coerceAtMost(samples.size / 2 - 1)
        if (maxLag <= minLag) return 0f
        val windowSize = samples.size - maxLag
        val normalized = DoubleArray(maxLag + 1)
        normalized[0] = 1.0
        var cumulative = 0.0
        for (lag in 1..maxLag) {
            var sum = 0.0
            for (i in 0 until windowSize) {
                val d = (samples[i] - samples[i + lag]).toDouble()
                sum += d * d
            }
            cumulative += sum
            normalized[lag] = if (cumulative > 1e-12) sum * lag / cumulative else 1.0
        }
        var lag = minLag
        while (lag < maxLag) {
            if (normalized[lag] < 0.15) {
                while (lag < maxLag && normalized[lag + 1] < normalized[lag]) lag++
                if (lag >= maxLag) return 0f
                val left = normalized[lag - 1]
                val center = normalized[lag]
                val right = normalized[lag + 1]
                val divisor = 2.0 * (2.0 * center - right - left)
                val delta = if (kotlin.math.abs(divisor) > 1e-12) ((right - left) / divisor).coerceIn(-1.0, 1.0) else 0.0
                val hz = (sampleRate / (lag + delta)).toFloat()
                return if (hz in minHz.toFloat()..maxHz.toFloat()) hz else 0f
            }
            lag++
        }
        return 0f
    }

    private val notes = arrayOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B")

    fun noteName(hz: Float): String {
        if (!hz.isFinite() || hz < 30f) return "--"
        val midi = (69.0 + 12.0 * kotlin.math.ln(hz / 440.0) / kotlin.math.ln(2.0)).roundToInt()
        return notes[((midi % 12) + 12) % 12] + (Math.floorDiv(midi, 12) - 1)
    }
}
