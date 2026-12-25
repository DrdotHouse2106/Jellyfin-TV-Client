@file:OptIn(UnstableApi::class)

package org.jellyfin.playback.media3.exoplayer

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.StreamKey
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.LoadingInfo
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.exoplayer.drm.DrmSessionManagerProvider
import androidx.media3.exoplayer.source.MediaPeriod
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.SampleStream
import androidx.media3.exoplayer.source.SequenceableLoader
import androidx.media3.exoplayer.source.TrackGroupArray
import androidx.media3.exoplayer.source.WrappingMediaSource
import androidx.media3.exoplayer.trackselection.ExoTrackSelection
import androidx.media3.exoplayer.upstream.Allocator
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy

/**
 * Jellyfin-TV-Client: Bild und Ton laden weiter, während eine externe Untertiteldatei noch aussteht.
 *
 * Media3 lädt immer die Quelle mit der kleinsten Ladeposition. Zieht der Server die Untertitel erst aus der Datei
 * (bei großen Filmen über eine Minute), steht deren Position so lange am Anfang, und das Video ist erst wieder an der
 * Reihe, wenn die Wiedergabe sein Ladeende erreicht. Dazu kommt es nicht: Der Player puffert kurz davor, die
 * Wiedergabe steht nach dem ersten HLS-Segment, bis die Untertitel da sind.
 */
object VideoFirstLoading {
	/** Das Ende des letzten Segments laut Playlist kann hinter dem gepufferten Ende liegen. */
	private const val MARGIN_US = 30_000_000L

	/** So weit darf eine Quelle die Wiedergabe zurücksetzen, ohne dass es als Rücksprung gilt. */
	private const val MAX_BACKWARD_US = 5_000_000L

	/**
	 * Bricht das Laden der Untertitel ab (Zeitlimit, Netz), beginnt Media3 bei unbekannter Länge von vorn und meldet mit
	 * den ersten Daten einen Sprung an Position 0. Das zog Bild und Ton mit: Der Film startete mittendrin neu.
	 */
	fun isUnwantedRestart(discontinuityUs: Long, positionUs: Long): Boolean =
		discontinuityUs != C.TIME_UNSET && discontinuityUs < positionUs - MAX_BACKWARD_US

	/** Gepuffertes Ende von Bild und Ton, wenn eine andere Quelle (Untertitel) dahinter zurückliegt; sonst null. */
	private fun aheadOfSubtitles(loader: SequenceableLoader): Long? {
		val next = loader.nextLoadPositionUs
		val buffered = loader.bufferedPositionUs
		if (next == C.TIME_END_OF_SOURCE || buffered == C.TIME_END_OF_SOURCE) return null
		return buffered.takeIf { it > next }
	}

	fun nextLoadPositionUs(loader: SequenceableLoader): Long = aheadOfSubtitles(loader) ?: loader.nextLoadPositionUs

	fun continueLoading(loader: SequenceableLoader, loadingInfo: LoadingInfo): Boolean {
		val progress = loader.continueLoading(loadingInfo)
		val buffered = aheadOfSubtitles(loader) ?: return progress
		// Quellen vor der Wiedergabeposition lädt Media3 immer – so kommt auch das Video wieder an die Reihe.
		// Wie viel insgesamt gepuffert wird, entscheidet weiter der Player anhand von nextLoadPositionUs.
		val ahead = loadingInfo.buildUpon().setPlaybackPositionUs(buffered + MARGIN_US).build()
		return loader.continueLoading(ahead) || progress
	}
}

/** Umhüllt nur Medien mit externen Untertiteln, alles andere bleibt unverändert. */
class VideoFirstMediaSourceFactory(private val base: MediaSource.Factory) : MediaSource.Factory {
	override fun setDrmSessionManagerProvider(drmSessionManagerProvider: DrmSessionManagerProvider): MediaSource.Factory =
		apply { base.setDrmSessionManagerProvider(drmSessionManagerProvider) }

	override fun setLoadErrorHandlingPolicy(loadErrorHandlingPolicy: LoadErrorHandlingPolicy): MediaSource.Factory =
		apply { base.setLoadErrorHandlingPolicy(loadErrorHandlingPolicy) }

	override fun getSupportedTypes(): IntArray = base.supportedTypes

	override fun createMediaSource(mediaItem: MediaItem): MediaSource {
		val source = base.createMediaSource(mediaItem)
		return if (mediaItem.localConfiguration?.subtitleConfigurations.isNullOrEmpty()) source else VideoFirstMediaSource(source)
	}
}

private class VideoFirstMediaSource(source: MediaSource) : WrappingMediaSource(source) {
	override fun createPeriod(id: MediaSource.MediaPeriodId, allocator: Allocator, startPositionUs: Long): MediaPeriod =
		VideoFirstMediaPeriod(super.createPeriod(id, allocator, startPositionUs))

	override fun releasePeriod(mediaPeriod: MediaPeriod) = super.releasePeriod((mediaPeriod as VideoFirstMediaPeriod).inner)
}

// Von Hand statt „by inner“: Kotlin leitet Java-Methoden mit Standardrumpf sonst nicht weiter
class VideoFirstMediaPeriod(val inner: MediaPeriod) : MediaPeriod, MediaPeriod.Callback {
	private var callback: MediaPeriod.Callback? = null

	/** Letzte bekannte Wiedergabeposition, siehe [readDiscontinuity]. */
	private var positionUs = 0L

	override fun prepare(callback: MediaPeriod.Callback, positionUs: Long) {
		this.callback = callback
		this.positionUs = positionUs
		inner.prepare(this, positionUs)
	}

	override fun onPrepared(mediaPeriod: MediaPeriod) {
		callback?.onPrepared(this)
	}

	override fun onContinueLoadingRequested(source: MediaPeriod) {
		callback?.onContinueLoadingRequested(this)
	}

	override fun getNextLoadPositionUs(): Long = VideoFirstLoading.nextLoadPositionUs(inner)
	override fun continueLoading(loadingInfo: LoadingInfo): Boolean {
		positionUs = maxOf(positionUs, loadingInfo.playbackPositionUs)
		return VideoFirstLoading.continueLoading(inner, loadingInfo)
	}

	override fun maybeThrowPrepareError() = inner.maybeThrowPrepareError()
	override fun getTrackGroups(): TrackGroupArray = inner.trackGroups
	override fun getStreamKeys(trackSelections: List<ExoTrackSelection>): List<StreamKey> = inner.getStreamKeys(trackSelections)
	override fun selectTracks(
		selections: Array<ExoTrackSelection?>,
		mayRetainStreamFlags: BooleanArray,
		streams: Array<SampleStream?>,
		streamResetFlags: BooleanArray,
		positionUs: Long,
	): Long = inner.selectTracks(selections, mayRetainStreamFlags, streams, streamResetFlags, positionUs)
		.also { this.positionUs = it }

	override fun discardBuffer(positionUs: Long, toKeyframe: Boolean) {
		this.positionUs = maxOf(this.positionUs, positionUs)
		inner.discardBuffer(positionUs, toKeyframe)
	}

	override fun readDiscontinuity(): Long {
		val discontinuityUs = inner.readDiscontinuity()
		if (!VideoFirstLoading.isUnwantedRestart(discontinuityUs, positionUs)) return discontinuityUs
		// Alle Quellen stehen jetzt am Anfang: zurück an die Wiedergabestelle, dort geht es nach kurzem Puffern weiter
		return seekToUs(positionUs)
	}

	@Suppress("OVERRIDE_DEPRECATION")
	override fun setUsesStreamPrerollFlags() = inner.setUsesStreamPrerollFlags()
	override fun seekToUs(positionUs: Long): Long = inner.seekToUs(positionUs).also { this.positionUs = it }
	override fun getAdjustedSeekPositionUs(positionUs: Long, seekParameters: SeekParameters): Long =
		inner.getAdjustedSeekPositionUs(positionUs, seekParameters)

	override fun getBufferedPositionUs(): Long = inner.bufferedPositionUs
	override fun isLoading(): Boolean = inner.isLoading
	override fun reevaluateBuffer(positionUs: Long) = inner.reevaluateBuffer(positionUs)
	override fun setEndPositionUs(endPositionUs: Long): Long = inner.setEndPositionUs(endPositionUs)
}
