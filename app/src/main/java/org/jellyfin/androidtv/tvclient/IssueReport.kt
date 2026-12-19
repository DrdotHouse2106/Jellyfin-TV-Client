package org.jellyfin.androidtv.tvclient

import android.app.AlertDialog
import android.widget.EditText
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import org.jellyfin.androidtv.R
import org.jellyfin.androidtv.auth.repository.UserRepository
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.api.client.extensions.userLibraryApi
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemKind
import org.koin.java.KoinJavaComponent

/** Jellyfin-TV-Client: „Problem melden“ auf Film- und Folgen-Detailseiten – legt eine Meldung (Issue) in Jellyseerr an. */
object IssueReport {
	@JvmStatic
	fun supports(item: BaseItemDto) = item.type == BaseItemKind.MOVIE || item.type == BaseItemKind.EPISODE

	@JvmStatic
	fun show(fragment: Fragment, item: BaseItemDto) {
		val context = fragment.requireContext()
		// Reihenfolge der Auswahl → Jellyseerr-Typ (1 Bild, 2 Ton, 3 Untertitel, 4 Sonstiges)
		val types = intArrayOf(2, 1, 3, 4)
		val labels = arrayOf(R.string.tvclient_issue_audio, R.string.tvclient_issue_video, R.string.tvclient_issue_subtitles, R.string.tvclient_issue_other)
			.map { context.getString(it) }.toTypedArray()
		AlertDialog.Builder(context)
			.setTitle(R.string.tvclient_issue_title)
			.setItems(labels) { _, which ->
				val input = EditText(context).apply { setHint(R.string.tvclient_issue_hint) }
				AlertDialog.Builder(context)
					.setTitle(labels[which])
					.setView(input)
					.setPositiveButton(R.string.tvclient_issue_send) { _, _ ->
						send(fragment, item, types[which], input.text.toString().trim().ifEmpty { labels[which] })
					}
					.setNegativeButton(R.string.lbl_cancel, null)
					.show()
			}
			.show()
	}

	private fun send(fragment: Fragment, item: BaseItemDto, issueType: Int, message: String) {
		val context = fragment.requireContext().applicationContext
		fragment.lifecycleScope.launch {
			// Jellyfin-SDK-Aufrufe blockieren (NetworkOnMainThreadException auf dem Hauptthread)
			val result = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching {
				val api = KoinJavaComponent.get<ApiClient>(ApiClient::class.java)
				checkNotNull(Jellyseerr.detect(api)) { "Jellyseerr nicht eingerichtet" }
				// Folgen werden an der Serie gemeldet, mit Staffel und Folge
				val episode = item.type == BaseItemKind.EPISODE
				val source = api.userLibraryApi.getItem(itemId = if (episode) checkNotNull(item.seriesId) else item.id).content
				val tmdb = checkNotNull(source.providerIds?.entries?.firstOrNull { it.key.equals("Tmdb", true) }?.value?.toIntOrNull()) { "Keine TMDB-Id" }
				val user = KoinJavaComponent.get<UserRepository>(UserRepository::class.java).currentUser.value?.id
				Jellyseerr.reportIssue(
					if (episode) "tv" else "movie", tmdb, issueType, "$message\n\n– gemeldet über Quallenkino",
					if (episode) item.parentIndexNumber else null, if (episode) item.indexNumber else null, user,
				)
			} }
			result.onFailure { android.util.Log.w("Quallenkino", "Melden fehlgeschlagen: $it") }.onSuccess { android.util.Log.i("Quallenkino", "Melden ok") }
			val text = when {
				result.isSuccess -> R.string.tvclient_issue_sent
				(result.exceptionOrNull() as? Jellyseerr.RequestException)?.code == 403 -> R.string.tvclient_issue_forbidden
				else -> R.string.tvclient_issue_failed
			}
			Toast.makeText(context, text, Toast.LENGTH_LONG).show()
		}
	}
}
