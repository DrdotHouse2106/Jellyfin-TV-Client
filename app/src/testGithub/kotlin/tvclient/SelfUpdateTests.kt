package org.jellyfin.androidtv.tvclient

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain

class SelfUpdateTests : FunSpec({
	test("Versionen vergleichen") {
		SelfUpdate.isNewer("v1.24.10", "1.24.9") shouldBe true
		SelfUpdate.isNewer("1.25.0", "1.24.11") shouldBe true
		SelfUpdate.isNewer("v1.24.1", "1.24.1") shouldBe false
		SelfUpdate.isNewer("1.24.0", "1.24.1") shouldBe false
		SelfUpdate.isNewer("1.24", "1.24.0") shouldBe false
		SelfUpdate.isNewer("1.25.0-beta", "1.24.9") shouldBe true
	}

	test("Änderungen seit der installierten Version") {
		val changelog = """
			# Änderungen

			## 1.24.2 – 2026-10-19

			- **Neu:** Update-Knopf

			## 1.24.1 – 2026-10-18

			- Querformat

			## 1.24.0 – 2026-10-18

			- Heimnetz
		""".trimIndent()
		val notes = SelfUpdate.changesSince(changelog, "1.24.0")
		notes shouldContain "1.24.2"
		notes shouldContain "• Neu: Update-Knopf"
		notes shouldContain "Querformat"
		notes shouldNotContain "Heimnetz"
	}

	test("Dieselbe Version höchstens alle 12 Stunden anbieten") {
		val now = 100L * 60 * 60 * 1000
		SelfUpdate.shouldOffer(null, "1.30.7", now) shouldBe true
		SelfUpdate.shouldOffer("1.30.7|${now - 60_000}", "1.30.7", now) shouldBe false
		SelfUpdate.shouldOffer("1.30.7|${now - 13L * 60 * 60 * 1000}", "1.30.7", now) shouldBe true
		SelfUpdate.shouldOffer("1.30.6|${now - 60_000}", "1.30.7", now) shouldBe true
	}

	test("Update nur aus den Releases dieses Repos und von GitHub-Hosts") {
		SelfUpdate.isAllowedDownload("https://github.com/DrdotHouse2106/Jellyfin-TV-Client/releases/download/v1.44.1/quallenkino.apk") shouldBe true
		SelfUpdate.isAllowedDownload("https://github.com/DrdotHouse2106/Jellyfin-TV-Client/releases/download/v1.45.0/quallenkino.apk") shouldBe true
		SelfUpdate.isAllowedDownload("https://github.com/DrdotHouse2106/Jellyfin-TV-Client/archive/main.zip") shouldBe false
		SelfUpdate.isAllowedDownload("https://github.com/andere/Repo/releases/download/v1/quallenkino.apk") shouldBe false
		SelfUpdate.isAllowedDownload("http://github.com/DrdotHouse2106/Jellyfin-TV-Client/releases/download/v1/x.apk") shouldBe false
		SelfUpdate.isAllowedHost(java.net.URL("https://objects.githubusercontent.com/x")) shouldBe true
		SelfUpdate.isAllowedHost(java.net.URL("https://evil.example/x")) shouldBe false
		SelfUpdate.isAllowedHost(java.net.URL("http://github.com/x")) shouldBe false
	}

	test("Release-Abfrage und Änderungsliste von der GitHub-API (TV-1: bis 1.47.0 abgelehnt)") {
		SelfUpdate.isAllowedApiHost(java.net.URL("https://api.github.com/repositories/1422240363/releases/latest")) shouldBe true
		SelfUpdate.isAllowedApiHost(java.net.URL("https://raw.githubusercontent.com/DrdotHouse2106/Jellyfin-TV-Client/main/CHANGELOG-TV.md")) shouldBe true
		SelfUpdate.isAllowedApiHost(java.net.URL("http://api.github.com/x")) shouldBe false
		SelfUpdate.isAllowedApiHost(java.net.URL("https://evil.example/x")) shouldBe false
		SelfUpdate.isAllowedHost(java.net.URL("https://api.github.com/x")) shouldBe false
	}

	test("Mindest-Android aus den Release-Notizen (Brücke vor 1.48.0)") {
		val notes = "Fire TV / Android TV: quallenkino.apk (mit Selbst-Update). Änderungen siehe CHANGELOG-TV.md.\n\nMindest-Android: API 23\n"
		SelfUpdate.minSdkFromNotes(notes) shouldBe 23
		SelfUpdate.minSdkFromNotes("mindest-android:   api 21") shouldBe 21
		SelfUpdate.minSdkFromNotes("Text\r\nMindest-Android: API 23\r\n") shouldBe 23
		// Ältere Releases ohne die Zeile, leere Notizen, Unsinn: keine Angabe
		SelfUpdate.minSdkFromNotes("Fire TV / Android TV: quallenkino.apk (mit Selbst-Update).") shouldBe null
		SelfUpdate.minSdkFromNotes(null) shouldBe null
		SelfUpdate.minSdkFromNotes("Mindest-Android: API x") shouldBe null
		SelfUpdate.minSdkFromNotes("siehe Mindest-Android: API 23 im Text") shouldBe null
	}

	test("Update nur anbieten, wenn das Gerät neu genug ist; ohne Angabe wie bisher") {
		SelfUpdate.isSupported(null, 21) shouldBe true
		SelfUpdate.isSupported(23, 21) shouldBe false
		SelfUpdate.isSupported(23, 22) shouldBe false
		SelfUpdate.isSupported(23, 23) shouldBe true
		SelfUpdate.isSupported(21, 30) shouldBe true
		SelfUpdate.androidName(23) shouldBe "Android 6.0"
		SelfUpdate.androidName(99) shouldContain "99"
	}

	test("Nach einem Fehlschlag bald wieder prüfen, nach Erfolg erst am nächsten Tag") {
		val hour = 60L * 60 * 1000
		val now = 1_000 * hour
		SelfUpdate.shouldCheck(0, 0, now) shouldBe true
		SelfUpdate.shouldCheck(now - hour, 0, now) shouldBe false
		SelfUpdate.shouldCheck(now - 25 * hour, 0, now) shouldBe true
		// Letzte gelungene Prüfung ist alt, der Fehlschlag frisch: kurz warten
		SelfUpdate.shouldCheck(now - 25 * hour, now - 10 * 60 * 1000, now) shouldBe false
		SelfUpdate.shouldCheck(now - 25 * hour, now - hour, now) shouldBe true
		// Verstellte Uhr (Zeitpunkte in der Zukunft) sperrt nicht für immer
		SelfUpdate.shouldCheck(now + 100 * hour, now + 100 * hour, now) shouldBe true
	}

	test("Update nur mit genau der Signatur der installierten App (TV-N13)") {
		for (sdk in listOf(23, 27, 28, 29, 30, 34)) {
			SelfUpdate.signaturesMatch(setOf("a"), setOf("a"), sdk) shouldBe true
			SelfUpdate.signaturesMatch(setOf("a"), setOf("b"), sdk) shouldBe false
			SelfUpdate.signaturesMatch(setOf("a"), setOf("a", "b"), sdk) shouldBe false
			SelfUpdate.signaturesMatch(setOf("a", "b"), setOf("a"), sdk) shouldBe false
			SelfUpdate.signaturesMatch(emptySet(), setOf("a"), sdk) shouldBe false
			SelfUpdate.signaturesMatch(emptySet(), emptySet(), sdk) shouldBe false
		}
		// Archiv ohne Signatur: vor Android 9 prüft Android selbst, ab Android 9 ablehnen
		SelfUpdate.signaturesMatch(setOf("a"), emptySet(), 27) shouldBe true
		SelfUpdate.signaturesMatch(setOf("a"), emptySet(), 28) shouldBe false
		SelfUpdate.signaturesMatch(setOf("a"), emptySet(), 34) shouldBe false
	}
})
