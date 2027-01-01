package org.jellyfin.androidtv.tvclient

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.leanback.widget.HeaderItem
import androidx.leanback.widget.ListRow
import androidx.leanback.widget.Presenter
import androidx.leanback.widget.Row
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import org.jellyfin.androidtv.R
import org.jellyfin.androidtv.ui.home.HomeFragmentRow
import org.jellyfin.androidtv.ui.navigation.NavigationRepository
import org.jellyfin.androidtv.ui.navigation.fragmentDestination
import org.jellyfin.androidtv.ui.presentation.CardPresenter
import org.jellyfin.androidtv.ui.presentation.MutableObjectAdapter
import org.jellyfin.androidtv.util.locale
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.api.client.extensions.itemsApi
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.ItemFields
import org.jellyfin.sdk.model.api.request.GetItemsRequest
import org.jellyfin.sdk.model.serializer.toUUIDOrNull
import org.koin.java.KoinJavaComponent
import timber.log.Timber
import java.text.DateFormatSymbols
import java.text.NumberFormat
import java.time.LocalDate
import java.util.Locale
import java.util.UUID
import kotlin.math.roundToLong

/**
 * Jellyfin-TV-Client: „Dein Kinojahr“ – Jahresrückblick des angemeldeten Profils. Die Zahlen liefert das Plugin
 * Local Recommendations (ab 12.66, `GET /LocalRecs/YearInReview`). Aufbau, Wortlaut und Zahlenformate sind für alle
 * Clients gleich festgelegt (Plugin-Repo: docs/kinojahr.md, Abschnitt „Darstellung“). Alle Felder außer `year` und
 * `available` können fehlen; was fehlt, fällt ohne Platzhalter weg.
 */
object YearReview {
	enum class Basis { LAST_PLAYED, MIXED, JOURNAL }

	data class Named(val name: String, val count: Int)
	data class TopItem(val id: UUID?, val name: String, val series: Boolean, val count: Int, val minutes: Int)
	data class FirstItem(val id: UUID?, val name: String, val date: LocalDate?)

	data class Review(
		val year: Int,
		val available: Boolean,
		val basis: Basis = Basis.LAST_PLAYED,
		val journalSince: LocalDate? = null,
		val hours: Double? = null,
		val movies: Int = 0,
		val episodes: Int = 0,
		val series: Int = 0,
		val topGenres: List<Named> = emptyList(),
		val topItems: List<TopItem> = emptyList(),
		val topPeople: List<Named> = emptyList(),
		val busiestMonth: Int? = null,
		val longestStreakDays: Int? = null,
		val firstItem: FirstItem? = null,
	)

	private val json = Json { ignoreUnknownKeys = true; isLenient = true }

	// Tolerant lesen: Feldnamen ohne Rücksicht auf Groß-/Kleinschreibung, Zahlen auch als Text
	private fun JsonObject.field(name: String) = this[name] ?: entries.firstOrNull { it.key.equals(name, ignoreCase = true) }?.value
	private fun JsonObject.text(name: String) = (field(name) as? JsonPrimitive)?.takeIf { it.isString || it.content != "null" }?.content?.trim()?.takeIf { it.isNotEmpty() }
	private fun JsonObject.number(name: String) = (field(name) as? JsonPrimitive)?.content?.trim()?.replace(',', '.')?.toDoubleOrNull()?.takeIf { it.isFinite() }
	private fun JsonObject.int(name: String) = number(name)?.roundToLong()?.takeIf { it in 0..Int.MAX_VALUE }?.toInt()
	private fun JsonObject.list(name: String) = (field(name) as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
	private fun date(text: String?) = text?.take(10)?.let { runCatching { LocalDate.parse(it) }.getOrNull() }

	/** Antwort von GET /LocalRecs/YearInReview lesen (testbar); null, wenn sie nicht zu gebrauchen ist. */
	fun parse(text: String): Review? {
		val obj = runCatching { json.parseToJsonElement(text) as? JsonObject }.getOrNull() ?: return null
		val year = obj.int("year")?.takeIf { it in 2000..2999 } ?: return null
		val available = (obj.field("available") as? JsonPrimitive)?.let { it.booleanOrNull ?: it.content.equals("true", ignoreCase = true) } ?: false
		fun named(name: String, limit: Int, min: Int = 1) = obj.list(name).mapNotNull { entry ->
			Named(entry.text("name") ?: return@mapNotNull null, entry.int("count")?.takeIf { it >= min } ?: return@mapNotNull null)
		}.take(limit)
		return Review(
			year = year,
			available = available,
			basis = when (obj.text("basis")?.lowercase()) {
				"journal" -> Basis.JOURNAL
				"mixed" -> Basis.MIXED
				else -> Basis.LAST_PLAYED
			},
			journalSince = date(obj.text("journalSince")),
			hours = obj.number("hours")?.takeIf { it > 0 },
			movies = obj.int("movies") ?: 0,
			episodes = obj.int("episodes") ?: 0,
			series = obj.int("series") ?: 0,
			topGenres = named("topGenres", 5),
			topItems = obj.list("topItems").mapNotNull { entry ->
				TopItem(
					id = entry.text("id")?.toUUIDOrNull(),
					name = entry.text("name") ?: return@mapNotNull null,
					series = entry.text("type").equals("Series", ignoreCase = true),
					count = entry.int("count") ?: 0,
					minutes = entry.int("minutes") ?: 0,
				)
			}.take(10),
			topPeople = named("topPeople", 5, min = 2),
			busiestMonth = obj.int("busiestMonth")?.takeIf { it in 1..12 },
			longestStreakDays = obj.int("longestStreakDays")?.takeIf { it >= 2 },
			firstItem = (obj.field("firstItem") as? JsonObject)?.let { entry ->
				FirstItem(entry.text("id")?.toUUIDOrNull(), entry.text("name") ?: return@let null, date(entry.text("date")))
			},
		)
	}

	/** Die Startseite zeigt den Hinweis nur vom 1. Dezember bis 31. Januar (Ortszeit des Geräts). */
	fun inSeason(today: LocalDate): Boolean = today.monthValue == 12 || today.monthValue == 1

	/**
	 * Wörter und Satzmuster der Oberfläche (aus den Texten der App, in Tests von Hand) – damit Zusammenbau und
	 * Formate ohne Android prüfbar sind. Muster nutzen %1$s, %2$s.
	 */
	data class Words(
		val german: Boolean,
		val hour: String, val hours: String,
		val movie: String, val movies: String,
		val episode: String, val episodes: String,
		val show: String, val shows: String,
		val about: String,
		val watchedTimes: String,
		val minutes: String, val hoursMinutes: String, val hoursOnly: String,
		val castEntry: String,
		val busiest: String, val streak: String, val streakAtLeast: String,
		val first: String, val firstNoDate: String,
		val subLastPlayed: String, val subMixed: String, val subJournal: String,
		val footLastPlayed: String, val footSince: String, val footMixed: String,
	) {
		val locale: Locale get() = if (german) Locale.GERMAN else Locale.ENGLISH
	}

	fun words(context: Context) = Words(
		german = context.locale.language == "de",
		hour = context.getString(R.string.tvclient_year_hour), hours = context.getString(R.string.tvclient_year_hours),
		movie = context.getString(R.string.tvclient_year_movie), movies = context.getString(R.string.tvclient_year_movies),
		episode = context.getString(R.string.tvclient_year_episode), episodes = context.getString(R.string.tvclient_year_episodes),
		show = context.getString(R.string.tvclient_year_show), shows = context.getString(R.string.tvclient_year_shows),
		about = context.getString(R.string.tvclient_year_about),
		watchedTimes = context.getString(R.string.tvclient_year_watched_times),
		minutes = context.getString(R.string.tvclient_year_duration_minutes),
		hoursMinutes = context.getString(R.string.tvclient_year_duration_hours_minutes),
		hoursOnly = context.getString(R.string.tvclient_year_duration_hours),
		castEntry = context.getString(R.string.tvclient_year_cast_entry),
		busiest = context.getString(R.string.tvclient_year_busiest),
		streak = context.getString(R.string.tvclient_year_streak),
		streakAtLeast = context.getString(R.string.tvclient_year_streak_at_least),
		first = context.getString(R.string.tvclient_year_first),
		firstNoDate = context.getString(R.string.tvclient_year_first_no_date),
		subLastPlayed = context.getString(R.string.tvclient_year_sub_last_played),
		subMixed = context.getString(R.string.tvclient_year_sub_mixed),
		subJournal = context.getString(R.string.tvclient_year_sub_journal),
		footLastPlayed = context.getString(R.string.tvclient_year_foot_last_played),
		footSince = context.getString(R.string.tvclient_year_foot_since),
		footMixed = context.getString(R.string.tvclient_year_foot_mixed),
	)

	/** Ganze Zahl mit Tausendertrennung der Sprache (1.234 bzw. 1,234). */
	fun count(value: Int, words: Words): String = NumberFormat.getIntegerInstance(words.locale).format(value)

	/** Stunden: ab 10 gerundet, darunter eine Nachkommastelle ohne „,0“. */
	fun hoursNumber(hours: Double, words: Words): String =
		if (hours >= 10) count(Math.round(hours).toInt(), words)
		else NumberFormat.getNumberInstance(words.locale).apply { maximumFractionDigits = 1; minimumFractionDigits = 0 }.format(hours)

	private fun isOne(hours: Double, words: Words) = hoursNumber(hours, words) == "1"

	/** „rund 123 Stunden“ bzw. „1 Stunde“; „rund“ nur, solange nicht genau mitgezählt wird. */
	fun hoursText(review: Review, words: Words): String? {
		val hours = review.hours ?: return null
		val text = "${hoursNumber(hours, words)} ${if (isOne(hours, words)) words.hour else words.hours}"
		return if (review.basis == Basis.JOURNAL) text else "${words.about} $text"
	}

	/** Kennzahl mit Wort darunter. [prefix]: „rund“ über der Stundenzahl. */
	data class Stat(val number: String, val label: String, val prefix: String? = null)

	/** Die vier Kacheln in fester Reihenfolge; Werte mit 0 fallen weg (Serien auch, wenn es keine Folgen gibt). */
	fun stats(review: Review, words: Words): List<Stat> = listOfNotNull(
		review.hours?.let { Stat(hoursNumber(it, words), if (isOne(it, words)) words.hour else words.hours, words.about.takeIf { review.basis != Basis.JOURNAL }) },
		review.movies.takeIf { it > 0 }?.let { Stat(count(it, words), if (it == 1) words.movie else words.movies) },
		review.episodes.takeIf { it > 0 }?.let { Stat(count(it, words), if (it == 1) words.episode else words.episodes) },
		review.series.takeIf { it > 0 && review.episodes > 0 }?.let { Stat(count(it, words), if (it == 1) words.show else words.shows) },
	)

	/** Text der Startseiten-Kachel: „rund 123 Stunden · 42 Filme · 310 Folgen“. */
	fun summary(review: Review, words: Words): String = listOfNotNull(
		hoursText(review, words),
		review.movies.takeIf { it > 0 }?.let { "${count(it, words)} ${if (it == 1) words.movie else words.movies}" },
		review.episodes.takeIf { it > 0 }?.let { "${count(it, words)} ${if (it == 1) words.episode else words.episodes}" },
	).joinToString(" · ")

	/** „45 Min.“, „3 Std. 30 Min.“, „3 Std.“ */
	fun duration(minutes: Int, words: Words): String = when {
		minutes < 60 -> words.minutes.format(minutes.toString())
		minutes % 60 == 0 -> words.hoursOnly.format(count(minutes / 60, words))
		else -> words.hoursMinutes.format(count(minutes / 60, words), (minutes % 60).toString())
	}

	/** Zeile unter einem Top-Titel. */
	fun itemLine(item: TopItem, words: Words): String = listOfNotNull(
		when {
			item.series && item.count > 0 -> "${count(item.count, words)} ${if (item.count == 1) words.episode else words.episodes}"
			!item.series && item.count > 1 -> words.watchedTimes.format(count(item.count, words))
			else -> null
		},
		duration(item.minutes, words).takeIf { item.minutes > 0 },
	).joinToString(" · ")

	fun castLine(person: Named, words: Words): String = words.castEntry.format(person.name, count(person.count, words))

	fun monthName(month: Int, words: Words): String = DateFormatSymbols.getInstance(words.locale).months[month - 1]

	/** „2. Januar“ bzw. „January 2“ (ohne Jahr). */
	fun dayAndMonth(date: LocalDate, words: Words): String =
		if (words.german) "${date.dayOfMonth}. ${monthName(date.monthValue, words)}" else "${monthName(date.monthValue, words)} ${date.dayOfMonth}"

	/** „09.12.2026“ bzw. „Dec 9, 2026“. */
	fun shortDate(date: LocalDate, words: Words): String =
		if (words.german) "%02d.%02d.%d".format(date.dayOfMonth, date.monthValue, date.year)
		else "${DateFormatSymbols.getInstance(words.locale).shortMonths[date.monthValue - 1]} ${date.dayOfMonth}, ${date.year}"

	/** Unterzeile unter dem Titel, je nach Herkunft der Zahlen. */
	fun subline(review: Review, words: Words): String = when {
		review.basis == Basis.JOURNAL -> words.subJournal
		review.basis == Basis.MIXED && review.journalSince != null -> words.subMixed.format(shortDate(review.journalSince, words))
		else -> words.subLastPlayed
	}

	/** Bis zu drei Zeilen unter „Außerdem“. */
	fun alsoLines(review: Review, words: Words): List<String> = listOfNotNull(
		review.busiestMonth?.let { words.busiest.format(monthName(it, words)) },
		review.longestStreakDays?.let { (if (review.basis == Basis.JOURNAL) words.streak else words.streakAtLeast).format(count(it, words)) },
		review.firstItem?.let { first -> first.date?.let { words.first.format(first.name, dayAndMonth(it, words)) } ?: words.firstNoDate.format(first.name) },
	)

	/** Fußnote zur Genauigkeit; null, wenn genau mitgezählt wurde. */
	fun footnote(review: Review, words: Words): String? = when {
		review.basis == Basis.JOURNAL -> null
		review.basis == Basis.MIXED && review.journalSince != null -> words.footMixed.format(shortDate(review.journalSince, words))
		else -> words.footLastPlayed + review.journalSince?.let { " " + words.footSince.format(shortDate(it, words)) }.orEmpty()
	}

	sealed interface Result {
		data class Loaded(val review: Review) : Result
		/** Plugin fehlt oder ist zu alt (404) – nichts anzeigen. */
		data object Missing : Result
		data object Failed : Result
	}

	/** Rückblick laden; ohne [year] nimmt der Server das laufende Jahr, im Januar das Vorjahr. */
	suspend fun load(year: Int? = null): Result = withContext(Dispatchers.IO) {
		runCatching {
			val query = "utcOffsetMinutes=${TvClientBehavior.utcOffsetMinutes()}${TvClientBehavior.timeZoneParameter()}" + year?.let { "&year=$it" }.orEmpty()
			val (code, body) = TvClientBehavior.call("GET", "/LocalRecs/YearInReview?$query")
			when {
				code == 404 -> Result.Missing
				code !in 200..299 -> Result.Failed
				else -> parse(body)?.let { Result.Loaded(it) } ?: Result.Failed
			}
		}.onFailure { Timber.i("Kinojahr nicht verfügbar: %s", it.message) }.getOrDefault(Result.Failed)
	}

	val destination get() = fragmentDestination<YearReviewFragment>()

	/** Zeile für die Startseite: nur im Dezember und Januar und nur, wenn es genug Gesehenes gibt. */
	suspend fun homeRow(today: LocalDate = LocalDate.now()): HomeFragmentRow? {
		if (!inSeason(today)) return null
		val review = (load() as? Result.Loaded)?.review?.takeIf { it.available } ?: return null
		// Infobereich der Startseite: der meistgesehene Titel, den es noch gibt (sonst bliebe dort der vorige Titel stehen)
		val api = KoinJavaComponent.get<ApiClient>(ApiClient::class.java)
		val ids = review.topItems.mapNotNull { it.id }
		val topItem = if (ids.isEmpty()) null else withContext(Dispatchers.IO) {
			runCatching {
				val found = api.itemsApi.getItems(GetItemsRequest(ids = ids, fields = setOf(ItemFields.OVERVIEW, ItemFields.GENRES))).content.items
				ids.firstNotNullOfOrNull { id -> found.firstOrNull { it.id == id } }
			}.getOrNull()
		}
		return HomeFragmentYearReviewRow(review, topItem)
	}
}

/** Kachel „Dein Kinojahr“ auf der Startseite. */
class YearReviewLink(val review: YearReview.Review, val topItem: BaseItemDto? = null)

class HomeFragmentYearReviewRow(private val review: YearReview.Review, private val topItem: BaseItemDto?) : HomeFragmentRow {
	override fun addToRowsAdapter(context: Context, cardPresenter: CardPresenter, rowsAdapter: MutableObjectAdapter<Row>) {
		val adapter = MutableObjectAdapter<Any>(YearReviewPresenter())
		adapter.add(YearReviewLink(review, topItem))
		rowsAdapter.add(ListRow(HeaderItem(context.getString(R.string.tvclient_year_title, review.year)), adapter))
	}
}

/** OK auf die Kachel öffnet den Rückblick. */
fun onYearReviewClicked(item: Any?): Boolean {
	if (item !is YearReviewLink) return false
	KoinJavaComponent.get<NavigationRepository>(NavigationRepository::class.java).navigate(YearReview.destination)
	return true
}

/** Kachel im Stil der Welten-Kacheln: dunkel, heller Rand und leichte Vergrößerung bei Auswahl. */
private class YearReviewPresenter : Presenter() {
	private class Holder(view: View, val summary: TextView) : ViewHolder(view)

	override fun onCreateViewHolder(parent: ViewGroup): ViewHolder {
		val context = parent.context
		fun dp(value: Int) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value.toFloat(), context.resources.displayMetrics).toInt()
		val shape = GradientDrawable().apply {
			cornerRadius = dp(8).toFloat()
			setColor(Color.parseColor("#141414"))
		}
		val summary = TextView(context).apply {
			setTextColor(Color.WHITE)
			setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
			typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
			maxLines = 2
		}
		val action = TextView(context).apply {
			text = context.getString(R.string.tvclient_year_view)
			setTextColor(Color.parseColor("#B3B3B3"))
			setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
			setPadding(0, dp(8), 0, 0)
		}
		val root = LinearLayout(context).apply {
			orientation = LinearLayout.VERTICAL
			gravity = Gravity.CENTER_VERTICAL
			layoutParams = ViewGroup.LayoutParams(dp(360), dp(124))
			setPadding(dp(22), dp(14), dp(22), dp(14))
			background = shape
			isFocusable = true
			isFocusableInTouchMode = true
			addView(summary)
			addView(action)
			setOnFocusChangeListener { view, focused ->
				val scale = if (focused) 1.08f else 1f
				view.animate().scaleX(scale).scaleY(scale).setDuration(150).start()
				shape.setStroke(dp(3), if (focused) Color.WHITE else Color.TRANSPARENT)
			}
		}
		return Holder(root, summary)
	}

	override fun onBindViewHolder(viewHolder: ViewHolder, item: Any?) {
		val link = item as? YearReviewLink ?: return
		val holder = viewHolder as Holder
		holder.summary.text = YearReview.summary(link.review, YearReview.words(holder.summary.context))
	}

	override fun onUnbindViewHolder(viewHolder: ViewHolder) = Unit
}
