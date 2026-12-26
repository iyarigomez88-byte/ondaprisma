package com.example.audio

import com.example.model.AudioTrackItem
import com.example.model.LyricLine
import com.example.model.TrackSourceType
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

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
        return "%02d:%02d.%02d".format(minutes, seconds, centis)
    }

    fun formatClock(timeMs: Long): String {
        val clamped = timeMs.coerceAtLeast(0L)
        val totalSeconds = clamped / 1_000L
        val minutes = totalSeconds / 60L
        val seconds = totalSeconds % 60L
        return "%02d:%02d".format(minutes, seconds)
    }

    fun findActiveIndex(lines: List<LyricLine>, positionMs: Long): Int {
        if (lines.isEmpty()) return -1
        var active = -1
        for (i in lines.indices) {
            if (lines[i].timeMs <= positionMs) {
                active = i
            } else {
                break
            }
        }
        return active
    }

    fun lineProgress(lines: List<LyricLine>, index: Int, positionMs: Long, totalDurationMs: Long): Float {
        if (index !in lines.indices) return 0f
        val start = lines[index].timeMs
        val end = if (index + 1 < lines.size) {
            lines[index + 1].timeMs
        } else {
            totalDurationMs.coerceAtLeast(start + 4_000L)
        }
        if (positionMs < start) return 0f
        if (end <= start) return 1f
        return ((positionMs - start).toFloat() / (end - start).toFloat()).coerceIn(0f, 1f)
    }

    const val DEMO_TRACK_ID = "demo_rainbow_pulse"

    val DEMO_RAW_LRC: String = """
        [00:00.00]♪ Sube el volumen y siente el color ♪
        [00:04.20]Una onda pura cruza la oscuridad
        [00:08.50]Cada frecuencia brilla como cristal
        [00:12.80]Rojo, naranja, oro y verde neón
        [00:17.10]Latidos suaves que marcan el compás
        [00:21.40]Canta con fuerza, abre tu propia voz
        [00:25.70]La luz arcoíris sigue tu corazón
        [00:30.00]Círculo, estrella, espiral o ADN
        [00:34.30]Todo vibra en ritmo dentro de tu piel
        [00:38.60]Sube más alto hasta tocar el azul
        [00:42.90]Deja la estela brillando en violeta
        [00:47.20]Carga tu archivo en MP3 o en WAV
        [00:51.50]Y que la noche se vuelva un festival
        [00:55.80]♪ Final armónico — OndaPrisma ♪
    """.trimIndent()

    fun createDemoTrack(): AudioTrackItem {
        val durationMs = 60_000L
        val waveform = List(96) { i ->
            val t = i / 95f
            val env = sin(t * PI).toFloat().coerceAtLeast(0.18f)
            val pulse = 0.42f + 0.36f * abs(sin(t * PI * 12f).toFloat())
            val detail = 0.14f * sin(t * PI * 27f).toFloat()
            (env * pulse + detail).coerceIn(0.16f, 0.98f)
        }
        return AudioTrackItem(
            id = DEMO_TRACK_ID,
            title = "Pulso Arcoíris (Demo Karaoke)",
            artist = "OndaPrisma Sintetizador",
            format = "SENO",
            durationMs = durationMs,
            uriString = null,
            sourceType = TrackSourceType.DEMO_SYNTH,
            waveform = waveform,
            lyrics = parse(DEMO_RAW_LRC, durationMs),
            rawLrc = DEMO_RAW_LRC,
        )
    }
}
