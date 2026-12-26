package com.example.audio

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

class SignalDspTest {
    private fun tone(hz: Float, rate: Int = 22_050, n: Int = 2048, amplitude: Float = 0.8f) =
        FloatArray(n) { (amplitude * sin(2.0 * PI * hz * it / rate)).toFloat() }

    @Test fun silenceHasNoPitchOrSpectrum() {
        val silence = FloatArray(2048)
        assertEquals(0f, SignalDsp.rms(silence), 0f)
        assertEquals(0f, SignalDsp.monophonicPitch(silence, 22_050), 0f)
        assertTrue(SignalDsp.spectrum(silence, 64).all { it == 0f })
    }

    @Test fun dcIsNotAPitch() {
        assertEquals(0f, SignalDsp.monophonicPitch(FloatArray(2048) { 0.4f }, 22_050), 0f)
    }

    @Test fun recoversMonophonicTonesAcrossVoiceRange() {
        for (hz in listOf(82.41f, 110f, 220f, 440f, 880f)) {
            assertEquals(hz, SignalDsp.monophonicPitch(tone(hz), 22_050), hz * 0.015f)
        }
    }

    @Test fun fftPeakAndHannNormalizationAreAccurate() {
        val n = 1024
        val bin = 80
        val rate = 48_000
        val bins = 64
        val spectrum = SignalDsp.spectrum(tone(bin * rate.toFloat() / n, rate, n, 0.5f), bins)
        val peakIndex = spectrum.indices.maxByOrNull { spectrum[it] }!!
        assertEquals((bin - 1) * bins / (n / 2), peakIndex)
        assertEquals(0.5f, spectrum[peakIndex], 0.01f)
    }

    @Test fun noteNameUsesNearestSemitoneAndRmsUsesDbfs() {
        assertEquals("A4", SignalDsp.noteName(439f))
        assertEquals("--", SignalDsp.noteName(Float.NaN))
        assertEquals(-6.0206f, SignalDsp.rmsDbfs(0.5f), 0.01f)
    }
}
