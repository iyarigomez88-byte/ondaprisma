package com.example.audio

import org.junit.Assert.*
import org.junit.Test

class LrcParserTest {
    @Test fun respectsOffsetsAndMultipleTags() {
        val lines = LrcParser.parse("[00:01.20][00:03.5]A\n[offset:+200]", 10_000L)
        assertEquals(listOf(1400L, 3700L), lines.map { it.timeMs })
        assertEquals(-1, LrcParser.findActiveIndex(lines, 1399L))
        assertEquals(0, LrcParser.findActiveIndex(lines, 1400L))
    }

    @Test fun plainTextTimesFitShortTracks() {
        val lines = LrcParser.parse("A\nB\nC", 2000L)
        assertTrue(lines.all { it.timeMs in 0L..2000L && !it.isTimestamped })
    }
}
