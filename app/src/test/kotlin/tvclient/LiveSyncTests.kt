package org.jellyfin.androidtv.tvclient

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

class LiveSyncTests : FunSpec({
	test("Vorsprung auch über den Neubeginn der Zeitmarken hinweg") {
		LiveSync.drift(5_000, 3_000) shouldBe 2_000L
		LiveSync.drift(3_000, 5_000) shouldBe -2_000L
		LiveSync.drift(500, LiveSync.WRAP_MS - 500) shouldBe 1_000L
		LiveSync.drift(LiveSync.WRAP_MS - 500, 500) shouldBe -1_000L
		LiveSync.drift(500, LiveSync.WRAP_MS + 200) shouldBe 300L
		LiveSync.wrap(-1) shouldBe LiveSync.WRAP_MS - 1
	}

	test("Wer voraus ist, wartet") {
		LiveSync.decide(100, true) shouldBe LiveSync.Step.None
		LiveSync.decide(12_000, true) shouldBe LiveSync.Step.Hold(12_000)
		LiveSync.decide(-4_000, true) shouldBe LiveSync.Step.LeaderHold(4_000)
		LiveSync.decide(-500, false) shouldBe LiveSync.Step.LeaderHold(500)
		(LiveSync.decide(-500, true) is LiveSync.Step.Nudge) shouldBe true
		LiveSync.decide(60_000, true) shouldBe LiveSync.Step.Lost
		LiveSync.decide(-60_000, true) shouldBe LiveSync.Step.Lost
	}
})
