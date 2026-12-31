package org.jellyfin.androidtv.tvclient

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import org.jellyfin.androidtv.tvclient.WatchTogetherSync.Step

class WatchTogetherSyncTests : FunSpec({
	val message = WatchTogetherMessage(
		link = "l", kind = WatchTogetherMessage.STATE, from = "s", name = "Werkstatt, groß", seq = 7, ack = 3,
		what = WatchTogetherMessage.ITEM, item = "a", queue = listOf("a", "b"), positionMs = 61_000, at = 1_000_000,
		playing = true, steady = true, speed = 1.25f,
	)

	test("Nachricht übersteht den Weg über den Server, auch mit anderer Schreibweise der Schlüssel") {
		WatchTogetherMessage.parse(message.toArguments()) shouldBe message
		WatchTogetherMessage.parse(message.toArguments().mapKeys { it.key.lowercase() }) shouldBe message
		WatchTogetherMessage.parse(message.copy(queue = emptyList()).toArguments())?.queue shouldBe emptyList()
	}

	test("Normale Hinweise und kaputte Nachrichten werden nicht verarbeitet") {
		WatchTogetherMessage.isMessage(mapOf("Header" to "x", "Text" to "y")) shouldBe false
		WatchTogetherMessage.isMessage(message.toArguments()) shouldBe true
		WatchTogetherMessage.parse(mapOf("Text" to "y")) shouldBe null
		WatchTogetherMessage.parse(message.toArguments() - "QkLink") shouldBe null
		WatchTogetherMessage.parse(message.toArguments() + ("QkSeq" to "x")) shouldBe null
		WatchTogetherMessage.parse(message.toArguments() + ("QkSpeed" to "99"))?.speed shouldBe 1f
	}

	test("Stelle des anderen läuft mit der Zeit und dem Tempo weiter") {
		WatchTogetherSync.expected(10_000, 500, 1f, 3_500) shouldBe 13_000
		WatchTogetherSync.expected(10_000, 500, 1.5f, 2_500) shouldBe 13_000
		WatchTogetherSync.expected(10_000, 500, 1f, 400) shouldBe 10_000
	}

	test("Angleichen: nichts tun, anhalten, schneller, springen") {
		WatchTogetherSync.decide(120, true) shouldBe Step.None
		WatchTogetherSync.decide(-120, true) shouldBe Step.None
		WatchTogetherSync.decide(400, true) shouldBe Step.Hold(400)
		WatchTogetherSync.decide(8_001, true) shouldBe Step.Seek
		(WatchTogetherSync.decide(-500, true) is Step.Nudge) shouldBe true
		WatchTogetherSync.decide(-500, false) shouldBe Step.Seek
		WatchTogetherSync.decide(-1_001, true) shouldBe Step.Seek
	}

	test("Vorlauf lernt aus dem letzten Sprung") {
		WatchTogetherSync.nextLead(1_500, -2_000) shouldBe 3_620
		WatchTogetherSync.nextLead(1_500, 5_000) shouldBe 0
		WatchTogetherSync.nextLead(14_000, -9_000) shouldBe 15_000
	}

	test("Springen und Anhalten bringt auch langsame Geräte in die Toleranz") {
		listOf(300L, 2_500L, 7_000L).forEach { loading ->
			var drift = -20_000L
			var lead = 1_500L
			var jumped = false
			var steps = 0
			while (steps < 10) {
				if (jumped) lead = WatchTogetherSync.nextLead(lead, drift)
				jumped = false
				when (val step = WatchTogetherSync.decide(drift, false)) {
					Step.None -> break
					is Step.Hold -> drift -= step.ms
					is Step.Nudge -> error("Tempo ist hier nicht möglich")
					Step.Seek -> {
						drift = lead - loading
						jumped = true
					}
				}
				steps++
			}
			(steps <= 3) shouldBe true
		}
	}

	test("Serverzeit: Messung mit der kürzesten Laufzeit zählt") {
		val good = WatchTogetherSync.ClockSample(sent = 1_000, received = 6_010, replied = 6_012, arrived = 1_022)
		val slow = WatchTogetherSync.ClockSample(sent = 2_000, received = 7_400, replied = 7_401, arrived = 2_430)
		WatchTogetherSync.clockOffset(listOf(slow, good)) shouldBe 5_000
		WatchTogetherSync.clockOffset(emptyList()) shouldBe null
	}
})
