package org.jellyfin.androidtv.tvclient

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import java.time.LocalDate

class YearReviewTests : FunSpec({
	fun words(german: Boolean) = if (german) YearReview.Words(
		true, "Stunde", "Stunden", "Film", "Filme", "Folge", "Folgen", "Serie", "Serien", "rund",
		"%1\$s-mal gesehen", "%1\$s Min.", "%1\$s Std. %2\$s Min.", "%1\$s Std.", "%1\$s · in %2\$s Titeln",
		"Dein stärkster Monat: %1\$s", "Am längsten am Stück: %1\$s Tage hintereinander", "Am längsten am Stück: mindestens %1\$s Tage hintereinander",
		"Dein erster Titel des Jahres: %1\$s (%2\$s)", "Dein erster Titel des Jahres: %1\$s",
		"Aus dem, was du zuletzt gesehen hast.", "Bis %1\$s aus dem, was du zuletzt gesehen hast, seitdem genau mitgezählt.", "Genau mitgezählt.",
		"Fußnote.", "Seit dem %1\$s zählt Quallenkino genau mit.", "Bis zum %1\$s gemischt.",
	) else YearReview.Words(
		false, "hour", "hours", "movie", "movies", "episode", "episodes", "show", "shows", "about",
		"watched %1\$s times", "%1\$s min", "%1\$s h %2\$s min", "%1\$s h", "%1\$s · in %2\$s titles",
		"Your busiest month: %1\$s", "Longest streak: %1\$s days in a row", "Longest streak: at least %1\$s days in a row",
		"Your first title of the year: %1\$s (%2\$s)", "Your first title of the year: %1\$s",
		"Based on what you watched last.", "Until %1\$s based on what you watched last, counted exactly since then.", "Counted exactly.",
		"Footnote.", "Since %1\$s Quallenkino counts exactly.", "Until %1\$s mixed.",
	)
	val de = words(true)
	val en = words(false)

	val full = """{"year":2026,"available":true,"basis":"mixed","journalSince":"2026-12-09","hours":123.4,"movies":42,"episodes":1310,"series":12,
		"topGenres":[{"name":"Drama","count":31},{"name":"Krimi","count":20}],
		"topItems":[{"id":"0123456789abcdef0123456789abcdef","name":"Dark","type":"Series","count":18,"minutes":930},
			{"id":"kaputt","name":"Dune","type":"Movie","count":2,"minutes":310},{"name":"Heat","type":"Movie","count":1,"minutes":45}],
		"topPeople":[{"name":"Louis Hofmann","count":4},{"name":"Einmal","count":1}],
		"busiestMonth":3,"longestStreakDays":9,"firstItem":{"id":"0123456789abcdef0123456789abcdef","name":"Dark","type":"Series","date":"2026-01-02"}}"""

	test("Vollständige Antwort lesen") {
		val review = YearReview.parse(full)!!
		review.year shouldBe 2026
		review.available shouldBe true
		review.basis shouldBe YearReview.Basis.MIXED
		review.journalSince shouldBe LocalDate.of(2026, 12, 9)
		review.topGenres.map { it.name } shouldBe listOf("Drama", "Krimi")
		review.topItems.map { it.name } shouldBe listOf("Dark", "Dune", "Heat")
		review.topItems[0].id.toString() shouldBe "01234567-89ab-cdef-0123-456789abcdef"
		review.topItems[0].series shouldBe true
		// Unlesbare oder fehlende Kennung: Eintrag bleibt, nur ohne Sprung
		review.topItems[1].id shouldBe null
		review.topItems[2].id shouldBe null
		// Besetzung erst ab zwei Titeln
		review.topPeople.map { it.name } shouldBe listOf("Louis Hofmann")
		review.busiestMonth shouldBe 3
		review.firstItem?.date shouldBe LocalDate.of(2026, 1, 2)
	}

	test("Fehlende Felder, andere Schreibweise, Unbrauchbares") {
		val review = YearReview.parse("""{"Year":"2025","Available":true,"hours":0,"busiestMonth":13,"longestStreakDays":1,"topItems":"x"}""")!!
		review.year shouldBe 2025
		review.basis shouldBe YearReview.Basis.LAST_PLAYED
		review.hours shouldBe null
		review.busiestMonth shouldBe null
		review.longestStreakDays shouldBe null
		review.topItems shouldBe emptyList()
		YearReview.stats(review, de) shouldBe emptyList()
		YearReview.alsoLines(review, de) shouldBe emptyList()
		YearReview.parse("""{"year":2026,"available":false}""")!!.available shouldBe false
		YearReview.parse("""{"available":true}""") shouldBe null
		YearReview.parse("<html>") shouldBe null
		YearReview.parse("[]") shouldBe null
	}

	test("Startseite nur im Dezember und Januar") {
		YearReview.inSeason(LocalDate.of(2026, 11, 30)) shouldBe false
		YearReview.inSeason(LocalDate.of(2026, 12, 1)) shouldBe true
		YearReview.inSeason(LocalDate.of(2027, 1, 31)) shouldBe true
		YearReview.inSeason(LocalDate.of(2027, 2, 1)) shouldBe false
	}

	test("Stunden: ab 10 gerundet, darunter eine Nachkommastelle, rund nur ohne genaue Zählung") {
		YearReview.hoursNumber(123.4, de) shouldBe "123"
		YearReview.hoursNumber(1234.5, de) shouldBe "1.235"
		YearReview.hoursNumber(1234.5, en) shouldBe "1,235"
		YearReview.hoursNumber(9.5, de) shouldBe "9,5"
		YearReview.hoursNumber(9.5, en) shouldBe "9.5"
		YearReview.hoursNumber(9.0, de) shouldBe "9"
		val review = YearReview.Review(2026, true, hours = 1.0)
		YearReview.hoursText(review, de) shouldBe "rund 1 Stunde"
		YearReview.hoursText(review.copy(basis = YearReview.Basis.JOURNAL, hours = 12.0), en) shouldBe "12 hours"
	}

	test("Kachel der Startseite und Kennzahlen") {
		val review = YearReview.parse(full)!!
		YearReview.summary(review, de) shouldBe "rund 123 Stunden · 42 Filme · 1.310 Folgen"
		YearReview.summary(review, en) shouldBe "about 123 hours · 42 movies · 1,310 episodes"
		YearReview.summary(review.copy(movies = 0, episodes = 1), de) shouldBe "rund 123 Stunden · 1 Folge"
		YearReview.stats(review, de).map { it.label } shouldBe listOf("Stunden", "Filme", "Folgen", "Serien")
		YearReview.stats(review, de).first().prefix shouldBe "rund"
		// Ohne Folgen auch keine Serien-Kachel
		YearReview.stats(review.copy(episodes = 0), de).map { it.label } shouldBe listOf("Stunden", "Filme")
		YearReview.stats(review.copy(basis = YearReview.Basis.JOURNAL), de).first().prefix shouldBe null
	}

	test("Dauer und Zeile unter den Top-Titeln") {
		YearReview.duration(45, de) shouldBe "45 Min."
		YearReview.duration(210, de) shouldBe "3 Std. 30 Min."
		YearReview.duration(180, de) shouldBe "3 Std."
		YearReview.duration(210, en) shouldBe "3 h 30 min"
		val items = YearReview.parse(full)!!.topItems
		YearReview.itemLine(items[0], de) shouldBe "18 Folgen · 15 Std. 30 Min."
		YearReview.itemLine(items[1], de) shouldBe "2-mal gesehen · 5 Std. 10 Min."
		YearReview.itemLine(items[2], de) shouldBe "45 Min."
		YearReview.itemLine(items[0].copy(count = 1), en) shouldBe "1 episode · 15 h 30 min"
		YearReview.itemLine(items[1], en) shouldBe "watched 2 times · 5 h 10 min"
	}

	test("Datum, Monat, Unterzeile, Außerdem, Fußnote") {
		val review = YearReview.parse(full)!!
		YearReview.shortDate(LocalDate.of(2026, 12, 9), de) shouldBe "09.12.2026"
		YearReview.shortDate(LocalDate.of(2026, 12, 9), en) shouldBe "Dec 9, 2026"
		YearReview.subline(review, de) shouldBe "Bis 09.12.2026 aus dem, was du zuletzt gesehen hast, seitdem genau mitgezählt."
		YearReview.subline(review.copy(basis = YearReview.Basis.JOURNAL), en) shouldBe "Counted exactly."
		YearReview.alsoLines(review, de) shouldBe listOf(
			"Dein stärkster Monat: März",
			"Am längsten am Stück: mindestens 9 Tage hintereinander",
			"Dein erster Titel des Jahres: Dark (2. Januar)",
		)
		YearReview.alsoLines(review.copy(basis = YearReview.Basis.JOURNAL), en) shouldBe listOf(
			"Your busiest month: March",
			"Longest streak: 9 days in a row",
			"Your first title of the year: Dark (January 2)",
		)
		YearReview.castLine(review.topPeople[0], de) shouldBe "Louis Hofmann · in 4 Titeln"
		YearReview.footnote(review, de) shouldBe "Bis zum 09.12.2026 gemischt."
		YearReview.footnote(review.copy(basis = YearReview.Basis.LAST_PLAYED), de) shouldBe "Fußnote. Seit dem 09.12.2026 zählt Quallenkino genau mit."
		YearReview.footnote(review.copy(basis = YearReview.Basis.LAST_PLAYED, journalSince = null), en) shouldBe "Footnote."
		YearReview.footnote(review.copy(basis = YearReview.Basis.JOURNAL), de) shouldBe null
	}
})
