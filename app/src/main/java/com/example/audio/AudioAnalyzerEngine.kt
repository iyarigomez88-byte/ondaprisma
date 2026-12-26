package com.example.audio

import android.annotation.SuppressLint
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import com.example.model.AudioFrame
import com.example.model.AudioSourceMode
import com.example.model.VisualizerConfig
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

class AudioAnalyzerEngine {
    private val sampleRate = 22_050
    private var phase = 0.0
    private var synthPhase = 0.0
    private var synthChordPhase = 0.0
    private var beatSmooth = 0f
    private var lastEnergy = 0f
    private var gainAuto = 1f

    @Volatile
    private var audioRecord: AudioRecord? = null

    @Volatile
    private var micThread: Thread? = null

    @Volatile
    private var micRunning = false

    @Volatile
    private var micRms = 0f

    @Volatile
    private var micPitchHz = 0f

    @Volatile
    private var micSamples = FloatArray(AudioFrame.SAMPLE_COUNT)

    @Volatile
    private var micSpectrum = FloatArray(AudioFrame.SPECTRUM_COUNT)

    // Live playback PCM/FFT capture fed by MediaPlayer Visualizer or AudioTrack demo synth
    @Volatile
    private var playbackRms = 0f

    @Volatile
    private var playbackPitchHz = 0f

    @Volatile
    private var playbackSamples = FloatArray(AudioFrame.SAMPLE_COUNT)

    @Volatile
    private var playbackSpectrum = FloatArray(AudioFrame.SPECTRUM_COUNT)

    @Volatile
    private var lastPlaybackPcmMs = 0L

    @Volatile
    private var toneTrack: AudioTrack? = null

    @Volatile
    private var toneThread: Thread? = null

    @Volatile
    private var toneRunning = false

    @Volatile
    private var currentSynthFreq = 260f

    @Volatile
    private var currentSynthAmp = 0.5f

    @Volatile
    private var currentSynthMode = SynthToneMode.OFF

    enum class SynthToneMode {
        OFF,
        SINE,
        HARMONY,
        DEMO_CHORD,
    }

    val isMicActive: Boolean
        get() = micRunning

    val currentMicPitchHz: Float
        get() = micPitchHz

    val currentMicRms: Float
        get() = micRms

    /**
     * Feeds real-time PCM waveform and FFT spectrum captured directly from MediaPlayer's
     * Visualizer API or the built-in AudioTrack synthesizer — giving music the exact same
     * crisp, organic, transient-accurate reactivity as the live microphone.
     */
    fun feedPlaybackPcm(
        waveformBytes: ByteArray,
        fftBytes: ByteArray? = null,
        samplingRateHz: Int = 44_100,
    ) {
        if (waveformBytes.isEmpty()) return
        val n = waveformBytes.size
        val safeRate = samplingRateHz.coerceIn(8_000, 192_000).toFloat()
        var sumSq = 0.0
        var zeroCrossings = 0
        var prev = ((waveformBytes[0].toInt() and 0xFF) - 128)
        for (i in 0 until n) {
            val centered = (waveformBytes[i].toInt() and 0xFF) - 128
            val v = centered / 128f
            sumSq += v * v
            if ((prev < 0 && centered >= 0) || (prev >= 0 && centered < 0)) {
                zeroCrossings++
            }
            prev = centered
        }
        val rms = sqrt(sumSq / n).toFloat().coerceIn(0f, 1f)
        playbackRms = playbackRms * 0.45f + rms * 0.55f

        val estPitch = if (rms > 0.015f) {
            ((zeroCrossings / 2f) * safeRate / n).coerceIn(55f, 2000f)
        } else {
            0f
        }
        playbackPitchHz = if (estPitch > 0f) {
            if (playbackPitchHz > 0f) playbackPitchHz * 0.65f + estPitch * 0.35f else estPitch
        } else {
            playbackPitchHz * 0.85f
        }

        val sampled = FloatArray(AudioFrame.SAMPLE_COUNT)
        val step = n.toFloat() / AudioFrame.SAMPLE_COUNT
        for (i in sampled.indices) {
            val idx = (i * step).toInt().coerceIn(0, n - 1)
            sampled[i] = (((waveformBytes[idx].toInt() and 0xFF) - 128) / 128f).coerceIn(-1f, 1f)
        }
        playbackSamples = sampled

        val spec = FloatArray(AudioFrame.SPECTRUM_COUNT)
        if (fftBytes != null && fftBytes.size >= 4) {
            val binCount = (fftBytes.size / 2) - 1
            for (k in spec.indices) {
                val bin = (1 + k * binCount / spec.size).coerceIn(1, binCount)
                val re = fftBytes[2 * bin].toDouble()
                val im = fftBytes[2 * bin + 1].toDouble()
                spec[k] = (sqrt(re * re + im * im) / 96.0).toFloat().coerceIn(0f, 1f)
            }
        } else {
            computeDftSpectrum(sampled, spec)
        }
        playbackSpectrum = spec
        lastPlaybackPcmMs = System.currentTimeMillis()
    }

    private fun feedSynthShorts(buffer: ShortArray, count: Int, freqHz: Float) {
        if (count <= 0) return
        var sumSq = 0.0
        for (i in 0 until count) {
            val v = buffer[i] / 32768f
            sumSq += v * v
        }
        val rms = sqrt(sumSq / count).toFloat().coerceIn(0f, 1f)
        playbackRms = playbackRms * 0.45f + rms * 0.55f
        playbackPitchHz = freqHz

        val sampled = FloatArray(AudioFrame.SAMPLE_COUNT)
        val step = (count.toFloat() / AudioFrame.SAMPLE_COUNT).coerceAtLeast(1f)
        for (i in sampled.indices) {
            val idx = (i * step).toInt().coerceIn(0, count - 1)
            sampled[i] = (buffer[idx] / 32768f).coerceIn(-1f, 1f)
        }
        playbackSamples = sampled

        val spec = FloatArray(AudioFrame.SPECTRUM_COUNT)
        computeDftSpectrum(sampled, spec)
        playbackSpectrum = spec
        lastPlaybackPcmMs = System.currentTimeMillis()
    }

    private fun computeDftSpectrum(sampled: FloatArray, outSpec: FloatArray) {
        val n = sampled.size
        for (k in outSpec.indices) {
            var re = 0.0
            var im = 0.0
            val freqFactor = (k + 1) * 0.5
            for (t in 0 until n step 2) {
                val angle = 2.0 * PI * freqFactor * t / n
                val s = sampled[t].toDouble()
                re += s * cos(angle)
                im -= s * sin(angle)
            }
            outSpec[k] = (sqrt(re * re + im * im) / (n * 0.25)).toFloat().coerceIn(0f, 1f)
        }
    }

    fun clearPlaybackPcm() {
        playbackRms = 0f
        playbackPitchHz = 0f
        lastPlaybackPcmMs = 0L
        playbackSamples = FloatArray(AudioFrame.SAMPLE_COUNT)
        playbackSpectrum = FloatArray(AudioFrame.SPECTRUM_COUNT)
    }

    @SuppressLint("MissingPermission")
    fun startMic() {
        if (micRunning) return
        val minBuf = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        )
        if (minBuf <= 0) return

        val record = try {
            AudioRecord(
                MediaRecorder.AudioSource.MIC,
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                minBuf.coerceAtLeast(2048),
            )
        } catch (_: Exception) {
            return
        }

        if (record.state != AudioRecord.STATE_INITIALIZED) {
            record.release()
            return
        }

        audioRecord = record
        micRunning = true
        micThread = Thread {
            val readBuf = ShortArray(512)
            try {
                record.startRecording()
                while (micRunning) {
                    val read = record.read(readBuf, 0, readBuf.size)
                    if (read > 0) {
                        var sumSq = 0.0
                        var zeroCrossings = 0
                        var prev = readBuf[0].toInt()
                        for (i in 0 until read) {
                            val v = readBuf[i] / 32768f
                            sumSq += v * v
                            if ((prev < 0 && readBuf[i] >= 0) || (prev >= 0 && readBuf[i] < 0)) {
                                zeroCrossings++
                            }
                            prev = readBuf[i].toInt()
                        }
                        val rms = sqrt(sumSq / read).toFloat().coerceIn(0f, 1f)
                        micRms = micRms * 0.50f + rms * 0.50f

                        val estPitch = if (rms > 0.018f) {
                            ((zeroCrossings / 2f) * sampleRate / read).coerceIn(55f, 1600f)
                        } else {
                            0f
                        }
                        micPitchHz = if (estPitch > 0f) {
                            if (micPitchHz > 0f) micPitchHz * 0.65f + estPitch * 0.35f else estPitch
                        } else {
                            micPitchHz * 0.85f
                        }

                        val sampled = FloatArray(AudioFrame.SAMPLE_COUNT)
                        val step = (read.toFloat() / AudioFrame.SAMPLE_COUNT).coerceAtLeast(1f)
                        for (i in sampled.indices) {
                            val idx = (i * step).toInt().coerceIn(0, read - 1)
                            sampled[i] = (readBuf[idx] / 32768f).coerceIn(-1f, 1f)
                        }
                        micSamples = sampled

                        val spec = FloatArray(AudioFrame.SPECTRUM_COUNT)
                        computeDftSpectrum(sampled, spec)
                        micSpectrum = spec
                    }
                }
            } catch (_: Exception) {
            } finally {
                try {
                    record.stop()
                } catch (_: Exception) {
                }
                try {
                    record.release()
                } catch (_: Exception) {
                }
            }
        }.apply {
            isDaemon = true
            start()
        }
    }

    fun stopMic() {
        micRunning = false
        audioRecord = null
        micThread = null
        micRms = 0f
        micPitchHz = 0f
    }

    fun updateToneOutput(mode: SynthToneMode, freqHz: Float, amplitude: Float) {
        currentSynthMode = mode
        currentSynthFreq = freqHz.coerceIn(55f, 1200f)
        currentSynthAmp = amplitude.coerceIn(0f, 0.85f)

        if (mode == SynthToneMode.OFF) {
            stopTone()
        } else {
            ensureToneStarted()
        }
    }

    private fun ensureToneStarted() {
        if (toneRunning) return
        val minBuf = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        )
        if (minBuf <= 0) return

        val track = try {
            AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(minBuf.coerceAtLeast(2048))
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
        } catch (_: Exception) {
            return
        }

        toneTrack = track
        toneRunning = true
        toneThread = Thread {
            val outBuf = ShortArray(512)
            try {
                track.play()
                while (toneRunning) {
                    val mode = currentSynthMode
                    val baseFreq = currentSynthFreq.toDouble()
                    val amp = currentSynthAmp.toDouble() * 0.45
                    for (i in outBuf.indices) {
                        val s = when (mode) {
                            SynthToneMode.SINE -> sin(synthPhase)
                            SynthToneMode.HARMONY -> {
                                0.52 * sin(synthPhase) +
                                    0.28 * sin(synthPhase * 1.25) +
                                    0.20 * sin(synthPhase * 1.5)
                            }
                            SynthToneMode.DEMO_CHORD -> {
                                0.46 * sin(synthPhase) +
                                    0.26 * sin(synthPhase * 1.25) +
                                    0.20 * sin(synthPhase * 1.5) +
                                    0.08 * sin(synthChordPhase * 0.5)
                            }
                            SynthToneMode.OFF -> 0.0
                        }
                        synthPhase += 2.0 * PI * baseFreq / sampleRate
                        synthChordPhase += 2.0 * PI * (baseFreq * 1.5) / sampleRate
                        if (synthPhase > 2.0 * PI * 1000.0) synthPhase -= 2.0 * PI * 1000.0
                        if (synthChordPhase > 2.0 * PI * 1000.0) synthChordPhase -= 2.0 * PI * 1000.0
                        outBuf[i] = (s * amp * 32767.0).toInt().coerceIn(-32767, 32767).toShort()
                    }
                    track.write(outBuf, 0, outBuf.size)
                    if (mode == SynthToneMode.DEMO_CHORD) {
                        feedSynthShorts(outBuf, outBuf.size, currentSynthFreq)
                    }
                }
            } catch (_: Exception) {
            } finally {
                try {
                    track.stop()
                } catch (_: Exception) {
                }
                try {
                    track.release()
                } catch (_: Exception) {
                }
            }
        }.apply {
            isDaemon = true
            start()
        }
    }

    fun stopTone() {
        toneRunning = false
        toneTrack = null
        toneThread = null
    }

    fun nextFrame(
        config: VisualizerConfig,
        dtSeconds: Float,
        timestampMs: Long,
        playerPlaying: Boolean,
        playerProgress: Float,
        playerWaveform: List<Float>,
        playerVolume: Float,
        isDemoTrack: Boolean,
    ): AudioFrame {
        val dt = dtSeconds.coerceIn(0.008f, 0.08f)

        val samples = FloatArray(AudioFrame.SAMPLE_COUNT)
        val spectrum = FloatArray(AudioFrame.SPECTRUM_COUNT)
        val bands = FloatArray(AudioFrame.BAND_COUNT)

        var pitchHz = 0f
        var rawRms = 0f

        when {
            config.audioSource == AudioSourceMode.MICROPHONE -> {
                if (micRunning && micRms > 0.012f) {
                    phase += dt * (2.2f + config.sweepSpeed * 5.2f)
                    val src = micSamples
                    val gain = (if (config.smartGain) gainAuto else 1f) * config.reactivity * 1.6f
                    for (i in samples.indices) {
                        samples[i] = (src[i] * gain).coerceIn(-1f, 1f)
                    }
                    val sp = micSpectrum
                    for (i in spectrum.indices) {
                        spectrum[i] = (sp[i] * gain * 1.4f).coerceIn(0f, 1f)
                    }
                    rawRms = (micRms * gain).coerceIn(0f, 1f)
                    pitchHz = micPitchHz.coerceAtLeast(0f)
                }
            }

            config.audioSource == AudioSourceMode.PLAYER -> {
                if (playerPlaying) {
                    val hasFreshLivePcm = (timestampMs - lastPlaybackPcmMs) < 350L && playbackRms > 0.008f
                    if (hasFreshLivePcm) {
                        // Exact same raw PCM + FFT reactive pipeline as the live microphone!
                        phase += dt * (2.2f + config.sweepSpeed * 5.2f)
                        val src = playbackSamples
                        val gain = (if (config.smartGain) gainAuto else 1f) * config.reactivity * 1.65f
                        for (i in samples.indices) {
                            samples[i] = (src[i] * gain).coerceIn(-1f, 1f)
                        }
                        val sp = playbackSpectrum
                        for (i in spectrum.indices) {
                            spectrum[i] = (sp[i] * gain * 1.45f).coerceIn(0f, 1f)
                        }
                        rawRms = (playbackRms * gain).coerceIn(0f, 1f)
                        pitchHz = playbackPitchHz.coerceAtLeast(0f)
                    } else {
                        // Fallback waveform-driven organic reactivity when Visualizer API is unavailable
                        phase += dt * (2.4f + config.sweepSpeed * 5.2f)
                        val waveAmp = sampleWaveformAt(playerWaveform, playerProgress)
                        val env = (waveAmp * playerVolume).coerceIn(0.05f, 1f)
                        val transient = abs(sin(phase * 2.1).toFloat()) * 0.45f + abs(sin(phase * 4.7).toFloat()) * 0.35f + 0.2f
                        val totalAmp = (env * transient * config.reactivity).coerceIn(0.05f, 1f)

                        val synthFreq = if (isDemoTrack) {
                            demoChordFreqAt(playerProgress)
                        } else {
                            110f + waveAmp * 480f + 85f * sin(phase * 0.7).toFloat()
                        }
                        pitchHz = synthFreq

                        val cycles = (2.2f + (synthFreq / 210f)).coerceIn(2.0f, 7.2f)
                        val harm = config.harmonics.coerceAtLeast(0.35f)
                        for (i in samples.indices) {
                            val x = i.toFloat() / (samples.size - 1)
                            val win = sin(x * PI).toFloat().coerceAtLeast(0.18f)
                            val w = sin(x * 2.0 * PI * cycles + phase * 3.0).toFloat() * 0.62f +
                                sin(x * 2.0 * PI * (cycles * 2.3) - phase * 2.4).toFloat() * (0.34f * harm) +
                                sin(x * 2.0 * PI * (cycles * 3.7) + phase * 4.1).toFloat() * (0.24f * harm * waveAmp)
                            samples[i] = (w * totalAmp * win * 1.15f).coerceIn(-1f, 1f)
                        }
                        computeDftSpectrum(samples, spectrum)
                        rawRms = totalAmp * 0.78f
                    }
                }
            }

            config.audioSource == AudioSourceMode.SWEEP -> {
                if (config.audibleTone) {
                    phase += dt * (2.2f + config.sweepSpeed * 5.2f)
                    val sweep = 0.5f + 0.5f * sin(phase * 0.38).toFloat()
                    pitchHz = 95f + sweep * 760f
                    val cycles = 1.6f + sweep * 5.2f
                    val amp = (config.sineAmplitude * config.reactivity).coerceIn(0.1f, 1f)
                    for (i in samples.indices) {
                        val x = i.toFloat() / (samples.size - 1)
                        val w = sin(x * 2.0 * PI * cycles + phase * 2.8).toFloat() +
                            config.harmonics * 0.35f * sin(x * 2.0 * PI * cycles * 2.0 - phase * 1.9).toFloat()
                        samples[i] = (w * amp * 0.78f).coerceIn(-1f, 1f)
                    }
                    fillSyntheticSpectrum(spectrum, sweep, amp, phase)
                    rawRms = amp * 0.72f
                }
            }

            config.audioSource == AudioSourceMode.HARMONY -> {
                if (config.audibleTone) {
                    phase += dt * (2.2f + config.sweepSpeed * 5.2f)
                    val base = config.sineFrequencyHz
                    pitchHz = base
                    val amp = (config.sineAmplitude * config.reactivity).coerceIn(0.1f, 1f)
                    val cycles = (1.5f + base / 220f).coerceIn(1.5f, 6.0f)
                    for (i in samples.indices) {
                        val x = i.toFloat() / (samples.size - 1)
                        val w = 0.55f * sin(x * 2.0 * PI * cycles + phase * 2.2).toFloat() +
                            0.30f * sin(x * 2.0 * PI * cycles * 1.25 + phase * 2.75).toFloat() +
                            0.22f * sin(x * 2.0 * PI * cycles * 1.5 - phase * 1.8).toFloat() +
                            config.harmonics * 0.2f * sin(x * 2.0 * PI * cycles * 2.0 + phase * 3.4).toFloat()
                        samples[i] = (w * amp * 0.85f).coerceIn(-1f, 1f)
                    }
                    fillSyntheticSpectrum(spectrum, (base / 900f).coerceIn(0.1f, 0.9f), amp, phase)
                    rawRms = amp * 0.68f
                }
            }

            else -> {
                if (config.audibleTone) {
                    phase += dt * (2.2f + config.sweepSpeed * 5.2f)
                    pitchHz = config.sineFrequencyHz
                    val amp = (config.sineAmplitude * config.reactivity).coerceIn(0.1f, 1f)
                    val cycles = (1.4f + pitchHz / 200f).coerceIn(1.4f, 7.0f)
                    for (i in samples.indices) {
                        val x = i.toFloat() / (samples.size - 1)
                        val w = sin(x * 2.0 * PI * cycles + phase * 2.6).toFloat() +
                            config.harmonics * 0.28f * sin(x * 2.0 * PI * cycles * 2.0 + phase * 2.6).toFloat()
                        samples[i] = (w * amp * 0.84f).coerceIn(-1f, 1f)
                    }
                    fillSyntheticSpectrum(spectrum, (pitchHz / 950f).coerceIn(0.05f, 0.95f), amp, phase)
                    rawRms = amp * 0.64f
                }
            }
        }

        if (config.smartGain && rawRms > 0.005f) {
            val targetGain = when {
                rawRms < 0.05f -> 1.8f
                rawRms > 0.72f -> 0.85f
                else -> (0.48f / rawRms).coerceIn(0.75f, 2.2f)
            }
            gainAuto = gainAuto * 0.92f + targetGain * 0.08f
        }

        val perBand = (spectrum.size / bands.size).coerceAtLeast(1)
        for (b in bands.indices) {
            var sum = 0f
            val start = b * perBand
            for (k in 0 until perBand) {
                val idx = (start + k).coerceAtMost(spectrum.size - 1)
                sum += spectrum[idx]
            }
            bands[b] = (sum / perBand).coerceIn(0f, 1f)
        }

        val energyDelta = (rawRms - lastEnergy).coerceAtLeast(0f)
        lastEnergy = rawRms
        val isBeat = energyDelta > 0.09f || (playerPlaying && rawRms > 0.68f && beatSmooth < 0.4f)
        beatSmooth = max(beatSmooth * 0.88f, if (isBeat) 1f else rawRms * 0.85f)

        val peakDb = if (rawRms > 0.001f) {
            (20.0 * log10(rawRms.toDouble())).toFloat().coerceIn(-60f, 0f)
        } else {
            -60f
        }

        val left = (bands.take(6).average().toFloat() * 1.1f).coerceIn(0f, 1f)
        val right = (bands.drop(6).average().toFloat() * 1.15f + rawRms * 0.2f).coerceIn(0f, 1f)
        val normFreq = ((pitchHz - 60f) / 940f).coerceIn(0f, 1f)

        return AudioFrame(
            samples = samples,
            spectrum = spectrum,
            bandLevels = bands,
            pitchHz = pitchHz,
            noteName = hzToNoteName(pitchHz),
            amplitudeRms = rawRms,
            peakDb = peakDb,
            beatEnergy = beatSmooth,
            isBeat = isBeat,
            normalizedFreq = normFreq,
            stereoLeft = left,
            stereoRight = right,
            isMicActive = micRunning,
            timestampMs = timestampMs,
        )
    }

    fun demoChordFreqAt(progress: Float): Float {
        return when (((progress * 4f).toInt()) % 4) {
            0 -> 261.63f
            1 -> 196.00f
            2 -> 220.00f
            else -> 174.61f
        }
    }

    fun release() {
        stopMic()
        stopTone()
        clearPlaybackPcm()
    }

    private fun sampleWaveformAt(waveform: List<Float>, progress: Float): Float {
        if (waveform.isEmpty()) return 0.55f
        val idx = (progress.coerceIn(0f, 1f) * (waveform.size - 1)).toInt()
        return waveform[idx].coerceIn(0.08f, 1f)
    }

    private fun fillSyntheticSpectrum(
        spectrum: FloatArray,
        centerNorm: Float,
        amp: Float,
        p: Double,
    ) {
        for (k in spectrum.indices) {
            val f = k.toFloat() / (spectrum.size - 1)
            val dist = abs(f - centerNorm)
            val peak = (1f - dist * 3.8f).coerceAtLeast(0f)
            val harmonic = (1f - abs(f - (centerNorm * 1.65f).coerceAtMost(0.95f)) * 5f).coerceAtLeast(0f) * 0.55f
            val shimmer = 0.14f + 0.14f * abs(sin(p * 2.2 + f * 9.0).toFloat())
            spectrum[k] = ((peak + harmonic + shimmer) * amp).coerceIn(0f, 1f)
        }
    }

    companion object {
        private val NOTE_NAMES = arrayOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B")

        fun hzToNoteName(hz: Float): String {
            if (hz < 30f || hz.isNaN()) return "--"
            val midi = (69.0 + 12.0 * (ln(hz / 440.0) / ln(2.0))).toInt()
            val noteIndex = ((midi % 12) + 12) % 12
            val octave = (midi / 12) - 1
            return "${NOTE_NAMES[noteIndex]}$octave"
        }
    }
}
