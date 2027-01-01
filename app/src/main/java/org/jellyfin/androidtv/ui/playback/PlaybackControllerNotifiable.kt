package org.jellyfin.androidtv.ui.playback

interface PlaybackControllerNotifiable {
	fun onCompletion()
	fun onError()
	fun onPrepared()
	fun onProgress()
	fun onPlaybackSpeedChange(newSpeed: Float)

	/** Jellyfin-TV-Client: Hänger mit gefülltem Puffer – Decoder läuft nach einem Sprung nicht an. */
	fun onDecoderStall() = onError()

	/** Jellyfin-TV-Client: Live-TV lief schon und bekommt nichts mehr. `true`: wird neu verbunden. */
	fun onLiveInterrupted(): Boolean = false

	fun isLiveStream(): Boolean = false
}
