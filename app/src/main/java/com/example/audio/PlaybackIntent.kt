package com.example.audio

/** Desired transport state while Android asynchronously prepares a local file. */
internal class PlaybackIntent {
    var wantsPlayback: Boolean = false
        private set
    var positionMs: Long = 0L
        private set

    fun request(position: Long, autoPlay: Boolean) {
        positionMs = position.coerceAtLeast(0L)
        wantsPlayback = autoPlay
    }
    fun play() { wantsPlayback = true }
    fun pause() { wantsPlayback = false }
    fun seek(position: Long) { positionMs = position.coerceAtLeast(0L) }
    fun reset() { request(0L, false) }
}
