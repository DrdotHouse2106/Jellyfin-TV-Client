package org.jellyfin.androidtv.tvclient

import android.content.Context
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.coroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jellyfin.androidtv.R
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.api.client.extensions.tvShowsApi
import org.jellyfin.sdk.model.api.ItemFields
import org.jellyfin.sdk.model.api.MediaStream
import org.jellyfin.sdk.model.api.MediaStreamType
import org.koin.java.KoinJavaComponent
import timber.log.Timber
import java.util.Locale
import java.util.UUID

/**
 * Jellyfin-TV-Client: verfügbare Sprachen auf der Detailseite – „Ton: Deutsch, Englisch, Japanisch“ und
 * „Untertitel: Deutsch, Englisch“. Bei Serien über alle vorhandenen Folgen zusammengefasst.
 */
object TitleLanguages {
	/**
	 * [code]: vereinheitlicht („de“), null = in der Datei nicht angegeben. [partial]: nicht in jeder Folge.
	 * [forced]: nur erzwungene Untertitel (fremdsprachige Stellen).
	 */
	data class Language(val code: String?, val partial: Boolean = false, val forced: Boolean = false)

	/** Mehr Sprachen passen nicht in die Zeile, der Rest steht als „+3“ dahinter. */
	private const val MAX_SHOWN = 5
	private const val EPISODE_LIMIT = 300

	/**
	 * Sprachen einer Spurart (testbar). [titles]: Spuren je Film bzw. Folge. Eigene Sprachen zuerst, dann
	 * Englisch, dann wie in der Datei. Kommentarspuren zählen nicht als Ton.
	 */
	fun collect(titles: List<List<MediaStream>>, type: MediaStreamType, own: Set<String>): List<Language> {
		// Folgen ganz ohne Spuren (noch nicht eingelesen) sagen nichts aus
		val known = titles.filter { it.isNotEmpty() }
		val perTitle = known.map { streams ->
			streams.filter { it.type == type && !(type == MediaStreamType.AUDIO && TvClientAudio.isCommentary(it)) }
				.groupBy { TvClientSubtitles.normalize(it.language) }
		}
		val languages = perTitle.flatMap { it.keys }.distinct().map { code ->
			val tracks = perTitle.mapNotNull { it[code] }
			Language(
				code = code,
				partial = tracks.size < known.size,
				forced = type == MediaStreamType.SUBTITLE && tracks.all { all -> all.all { TvClientSubtitles.isForced(it) } },
			)
		}
		return languages.sortedBy {
			when (it.code) {
				null -> 3
				in own -> 0
				"en" -> 1
				else -> 2
			}
		}
	}

	private fun line(context: Context, label: Int, languages: List<Language>): String? {
		if (languages.isEmpty()) return null
		val locale = context.resources.configuration.locales[0]
		val names = languages.take(MAX_SHOWN).joinToString(", ") { language ->
			val name = language.code?.let { Locale.forLanguageTag(it).getDisplayLanguage(locale) }?.takeIf { it.isNotBlank() }
				?: context.getString(R.string.lbl_bracket_unknown)
			val notes = listOfNotNull(
				context.getString(R.string.tvclient_languages_forced).takeIf { language.forced },
				context.getString(R.string.tvclient_languages_partial).takeIf { language.partial },
			)
			if (notes.isEmpty()) name else "$name (${notes.joinToString(", ")})"
		}
		val more = languages.size - MAX_SHOWN
		return context.getString(label, if (more > 0) "$names +$more" else names)
	}

	/** Zeilen für Ton und Untertitel, null ohne Angaben (z. B. Live-TV, Personen). */
	fun text(context: Context, titles: List<List<MediaStream>>): String? {
		val own = TvClientSubtitles.ownLanguages()
		return listOfNotNull(
			line(context, R.string.tvclient_languages_audio, collect(titles, MediaStreamType.AUDIO, own)),
			line(context, R.string.tvclient_languages_subtitles, collect(titles, MediaStreamType.SUBTITLE, own)),
		).joinToString("\n").takeIf { it.isNotEmpty() }
	}

	/** Serienseite: Sprachen aller vorhandenen Folgen nachladen; bei Fehlern bleibt die Zeile weg. */
	@JvmStatic
	fun loadSeries(lifecycle: Lifecycle, context: Context, seriesId: UUID, onText: (String) -> Unit) {
		lifecycle.coroutineScope.launch {
			val text = withContext(Dispatchers.IO) {
				runCatching {
					val episodes = KoinJavaComponent.get<ApiClient>(ApiClient::class.java).tvShowsApi.getEpisodes(
						seriesId = seriesId,
						isMissing = false,
						limit = EPISODE_LIMIT,
						fields = setOf(ItemFields.MEDIA_STREAMS),
						enableImages = false,
						enableUserData = false,
					).content.items
					text(context, episodes.map { it.mediaStreams.orEmpty() })
				}.onFailure { Timber.w(it, "Sprachen der Serie nicht verfügbar") }.getOrNull()
			}
			if (text != null) onText(text)
		}
	}
}
