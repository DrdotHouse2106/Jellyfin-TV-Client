package org.jellyfin.androidtv.tvclient

import androidx.media3.common.C
import androidx.media3.exoplayer.LoadingInfo
import androidx.media3.exoplayer.source.CompositeSequenceableLoader
import androidx.media3.exoplayer.source.SequenceableLoader
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import org.jellyfin.playback.media3.exoplayer.VideoFirstLoading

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
})
