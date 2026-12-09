package org.jellyfin.androidtv.tvclient

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

class DecoderMemoryTests : FunSpec({
	test("Schlüssel aus Codec, Auflösungsstufe, HDR-Art und Bittiefe") {
		DecoderMemory.keyOf("AV1", 3840, 2160, "HDR10", 10) shouldBe "av1|2160|hdr10|10"
		DecoderMemory.keyOf("hevc", 1920, 1080, "SDR", 8) shouldBe "hevc|1080|sdr|8"
		// Kinoformat zählt nach der Breite, nicht nach der Höhe
		DecoderMemory.keyOf("av1", 1920, 800, null, null) shouldBe "av1|1080|sdr|8"
		DecoderMemory.keyOf("av1", 3840, 1600, "Unknown", 10) shouldBe "av1|2160|sdr|10"
		// Ohne Breite nach der Höhe
		DecoderMemory.keyOf("h264", null, 720, "SDR", 8) shouldBe "h264|720|sdr|8"
	}

	test("Ohne Codec oder Auflösung kein Schlüssel – dann wird nichts gemerkt") {
		DecoderMemory.keyOf(null, 1920, 1080, "SDR", 8) shouldBe null
		DecoderMemory.keyOf(" ", 1920, 1080, "SDR", 8) shouldBe null
		DecoderMemory.keyOf("av1", null, null, "SDR", 8) shouldBe null
		DecoderMemory.keyOf("av1", 0, 0, "SDR", 8) shouldBe null
	}

	test("Auflösungsstufen") {
		DecoderMemory.resolutionStep(720, 576) shouldBe "sd"
		DecoderMemory.resolutionStep(1280, 720) shouldBe "720"
		DecoderMemory.resolutionStep(1920, 1080) shouldBe "1080"
		DecoderMemory.resolutionStep(2560, 1440) shouldBe "1440"
		DecoderMemory.resolutionStep(4096, 2160) shouldBe "2160"
		DecoderMemory.resolutionStep(7680, 4320) shouldBe "4320"
	}

	test("Anzeige in den Schnelleinstellungen") {
		DecoderMemory.describe("av1|2160|hdr10|10") shouldBe "AV1 2160p HDR10 10 Bit"
		DecoderMemory.describe("h264|sd|sdr|8") shouldBe "H264 SD 8 Bit"
		DecoderMemory.describe("kaputt") shouldBe "kaputt"
	}

	test("Gemerktes verfällt nach einem App- oder Geräte-Update") {
		val keys = setOf("av1|2160|hdr10|10")
		DecoderMemory.valid(keys, "1.47.9|abc", "1.47.9|abc") shouldBe keys
		DecoderMemory.valid(keys, "1.47.9|abc", "1.47.10|abc") shouldBe emptySet()
		DecoderMemory.valid(keys, "1.47.9|abc", "1.47.9|def") shouldBe emptySet()
		DecoderMemory.valid(keys, null, "1.47.9|abc") shouldBe emptySet()
	}

	test("Erst nach 30 s laufender Umwandlung merken; Pausen zählen nicht") {
		val trial = DecoderMemory.Trial("av1|2160|hdr10|10")
		var now = 1_000L
		// 29 s Wiedergabe in 500-ms-Schritten: noch nicht
		repeat(59) { trial.tick(now) shouldBe false; now += 500 }
		// lange Pause (keine Aufrufe), danach geht es weiter – die Pause zählt nicht mit
		now += 60_000
		trial.tick(now) shouldBe false
		now += 500
		trial.tick(now) shouldBe false
		now += 500
		trial.tick(now) shouldBe true
	}

	test("Bildverlust je Minute statt über die ganze Player-Lebensdauer") {
		val window = DroppedFrameWindow(windowMs = 60_000, limit = 60)
		// Alle 30 s zehn verlorene Bilder, zwei Stunden lang: nie mehr als 20 im Fenster
		(0 until 240).forEach { i -> window.add(10, i * 30_000L) shouldBe false }
		window.count shouldBe 20
		// Dauerhaft überfordert: 60 Bilder innerhalb einer Minute
		val weak = DroppedFrameWindow(windowMs = 60_000, limit = 60)
		weak.add(25, 0) shouldBe false
		weak.add(25, 20_000) shouldBe false
		weak.add(25, 40_000) shouldBe true
	}
})
