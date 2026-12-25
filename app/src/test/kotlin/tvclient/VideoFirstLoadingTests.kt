package org.jellyfin.androidtv.tvclient

import androidx.media3.common.C
import androidx.media3.exoplayer.LoadingInfo
import androidx.media3.exoplayer.source.CompositeSequenceableLoader
import androidx.media3.exoplayer.source.MediaPeriod
import androidx.media3.exoplayer.source.SequenceableLoader
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.jellyfin.playback.media3.exoplayer.VideoFirstLoading
import org.jellyfin.playback.media3.exoplayer.VideoFirstMediaPeriod

/** Bild und Ton: jedes Laden bringt ein Segment. */
private class FakeVideo(private var bufferedUs: Long, private val segmentUs: Long = 10_000_000) : SequenceableLoader {
	var segments = 0
	private var loading = false

	fun finishSegment() {
		loading = false
		bufferedUs += segmentUs
	}

	override fun getBufferedPositionUs() = bufferedUs
	override fun getNextLoadPositionUs() = bufferedUs
	override fun isLoading() = loading
	override fun reevaluateBuffer(positionUs: Long) = Unit
	override fun continueLoading(loadingInfo: LoadingInfo): Boolean {
		if (loading) return false
		loading = true
		segments++
		return true
	}
}

/** Untertitel: angefordert, der Server antwortet noch nicht. */
private class FakeSubtitle(var finished: Boolean = false) : SequenceableLoader {
	override fun getBufferedPositionUs() = if (finished) C.TIME_END_OF_SOURCE else 0L
	override fun getNextLoadPositionUs() = bufferedPositionUs
	override fun isLoading() = !finished
	override fun reevaluateBuffer(positionUs: Long) = Unit
	override fun continueLoading(loadingInfo: LoadingInfo) = false
}

class VideoFirstLoadingTests : FunSpec({
	fun merged(video: SequenceableLoader, subtitle: SequenceableLoader) = CompositeSequenceableLoader(
		listOf(video, subtitle),
		listOf(listOf(C.TRACK_TYPE_VIDEO, C.TRACK_TYPE_AUDIO), listOf(C.TRACK_TYPE_TEXT)),
	)

	// Zahlen aus einer echten Meldung: Position 9965 ms, gepuffert bis 10218 ms
	val stalled = LoadingInfo.Builder().setPlaybackPositionUs(9_965_000).build()

	test("Media3 allein lädt kein Video, solange die Untertitel ausstehen (fällt das weg, ist die Hülle überflüssig)") {
		val video = FakeVideo(10_218_000)
		merged(video, FakeSubtitle()).continueLoading(stalled) shouldBe false
		video.segments shouldBe 0
	}

	test("Mit der Hülle lädt das Video weiter, Segment für Segment") {
		val video = FakeVideo(10_218_000)
		val loader = merged(video, FakeSubtitle())
		repeat(3) {
			VideoFirstLoading.continueLoading(loader, stalled) shouldBe true
			video.finishSegment()
		}
		video.segments shouldBe 3
	}

	test("Der Player sieht den Füllstand des Videos und kann das Laden begrenzen") {
		VideoFirstLoading.nextLoadPositionUs(merged(FakeVideo(10_218_000), FakeSubtitle())) shouldBe 10_218_000
	}

	test("Sind die Untertitel da, bleibt alles wie bei Media3") {
		val video = FakeVideo(10_218_000)
		val loader = merged(video, FakeSubtitle(finished = true))
		VideoFirstLoading.nextLoadPositionUs(loader) shouldBe 10_218_000
		VideoFirstLoading.continueLoading(loader, stalled) shouldBe true
		video.segments shouldBe 1
	}

	fun period(discontinuityUs: Long) = mockk<MediaPeriod>(relaxed = true) {
		every { readDiscontinuity() } returns discontinuityUs
		every { seekToUs(any()) } answers { firstArg() }
	}

	// Am Gerät gemessen: Untertitel kamen nach 3:25 min an, der Film sprang auf 0
	test("Neu geladene Untertitel setzen die Wiedergabe nicht an den Anfang") {
		val inner = period(0)
		val period = VideoFirstMediaPeriod(inner)
		period.discardBuffer(205_000_000, false)
		period.readDiscontinuity() shouldBe 205_000_000
		verify(exactly = 1) { inner.seekToUs(205_000_000) }
	}

	test("Ohne Sprung und bei Sprüngen nach vorn greift nichts ein") {
		for (discontinuityUs in listOf(C.TIME_UNSET, 204_000_000L, 300_000_000L)) {
			val inner = period(discontinuityUs)
			val period = VideoFirstMediaPeriod(inner)
			period.discardBuffer(205_000_000, false)
			period.readDiscontinuity() shouldBe discontinuityUs
			verify(exactly = 0) { inner.seekToUs(any()) }
		}
	}

	test("Nach dem Zurückspulen gilt die neue Stelle") {
		val period = VideoFirstMediaPeriod(period(0))
		period.discardBuffer(205_000_000, false)
		period.seekToUs(2_000_000)
		period.readDiscontinuity() shouldBe 0
	}
})
