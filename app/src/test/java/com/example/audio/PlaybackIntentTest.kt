package com.example.audio

import org.junit.Assert.*
import org.junit.Test

class PlaybackIntentTest {
    @Test fun pauseDuringPrepareDoesNotStartOnReady() {
        val intent = PlaybackIntent()
        intent.request(0, true)
        intent.pause()
        assertFalse(intent.wantsPlayback)
        intent.play()
        assertTrue(intent.wantsPlayback)
    }

    @Test fun latestSeekWinsDuringPrepare() {
        val intent = PlaybackIntent()
        intent.request(1000, false)
        intent.seek(15_000)
        assertEquals(15_000L, intent.positionMs)
        assertFalse(intent.wantsPlayback)
    }

    @Test fun releaseClearsPendingTransport() {
        val intent = PlaybackIntent()
        intent.request(100, true)
        intent.reset()
        assertEquals(0L, intent.positionMs)
        assertFalse(intent.wantsPlayback)
    }
}
