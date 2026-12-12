package org.jellyfin.androidtv.tvclient

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

class SleepTimerTests : FunSpec({
	val minute = 60_000L

	test("Stufen wie in der Fernbedienung") {
		SleepTimer.MINUTES shouldBe listOf(15, 30, 45, 60, 90)
	}

	test("Läuft, Hinweis in der letzten Minute, dann fällig") {
		val endsAt = 30 * minute
		SleepTimer.phase(endsAt, 0) shouldBe SleepTimer.Phase.RUNNING
		SleepTimer.phase(endsAt, 29 * minute - 1) shouldBe SleepTimer.Phase.RUNNING
		SleepTimer.phase(endsAt, 29 * minute) shouldBe SleepTimer.Phase.WARNING
		SleepTimer.phase(endsAt, 30 * minute - 1) shouldBe SleepTimer.Phase.WARNING
		SleepTimer.phase(endsAt, 30 * minute) shouldBe SleepTimer.Phase.DUE
		SleepTimer.phase(endsAt, 99 * minute) shouldBe SleepTimer.Phase.DUE
	}

	test("Restzeit aufgerundet") {
		SleepTimer.remainingMinutes(15 * minute, 0) shouldBe 15
		SleepTimer.remainingMinutes(15 * minute, 1) shouldBe 15
		SleepTimer.remainingMinutes(15 * minute, minute) shouldBe 14
		SleepTimer.remainingMinutes(15 * minute, 15 * minute - 1) shouldBe 1
		SleepTimer.remainingMinutes(15 * minute, 15 * minute) shouldBe 0
		SleepTimer.remainingMinutes(15 * minute, 20 * minute) shouldBe 0
	}

	test("„Bis zum Ende der Folge“ gilt nur für diesen Abend") {
		val set = SleepTimer.State(SleepTimer.END_OF_EPISODE, setAt = 1_000)
		SleepTimer.endOfEpisodeActive(set, 1_000 + 40 * minute) shouldBe true
		SleepTimer.endOfEpisodeActive(set, 1_000 + SleepTimer.END_OF_EPISODE_MAX_MS + 1) shouldBe false
		// Zeit-Timer oder kein Timer: Folgen laufen normal weiter
		SleepTimer.endOfEpisodeActive(SleepTimer.State(30, 0, 30 * minute), 10 * minute) shouldBe false
		SleepTimer.endOfEpisodeActive(null, 0) shouldBe false
	}
})
