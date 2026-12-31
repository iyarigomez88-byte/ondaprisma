package com.example.audio

import com.example.model.LyricLine
import java.util.Locale

object LrcParser {
    private val TIMESTAMP_REGEX = Regex("""\[(\d{1,2}):(\d{2})(?:[.:](\d{1,3}))?]""")

    fun stripCodeFences(raw: String): String {
        val normalized = raw.replace("\r\n", "\n").replace("\r", "\n").trim()
        val fenceRegex = Regex("""^```[a-zA-Z0-9_-]*\n?|\n?```$""")
        return normalized
            .replace(fenceRegex, "")
            .lines()
            .filterNot { it.trim().startsWith("```") }
            .joinToString("\n")
            .trim()
    }

    fun parse(raw: String, fallbackDurationMs: Long = 180_000L): List<LyricLine> {
        val cleaned = stripCodeFences(raw)
        if (cleaned.isBlank()) return emptyList()

        val offsetMs = Regex("""(?im)^\[offset:([+-]?\d+)]$""").find(cleaned)
            ?.groupValues?.get(1)?.toLongOrNull()?.coerceIn(-600_000L, 600_000L) ?: 0L
        val timedLines = mutableListOf<LyricLine>()
        val untimedLines = mutableListOf<String>()

        for (rawLine in cleaned.lines()) {
            val trimmed = rawLine.trim()
            if (trimmed.isEmpty()) continue
            // Skip metadata headers like [ar:...], [ti:...], [al:...], [by:...]
            if (trimmed.matches(Regex("""^\[(ar|ti|al|by|offset|re|ve|length):.*]$""", RegexOption.IGNORE_CASE))) {
                continue
            }
            val matches = TIMESTAMP_REGEX.findAll(trimmed).toList()
            if (matches.isNotEmpty()) {
                val lyricText = trimmed.replace(TIMESTAMP_REGEX, "").trim()
                if (lyricText.isNotEmpty()) {
                    for (match in matches) {
                        val minutes = match.groupValues[1].toLongOrNull() ?: 0L
                        val seconds = match.groupValues[2].toLongOrNull() ?: 0L
                        val fracRaw = match.groupValues[3]
                        val millis = when (fracRaw.length) {
                            0 -> 0L
                            1 -> (fracRaw.toLongOrNull() ?: 0L) * 100L
                            2 -> (fracRaw.toLongOrNull() ?: 0L) * 10L
                            else -> fracRaw.take(3).toLongOrNull() ?: 0L
                        }
                        if (seconds !in 0L..59L) continue
                        val rawTimeMs = (minutes * 60_000L) + (seconds * 1_000L) + millis + offsetMs
                        val safeTimeMs = if (fallbackDurationMs > 0L) {
                            rawTimeMs.coerceIn(0L, fallbackDurationMs)
                        } else {
                            rawTimeMs.coerceAtLeast(0L)
                        }
                        timedLines.add(LyricLine(timeMs = safeTimeMs, text = lyricText, isTimestamped = true))
                    }
                }
            } else {
                untimedLines.add(trimmed)
            }
        }

        if (timedLines.isNotEmpty()) {
            return timedLines.sortedBy { it.timeMs }
        }

        // Convert plain text lyrics into evenly spaced karaoke lines based on track duration
        val safeDuration = fallbackDurationMs.takeIf { it > 0L } ?: 180_000L
        val leadInMs = (safeDuration * 0.04f).toLong().coerceAtMost(4_000L)
        val usableMs = (safeDuration - leadInMs * 2L).coerceAtLeast(1L)
        val step = usableMs / untimedLines.size.coerceAtLeast(1)
        return untimedLines.mapIndexed { index, text ->
            LyricLine(
                timeMs = leadInMs + index * step,
                text = text,
                isTimestamped = false,
            )
        }
    }

    fun formatToLrc(lines: List<LyricLine>): String {
        return lines.joinToString("\n") { line ->
            "[${formatTimestamp(line.timeMs)}]${line.text}"
        }
    }

    fun formatTimestamp(timeMs: Long): String {
        val clamped = timeMs.coerceAtLeast(0L)
        val minutes = clamped / 60_000L
        val seconds = (clamped % 60_000L) / 1_000L
        val centis = (clamped % 1_000L) / 10L
        return String.format(Locale.ROOT, "%02d:%02d.%02d", minutes, seconds, centis)
    }

    fun formatClock(timeMs: Long): String {
        val clamped = timeMs.coerceAtLeast(0L)
        val totalSeconds = clamped / 1_000L
        val minutes = totalSeconds / 60L
        val seconds = totalSeconds % 60L
        return String.format(Locale.ROOT, "%02d:%02d", minutes, seconds)
    }

    fun findActiveIndex(lines: List<LyricLine>, positionMs: Long): Int {
        if (lines.isEmpty()) return -1
        var low = 0
        var high = lines.lastIndex
        while (low <= high) {
            val mid = low + (high - low) / 2
            if (lines[mid].timeMs <= positionMs) low = mid + 1 else high = mid - 1
        }
        return high
    }

    fun lineProgress(lines: List<LyricLine>, index: Int, positionMs: Long, totalDurationMs: Long): Float {
        if (index !in lines.indices) return 0f
        val start = lines[index].timeMs
        val end = if (index + 1 < lines.size) {
            lines[index + 1].timeMs
        } else {
            if (totalDurationMs > start) totalDurationMs else start + 4_000L
        }
        if (positionMs < start) return 0f
        if (end <= start) return 1f
        return ((positionMs - start).toFloat() / (end - start).toFloat()).coerceIn(0f, 1f)
    }

    /**
     * Reject malformed/duplicate/out-of-range AI timestamps, and never replace
     * supplied words with altered or missing lines. Accuracy still needs listening.
     */
    fun validateAlignment(raw: String, durationMs: Long, suppliedLyrics: List<String>): List<LyricLine>? {
        if (durationMs <= 0L) return null
        val clean = stripCodeFences(raw)
        if (clean.isBlank() || clean.length > 100_000) return null
        val result = mutableListOf<LyricLine>()
        for (row in clean.lines().filter { it.isNotBlank() }) {
            val line = row.trim()
            val match = TIMESTAMP_REGEX.find(line) ?: return null
            if (match.range.first != 0 || TIMESTAMP_REGEX.findAll(line).count() != 1) return null
            val parsed = parse(line, 0L).singleOrNull() ?: return null
            if (!parsed.isTimestamped || parsed.timeMs !in 0L until durationMs) return null
            if (result.lastOrNull()?.let { parsed.timeMs <= it.timeMs } == true) return null
            result.add(parsed)
        }
        if (suppliedLyrics.isNotEmpty() && result.map { it.text.trim() } != suppliedLyrics.map { it.trim() }) return null
        return result.takeIf { it.isNotEmpty() }
    }

    const val DEMO_TRACK_ID = "demo_rainbow_pulse"
}
