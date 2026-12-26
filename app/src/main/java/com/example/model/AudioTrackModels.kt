package com.example.model

enum class TrackSourceType {
    DEMO_SYNTH,
    LOCAL_FILE,
}

data class LyricLine(
    val timeMs: Long,
    val text: String,
    val isTimestamped: Boolean = true,
)

data class AudioTrackItem(
    val id: String,
    val title: String,
    val artist: String,
    val format: String,
    val durationMs: Long,
    val uriString: String? = null,
    val sourceType: TrackSourceType = TrackSourceType.LOCAL_FILE,
    val waveform: List<Float> = emptyList(),
    val lyrics: List<LyricLine> = emptyList(),
    val rawLrc: String = "",
    val waveformEstimated: Boolean = true,
    val lyricsEstimated: Boolean = false,
)

