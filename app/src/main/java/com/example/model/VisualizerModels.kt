package com.example.model

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import com.example.ui.theme.EvaBlack
import com.example.ui.theme.EvaGreen
import com.example.ui.theme.EvaPurple
import com.example.ui.theme.PrismaCyan
import com.example.ui.theme.PrismaGold
import com.example.ui.theme.PrismaLime
import com.example.ui.theme.PrismaMagenta
import com.example.ui.theme.PrismaViolet
import com.example.ui.theme.RastaGreen
import com.example.ui.theme.RastaRed
import com.example.ui.theme.RastaYellow

enum class WaveShape(val label: String) {
    LINE("Línea"),
    CIRCLE("Círculo"),
    SQUARE("Cuadrado"),
    RECTANGLE("Rectángulo"),
    STAR("Estrella"),
    SPIRAL("Espiral"),
    HEXAGON("Hexágono"),
    HEART("Corazón"),
    INFINITY("Infinito"),
    HELIX("ADN"),
}

enum class AudioSourceMode(val label: String) {
    PLAYER("Audio"),
    SINE("Seno"),
    SWEEP("Barrido"),
    HARMONY("Acorde"),
    MICROPHONE("Mic"),
}

enum class AppTab(val label: String) {
    PLAYER("Reproductor"),
    STAGE("Escenario"),
    KARAOKE("Karaoke"),
}

enum class LoopMode(val label: String) {
    OFF("Sin repetir"),
    ALL("Repetir lista"),
    ONE("Repetir una"),
}

enum class TrackSourceType {
    DEMO_SYNTH,
    LOCAL_FILE,
}

@Immutable
data class LyricLine(
    val timeMs: Long,
    val text: String,
    val isTimestamped: Boolean = true,
)

@Immutable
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

@Immutable
data class LyricsAiBannerState(
    val showNotice: Boolean = false,
    val isGenerating: Boolean = false,
    val isError: Boolean = false,
    val message: String = "",
)

enum class VuLayout(val label: String) {
    SIDE_RAILS("Laterales"),
    BOTTOM_BARS("Matriz"),
    DUAL_MIRROR("Espejo"),
    CIRCULAR_RING("Anillo"),
    HORIZONTAL("Rack H"),
}

enum class VuColorMode(val label: String) {
    FOLLOW_PALETTE("Paleta"),
    CLASSIC_DB("Clásico dB"),
    FREQUENCY_SPECTRUM("Espectro"),
}

enum class BackgroundStyle(val label: String) {
    OBSIDIAN("Obsidiana"),
    EVA_GRID("Rejilla"),
    RADAR_RINGS("Radar"),
    NEBULA("Nebulosa"),
}

@Immutable
data class VisualizerPalette(
    val id: String,
    val name: String,
    val tag: String,
    val colors: List<Color>,
    val backgroundBase: Color,
    val backgroundGlow: Color,
    val primaryAccent: Color,
    val secondaryAccent: Color,
    val tertiaryAccent: Color,
    val isCustom: Boolean = false,
) {
    fun sample(t: Float): Color {
        if (colors.isEmpty()) return Color.White
        if (colors.size == 1) return colors[0]
        val clamped = t.coerceIn(0f, 1f)
        val scaled = clamped * (colors.size - 1)
        val idx = scaled.toInt().coerceIn(0, colors.size - 2)
        val frac = scaled - idx
        return lerp(colors[idx], colors[idx + 1], frac)
    }
}

object BuiltInPalettes {
    val RAINBOW = VisualizerPalette(
        id = "rainbow",
        name = "Rainbow",
        tag = "Espectro",
        colors = listOf(
            Color(0xFFFF1E56),
            Color(0xFFFF8F00),
            Color(0xFFFFEE00),
            Color(0xFF00E676),
            Color(0xFF00E5FF),
            Color(0xFF536DFE),
            Color(0xFFD500F9),
        ),
        backgroundBase = Color(0xFF05060C),
        backgroundGlow = Color(0xFF141834),
        primaryAccent = PrismaCyan,
        secondaryAccent = PrismaMagenta,
        tertiaryAccent = PrismaLime,
    )

    val RASTAFARI = VisualizerPalette(
        id = "rastafari",
        name = "Rastafari",
        tag = "Roots",
        colors = listOf(
            RastaRed,
            Color(0xFFFF6D00),
            RastaYellow,
            Color(0xFFAEEA00),
            RastaGreen,
        ),
        backgroundBase = Color(0xFF090805),
        backgroundGlow = Color(0xFF1E1A0B),
        primaryAccent = RastaYellow,
        secondaryAccent = RastaGreen,
        tertiaryAccent = RastaRed,
    )

    val EVA_01 = VisualizerPalette(
        id = "eva01",
        name = "EVA-01",
        tag = "Mecha",
        colors = listOf(
            EvaPurple,
            Color(0xFF9C27B0),
            Color(0xFF21132E),
            EvaGreen,
            Color(0xFFB9FF66),
        ),
        backgroundBase = EvaBlack,
        backgroundGlow = Color(0xFF1E0F33),
        primaryAccent = EvaGreen,
        secondaryAccent = EvaPurple,
        tertiaryAccent = Color(0xFFFF6D00),
    )

    val CYBERPUNK = VisualizerPalette(
        id = "cyberpunk",
        name = "Cyberpunk",
        tag = "Neón",
        colors = listOf(
            Color(0xFFFF00C8),
            Color(0xFF7B2FF7),
            Color(0xFF00F0FF),
            Color(0xFFFFE600),
        ),
        backgroundBase = Color(0xFF070512),
        backgroundGlow = Color(0xFF230E3A),
        primaryAccent = Color(0xFF00F0FF),
        secondaryAccent = Color(0xFFFF00C8),
        tertiaryAccent = Color(0xFFFFE600),
    )

    val SOLAR = VisualizerPalette(
        id = "solar",
        name = "Solar",
        tag = "Fuego",
        colors = listOf(
            Color(0xFFB71C1C),
            Color(0xFFFF1744),
            Color(0xFFFF6D00),
            PrismaGold,
            Color(0xFFFFF59D),
        ),
        backgroundBase = Color(0xFF0C0505),
        backgroundGlow = Color(0xFF2B110A),
        primaryAccent = Color(0xFFFF9100),
        secondaryAccent = Color(0xFFFF1744),
        tertiaryAccent = PrismaGold,
    )

    val OCEAN = VisualizerPalette(
        id = "ocean",
        name = "Océano",
        tag = "Profundo",
        colors = listOf(
            Color(0xFF1A237E),
            Color(0xFF0091EA),
            Color(0xFF00E5FF),
            Color(0xFF64FFDA),
        ),
        backgroundBase = Color(0xFF030912),
        backgroundGlow = Color(0xFF08233C),
        primaryAccent = Color(0xFF00E5FF),
        secondaryAccent = Color(0xFF64FFDA),
        tertiaryAccent = Color(0xFF448AFF),
    )

    val MATRIX = VisualizerPalette(
        id = "matrix",
        name = "Matrix",
        tag = "Código",
        colors = listOf(
            Color(0xFF003B18),
            Color(0xFF009E44),
            Color(0xFF00E676),
            Color(0xFFCCFF90),
        ),
        backgroundBase = Color(0xFF020804),
        backgroundGlow = Color(0xFF062614),
        primaryAccent = Color(0xFF00E676),
        secondaryAccent = Color(0xFF69F0AE),
        tertiaryAccent = Color(0xFFCCFF90),
    )

    val SUNSET = VisualizerPalette(
        id = "sunset",
        name = "Atardecer",
        tag = "Synth",
        colors = listOf(
            PrismaViolet,
            Color(0xFFE040FB),
            Color(0xFFFF4081),
            Color(0xFFFF6E40),
            Color(0xFFFFD180),
        ),
        backgroundBase = Color(0xFF0D0511),
        backgroundGlow = Color(0xFF2B102E),
        primaryAccent = Color(0xFFFF6E40),
        secondaryAccent = Color(0xFFFF4081),
        tertiaryAccent = Color(0xFFE040FB),
    )

    val all: List<VisualizerPalette> = listOf(
        RAINBOW,
        RASTAFARI,
        EVA_01,
        CYBERPUNK,
        SOLAR,
        OCEAN,
        MATRIX,
        SUNSET,
    )

    fun resolve(config: VisualizerConfig): VisualizerPalette {
        if (config.paletteId == "custom") {
            val low = Color(config.customLowColor)
            val mid = Color(config.customMidColor)
            val high = Color(config.customHighColor)
            return VisualizerPalette(
                id = "custom",
                name = "Propia",
                tag = "Custom",
                colors = listOf(low, mid, high),
                backgroundBase = Color(0xFF06070D),
                backgroundGlow = mid.copy(alpha = 0.25f),
                primaryAccent = high,
                secondaryAccent = mid,
                tertiaryAccent = low,
                isCustom = true,
            )
        }
        return all.firstOrNull { it.id == config.paletteId } ?: RAINBOW
    }
}

@Immutable
data class VisualizerConfig(
    val shape: WaveShape = WaveShape.LINE,
    val paletteId: String = BuiltInPalettes.RAINBOW.id,
    val customLowColor: Int = 0xFF7B2FF7.toInt(),
    val customMidColor: Int = 0xFF00E676.toInt(),
    val customHighColor: Int = 0xFFFFD600.toInt(),
    val audioSource: AudioSourceMode = AudioSourceMode.SWEEP,
    val audibleTone: Boolean = false,
    val sineFrequencyHz: Float = 260f,
    val sineAmplitude: Float = 0.72f,
    val harmonics: Float = 0.35f,
    val sweepSpeed: Float = 0.45f,
    val trailLength: Float = 0.68f,
    val glowIntensity: Float = 0.85f,
    val lineThickness: Float = 3.2f,
    val reactivity: Float = 1.25f,
    val smartGain: Boolean = true,
    val beatPulse: Boolean = true,
    val rotationSpeed: Float = 0.22f,
    val mirrorWave: Boolean = false,
    val vuEnabled: Boolean = true,
    val vuLayout: VuLayout = VuLayout.SIDE_RAILS,
    val vuColorMode: VuColorMode = VuColorMode.FOLLOW_PALETTE,
    val vuSegments: Int = 18,
    val vuGapDp: Float = 3.0f,
    val vuPeakHold: Boolean = true,
    val vuPeakDecay: Float = 0.42f,
    val vuGlow: Float = 0.80f,
    val backgroundStyle: BackgroundStyle = BackgroundStyle.NEBULA,
    val showHud: Boolean = true,
)

@Immutable
data class SavedPreset(
    val id: String,
    val name: String,
    val config: VisualizerConfig,
)

enum class SignalOrigin(val label: String, val measured: Boolean = false) {
    IDLE("Sin señal"),
    PLAYER_MONO("PCM real • mono", true),
    MIC_MONO("Micrófono • mono", true),
    SYNTHETIC("Sintetizador"),
    ESTIMATED("Animación estimada"),
}

class AudioFrame(
    val samples: FloatArray,
    val spectrum: FloatArray,
    val bandLevels: FloatArray,
    val pitchHz: Float,
    val noteName: String,
    val amplitudeRms: Float,
    val peakDb: Float,
    val beatEnergy: Float,
    val isBeat: Boolean,
    val normalizedFreq: Float,
    val stereoLeft: Float,
    val stereoRight: Float,
    val isMicActive: Boolean,
    val timestampMs: Long,
    val signalOrigin: SignalOrigin = SignalOrigin.IDLE,
) {
    companion object {
        const val SAMPLE_COUNT = 128
        const val SPECTRUM_COUNT = 64
        const val BAND_COUNT = 12

        fun empty(): AudioFrame = AudioFrame(
            samples = FloatArray(SAMPLE_COUNT),
            spectrum = FloatArray(SPECTRUM_COUNT),
            bandLevels = FloatArray(BAND_COUNT),
            pitchHz = 0f,
            noteName = "--",
            amplitudeRms = 0f,
            peakDb = -60f,
            beatEnergy = 0f,
            isBeat = false,
            normalizedFreq = 0f,
            stereoLeft = 0f,
            stereoRight = 0f,
            isMicActive = false,
            timestampMs = 0L,
        )
    }
}
