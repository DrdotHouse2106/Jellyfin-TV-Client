package org.jellyfin.androidtv.tvclient

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

class HlsSeekTests : FunSpec({
	val base = "http://server/videos/1/master.m3u8?MediaSourceId=1"

	test("Nur Ton oder Container umgewandelt: nach dem Spulen neu laden") {
		HlsSeek.needsReload("$base&TranscodeReasons=AudioCodecNotSupported") shouldBe true
		HlsSeek.needsReload("$base&TranscodeReasons=ContainerNotSupported,%20AudioChannelsNotSupported") shouldBe true
		HlsSeek.needsReload(base) shouldBe true
	}

	test("Bild wird neu kodiert: im Player spulen") {
		HlsSeek.needsReload("$base&TranscodeReasons=VideoCodecNotSupported") shouldBe false
		HlsSeek.needsReload("$base&TranscodeReasons=AudioCodecNotSupported,VideoLevelNotSupported&x=1") shouldBe false
		HlsSeek.needsReload("$base&TranscodeReasons=AudioCodecNotSupported%2C%20VideoLevelNotSupported") shouldBe false
	}

	test("Direktwiedergabe und fehlende Adresse: im Player spulen") {
		HlsSeek.needsReload("http://server/videos/1/stream.mkv?static=true") shouldBe false
		HlsSeek.needsReload(null) shouldBe false
	}
})
