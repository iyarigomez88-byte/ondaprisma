package com.example.audio

import android.annotation.SuppressLint
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.os.SystemClock
import com.example.model.AudioFrame
import com.example.model.SignalOrigin
import com.example.model.AudioSourceMode
import com.example.model.VisualizerConfig
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import kotlin.math.PI
import kotlin.math.abs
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

    private data class PcmSnapshot(
        val samples: FloatArray = FloatArray(AudioFrame.SAMPLE_COUNT),
        val spectrum: FloatArray = FloatArray(AudioFrame.SPECTRUM_COUNT),
        val rms: Float = 0f,
        val pitch: Float = 0f,
        val timestampMs: Long = 0L,
    )

    @Volatile
    private var micPcm = PcmSnapshot()

    @Volatile
    private var playbackPcm = PcmSnapshot()

    private var playbackGeneration = 0L
    private val playbackWorker = ThreadPoolExecutor(
        1, 1, 0L, TimeUnit.MILLISECONDS, ArrayBlockingQueue<Runnable>(1),
        { task -> Thread(task, "OndaPrisma-playback-dsp").apply { isDaemon = true } },
        ThreadPoolExecutor.DiscardOldestPolicy(),
    )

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
        get() = micPcm.pitch

    val currentMicRms: Float
        get() = micPcm.rms

    private fun snapshot(pcm: FloatArray, pitchHz: Float = 0f): PcmSnapshot {
        val display = FloatArray(AudioFrame.SAMPLE_COUNT) { i ->
            pcm[(i.toLong() * pcm.size / AudioFrame.SAMPLE_COUNT).toInt().coerceAtMost(pcm.lastIndex)]
        }
        return PcmSnapshot(
            samples = display,
            spectrum = SignalDsp.spectrum(pcm, AudioFrame.SPECTRUM_COUNT),
            rms = SignalDsp.rms(pcm),
            pitch = pitchHz,
            timestampMs = SystemClock.elapsedRealtime(),
        )
    }

    /** Visualizer waveform is unsigned 8-bit mono. Do not infer pitch or stereo from a music mix. */
    @Synchronized
    fun feedPlaybackPcm(waveformBytes: ByteArray) {
        if (waveformBytes.isEmpty() || playbackWorker.isShutdown) return
        val generation = playbackGeneration
        val copy = waveformBytes.copyOf()
        playbackWorker.execute {
            val pcm = FloatArray(copy.size) { ((copy[it].toInt() and 0xff) - 128) / 128f }
            val fresh = snapshot(pcm)
            synchronized(this@AudioAnalyzerEngine) {
                if (generation == playbackGeneration) playbackPcm = fresh
            }
        }
    }

    private fun feedSynthShorts(buffer: ShortArray, count: Int, freqHz: Float, owner: AudioTrack) {
        if (count <= 0) return
        val fresh = snapshot(FloatArray(count) { buffer[it] / 32768f }, freqHz)
        synchronized(this@AudioAnalyzerEngine) {
            if (toneRunning && toneTrack === owner) playbackPcm = fresh
        }
    }

    @Synchronized
    fun clearPlaybackPcm() {
        playbackGeneration++
        playbackWorker.queue.clear()
        playbackPcm = PcmSnapshot()
    }

    @SuppressLint("MissingPermission")
    @Synchronized
    fun startMic() {
        if (micRunning) return
        val minBuf = AudioRecord.getMinBufferSize(
            sampleRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT,
        )
        if (minBuf <= 0) return

        val record = try {
            AudioRecord(MediaRecorder.AudioSource.MIC, sampleRate, AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT, minBuf.coerceAtLeast(8192))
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
            val readBuf = ShortArray(2048)
            try {
                record.startRecording()
                var offset = 0
                while (micRunning && audioRecord === record) {
                    val read = record.read(readBuf, offset, readBuf.size - offset)
                    if (read <= 0) break
                    offset += read
                    if (offset < readBuf.size) continue
                    val pcm = FloatArray(readBuf.size) { readBuf[it] / 32768f }
                    val fresh = snapshot(pcm, SignalDsp.monophonicPitch(pcm, sampleRate))
                    synchronized(this@AudioAnalyzerEngine) {
                        if (audioRecord === record && micRunning) micPcm = fresh
                    }
                    offset = 0
                }
            } catch (_: Exception) {
                // Permission may be revoked while recording.
            } finally {
                synchronized(this@AudioAnalyzerEngine) {
                    if (audioRecord === record) {
                        audioRecord = null
                        micThread = null
                        micRunning = false
                        micPcm = PcmSnapshot()
                    }
                }
                try { record.stop() } catch (_: Exception) {}
                try { record.release() } catch (_: Exception) {}
            }
        }.apply {
            name = "OndaPrisma-mic-dsp"
            isDaemon = true
            start()
        }
    }

    @Synchronized
    fun stopMic() {
        val record = audioRecord
        micRunning = false
        audioRecord = null
        micThread = null
        micPcm = PcmSnapshot()
        // Unblock read(); its owning worker releases the resource in finally.
        try { record?.stop() } catch (_: Exception) {}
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

    @Synchronized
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
                while (toneRunning && toneTrack === track) {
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
                    if (mode == SynthToneMode.DEMO_CHORD && toneTrack === track && toneRunning) {
                        feedSynthShorts(outBuf, outBuf.size, currentSynthFreq, track)
                    }
                }
            } catch (_: Exception) {
            } finally {
                synchronized(this@AudioAnalyzerEngine) {
                    if (toneTrack === track) {
                        toneTrack = null
                        toneThread = null
                        toneRunning = false
                    }
                }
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

    @Synchronized
    fun stopTone() {
        val track = toneTrack
        toneRunning = false
        toneTrack = null
        toneThread = null
        try { track?.pause() } catch (_: Exception) {}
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
        var measuredRms = 0f
        var origin = SignalOrigin.IDLE
        val mic = micPcm
        val playback = playbackPcm
        val now = SystemClock.elapsedRealtime()

        when {
            config.audioSource == AudioSourceMode.MICROPHONE -> {
                if (micRunning && mic.timestampMs > 0L && now - mic.timestampMs < 500L) {
                    origin = SignalOrigin.MIC_MONO
                    measuredRms = mic.rms
                    phase += dt * (2.2f + config.sweepSpeed * 5.2f)
                    val src = mic.samples
                    val gain = (if (config.smartGain) gainAuto else 1f) * config.reactivity * 1.6f
                    for (i in samples.indices) {
                        samples[i] = (src[i] * gain).coerceIn(-1f, 1f)
                    }
                    val sp = mic.spectrum
                    for (i in spectrum.indices) {
                        spectrum[i] = (sp[i] * gain * 1.4f).coerceIn(0f, 1f)
                    }
                    rawRms = (mic.rms * gain).coerceIn(0f, 1f)
                    pitchHz = mic.pitch.coerceAtLeast(0f)
                }
            }

            config.audioSource == AudioSourceMode.PLAYER -> {
                if (playerPlaying) {
                    val hasFreshLivePcm = playback.timestampMs > 0L && now - playback.timestampMs < 500L
                    if (hasFreshLivePcm) {
                        origin = if (isDemoTrack) SignalOrigin.SYNTHETIC else SignalOrigin.PLAYER_MONO
                        measuredRms = playback.rms
                        // Exact same raw PCM + FFT reactive pipeline as the live microphone!
                        phase += dt * (2.2f + config.sweepSpeed * 5.2f)
                        val src = playback.samples
                        val gain = (if (config.smartGain) gainAuto else 1f) * config.reactivity * 1.65f
                        for (i in samples.indices) {
                            samples[i] = (src[i] * gain).coerceIn(-1f, 1f)
                        }
                        val sp = playback.spectrum
                        for (i in spectrum.indices) {
                            spectrum[i] = (sp[i] * gain * 1.45f).coerceIn(0f, 1f)
                        }
                        rawRms = (playback.rms * gain).coerceIn(0f, 1f)
                        pitchHz = playback.pitch.coerceAtLeast(0f)
                    } else {
                        // No trustworthy PCM available: decorative animation only.
                        origin = if (isDemoTrack) SignalOrigin.SYNTHETIC else SignalOrigin.ESTIMATED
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
                        pitchHz = if (isDemoTrack) synthFreq else 0f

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
                        SignalDsp.spectrum(samples, spectrum.size).copyInto(spectrum)
                        rawRms = totalAmp * 0.78f
                    }
                }
            }

            config.audioSource == AudioSourceMode.SWEEP -> {
                if (config.audibleTone) {
                    origin = SignalOrigin.SYNTHETIC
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
                    origin = SignalOrigin.SYNTHETIC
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
                    origin = SignalOrigin.SYNTHETIC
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

        for (b in bands.indices) {
            val start = b * spectrum.size / bands.size
            val end = (b + 1) * spectrum.size / bands.size
            var sum = 0f
            for (k in start until end) sum += spectrum[k]
            bands[b] = (sum / (end - start).coerceAtLeast(1)).coerceIn(0f, 1f)
        }

        val energyDelta = (rawRms - lastEnergy).coerceAtLeast(0f)
        lastEnergy = rawRms
        val isBeat = energyDelta > 0.09f || (playerPlaying && rawRms > 0.68f && beatSmooth < 0.4f)
        beatSmooth = max(beatSmooth * 0.88f, if (isBeat) 1f else rawRms * 0.85f)

        // Physical measurements use pre-visual-gain PCM. Duplicate mono, never fabricate L/R.
        val peakDb = SignalDsp.rmsDbfs(measuredRms)
        val level = if (origin == SignalOrigin.MIC_MONO || origin == SignalOrigin.PLAYER_MONO) measuredRms
            else rawRms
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
            stereoLeft = level,
            stereoRight = level,
            isMicActive = micRunning,
            timestampMs = timestampMs,
            signalOrigin = origin,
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
        playbackWorker.shutdownNow()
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
        fun hzToNoteName(hz: Float): String = SignalDsp.noteName(hz)
    }
}
