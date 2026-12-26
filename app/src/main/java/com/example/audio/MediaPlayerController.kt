package com.example.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.net.Uri
import android.os.Build
import android.util.Log

class MediaPlayerController(
    private val context: Context,
    private val onCompletion: () -> Unit,
    private val onError: (String) -> Unit,
) {
    private var player: MediaPlayer? = null
    private var currentUri: String? = null
    private var prepared = false
    private var volume = 0.85f
    private var playbackSpeed = 1.0f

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
        return try {
            release()
            val uri = Uri.parse(uriString)
            val mp = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                setDataSource(context, uri)
                setVolume(volume, volume)
                setOnPreparedListener { ready ->
                    prepared = true
                    if (startPositionMs > 0L && ready.duration > 0) {
                        ready.seekTo(startPositionMs.toInt().coerceIn(0, ready.duration))
                    }
                    applyPlaybackSpeedInternal(ready, playbackSpeed)
                    if (autoPlay) {
                        ready.start()
                    }
                }
                setOnCompletionListener {
                    this@MediaPlayerController.onCompletion()
                }
                setOnErrorListener { _, what, extra ->
                    Log.e(TAG, "MediaPlayer error what=$what extra=$extra")
                    prepared = false
                    this@MediaPlayerController.onError("No se pudo reproducir el archivo de audio ($what).")
                    true
                }
                prepareAsync()
            }
            player = mp
            currentUri = uriString
            true
        } catch (e: Exception) {
            Log.e(TAG, "Failed to open audio uri", e)
            onError("Error al abrir el archivo de audio: ${e.localizedMessage ?: "formato no compatible"}")
            release()
            false
        }
    }

    fun hasLoaded(uriString: String): Boolean = prepared && currentUri == uriString

    fun play() {
        try {
            if (prepared && player?.isPlaying == false) {
                applyPlaybackSpeedInternal(player!!, playbackSpeed)
                player?.start()
            }
        } catch (e: IllegalStateException) {
            Log.e(TAG, "play() failed", e)
        }
    }

    fun pause() {
        try {
            if (prepared && player?.isPlaying == true) {
                player?.pause()
            }
        } catch (e: IllegalStateException) {
            Log.e(TAG, "pause() failed", e)
        }
    }

    fun seekTo(positionMs: Long) {
        try {
            if (prepared) {
                val safe = positionMs.toInt().coerceIn(0, (player?.duration ?: 0).coerceAtLeast(0))
                player?.seekTo(safe)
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
                // Some codecs reject custom playback speeds; keep default 1.0x
            }
        }
    }

    fun release() {
        prepared = false
        currentUri = null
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

    companion object {
        private const val TAG = "MediaPlayerController"
    }
}
