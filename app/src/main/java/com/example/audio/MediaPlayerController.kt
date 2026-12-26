package com.example.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.media.audiofx.Visualizer
import android.net.Uri
import android.os.Build
import android.util.Log
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger

class MediaPlayerController(
    private val context: Context,
    private val onCompletion: () -> Unit,
    private val onError: (String) -> Unit,
    private val onAudioCapture: (waveform: ByteArray) -> Unit = {},
) {
    private var player: MediaPlayer? = null
    private var visualizer: Visualizer? = null
    private var currentUri: String? = null
    private var prepared = false
    private val intent = PlaybackIntent()
    private var volume = 0.85f
    private var playbackSpeed = 1.0f
    private val prepareGeneration = AtomicInteger(0)

    val isPlaying: Boolean
        get() = try {
            prepared && (player?.isPlaying == true)
        } catch (_: IllegalStateException) {
            false
        }

    val currentPositionMs: Long
        get() = try {
            if (prepared) (player?.currentPosition ?: 0).toLong().coerceAtLeast(0L) else 0L
        } catch (_: IllegalStateException) {
            0L
        }

    val durationMs: Long
        get() = try {
            if (prepared) (player?.duration ?: 0).toLong().coerceAtLeast(0L) else 0L
        } catch (_: IllegalStateException) {
            0L
        }

    fun prepareAndPlay(uriString: String, startPositionMs: Long = 0L, autoPlay: Boolean = true): Boolean {
        val uri = try {
            Uri.parse(uriString)
        } catch (_: Exception) {
            onError("La ruta del archivo local no es válida.")
            return false
        }

        val scheme = uri.scheme?.lowercase().orEmpty()
        if (scheme != "content" && scheme != "file") {
            onError("Solo se permite reproducción de archivos de audio locales del dispositivo.")
            return false
        }

        val gen = prepareGeneration.incrementAndGet()
        return try {
            releasePlayerOnly()
            intent.request(startPositionMs, autoPlay)
            val mp = MediaPlayer().also { player = it; currentUri = uriString }.apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                setDataSource(context, uri)
                setVolume(volume, volume)
                setOnPreparedListener { ready ->
                    if (gen != prepareGeneration.get()) {
                        try {
                            ready.release()
                        } catch (_: Exception) {
                        }
                        return@setOnPreparedListener
                    }
                    prepared = true
                    if (intent.positionMs > 0L && ready.duration > 0) {
                        ready.seekTo(intent.positionMs.coerceIn(0L, ready.duration.toLong()).toInt())
                    }
                    applyPlaybackSpeedInternal(ready, playbackSpeed)
                    attachVisualizer(ready.audioSessionId)
                    if (intent.wantsPlayback) {
                        ready.start()
                        setVisualizerEnabled(true)
                    }
                }
                setOnCompletionListener {
                    if (gen == prepareGeneration.get()) {
                        intent.pause()
                        setVisualizerEnabled(false)
                        this@MediaPlayerController.onCompletion()
                    }
                }
                setOnErrorListener { _, what, extra ->
                    if (gen == prepareGeneration.get()) {
                        Log.e(TAG, "MediaPlayer error what=$what extra=$extra")
                        releasePlayerOnly()
                        this@MediaPlayerController.onError("No se pudo reproducir el archivo local (código $what).")
                    }
                    true
                }
                prepareAsync()
            }
            player = mp
            currentUri = uriString
            true
        } catch (e: SecurityException) {
            Log.e(TAG, "Permission lost for local audio uri", e)
            onError("El permiso del archivo local expiró. Vuelve a cargarlo desde el dispositivo.")
            releasePlayerOnly()
            false
        } catch (e: IOException) {
            Log.e(TAG, "IO error opening local audio uri", e)
            onError("No se encontró el archivo local o el formato no es compatible.")
            releasePlayerOnly()
            false
        } catch (e: Exception) {
            Log.e(TAG, "Failed to open local audio uri", e)
            onError("Error al abrir el audio local: ${e.localizedMessage ?: "formato no compatible"}")
            releasePlayerOnly()
            false
        }
    }

    /**
     * Re-tries attaching Android Visualizer once RECORD_AUDIO permission is granted.
     */
    fun refreshVisualizerAttachment() {
        val mp = player ?: return
        if (!prepared || visualizer != null) return
        try {
            attachVisualizer(mp.audioSessionId)
            setVisualizerEnabled(mp.isPlaying)
        } catch (_: Exception) {
        }
    }

    private fun attachVisualizer(audioSessionId: Int) {
        releaseVisualizer()
        if (audioSessionId == 0) return
        try {
            val v = Visualizer(audioSessionId).apply {
                val range = Visualizer.getCaptureSizeRange()
                val minCap = range.getOrNull(0) ?: 128
                val maxCap = range.getOrNull(1) ?: 256
                captureSize = minOf(maxCap, 1024).coerceAtLeast(minCap)
                setScalingMode(Visualizer.SCALING_MODE_AS_PLAYED)
                val maxRate = Visualizer.getMaxCaptureRate().coerceAtLeast(2_000)
                setDataCaptureListener(
                    object : Visualizer.OnDataCaptureListener {
                        override fun onWaveFormDataCapture(
                            visualizer: Visualizer?,
                            waveform: ByteArray?,
                            samplingRate: Int,
                        ) {
                            if (waveform != null && waveform.isNotEmpty()) {
                                if (this@MediaPlayerController.visualizer === visualizer) onAudioCapture(waveform)
                            }
                        }

                        override fun onFftDataCapture(
                            visualizer: Visualizer?,
                            fft: ByteArray?,
                            samplingRate: Int,
                        ) {
                            // Waveform and FFT are calculated from the same PCM snapshot in SignalDsp.
                        }
                    },
                    (maxRate / 2).coerceAtLeast(1_000),
                    true,
                    false,
                )
            }
            visualizer = v
            Log.d(TAG, "Visualizer attached to session=$audioSessionId")
        } catch (e: Exception) {
            // Gracefully fall back to waveform-driven reactivity if device/emulator blocks Visualizer
            Log.w(TAG, "Visualizer unavailable; using fallback waveform reactivity", e)
            releaseVisualizer()
        }
    }

    private fun setVisualizerEnabled(enabled: Boolean) {
        try {
            visualizer?.enabled = enabled
        } catch (_: Exception) {
        }
    }

    private fun releaseVisualizer() {
        try {
            visualizer?.enabled = false
        } catch (_: Exception) {
        }
        try {
            visualizer?.release()
        } catch (_: Exception) {
        }
        visualizer = null
    }

    fun hasLoaded(uriString: String): Boolean = prepared && currentUri == uriString

    fun hasRequested(uriString: String): Boolean = player != null && currentUri == uriString

    val wantsPlayback: Boolean get() = intent.wantsPlayback

    fun play() {
        intent.play()
        try {
            if (prepared && player?.isPlaying == false) {
                applyPlaybackSpeedInternal(player!!, playbackSpeed)
                player?.start()
                refreshVisualizerAttachment()
                setVisualizerEnabled(true)
            }
        } catch (e: IllegalStateException) {
            intent.pause()
            onError("No se pudo reanudar el audio.")
            Log.e(TAG, "play() failed", e)
        }
    }

    fun pause() {
        intent.pause()
        try {
            if (prepared && player?.isPlaying == true) {
                player?.pause()
            }
            setVisualizerEnabled(false)
        } catch (e: IllegalStateException) {
            Log.e(TAG, "pause() failed", e)
        }
    }

    fun seekTo(positionMs: Long) {
        intent.seek(positionMs)
        try {
            if (prepared) {
                val safeDuration = (player?.duration ?: 0).coerceAtLeast(0)
                if (safeDuration > 0) {
                    val safe = positionMs.coerceIn(0L, safeDuration.toLong()).toInt()
                    player?.seekTo(safe)
                }
            }
        } catch (e: IllegalStateException) {
            Log.e(TAG, "seekTo() failed", e)
        }
    }

    fun setVolume(newVolume: Float) {
        volume = newVolume.coerceIn(0f, 1f)
        try {
            player?.setVolume(volume, volume)
        } catch (_: IllegalStateException) {
        }
    }

    fun setSpeed(newSpeed: Float) {
        playbackSpeed = newSpeed.coerceIn(0.5f, 2.0f)
        player?.let { mp ->
            if (prepared) {
                applyPlaybackSpeedInternal(mp, playbackSpeed)
            }
        }
    }

    private fun applyPlaybackSpeedInternal(mp: MediaPlayer, speed: Float) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            try {
                val wasPlaying = mp.isPlaying
                val params: PlaybackParams = mp.playbackParams ?: PlaybackParams()
                params.speed = speed
                mp.playbackParams = params
                if (!wasPlaying) {
                    mp.pause()
                }
            } catch (_: Exception) {
            }
        }
    }

    private fun releasePlayerOnly() {
        intent.reset()
        prepared = false
        currentUri = null
        releaseVisualizer()
        try {
            player?.setOnPreparedListener(null)
            player?.setOnCompletionListener(null)
            player?.setOnErrorListener(null)
            player?.stop()
        } catch (_: Exception) {
        }
        try {
            player?.release()
        } catch (_: Exception) {
        }
        player = null
    }

    fun release() {
        prepareGeneration.incrementAndGet()
        releasePlayerOnly()
    }

    companion object {
        private const val TAG = "MediaPlayerController"
    }
}
