package org.jellyfin.androidtv.tvclient

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import org.jellyfin.androidtv.auth.repository.UserRepositoryImpl
import org.jellyfin.sdk.model.api.UserDto
import java.util.UUID

class ProblemReportsTests : FunSpec({
	val film = 120 * 60 * 1000L

	test("Nach wenigen Sekunden beendet: Abbruch") {
		ProblemReports.isAbort(15_000, film, error = false) shouldBe true
	}

	test("Länger geschaut: kein Abbruch, außer mit Player-Fehler") {
		ProblemReports.isAbort(30 * 60 * 1000L, film, error = false) shouldBe false
		ProblemReports.isAbort(30 * 60 * 1000L, film, error = true) shouldBe true
	}

	test("Trailer und Extras zählen nicht") {
		ProblemReports.isAbort(5_000, 3 * 60 * 1000L, error = false) shouldBe false
		ProblemReports.isAbort(5_000, null, error = false) shouldBe false
	}

	test("Fehlerprotokoll: Fehler, Zustand und Log-Zeilen, aber keine Titel, Benutzer und Zugangsdaten") {
		val text = ClientDiagnostics.redact(
			ProblemReports.protocol(
				head = "Player-Fehler angezeigt: Versuch 1 von 3",
				error = "ERROR_CODE_IO_BAD_HTTP_STATUS – Response code: 500",
				state = listOf("playback=Umwandlung · hls", "error=alter Fehler"),
				lines = listOf(
					"20:00:00 I : Item selected: Anderer Film (2020) (MOVIE)",
					"20:00:01 I : Reporting Mein Film playback started at 0",
					"20:00:02 I : Video path set to: http://srv/videos/1/master.m3u8?ApiKey=geheim&x=1",
					"20:00:03 E : Unable to sign in as anna",
					"20:00:04 W : Fehler bei Mein Film",
				),
				titles = listOf("Mein Film", "Up"),
			),
			maxLength = 100_000,
		)
		text shouldBe """
			Player-Fehler angezeigt: Versuch 1 von 3
			Fehler: ERROR_CODE_IO_BAD_HTTP_STATUS – Response code: 500
			playback=Umwandlung · hls
			--- Letzte Log-Zeilen ---
			20:00:00 I : Item selected: „…“ (MOVIE)
			20:00:01 I : Reporting „…“ playback started at 0
			20:00:02 I : Video path set to: http://srv/videos/1/master.m3u8?ApiKey=***&x=1
			20:00:03 E : Unable to sign in as „…“
			20:00:04 W : Fehler bei „…“
		""".trimIndent()
	}

	test("Fehlerprotokoll: höchstens zehn je Stunde") {
		val times = java.util.ArrayDeque<Long>()
		repeat(10) { ProblemReports.allowProtocol(times, it * 1000L) shouldBe true }
		ProblemReports.allowProtocol(times, 20_000L) shouldBe false
		ProblemReports.allowProtocol(times, 60 * 60 * 1000L) shouldBe true
	}

	test("Benutzerwechsel verwirft die Log-Zeilen des vorigen Benutzers, dieselbe Anmeldung nicht (TV-N12)") {
		val anna = mockk<UserDto> { every { id } returns UUID.randomUUID() }
		val annaUpdated = mockk<UserDto> { every { id } returns anna.id }
		val ben = mockk<UserDto> { every { id } returns UUID.randomUUID() }
		val users = UserRepositoryImpl()
		fun log() = ProblemReports.logTree.i("Zeile")

		ProblemReports.onUserChanged()
		log()
		users.setCurrentUser(anna)
		users.setCurrentUser(annaUpdated)
		ProblemReports.logLines().size shouldBe 1
		users.setCurrentUser(ben)
		ProblemReports.logLines().size shouldBe 0
		log()
		users.setCurrentUser(null)
		ProblemReports.logLines().size shouldBe 0
	}
})
