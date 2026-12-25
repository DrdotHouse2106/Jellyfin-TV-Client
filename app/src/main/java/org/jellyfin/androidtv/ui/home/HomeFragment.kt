package org.jellyfin.androidtv.ui.home

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.unit.dp
import androidx.fragment.app.Fragment
import androidx.leanback.widget.ListRowPresenter
import androidx.fragment.compose.AndroidFragment
import androidx.fragment.compose.content
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.flowWithLifecycle
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import org.jellyfin.androidtv.auth.repository.ServerRepository
import org.jellyfin.androidtv.auth.repository.SessionRepository
import org.jellyfin.androidtv.data.repository.NotificationsRepository
import org.jellyfin.androidtv.preference.UserPreferences
import org.jellyfin.androidtv.tvclient.HomeBillboard
import org.jellyfin.androidtv.tvclient.HomeBillboardButtons
import org.jellyfin.androidtv.tvclient.HomeHero
import org.jellyfin.androidtv.tvclient.HomeHeroState
import org.jellyfin.androidtv.tvclient.RecommendationReasons
import org.jellyfin.androidtv.tvclient.HomeRow
import org.jellyfin.androidtv.tvclient.SideRail
import org.jellyfin.androidtv.tvclient.HomeHeroBackdrop
import org.jellyfin.androidtv.ui.base.JellyfinTheme
import org.jellyfin.androidtv.ui.shared.toolbar.MainToolbar
import org.jellyfin.androidtv.ui.shared.toolbar.MainToolbarActiveButton
import org.jellyfin.androidtv.ui.shared.toolbar.ToolbarClock
import org.koin.android.ext.android.inject
import org.koin.compose.koinInject
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.model.api.BaseItemDto

private const val BILLBOARD_FOCUS_GUARD_MS = 20_000L

class HomeFragment : Fragment() {
	private val sessionRepository by inject<SessionRepository>()
	private val serverRepository by inject<ServerRepository>()
	private val notificationRepository by inject<NotificationsRepository>()
	private val userPreferences by inject<UserPreferences>()

	// Jellyfin-TV-Client: Banner schon einmal gestartet? Dann beim Zurückkehren keinen Fokus mehr erzwingen.
	private var billboardStarted = false

	override fun onCreateView(
		inflater: LayoutInflater,
		container: ViewGroup?,
		savedInstanceState: Bundle?
	) = content {
		val rowsFocusRequester = remember { FocusRequester() }
		val showHero = remember { userPreferences[HomeRow.heroPreference] }
		// Jellyfin-TV-Client: beim ersten Öffnen mit Banner nicht in die Zeilen (sonst hält deren onExit
		// den Fokus fest und „Abspielen“ bekommt ihn nie); nach „Zurück“ wie gewohnt in die Zeilen
		LaunchedEffect(rowsFocusRequester) { if (!showHero || billboardStarted) rowsFocusRequester.requestFocus() }

		// Jellyfin-TV-Client: Billboard mit wechselnden Vorschlägen (Netflix-Ansicht)
		val api = koinInject<ApiClient>()
		val composeView = androidx.compose.ui.platform.LocalView.current
		val billboardFocusRequester = remember { FocusRequester() }
		val railHomeFocusRequester = remember { FocusRequester() }
		var billboardItems by remember { mutableStateOf<List<BaseItemDto>>(emptyList()) }
		var billboardFocused by remember { mutableStateOf(false) }
		val buttonsAlpha by androidx.compose.animation.core.animateFloatAsState(
			targetValue = if (billboardFocused) 1f else 0f,
			animationSpec = androidx.compose.animation.core.tween(250),
			label = "BillboardButtonsAlpha",
		)
		// Hat der Benutzer schon eine Taste gedrückt? Dann wird ihm der Fokus nicht mehr weggenommen.
		var userInteracted by remember { mutableStateOf(false) }
		val billboardScope = androidx.compose.runtime.rememberCoroutineScope()
		// Jellyfin-TV-Client: Begründungen der Empfehlungen (Plugin Local Recommendations ab 12.9.0)
		LaunchedEffect(Unit) { RecommendationReasons.refresh(api) }
		if (showHero) LaunchedEffect(Unit) {
			// Zurück von einer anderen Seite: Fokus und Titel bleiben, wo sie waren
			val firstStart = !billboardStarted
			billboardStarted = true
			if (firstStart) HomeHeroState.rowsFocusBlocked.value = true
			// Sofort das Banner vom letzten Start zeigen, frisch geladen wird im Hintergrund
			val cachedItems = withContext(Dispatchers.IO) { HomeBillboard.cached(api) }
			if (cachedItems.isNotEmpty()) {
				billboardItems = cachedItems
				if (firstStart) HomeHeroState.item.value = cachedItems.first()
				launch {
					HomeBillboard.load(api).takeIf { it.isNotEmpty() }?.let { billboardItems = it }
				}
			} else {
				billboardItems = HomeBillboard.load(api)
			}
			if (billboardItems.isEmpty() || !firstStart) HomeHeroState.rowsFocusBlocked.value = false
			if (billboardItems.isEmpty() && firstStart) runCatching { rowsFocusRequester.requestFocus() }
			if (firstStart && billboardItems.isNotEmpty()) {
				HomeHeroState.item.value = billboardItems.first()
				// Beim Öffnen (z. B. nach dem Anmelden) auf „Abspielen“ im Banner starten. Die Zeilen laden
				// danach noch und holen sich dabei sonst den Fokus – deshalb einige Sekunden lang den Fokus
				// zurück ins Banner holen, solange niemand eine Taste gedrückt hat.
				val until = System.currentTimeMillis() + BILLBOARD_FOCUS_GUARD_MS
				while (!userInteracted && System.currentTimeMillis() < until) {
					// Compose kann sich für fokussiert halten, obwohl Android den Fokus nirgends hat (die Zeilen
					// waren beim Start kurz fokussiert und sind dann gesperrt worden) – dann beide neu setzen
					val viewFocused = composeView.hasFocus()
					if (!billboardFocused || !viewFocused) runCatching {
						if (!viewFocused) composeView.requestFocus()
						billboardFocusRequester.requestFocus()
					}
					delay(100)
				}
			} else if (HomeHeroState.item.value == null && billboardItems.isNotEmpty()) {
				// Zurück auf die Startseite mit leerem Infobereich: wieder den Banner-Titel zeigen
				HomeHeroState.item.value = billboardItems.first()
			}
		}

		JellyfinTheme {
			Box(
				Modifier
					.fillMaxSize()
					.onPreviewKeyEvent {
						// Erste Taste: Zeilen wieder freigeben (vor der Fokussuche, damit „Runter“ klappt)
						userInteracted = true
						HomeHeroState.rowsFocusBlocked.value = false
						false
					}
			) {
				// Jellyfin-TV-Client: Netflix-Ansicht – Bild oben rechts, Navigation links, Infobereich oben
				if (showHero) HomeHeroBackdrop()

				Row(Modifier.fillMaxSize()) {
					// „Rechts“ aus der Navigation führt zurück ins Banner (wenn es da ist), sonst in die Zeilen
					if (showHero) SideRail(
						contentFocusRequester = if (billboardItems.isNotEmpty()) billboardFocusRequester else rowsFocusRequester,
						homeFocusRequester = railHomeFocusRequester,
					)

					Column(Modifier.weight(1f)) {
						if (showHero) {
							HomeHero(Modifier.fillMaxWidth().height(200.dp))
							HomeBillboardButtons(
								items = billboardItems,
								onLater = { later ->
									billboardItems = billboardItems.filter { it.id != later.id }
									billboardScope.launch { HomeBillboard.load(api).takeIf { it.isNotEmpty() }?.let { billboardItems = it } }
								},
								modifier = Modifier
									.padding(start = 28.dp, top = 4.dp, bottom = 12.dp)
									.onFocusChanged {
										billboardFocused = it.hasFocus
										HomeHeroState.billboardFocused.value = it.hasFocus
										// Zurück im Banner: wieder der Titel statt einer Welt
										if (it.hasFocus) {
											HomeHeroState.world.value = null
											HomeHeroState.card.value = null
										}
									}
									// Knöpfe nur zeigen, solange der Fokus im Banner ist (Platz bleibt, nichts springt);
									// „Hoch“ aus der ersten Reihe holt sie zurück
									.alpha(buttonsAlpha),
								focusRequester = billboardFocusRequester,
								downFocusRequester = rowsFocusRequester,
								leftFocusRequester = railHomeFocusRequester,
							)
						} else {
							MainToolbar(MainToolbarActiveButton.Home)
						}

						// The leanback code has its own awful focus handling that doesn't work properly with Compose view inteop to workaround this
						// issue we add custom behavior that only allows focus exit when the current selected row is the first one. Additionally when
						// we do switch the focus, we reset the leanback state so it won't cause weird behavior when focus is regained
						var rowsSupportFragment by remember { mutableStateOf<HomeRowsFragment?>(null) }
						AndroidFragment<HomeRowsFragment>(
							modifier = Modifier
								.focusGroup()
								.focusRequester(rowsFocusRequester)
								.focusProperties {
									onExit = {
										val isFirstRowSelected = rowsSupportFragment?.selectedPosition?.let { it <= 0 } ?: false
										when {
											// Beim Start (Zeilen noch gesperrt) darf der Fokus immer ins Banner
											HomeHeroState.rowsFocusBlocked.value -> rowsSupportFragment?.verticalGridView?.clearFocus()
											// Netflix-Ansicht: mit „Links“ in die Navigation am Rand – nur vom ersten Titel einer Zeile.
											// Der Fokus der Zeilen wird dabei gelöscht, sonst öffnet OK weiterhin den zuletzt gewählten Titel.
											showHero && requestedFocusDirection == FocusDirection.Left -> {
												val fragment = rowsSupportFragment
												val rowHolder = fragment?.getRowViewHolder(fragment.selectedPosition) as? ListRowPresenter.ViewHolder
												val column = rowHolder?.gridView?.selectedPosition ?: 0
												if (column > 0) cancelFocusChange()
												else fragment?.verticalGridView?.clearFocus()
											}
											// Netflix-Ansicht: aus der ersten Zeile mit „Hoch“ zu den Billboard-Knöpfen
											requestedFocusDirection != FocusDirection.Up || !isFirstRowSelected -> cancelFocusChange()
											else -> {
												rowsSupportFragment?.selectedPosition = 0
												rowsSupportFragment?.verticalGridView?.clearFocus()
											}
										}
									}
								}
								.fillMaxSize(),
							maxLifecycle = Lifecycle.State.RESUMED,
							onUpdate = { fragment ->
								rowsSupportFragment = fragment
							}
						)
					}
				}

				if (showHero) {
					ToolbarClock(
						Modifier
							.align(Alignment.TopEnd)
							.padding(top = 24.dp, end = 48.dp)
					)
				}
			}
		}
	}

	override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
		super.onViewCreated(view, savedInstanceState)

		sessionRepository.currentSession
			.flowWithLifecycle(viewLifecycleOwner.lifecycle, Lifecycle.State.STARTED)
			.map { session ->
				if (session == null) null
				else serverRepository.getServer(session.serverId)
			}
			.onEach { server ->
				notificationRepository.updateServerNotifications(server)
			}
			.launchIn(viewLifecycleOwner.lifecycleScope)
	}
}
