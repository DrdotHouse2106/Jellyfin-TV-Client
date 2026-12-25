package org.jellyfin.androidtv.tvclient

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import org.jellyfin.androidtv.tvclient.TitleLanguages.Language
import org.jellyfin.sdk.model.api.MediaStream
import org.jellyfin.sdk.model.api.MediaStreamType

class TitleLanguagesTests : FunSpec({
	fun stream(type: MediaStreamType, language: String?, forced: Boolean = false, title: String? = null) =
		mockk<MediaStream> {
			every { this@mockk.type } returns type
			every { this@mockk.language } returns language
			every { isForced } returns forced
			every { this@mockk.title } returns title
			every { displayTitle } returns title
		}

	fun audio(language: String?, title: String? = null) = stream(MediaStreamType.AUDIO, language, title = title)
	fun subtitle(language: String?, forced: Boolean = false) = stream(MediaStreamType.SUBTITLE, language, forced)
	val own = setOf("de")

	test("Eigene Sprache zuerst, dann Englisch, jede nur einmal") {
		val film = listOf(audio("jpn"), audio("eng"), audio("ger"), audio("deu"), subtitle("eng"))
		TitleLanguages.collect(listOf(film), MediaStreamType.AUDIO, own) shouldBe listOf(Language("de"), Language("en"), Language("ja"))
		TitleLanguages.collect(listOf(film), MediaStreamType.SUBTITLE, own) shouldBe listOf(Language("en"))
	}

	test("Kommentarspuren zählen nicht") {
		val film = listOf(audio("ger"), audio("eng", "Director's Commentary"))
		TitleLanguages.collect(listOf(film), MediaStreamType.AUDIO, own) shouldBe listOf(Language("de"))
	}

	test("Nur erzwungene Untertitel kennzeichnen, volle nicht") {
		val film = listOf(subtitle("ger", forced = true), subtitle("eng", forced = true), subtitle("eng"))
		TitleLanguages.collect(listOf(film), MediaStreamType.SUBTITLE, own) shouldBe listOf(Language("de", forced = true), Language("en"))
	}

	test("Serie: nicht in jeder Folge vorhandene Sprache ist teilweise") {
		val episodes = listOf(listOf(audio("ger"), audio("jpn")), listOf(audio("jpn")), emptyList())
		TitleLanguages.collect(episodes, MediaStreamType.AUDIO, own) shouldBe listOf(Language("de", partial = true), Language("ja"))
	}

	test("Fehlende Sprachangabe steht am Ende, ohne Spuren bleibt es leer") {
		TitleLanguages.collect(listOf(listOf(audio("und"), audio("jpn"))), MediaStreamType.AUDIO, own) shouldBe listOf(Language("ja"), Language(null))
		TitleLanguages.collect(emptyList(), MediaStreamType.AUDIO, own) shouldBe emptyList()
	}
})
