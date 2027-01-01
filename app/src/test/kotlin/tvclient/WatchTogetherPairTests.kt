package org.jellyfin.androidtv.tvclient

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import org.jellyfin.androidtv.tvclient.WatchTogetherPair.Companion.invites
import org.jellyfin.androidtv.tvclient.WatchTogetherPair.Companion.stopsPartner
import org.jellyfin.androidtv.tvclient.WatchTogetherPair.Partner

class WatchTogetherPairTests : FunSpec({
	test("Freier Fernseher kommt dazu, fehlender und Musik nicht") {
		listOf(true, false).forEach { fresh ->
			invites(Partner.IDLE, fresh, "a", "b") shouldBe true
			invites(Partner.MISSING, fresh, "a", "b") shouldBe false
			invites(Partner.MUSIC, fresh, "a", "b") shouldBe false
		}
	}

	test("Nur frisch Gestartetes löst ab, was auf dem anderen läuft") {
		invites(Partner.OTHER_ITEM, true, "a", "b") shouldBe true
		invites(Partner.OTHER_ITEM, false, "a", "b") shouldBe false
	}

	test("Läuft auf beiden dasselbe, lädt genau einer ein") {
		(invites(Partner.SAME_ITEM, true, "a", "b") != invites(Partner.SAME_ITEM, true, "b", "a")) shouldBe true
	}

	test("Nur bewusstes Verlassen beendet auch den anderen") {
		stopsPartner(paired = true, appVisible = true, launching = false, completed = false, failed = false) shouldBe true
		stopsPartner(paired = false, appVisible = true, launching = false, completed = false, failed = false) shouldBe false
		stopsPartner(paired = true, appVisible = false, launching = false, completed = false, failed = false) shouldBe false
		stopsPartner(paired = true, appVisible = true, launching = true, completed = false, failed = false) shouldBe false
		stopsPartner(paired = true, appVisible = true, launching = false, completed = true, failed = false) shouldBe false
		stopsPartner(paired = true, appVisible = true, launching = false, completed = false, failed = true) shouldBe false
	}

	test("Kopplung steht in der Nachricht, ältere Fassungen ohne Angabe bleiben lesbar") {
		val message = WatchTogetherMessage(link = "l", kind = WatchTogetherMessage.INVITE, from = "s", name = "n", seq = 1, device = "d", auto = true)
		WatchTogetherMessage.parse(message.toArguments()) shouldBe message
		WatchTogetherMessage.parse(message.toArguments() - "QkDevice" - "QkAuto") shouldBe message.copy(device = "", auto = false)
	}
})
