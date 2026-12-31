package com.example.audio

import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

class WavEnvelopeTest {
    private fun wav16(frames: Int, channels: Int, sample: (Int, Int) -> Short): ByteArray {
        val size = frames * channels * 2
        val out = ByteBuffer.allocate(44 + size).order(ByteOrder.LITTLE_ENDIAN)
        out.put("RIFF".toByteArray()).putInt(36 + size).put("WAVEfmt ".toByteArray())
        out.putInt(16).putShort(1).putShort(channels.toShort()).putInt(44_100)
        out.putInt(44_100 * channels * 2).putShort((channels * 2).toShort()).putShort(16)
        out.put("data".toByteArray()).putInt(size)
        repeat(frames) { frame -> repeat(channels) { channel -> out.putShort(sample(frame, channel)) } }
        return out.array()
    }

    @Test fun scansBeyondFormerFourMegabyteCap() {
        val frames = 1_500_000
        val data = wav16(frames, 2) { frame, _ -> if (frame < frames / 2) 0 else 16_384 }
        val bars = WavEnvelope.extract(ByteArrayInputStream(data), 8)!!
        assertEquals(listOf(0f, 0f, 0f, 0f, 1f, 1f, 1f, 1f), bars)
    }

    @Test fun stereoAntiphaseDoesNotCancelMagnitude() {
        val data = wav16(100, 2) { _, channel -> if (channel == 0) 8192 else -8192 }
        assertTrue(WavEnvelope.extract(ByteArrayInputStream(data), 4)!!.all { it == 1f })
    }

    @Test fun silenceStaysSilent() {
        val data = wav16(100, 1) { _, _ -> 0 }
        assertTrue(WavEnvelope.extract(ByteArrayInputStream(data), 4)!!.all { it == 0f })
    }

    @Test fun truncatedDataIsRejected() {
        val data = wav16(100, 1) { _, _ -> 8192 }
        assertThrows(java.io.EOFException::class.java) {
            WavEnvelope.extract(ByteArrayInputStream(data.copyOf(data.size - 2)), 4)
        }
    }

    @Test fun unsupportedHeaderReturnsNull() {
        assertNull(WavEnvelope.extract(ByteArrayInputStream(ByteArray(44)), 4))
    }
}
