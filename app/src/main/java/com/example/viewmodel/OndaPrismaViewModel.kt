package com.example.viewmodel

import android.app.Application
import android.net.Uri
import android.os.SystemClock
import android.provider.OpenableColumns
import androidx.compose.runtime.Immutable
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.audio.AudioAnalyzerEngine
import com.example.audio.LrcParser
import com.example.audio.MediaPlayerController
import com.example.audio.WaveformExtractor
import com.example.data.FirebaseLyricsAiRepository
import com.example.data.LyricsAiRepository
import com.example.data.LyricsAiResult
import com.example.data.OndaPrismaStorage
import com.example.model.AppTab
import com.example.model.AudioFrame
import com.example.model.AudioSourceMode
import com.example.model.AudioTrackItem
import com.example.model.BackgroundStyle
import com.example.model.BuiltInPalettes
import com.example.model.LoopMode
import com.example.model.LyricsAiBannerState
import com.example.model.SavedPreset
import com.example.model.TrackSourceType
import com.example.model.VisualizerConfig
import com.example.model.VuColorMode
import com.example.model.VuLayout
import com.example.model.WaveShape
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.UUID

@Immutable
data class StudioUiState(
    val activeTab: AppTab = AppTab.PLAYER,
    val config: VisualizerConfig = VisualizerConfig(audioSource = AudioSourceMode.PLAYER),
    val presets: List<SavedPreset> = emptyList(),
    val tracks: List<AudioTrackItem> = emptyList(),
    val activeTrackId: String = "",
    val isPlaying: Boolean = false,
    val isFrozen: Boolean = false,
    val isFullscreen: Boolean = false,
    val showStudioSheet: Boolean = false,
    val showLyricsEditor: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val volume: Float = 0.85f,
    val playbackSpeed: Float = 1.0f,
    val loopMode: LoopMode = LoopMode.OFF,
    val shuffleEnabled: Boolean = false,
    val karaokeVocalMonitor: Boolean = false,
    val karaokeFontScale: Float = 1.0f,
    val lyricOffsetMs: Long = 0L,
    val isImportingAudio: Boolean = false,
    val statusMessage: String? = null,
    val micPermissionGranted: Boolean = false,
    val lyricsAiBanner: LyricsAiBannerState = LyricsAiBannerState(),
    val audioFrame: AudioFrame = AudioFrame.empty(),
    val micVocalPitchHz: Float = 0f,
    val micVocalNote: String = "--",
    val micVocalLevel: Float = 0f,
) {
    val activeTrack: AudioTrackItem
        get() = tracks.firstOrNull { it.id == activeTrackId } ?: EMPTY_TRACK

    val hasActiveTrack: Boolean get() = activeTrack.uriString != null

    companion object {
        private val EMPTY_TRACK = AudioTrackItem("", "Sin canción", "Carga tu audio local", "", 0L)
    }

    val effectiveLyricPositionMs: Long
        get() = positionMs + lyricOffsetMs

    val activeLyricIndex: Int
        get() = LrcParser.findActiveIndex(activeTrack.lyrics, effectiveLyricPositionMs)

    val activeLyricLine: String
        get() {
            val idx = activeLyricIndex
            return if (idx in activeTrack.lyrics.indices) activeTrack.lyrics[idx].text else ""
        }

    val activeLyricProgress: Float
        get() = LrcParser.lineProgress(
            lines = activeTrack.lyrics,
            index = activeLyricIndex,
            positionMs = effectiveLyricPositionMs,
            totalDurationMs = durationMs,
        )

    val progressFraction: Float
        get() = if (durationMs > 0L) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f
}

class OndaPrismaViewModel(application: Application) : AndroidViewModel(application) {
    private val storage = OndaPrismaStorage(application)
    private val lyricsAiRepository: LyricsAiRepository = FirebaseLyricsAiRepository()
    private val audioEngine = AudioAnalyzerEngine()
    private var activeLyricsJob: Job? = null
    private var renderJob: Job? = null
    private var foreground = true

    private val mediaController = MediaPlayerController(
        context = application,
        onCompletion = { handleTrackCompleted() },
        onError = { msg ->
            audioEngine.clearPlaybackPcm()
            _uiState.update { it.copy(isPlaying = false, statusMessage = msg) }
        },
        onAudioCapture = { wave -> audioEngine.feedPlaybackPcm(wave) },
    )

    private val restoredTracks = storage.loadLocalTracks().filter { it.sourceType == TrackSourceType.LOCAL_FILE && it.uriString != null }
    private val _uiState = MutableStateFlow(
        StudioUiState(
            config = storage.loadLastConfig().copy(audioSource = AudioSourceMode.PLAYER),
            presets = storage.loadPresets(),
            tracks = restoredTracks,
            activeTrackId = restoredTracks.firstOrNull()?.id.orEmpty(),
            durationMs = restoredTracks.firstOrNull()?.durationMs ?: 0L,
        )
    )
    val uiState: StateFlow<StudioUiState> = _uiState.asStateFlow()

    init {
        startRenderLoop()
    }

    private fun startRenderLoop() {
        if (renderJob?.isActive == true) return
        renderJob = viewModelScope.launch {
            var lastTimeMs = SystemClock.elapsedRealtime()
            while (isActive) {
                val now = SystemClock.elapsedRealtime()
                val dtMs = (now - lastTimeMs).coerceIn(1L, 250L)
                lastTimeMs = now
                val dtSec = dtMs / 1000f

                val state = _uiState.value
                var newPosMs = state.positionMs
                var newDurationMs = state.durationMs
                var stillPlaying = state.isPlaying

                val uri = state.activeTrack.uriString
                if (uri != null && mediaController.hasRequested(uri)) {
                    if (mediaController.hasLoaded(uri)) {
                        newPosMs = mediaController.currentPositionMs
                        val realDur = mediaController.durationMs
                        if (realDur > 0L) newDurationMs = realDur
                    }
                    stillPlaying = mediaController.wantsPlayback
                } else {
                    stillPlaying = false
                }

                // Manage audible tone synthesizer state
                syncToneOutput(state, newPosMs, newDurationMs)

                val progress = if (newDurationMs > 0L) {
                    (newPosMs.toFloat() / newDurationMs.toFloat()).coerceIn(0f, 1f)
                } else {
                    0f
                }

                val frame = if (!state.isFrozen) {
                    audioEngine.nextFrame(
                        config = state.config,
                        dtSeconds = dtSec,
                        timestampMs = now,
                        playerPlaying = stillPlaying,
                        playerProgress = progress,
                        playerWaveform = state.activeTrack.waveform,
                        playerVolume = state.volume,
                        isDemoTrack = state.activeTrack.sourceType == TrackSourceType.DEMO_SYNTH,
                    )
                } else {
                    state.audioFrame
                }

                val vocalLevel = if (state.karaokeVocalMonitor && audioEngine.isMicActive) {
                    audioEngine.currentMicRms
                } else {
                    0f
                }
                val vocalPitch = if (state.karaokeVocalMonitor && audioEngine.isMicActive) {
                    audioEngine.currentMicPitchHz
                } else {
                    0f
                }

                _uiState.update {
                    it.copy(
                        positionMs = newPosMs,
                        durationMs = newDurationMs,
                        isPlaying = stillPlaying,
                        audioFrame = frame,
                        micVocalLevel = vocalLevel,
                        micVocalPitchHz = vocalPitch,
                        micVocalNote = AudioAnalyzerEngine.hzToNoteName(vocalPitch),
                    )
                }

                delay(if (state.activeTab == AppTab.STAGE && !state.isFrozen) 16L else 33L)
            }
        }
    }

    fun onForegroundChanged(active: Boolean) {
        foreground = active
        if (active) {
            startRenderLoop()
        } else {
            renderJob?.cancel()
            renderJob = null
            audioEngine.stopMic()
            audioEngine.stopTone()
            audioEngine.clearPlaybackPcm()
            mediaController.pause()
            _uiState.update {
                it.copy(
                    isPlaying = false,
                    karaokeVocalMonitor = false,
                    config = it.config.copy(
                        audioSource = if (it.config.audioSource == AudioSourceMode.MICROPHONE)
                            AudioSourceMode.PLAYER else it.config.audioSource,
                        audibleTone = false,
                    ),
                    audioFrame = AudioFrame.empty(),
                    micVocalLevel = 0f,
                    micVocalPitchHz = 0f,
                    micVocalNote = "--",
                )
            }
        }
    }

    private fun syncToneOutput(state: StudioUiState, posMs: Long, durMs: Long) {
        val progress = if (durMs > 0L) (posMs.toFloat() / durMs.toFloat()).coerceIn(0f, 1f) else 0f
        when {
            state.config.audioSource == AudioSourceMode.PLAYER &&
                state.activeTrack.sourceType == TrackSourceType.DEMO_SYNTH &&
                state.isPlaying -> {
                audioEngine.updateToneOutput(
                    mode = AudioAnalyzerEngine.SynthToneMode.DEMO_CHORD,
                    freqHz = audioEngine.demoChordFreqAt(progress),
                    amplitude = state.volume * 0.65f,
                )
            }
            state.config.audibleTone && state.config.audioSource == AudioSourceMode.SINE -> {
                audioEngine.updateToneOutput(
                    mode = AudioAnalyzerEngine.SynthToneMode.SINE,
                    freqHz = state.config.sineFrequencyHz,
                    amplitude = state.config.sineAmplitude,
                )
            }
            state.config.audibleTone && state.config.audioSource == AudioSourceMode.HARMONY -> {
                audioEngine.updateToneOutput(
                    mode = AudioAnalyzerEngine.SynthToneMode.HARMONY,
                    freqHz = state.config.sineFrequencyHz,
                    amplitude = state.config.sineAmplitude,
                )
            }
            state.config.audibleTone && state.config.audioSource == AudioSourceMode.SWEEP -> {
                audioEngine.updateToneOutput(
                    mode = AudioAnalyzerEngine.SynthToneMode.SINE,
                    freqHz = state.audioFrame.pitchHz.coerceAtLeast(80f),
                    amplitude = state.config.sineAmplitude * 0.7f,
                )
            }
            else -> {
                audioEngine.updateToneOutput(AudioAnalyzerEngine.SynthToneMode.OFF, 260f, 0f)
            }
        }
    }

    // Navigation & overlays
    fun selectTab(tab: AppTab) {
        _uiState.update { it.copy(activeTab = tab, isFullscreen = false) }
    }

    fun toggleFullscreen() {
        _uiState.update { it.copy(isFullscreen = !it.isFullscreen) }
    }

    fun setStudioSheetVisible(visible: Boolean) {
        _uiState.update { it.copy(showStudioSheet = visible) }
    }

    fun setLyricsEditorVisible(visible: Boolean) {
        _uiState.update { it.copy(showLyricsEditor = visible && it.hasActiveTrack) }
    }

    fun toggleFreeze() {
        _uiState.update { it.copy(isFrozen = !it.isFrozen) }
    }

    fun clearStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }

    fun dismissLyricsAiNotice() {
        activeLyricsJob?.cancel()
        _uiState.update { it.copy(lyricsAiBanner = LyricsAiBannerState()) }
    }

    // Audio playback controls
    fun togglePlayPause() {
        val state = _uiState.value
        val uri = state.activeTrack.uriString ?: return
        if (state.config.audioSource != AudioSourceMode.PLAYER) {
            updateConfig { it.copy(audioSource = AudioSourceMode.PLAYER) }
        }
        val playing = if (!mediaController.hasRequested(uri)) {
            mediaController.prepareAndPlay(uri, state.positionMs, autoPlay = true)
        } else if (mediaController.wantsPlayback) {
            mediaController.pause()
            audioEngine.clearPlaybackPcm()
            false
        } else {
            mediaController.play()
            mediaController.wantsPlayback
        }
        _uiState.update { it.copy(isPlaying = playing, isFrozen = false) }
    }

    fun playTrack(trackId: String) {
        val target = _uiState.value.tracks.firstOrNull { it.id == trackId } ?: return
        _uiState.update {
            it.copy(
                activeTrackId = target.id,
                positionMs = 0L,
                durationMs = target.durationMs,
                isPlaying = true,
                isFrozen = false,
                lyricOffsetMs = 0L,
                config = it.config.copy(audioSource = AudioSourceMode.PLAYER),
                lyricsAiBanner = LyricsAiBannerState(),
            )
        }
        if (!_uiState.value.karaokeVocalMonitor) audioEngine.stopMic()
        audioEngine.clearPlaybackPcm()
        activeLyricsJob?.cancel()
        if (target.sourceType == TrackSourceType.LOCAL_FILE && target.uriString != null) {
            mediaController.prepareAndPlay(target.uriString, startPositionMs = 0L, autoPlay = true)
            mediaController.refreshVisualizerAttachment()
        } else {
            mediaController.pause()
        }
    }

    fun skipNext() {
        val state = _uiState.value
        if (state.tracks.isEmpty()) return
        val currentIdx = state.tracks.indexOfFirst { it.id == state.activeTrackId }.coerceAtLeast(0)
        val nextIdx = if (state.shuffleEnabled && state.tracks.size > 1) {
            (currentIdx + 1 + ((System.currentTimeMillis() % (state.tracks.size - 1)).toInt())) % state.tracks.size
        } else {
            (currentIdx + 1) % state.tracks.size
        }
        playTrack(state.tracks[nextIdx].id)
    }

    fun skipPrevious() {
        val state = _uiState.value
        if (state.positionMs > 4_000L) {
            seekTo(0L)
            return
        }
        if (state.tracks.isEmpty()) return
        val currentIdx = state.tracks.indexOfFirst { it.id == state.activeTrackId }.coerceAtLeast(0)
        val prevIdx = if (currentIdx - 1 < 0) state.tracks.lastIndex else currentIdx - 1
        playTrack(state.tracks[prevIdx].id)
    }

    private fun handleTrackCompleted() {
        val state = _uiState.value
        if (!state.hasActiveTrack || !foreground) return
        when (state.loopMode) {
            LoopMode.ONE -> {
                seekTo(0L)
                if (state.activeTrack.sourceType == TrackSourceType.LOCAL_FILE) {
                    mediaController.play()
                }
                _uiState.update { it.copy(isPlaying = true) }
            }
            LoopMode.ALL -> {
                if (state.tracks.size == 1) {
                    seekTo(0L)
                    if (state.activeTrack.sourceType == TrackSourceType.LOCAL_FILE) {
                        mediaController.play()
                    }
                    _uiState.update { it.copy(isPlaying = true) }
                } else {
                    skipNext()
                }
            }
            LoopMode.OFF -> {
                val idx = state.tracks.indexOfFirst { it.id == state.activeTrackId }
                if (idx in 0 until state.tracks.lastIndex) {
                    skipNext()
                } else {
                    audioEngine.clearPlaybackPcm()
                    mediaController.pause()
                    mediaController.seekTo(0L)
                    _uiState.update { it.copy(isPlaying = false, positionMs = 0L) }
                }
            }
        }
    }

    fun seekToLyric(positionMs: Long) = seekTo(positionMs - _uiState.value.lyricOffsetMs)

    fun seekTo(positionMs: Long) {
        if (!_uiState.value.hasActiveTrack) return
        val safe = positionMs.coerceIn(0L, _uiState.value.durationMs.coerceAtLeast(0L))
        if (_uiState.value.activeTrack.sourceType == TrackSourceType.LOCAL_FILE) {
            mediaController.seekTo(safe)
        }
        _uiState.update { it.copy(positionMs = safe) }
    }

    fun setVolume(volume: Float) {
        val v = volume.coerceIn(0f, 1f)
        mediaController.setVolume(v)
        _uiState.update { it.copy(volume = v) }
    }

    fun setPlaybackSpeed(speed: Float) {
        val s = speed.coerceIn(0.75f, 1.5f)
        mediaController.setSpeed(s)
        _uiState.update { it.copy(playbackSpeed = s) }
    }

    fun cycleLoopMode() {
        val next = when (_uiState.value.loopMode) {
            LoopMode.OFF -> LoopMode.ALL
            LoopMode.ALL -> LoopMode.ONE
            LoopMode.ONE -> LoopMode.OFF
        }
        _uiState.update { it.copy(loopMode = next) }
    }

    fun toggleShuffle() {
        _uiState.update { it.copy(shuffleEnabled = !it.shuffleEnabled) }
    }

    fun removeTrack(trackId: String) {
        val current = _uiState.value
        val remaining = current.tracks.filterNot { it.id == trackId }
        if (current.activeTrackId == trackId) {
            activeLyricsJob?.cancel()
            mediaController.release()
            audioEngine.clearPlaybackPcm()
            _uiState.update {
                it.copy(
                    tracks = remaining,
                    activeTrackId = remaining.firstOrNull()?.id.orEmpty(),
                    positionMs = 0L,
                    durationMs = remaining.firstOrNull()?.durationMs ?: 0L,
                    lyricOffsetMs = 0L,
                    lyricsAiBanner = LyricsAiBannerState(),
                    showLyricsEditor = false,
                    isPlaying = false,
                )
            }
        } else {
            _uiState.update { it.copy(tracks = remaining) }
        }
        storage.saveLocalTracks(_uiState.value.tracks)
    }

    private fun displayName(uri: Uri): String {
        val resolver = getApplication<Application>().contentResolver
        return try {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                if (it.moveToFirst()) it.getString(0) else null
            } ?: uri.lastPathSegment.orEmpty()
        } catch (_: Exception) { uri.lastPathSegment.orEmpty() }
    }

    private suspend fun readLyrics(uri: Uri): String? = withContext(Dispatchers.IO) {
        try {
            getApplication<Application>().contentResolver.openInputStream(uri)?.use { stream ->
                val reader = BufferedReader(InputStreamReader(stream, Charsets.UTF_8))
                val out = StringBuilder()
                val buffer = CharArray(4096)
                while (true) {
                    val count = reader.read(buffer)
                    if (count < 0) break
                    if (out.length + count > 100_000) return@withContext null
                    out.append(buffer, 0, count)
                }
                out.toString()
            }
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { null }
    }

    fun importAudioUri(uri: Uri) = importAudioUris(listOf(uri))

    fun importAudioUris(uris: List<Uri>) {
        if (uris.isEmpty() || _uiState.value.isImportingAudio) return
        val localUris = uris.filter { uri ->
            val scheme = uri.scheme?.lowercase().orEmpty()
            scheme == "content" || scheme == "file"
        }
        if (localUris.isEmpty()) {
            _uiState.update {
                it.copy(statusMessage = "Solo se permiten archivos de audio locales del dispositivo.")
            }
            return
        }

        val app = getApplication<Application>()
        activeLyricsJob?.cancel()
        _uiState.update { it.copy(isImportingAudio = true, statusMessage = null, lyricsAiBanner = LyricsAiBannerState()) }
        viewModelScope.launch {
            val named = withContext(Dispatchers.IO) { localUris.distinct().map { it to displayName(it) } }
            val sidecars = named.filter { (_, name) -> name.substringAfterLast('.', "").lowercase() in setOf("lrc", "txt") }
            val sidecarsByStem = sidecars.groupBy { (_, name) -> name.substringBeforeLast('.').lowercase() }
            val loadedTracks = mutableListOf<AudioTrackItem>()
            val linkedSidecars = mutableSetOf<Uri>()
            for ((uri, name) in named.filterNot { it in sidecars }) {
                val meta = try {
                    WaveformExtractor.extractMetadataAndWaveform(app, uri)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    continue
                }
                val id = "local_${uri.toString().hashCode()}"
                val matching = sidecarsByStem[name.substringBeforeLast('.').lowercase()].orEmpty()
                    .sortedBy { if (it.second.endsWith(".lrc", ignoreCase = true)) 0 else 1 }
                val candidate = matching.firstOrNull()?.takeIf { first ->
                    matching.count { it.second.substringAfterLast('.').equals(first.second.substringAfterLast('.'), true) } == 1
                }
                val imported = candidate?.let { readLyrics(it.first) }?.takeIf {
                    LrcParser.parse(it, meta.durationMs).isNotEmpty()
                }
                if (imported != null && candidate != null) {
                    storage.saveLyricsForTrack(id, imported, LrcParser.parse(imported, meta.durationMs).any { !it.isTimestamped })
                    linkedSidecars.add(candidate.first)
                }
                val savedLyrics = storage.loadLyricsForTrack(id).orEmpty()
                loadedTracks.add(
                    AudioTrackItem(
                        id = id,
                        title = meta.title,
                        artist = meta.artist,
                        format = meta.format,
                        durationMs = meta.durationMs,
                        uriString = uri.toString(),
                        sourceType = TrackSourceType.LOCAL_FILE,
                        waveform = meta.waveform,
                        waveformEstimated = meta.waveformEstimated,
                        lyrics = LrcParser.parse(savedLyrics, meta.durationMs),
                        rawLrc = savedLyrics,
                        lyricsEstimated = storage.loadLyricsEstimated(id),
                    )
                )
            }

            val firstNew = loadedTracks.firstOrNull()
            if (firstNew == null) {
                _uiState.update {
                    it.copy(isImportingAudio = false, statusMessage = "No se pudieron cargar los audios. Selecciona audio y LRC/TXT del mismo nombre.")
                }
                return@launch
            }

            activeLyricsJob?.cancel()
            _uiState.update { state ->
                val newIds = loadedTracks.map { it.id }.toSet()
                val merged = state.tracks.filterNot { it.id in newIds } + loadedTracks
                state.copy(
                    tracks = merged,
                    activeTrackId = firstNew.id,
                    lyricsAiBanner = LyricsAiBannerState(),
                    lyricOffsetMs = 0L,
                    positionMs = 0L,
                    durationMs = firstNew.durationMs,
                    isImportingAudio = false,
                    isPlaying = foreground,
                    activeTab = AppTab.PLAYER,
                    config = state.config.copy(audioSource = AudioSourceMode.PLAYER),
                    statusMessage = "${loadedTracks.size} audio(s) cargado(s) • ${linkedSidecars.size} letra(s) vinculada(s)" +
                        if (sidecars.size > linkedSidecars.size) " • algunas letras no coincidieron" else "",
                )
            }
            storage.saveLocalTracks(_uiState.value.tracks)
            audioEngine.clearPlaybackPcm()
            firstNew.uriString?.let { uriStr ->
                mediaController.prepareAndPlay(uriStr, startPositionMs = 0L, autoPlay = foreground)
            }
        }
    }

    // Lyrics & Karaoke
    fun importLyricsUri(uri: Uri) {
        val targetId = _uiState.value.activeTrackId
        if (!_uiState.value.hasActiveTrack) return
        viewModelScope.launch {
            val content = readLyrics(uri)
            if (content.isNullOrBlank()) {
                _uiState.update { it.copy(statusMessage = "No se pudo leer el archivo de letra.") }
                return@launch
            }
            if (_uiState.value.activeTrackId != targetId) {
                _uiState.update { it.copy(statusMessage = "La pista cambió. Vuelve a importar la letra.") }
                return@launch
            }
            updateActiveTrackLyrics(content)
            _uiState.update { it.copy(statusMessage = "Letra importada para karaoke.") }
        }
    }

    fun updateActiveTrackLyrics(rawLrc: String) {
        val state = _uiState.value
        val active = state.activeTrack
        if (!state.hasActiveTrack) return
        activeLyricsJob?.cancel()
        val parsed = LrcParser.parse(rawLrc, active.durationMs)
        val estimated = parsed.any { !it.isTimestamped }
        storage.saveLyricsForTrack(active.id, rawLrc, estimated)
        _uiState.update { current ->
            val updated = current.tracks.map { item ->
                if (item.id == active.id) {
                    item.copy(rawLrc = rawLrc, lyrics = parsed, lyricsEstimated = estimated)
                } else {
                    item
                }
            }
            current.copy(tracks = updated, lyricsAiBanner = LyricsAiBannerState())
        }
        storage.saveLocalTracks(_uiState.value.tracks)
    }

    fun requestAiLyricsForActiveTrack(expectedTrackId: String) {
        val active = _uiState.value.activeTrack
        val targetTrackId = active.id
        val uri = active.uriString ?: return
        if (targetTrackId != expectedTrackId || _uiState.value.lyricsAiBanner.isGenerating) return
        activeLyricsJob?.cancel()

        _uiState.update {
            it.copy(
                lyricsAiBanner = LyricsAiBannerState(
                    showNotice = true,
                    isGenerating = true,
                    isError = false,
                    message = "Analizando audio para sincronizar letra…",
                )
            )
        }

        activeLyricsJob = viewModelScope.launch {
            when (
                val res = lyricsAiRepository.alignKaraokeLyrics(
                    context = getApplication<Application>(),
                    uri = Uri.parse(uri),
                    format = active.format,
                    durationMs = active.durationMs,
                    suppliedLyrics = active.lyrics.map { it.text },
                )
            ) {
                is LyricsAiResult.Success -> {
                    val parsed = LrcParser.validateAlignment(res.lrcText, active.durationMs, active.lyrics.map { it.text })
                    if (parsed.isNullOrEmpty()) {
                        if (_uiState.value.activeTrackId == targetTrackId) {
                            _uiState.update {
                                it.copy(
                                    lyricsAiBanner = LyricsAiBannerState(
                                        showNotice = true,
                                        isGenerating = false,
                                        isError = true,
                                        message = "No se pudieron interpretar las líneas LRC devueltas por Gemini.",
                                    )
                                )
                            }
                        }
                    } else {
                        if (_uiState.value.tracks.none { it.id == targetTrackId }) return@launch
                        storage.saveLyricsForTrack(targetTrackId, res.lrcText, estimated = true)
                        _uiState.update { current ->
                            val updated = current.tracks.map { item ->
                                if (item.id == targetTrackId) {
                                    item.copy(rawLrc = res.lrcText, lyrics = parsed, lyricsEstimated = true)
                                } else {
                                    item
                                }
                            }
                            val isStillActive = current.activeTrackId == targetTrackId
                            current.copy(
                                tracks = updated,
                                lyricsAiBanner = if (isStillActive) LyricsAiBannerState() else current.lyricsAiBanner,
                                statusMessage = if (isStillActive) {
                                    "Letra alineada con audio (tiempos estimados) (${parsed.size} líneas)."
                                } else {
                                    current.statusMessage
                                },
                            )
                        }
                        storage.saveLocalTracks(_uiState.value.tracks)
                    }
                }

                is LyricsAiResult.Error -> {
                    if (_uiState.value.activeTrackId == targetTrackId) {
                        _uiState.update {
                            it.copy(
                                lyricsAiBanner = LyricsAiBannerState(
                                    showNotice = true,
                                    isGenerating = false,
                                    isError = true,
                                    message = res.message,
                                )
                            )
                        }
                    }
                }
            }
        }
    }

    fun adjustLyricOffset(deltaMs: Long) {
        _uiState.update { it.copy(lyricOffsetMs = (it.lyricOffsetMs + deltaMs).coerceIn(-10_000L, 10_000L)) }
    }

    fun resetLyricOffset() {
        _uiState.update { it.copy(lyricOffsetMs = 0L) }
    }

    fun adjustKaraokeFontScale(delta: Float) {
        _uiState.update { it.copy(karaokeFontScale = (it.karaokeFontScale + delta).coerceIn(0.8f, 1.5f)) }
    }

    fun syncInitialMicPermission(granted: Boolean) {
        _uiState.update { it.copy(micPermissionGranted = granted) }
        if (granted) {
            mediaController.refreshVisualizerAttachment()
        }
    }

    fun onMicPermissionResult(granted: Boolean, forKaraoke: Boolean) {
        _uiState.update { it.copy(micPermissionGranted = granted) }
        if (granted) {
            mediaController.refreshVisualizerAttachment()
            audioEngine.startMic()
            if (forKaraoke) {
                _uiState.update { it.copy(karaokeVocalMonitor = true) }
            } else {
                _uiState.update { it.copy(config = it.config.copy(audioSource = AudioSourceMode.MICROPHONE)) }
            }
        } else {
            _uiState.update {
                it.copy(
                    karaokeVocalMonitor = false,
                    statusMessage = "Permiso de micrófono denegado — usando audio interno.",
                )
            }
        }
    }

    fun toggleKaraokeVocalMonitor() {
        val enable = !_uiState.value.karaokeVocalMonitor
        if (enable) {
            audioEngine.startMic()
        } else if (_uiState.value.config.audioSource != AudioSourceMode.MICROPHONE) {
            audioEngine.stopMic()
        }
        _uiState.update { it.copy(karaokeVocalMonitor = enable) }
    }

    // Visualizer configuration
    fun updateConfig(transform: (VisualizerConfig) -> VisualizerConfig) {
        val updated = transform(_uiState.value.config)
        if (foreground && updated.audioSource == AudioSourceMode.MICROPHONE && _uiState.value.micPermissionGranted) {
            audioEngine.startMic()
        } else if (!_uiState.value.karaokeVocalMonitor) {
            audioEngine.stopMic()
        }
        storage.saveLastConfig(updated)
        _uiState.update { it.copy(config = updated) }
    }

    fun setWaveShape(shape: WaveShape) = updateConfig { it.copy(shape = shape) }
    fun setPalette(paletteId: String) = updateConfig { it.copy(paletteId = paletteId) }
    fun setAudioSource(mode: AudioSourceMode) = updateConfig { it.copy(audioSource = mode) }
    fun setVuLayout(layout: VuLayout) = updateConfig { it.copy(vuLayout = layout) }
    fun setVuColorMode(mode: VuColorMode) = updateConfig { it.copy(vuColorMode = mode) }
    fun setBackgroundStyle(style: BackgroundStyle) = updateConfig { it.copy(backgroundStyle = style) }

    fun saveCurrentPreset(name: String) {
        val clean = name.trim().ifBlank { "Escena ${_uiState.value.presets.size + 1}" }
        val newPreset = SavedPreset(
            id = "preset_${UUID.randomUUID()}",
            name = clean,
            config = _uiState.value.config,
        )
        val updated = _uiState.value.presets + newPreset
        storage.savePresets(updated)
        _uiState.update { it.copy(presets = updated, statusMessage = "Escena guardada: $clean") }
    }

    fun applyPreset(preset: SavedPreset) {
        updateConfig { preset.config.copy(audibleTone = false) }
        _uiState.update { it.copy(statusMessage = "Escena aplicada: ${preset.name}") }
    }

    fun deletePreset(id: String) {
        val updated = _uiState.value.presets.filterNot { it.id == id }
        storage.savePresets(updated)
        _uiState.update { it.copy(presets = updated) }
    }

    fun resetVisualizer() {
        updateConfig { VisualizerConfig(paletteId = BuiltInPalettes.RAINBOW.id, audioSource = AudioSourceMode.PLAYER) }
        _uiState.update { it.copy(statusMessage = "Visualizador reiniciado.") }
    }

    override fun onCleared() {
        super.onCleared()
        activeLyricsJob?.cancel()
        mediaController.release()
        audioEngine.release()
    }
}
