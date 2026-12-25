package org.jellyfin.androidtv.tvclient

import android.os.Bundle
import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.Fragment
import androidx.fragment.compose.content
import kotlinx.coroutines.delay
import org.jellyfin.androidtv.R
import org.jellyfin.androidtv.auth.repository.UserRepository
import org.jellyfin.androidtv.ui.base.JellyfinTheme
import org.jellyfin.androidtv.ui.base.Text
import org.jellyfin.androidtv.ui.composable.AsyncImage
import org.jellyfin.androidtv.ui.navigation.Destinations
import org.jellyfin.androidtv.ui.navigation.NavigationRepository
import org.jellyfin.androidtv.ui.search.composable.SearchTextInput
import org.jellyfin.sdk.api.client.ApiClient
import org.koin.compose.koinInject

/** Jellyfin-TV-Client: Filme und Serien bei Jellyseerr suchen; OK öffnet die Detailseite zum Anfragen. */
class JellyseerrFragment : Fragment() {
	override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?) = content {
		JellyfinTheme {
			JellyseerrScreen()
		}
	}
}

/** Letzte Suche, damit sie nach der Detailseite (Zurück) noch da ist. */
internal object JellyseerrSearchState {
	var query: String = ""

	/** Neu öffnen (über die Navigation): leere Suche, Fokus ins Suchfeld. */
	fun reset() {
		query = ""
	}
}

@Composable
private fun JellyseerrScreen() {
	val context = LocalContext.current
	val api = koinInject<ApiClient>()
	val navigationRepository = koinInject<NavigationRepository>()
	val userRepository = koinInject<UserRepository>()
	val keyboard = LocalSoftwareKeyboardController.current
	var query by remember { mutableStateOf(JellyseerrSearchState.query) }
	val results = remember { mutableStateListOf<Jellyseerr.Media>() }
	var loading by remember { mutableStateOf(true) }
	var error by remember { mutableStateOf<String?>(null) }
	val inputFocus = remember { FocusRequester() }
	val firstResultFocus = remember { FocusRequester() }
	val restoreFocus = remember { FocusRequester() }
	// Beim Zurückkommen von der Detailseite die dort geöffnete Karte
	val returnFocus = rememberReturnFocus()
	val returnKey = returnFocus.restoreKey
	val gridState = androidx.compose.foundation.lazy.grid.rememberLazyGridState()
	var available by remember { mutableStateOf<Boolean?>(null) }
	var initialFocusDone by remember { mutableStateOf(false) }
	// Das Suchfeld ist erst auswählbar, wenn der Fokus gesetzt ist – sonst blitzt beim Öffnen bzw.
	// beim Zurückkommen kurz die Tastatur auf
	var inputFocusable by remember { mutableStateOf(false) }

	fun focusResults() {
		if (results.isEmpty()) return
		keyboard?.hide()
		runCatching { firstResultFocus.requestFocus() }
	}

	suspend fun placeFocus() {
		val index = results.indexOfFirst { "${it.type}-${it.id}" == returnKey }
		val restored = index >= 0 && run {
			gridState.scrollToItem(index)
			delay(100)
			requestFocusRepeatedly(restoreFocus, "Karte")
		}
		val first = !restored && results.isNotEmpty() && run {
			gridState.scrollToItem(0)
			delay(100)
			requestFocusRepeatedly(firstResultFocus, "Anfang")
		}
		if (!restored && !first) {
			inputFocusable = true
			delay(50)
			requestFocusRepeatedly(inputFocus, "Suchfeld")
		}
	}

	// Zurück auf die weiterverwendete Ansicht: Die Treffer stehen noch da, nur der Fokus fehlt
	LaunchedEffect(returnFocus) {
		if (returnFocus.visit > 0 && initialFocusDone) {
			placeFocus()
			inputFocusable = true
		}
	}
	LaunchedEffect(Unit) {
		available = Jellyseerr.detect(api) != null
		if (available != true) {
			error = context.getString(R.string.tvclient_jellyseerr_error)
			loading = false
		}
	}
	LaunchedEffect(query, available) {
		JellyseerrSearchState.query = query
		if (available != true) return@LaunchedEffect
		if (query.isNotBlank()) delay(500)
		loading = true
		error = null
		runCatching {
			if (query.isNotBlank()) Jellyseerr.search(query.trim())
			// Ohne Suchbegriff: Empfehlungen passend zu den eigenen Vorlieben, neuere zuerst
			else JellyseerrDiscover.forYou(api, userRepository.currentUser.value?.id).ifEmpty { Jellyseerr.trending() }
		}
			.onSuccess {
				results.clear()
				results.addAll(it)
				error = null
				// Neue Suche: Treffer von oben zeigen, sonst blieb die alte Scrollposition stehen
				if (initialFocusDone) gridState.scrollToItem(0)
			}
			.onFailure {
				// Neue Eingabe bricht die laufende Suche ab – das ist kein Fehler (sonst stand „nicht möglich“ über den Treffern)
				if (it is kotlinx.coroutines.CancellationException) throw it
				android.util.Log.w("Quallenkino", "Jellyseerr-Abfrage fehlgeschlagen: $it")
				error = context.getString(R.string.tvclient_jellyseerr_error)
			}
		loading = false
		// Zurück von der Detailseite: Fokus wieder auf die zuletzt gewählte Karte. Beim Öffnen: auf „Für dich“ statt ins
		// Suchfeld (sonst geht sofort die Tastatur auf); ins Suchfeld kommt man mit „Hoch“.
		// Die Karte muss dafür komponiert sein (Liste neu geladen bzw. gescrollt) – klappt nichts, Fokus ins Suchfeld.
		// Sonst hatte nach „Zurück“ nichts mehr den Fokus und keine Taste reagierte.
		// Jeweils mehrfach versuchen: Während der Überblendung nimmt die Ansicht den Fokus noch nicht an.
		if (!initialFocusDone) placeFocus()
		initialFocusDone = true
		inputFocusable = true
	}

	Box(Modifier.fillMaxSize().background(Color(0xFF101010))) {
		Column(Modifier.fillMaxSize().padding(horizontal = 48.dp, vertical = 27.dp)) {
			Text(stringResource(R.string.tvclient_jellyseerr_title), fontSize = 28.sp, fontWeight = FontWeight.Bold, color = Color.White)
			Spacer(Modifier.height(12.dp))
			SearchTextInput(
				query = query,
				onQueryChange = { query = it },
				// Suchen-Taste der Tastatur: Tastatur zu, Fokus auf das erste Ergebnis
				onQuerySubmit = { focusResults() },
				modifier = Modifier
					.fillMaxWidth()
					.focusProperties { canFocus = inputFocusable }
					.focusRequester(inputFocus)
					.onPreviewKeyEvent { event ->
						// Runter verlässt das Suchfeld (das Textfeld behält die Taste sonst für sich)
						if (event.type == KeyEventType.KeyDown && (event.key == Key.DirectionDown || event.key == Key.Back) && results.isNotEmpty()) {
							focusResults()
							true
						} else false
					},
			)
			Spacer(Modifier.height(8.dp))
			Text(
				text = when {
					error != null -> error!!
					loading -> stringResource(R.string.tvclient_jellyseerr_loading)
					query.isBlank() && results.isNotEmpty() -> stringResource(R.string.tvclient_jellyseerr_for_you)
					query.isBlank() -> stringResource(R.string.tvclient_jellyseerr_search_hint)
					results.isEmpty() -> stringResource(R.string.tvclient_jellyseerr_nothing)
					else -> ""
				},
				color = Color(0xFFB3B3B3),
			)
			Spacer(Modifier.height(8.dp))
			LazyVerticalGrid(
				state = gridState,
				columns = GridCells.Adaptive(130.dp),
				horizontalArrangement = Arrangement.spacedBy(16.dp),
				verticalArrangement = Arrangement.spacedBy(16.dp),
				// Platz für die vergrößerte Karte, damit sie am Rand nicht abgeschnitten wird
				contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 12.dp, top = 12.dp, end = 12.dp, bottom = 40.dp),
				modifier = Modifier.fillMaxSize(),
			) {
				itemsIndexed(results, key = { _, it -> "${it.type}-${it.id}" }) { index, media ->
					val key = "${media.type}-${media.id}"
					val focusModifier = Modifier
						.then(if (index == 0) Modifier.focusRequester(firstResultFocus) else Modifier)
						.then(if (key == returnKey) Modifier.focusRequester(restoreFocus) else Modifier)
					MediaCard(media, focusModifier) {
						returnFocus.set(key)
						// Beim Zurückkommen bekäme sonst zuerst das Suchfeld den Fokus und öffnete die Tastatur
						inputFocusable = false
						navigationRepository.navigate(Destinations.jellyseerrDetails(media.type, media.id))
					}
				}
			}
		}
	}
}

@Composable
internal fun MediaCard(media: Jellyseerr.Media, modifier: Modifier = Modifier, onClick: () -> Unit) {
	val interaction = remember { MutableInteractionSource() }
	val focused by interaction.collectIsFocusedAsState()
	Column(
		modifier
			// clickable ist selbst fokussierbar und reagiert auf OK (DPAD_CENTER) und Enter
			.clickable(interactionSource = interaction, indication = null, onClick = onClick)
	) {
		Box(
			Modifier
				.fillMaxWidth()
				.aspectRatio(2f / 3f)
				// Nur das Plakat vergrößern, der Text bleibt ruhig
				.scale(if (focused) 1.06f else 1f)
				.clip(RoundedCornerShape(6.dp))
				.background(Color(0xFF262626))
		) {
			if (media.posterUrl != null) {
				// Compose-Bild (nicht AndroidView), damit runde Ecken und Fokusrahmen erhalten bleiben
				coil3.compose.AsyncImage(
					model = media.posterUrl,
					contentDescription = media.title,
					imageLoader = koinInject<coil3.ImageLoader>(),
					contentScale = androidx.compose.ui.layout.ContentScale.Crop,
					modifier = Modifier.fillMaxSize(),
				)
			} else {
				// Kein Plakat: Titel als Platzhalter
				Text(
					media.title,
					color = Color(0xFFB3B3B3),
					textAlign = TextAlign.Center,
					modifier = Modifier.align(Alignment.Center).padding(8.dp),
				)
			}
			StatusBadge(media.status, Modifier.align(Alignment.TopEnd).padding(6.dp))
			// Fokusrahmen über dem Bild, mit denselben runden Ecken
			Box(Modifier.fillMaxSize().border(3.dp, if (focused) Color.White else Color.Transparent, RoundedCornerShape(6.dp)))
		}
		Spacer(Modifier.height(8.dp))
		// Titel: zwei Zeilen fest reserviert, damit alle Karten einer Reihe gleich hoch sind
		Box(Modifier.height(38.dp)) {
			Text(
				media.title,
				maxLines = 2,
				overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
				fontSize = 14.sp,
				lineHeight = 18.sp,
				color = if (focused) Color.White else Color(0xFFB3B3B3),
			)
		}
		Text(media.year.orEmpty(), fontSize = 12.sp, color = Color(0xFF808080))
	}
}

@Composable
fun StatusBadge(status: Jellyseerr.Status, modifier: Modifier = Modifier) {
	val badge = when (status) {
		Jellyseerr.Status.AVAILABLE -> stringResource(R.string.tvclient_jellyseerr_available) to Color(0xFF2E7D32)
		Jellyseerr.Status.PARTIAL -> stringResource(R.string.tvclient_jellyseerr_partial) to Color(0xFF1F5FBF)
		Jellyseerr.Status.REQUESTED -> stringResource(R.string.tvclient_jellyseerr_pending) to Color(0xFFC9961A)
		Jellyseerr.Status.NONE -> null
	} ?: return
	Text(
		badge.first,
		fontSize = 12.sp,
		color = Color.White,
		modifier = modifier.clip(RoundedCornerShape(4.dp)).background(badge.second).padding(horizontal = 6.dp, vertical = 2.dp),
	)
}
