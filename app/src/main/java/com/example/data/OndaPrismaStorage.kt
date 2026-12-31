package com.example.data

import android.content.Context
import com.example.model.AudioSourceMode
import com.example.model.AudioTrackItem
import com.example.model.BackgroundStyle
import com.example.model.BuiltInPalettes
import com.example.model.SavedPreset
import com.example.model.TrackSourceType
import com.example.model.VisualizerConfig
import com.example.model.VuColorMode
import com.example.model.VuLayout
import com.example.model.WaveShape
import com.example.audio.LrcParser
import org.json.JSONArray
import org.json.JSONObject

class OndaPrismaStorage(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun savePresets(presets: List<SavedPreset>) {
        val array = JSONArray()
        presets.forEach { preset ->
            val obj = JSONObject().apply {
                put("id", preset.id)
                put("name", preset.name)
                put("config", configToJson(preset.config))
            }
            array.put(obj)
        }
        prefs.edit().putString(KEY_PRESETS, array.toString()).apply()
    }

    fun loadPresets(): List<SavedPreset> {
        val raw = prefs.getString(KEY_PRESETS, null) ?: return defaultPresets()
        return try {
            val array = JSONArray(raw)
            val list = mutableListOf<SavedPreset>()
            for (i in 0 until array.length()) {
                val obj = array.getJSONObject(i)
                val cfg = jsonToConfig(obj.getJSONObject("config"))
                list.add(
                    SavedPreset(
                        id = obj.getString("id"),
                        name = obj.getString("name"),
                        config = cfg,
                    )
                )
            }
            if (list.isEmpty()) defaultPresets() else list
        } catch (_: Exception) {
            defaultPresets()
        }
    }

    fun saveLastConfig(config: VisualizerConfig) {
        prefs.edit().putString(KEY_LAST_CONFIG, configToJson(config).toString()).apply()
    }

    fun loadLastConfig(): VisualizerConfig {
        val raw = prefs.getString(KEY_LAST_CONFIG, null)
            ?: return VisualizerConfig(audioSource = AudioSourceMode.PLAYER)
        return try {
            jsonToConfig(JSONObject(raw))
        } catch (_: Exception) {
            VisualizerConfig(audioSource = AudioSourceMode.PLAYER)
        }
    }

    fun saveLocalTracks(tracks: List<AudioTrackItem>) {
        val array = JSONArray()
        tracks.filter { it.sourceType == TrackSourceType.LOCAL_FILE && !it.uriString.isNullOrBlank() }
            .forEach { track ->
                val wf = JSONArray()
                track.waveform.forEach { wf.put(it.toDouble()) }
                val obj = JSONObject().apply {
                    put("id", track.id)
                    put("title", track.title)
                    put("artist", track.artist)
                    put("format", track.format)
                    put("durationMs", track.durationMs)
                    put("uriString", track.uriString)
                    put("rawLrc", track.rawLrc)
                    put("waveform", wf)
                    put("waveformEstimated", track.waveformEstimated)
                    put("lyricsEstimated", track.lyricsEstimated)
                }
                array.put(obj)
            }
        prefs.edit().putString(KEY_LOCAL_TRACKS, array.toString()).apply()
    }

    fun loadLocalTracks(): List<AudioTrackItem> {
        val raw = prefs.getString(KEY_LOCAL_TRACKS, null) ?: return emptyList()
        return try {
            val array = JSONArray(raw)
            val list = mutableListOf<AudioTrackItem>()
            for (i in 0 until array.length()) {
                val obj = array.getJSONObject(i)
                val uri = obj.optString("uriString").takeIf { it.isNotBlank() } ?: continue
                // Only load strictly local URIs (content:// or file://)
                val lower = uri.lowercase()
                if (!lower.startsWith("content://") && !lower.startsWith("file://")) continue

                val id = obj.optString("id").takeIf { it.isNotBlank() } ?: continue
                val durationMs = obj.optLong("durationMs", 1_000L).coerceAtLeast(1_000L)
                val rawLrc = loadLyricsForTrack(id) ?: obj.optString("rawLrc", "")
                val wfArray = obj.optJSONArray("waveform")
                val waveform = if (wfArray != null) {
                    List(wfArray.length()) { idx ->
                        wfArray.optDouble(idx, 0.35).toFloat().coerceIn(0f, 1f)
                    }
                } else {
                    emptyList()
                }
                list.add(
                    AudioTrackItem(
                        id = id,
                        title = obj.optString("title", "Audio local"),
                        artist = obj.optString("artist", "Archivo local"),
                        format = obj.optString("format", "AUDIO"),
                        durationMs = durationMs,
                        uriString = uri,
                        sourceType = TrackSourceType.LOCAL_FILE,
                        waveform = waveform,
                        waveformEstimated = obj.optBoolean("waveformEstimated", true),
                        lyricsEstimated = loadLyricsEstimated(id),
                        lyrics = LrcParser.parse(rawLrc, durationMs),
                        rawLrc = rawLrc,
                    )
                )
            }
            list
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun saveLyricsForTrack(trackId: String, rawLrc: String, estimated: Boolean = false) {
        prefs.edit().putString("$KEY_LYRICS_PREFIX$trackId", rawLrc)
            .putBoolean("lyrics_estimated_$trackId", estimated).apply()
    }

    // Older versions generated approximate lyrics silently; unknown provenance stays marked.
    fun loadLyricsEstimated(trackId: String): Boolean =
        prefs.getBoolean("lyrics_estimated_$trackId", true)

    fun loadLyricsForTrack(trackId: String): String? {
        return prefs.getString("$KEY_LYRICS_PREFIX$trackId", null)?.takeIf { it.isNotBlank() }
    }

    private fun configToJson(c: VisualizerConfig): JSONObject = JSONObject().apply {
        put("shape", c.shape.name)
        put("paletteId", c.paletteId)
        put("customLowColor", c.customLowColor)
        put("customMidColor", c.customMidColor)
        put("customHighColor", c.customHighColor)
        put("audioSource", c.audioSource.name)
        put("sineFrequencyHz", c.sineFrequencyHz.toDouble())
        put("sineAmplitude", c.sineAmplitude.toDouble())
        put("harmonics", c.harmonics.toDouble())
        put("sweepSpeed", c.sweepSpeed.toDouble())
        put("trailLength", c.trailLength.toDouble())
        put("glowIntensity", c.glowIntensity.toDouble())
        put("lineThickness", c.lineThickness.toDouble())
        put("reactivity", c.reactivity.toDouble())
        put("smartGain", c.smartGain)
        put("beatPulse", c.beatPulse)
        put("rotationSpeed", c.rotationSpeed.toDouble())
        put("mirrorWave", c.mirrorWave)
        put("vuEnabled", c.vuEnabled)
        put("vuLayout", c.vuLayout.name)
        put("vuColorMode", c.vuColorMode.name)
        put("vuSegments", c.vuSegments)
        put("vuGapDp", c.vuGapDp.toDouble())
        put("vuPeakHold", c.vuPeakHold)
        put("vuPeakDecay", c.vuPeakDecay.toDouble())
        put("vuGlow", c.vuGlow.toDouble())
        put("backgroundStyle", c.backgroundStyle.name)
        put("showHud", c.showHud)
    }

    private fun jsonToConfig(o: JSONObject): VisualizerConfig = VisualizerConfig(
        shape = runCatching { WaveShape.valueOf(o.optString("shape")) }.getOrDefault(WaveShape.LINE),
        paletteId = o.optString("paletteId", BuiltInPalettes.RAINBOW.id),
        customLowColor = o.optInt("customLowColor", 0xFF7B2FF7.toInt()),
        customMidColor = o.optInt("customMidColor", 0xFF00E676.toInt()),
        customHighColor = o.optInt("customHighColor", 0xFFFFD600.toInt()),
        audioSource = runCatching { AudioSourceMode.valueOf(o.optString("audioSource")) }.getOrDefault(AudioSourceMode.PLAYER),
        sineFrequencyHz = o.optDouble("sineFrequencyHz", 260.0).toFloat(),
        sineAmplitude = o.optDouble("sineAmplitude", 0.72).toFloat(),
        harmonics = o.optDouble("harmonics", 0.35).toFloat(),
        sweepSpeed = o.optDouble("sweepSpeed", 0.45).toFloat(),
        trailLength = o.optDouble("trailLength", 0.68).toFloat(),
        glowIntensity = o.optDouble("glowIntensity", 0.85).toFloat(),
        lineThickness = o.optDouble("lineThickness", 3.2).toFloat(),
        reactivity = o.optDouble("reactivity", 1.25).toFloat(),
        smartGain = o.optBoolean("smartGain", true),
        beatPulse = o.optBoolean("beatPulse", true),
        rotationSpeed = o.optDouble("rotationSpeed", 0.22).toFloat(),
        mirrorWave = o.optBoolean("mirrorWave", false),
        vuEnabled = o.optBoolean("vuEnabled", true),
        vuLayout = runCatching { VuLayout.valueOf(o.optString("vuLayout")) }.getOrDefault(VuLayout.SIDE_RAILS),
        vuColorMode = runCatching { VuColorMode.valueOf(o.optString("vuColorMode")) }.getOrDefault(VuColorMode.FOLLOW_PALETTE),
        vuSegments = o.optInt("vuSegments", 18),
        vuGapDp = o.optDouble("vuGapDp", 3.0).toFloat(),
        vuPeakHold = o.optBoolean("vuPeakHold", true),
        vuPeakDecay = o.optDouble("vuPeakDecay", 0.42).toFloat(),
        vuGlow = o.optDouble("vuGlow", 0.80).toFloat(),
        backgroundStyle = runCatching { BackgroundStyle.valueOf(o.optString("backgroundStyle")) }.getOrDefault(BackgroundStyle.NEBULA),
        showHud = o.optBoolean("showHud", true),
    )

    private fun defaultPresets(): List<SavedPreset> = listOf(
        SavedPreset(
            id = "preset_rainbow_line",
            name = "Rainbow Puro",
            config = VisualizerConfig(
                shape = WaveShape.LINE,
                paletteId = BuiltInPalettes.RAINBOW.id,
                mirrorWave = true,
                vuLayout = VuLayout.SIDE_RAILS,
                backgroundStyle = BackgroundStyle.NEBULA,
            ),
        ),
        SavedPreset(
            id = "preset_eva01",
            name = "EVA-01 Rejilla",
            config = VisualizerConfig(
                shape = WaveShape.HEXAGON,
                paletteId = BuiltInPalettes.EVA_01.id,
                vuLayout = VuLayout.CIRCULAR_RING,
                vuColorMode = VuColorMode.FOLLOW_PALETTE,
                backgroundStyle = BackgroundStyle.EVA_GRID,
            ),
        ),
        SavedPreset(
            id = "preset_rasta",
            name = "Roots Rastafari",
            config = VisualizerConfig(
                shape = WaveShape.CIRCLE,
                paletteId = BuiltInPalettes.RASTAFARI.id,
                vuLayout = VuLayout.BOTTOM_BARS,
                vuColorMode = VuColorMode.CLASSIC_DB,
                backgroundStyle = BackgroundStyle.RADAR_RINGS,
            ),
        ),
    )

    companion object {
        private const val PREFS_NAME = "ondaprisma_studio_prefs"
        private const val KEY_PRESETS = "saved_presets_json"
        private const val KEY_LAST_CONFIG = "last_visualizer_config_json"
        private const val KEY_LOCAL_TRACKS = "local_tracks_json"
        private const val KEY_LYRICS_PREFIX = "track_lyrics_"
    }
}
