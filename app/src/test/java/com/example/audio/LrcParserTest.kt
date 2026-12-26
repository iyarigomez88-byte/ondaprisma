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

    @Test fun followsClockAndSeekInBothDirections() {
        val lines = LrcParser.parse("[00:05.00]A\n[00:12.00]B\n[00:25.00]C", 30_000L)
        assertEquals(-1, LrcParser.findActiveIndex(lines, 0))
        assertEquals(2, LrcParser.findActiveIndex(lines, 25_000))
        assertEquals(0, LrcParser.findActiveIndex(lines, 6_000))
        assertEquals(0.5f, LrcParser.lineProgress(lines, 0, 8_500, 30_000), 0.001f)
    }

    @Test fun acceptsAlignedSuppliedWordsAndSilence() {
        val lines = LrcParser.validateAlignment("[00:07.12]Hola\n[00:19.30]Adiós", 30_000, listOf("Hola", "Adiós"))
        assertEquals(listOf(7120L, 19300L), lines!!.map { it.timeMs })
    }

    @Test fun rejectsChangedOrMissingWords() {
        assertNull(LrcParser.validateAlignment("[00:01.00]Otro", 10_000, listOf("Hola")))
        assertNull(LrcParser.validateAlignment("[00:01.00]Hola", 10_000, listOf("Hola", "Adiós")))
    }

    @Test fun rejectsInvalidDuplicateAndUnorderedTimes() {
        for (bad in listOf("[00:60.00]A", "[00:10.00]A", "[00:01.00]A\n[00:01.00]B", "[00:05.00]A\n[00:03.00]B", "SIN_ALINEACION", "Hola", "[00:01.00][00:02.00]A")) {
            assertNull(bad, LrcParser.validateAlignment(bad, 10_000, emptyList()))
        }
    }
}
