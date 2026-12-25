package org.jellyfin.androidtv.ui.home

import android.os.Bundle
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.leanback.app.RowsSupportFragment
import androidx.leanback.widget.BaseGridView
import androidx.leanback.widget.ListRow
import androidx.leanback.widget.OnItemViewClickedListener
import androidx.leanback.widget.OnItemViewSelectedListener
import androidx.leanback.widget.Presenter
import androidx.leanback.widget.Row
import androidx.leanback.widget.RowPresenter
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.flowWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import org.jellyfin.androidtv.auth.repository.UserRepository
import org.jellyfin.androidtv.constant.CustomMessage
import org.jellyfin.androidtv.constant.ImageType
import org.jellyfin.androidtv.constant.LiveTvOption
import org.jellyfin.androidtv.constant.QueryType
import org.jellyfin.androidtv.data.model.DataRefreshService
import org.jellyfin.androidtv.data.querying.LocalRecommendationsType
import org.jellyfin.androidtv.data.repository.CustomMessageRepository
import org.jellyfin.androidtv.data.repository.NotificationsRepository
import org.jellyfin.androidtv.data.repository.UserViewsRepository
import org.jellyfin.androidtv.data.service.BackgroundService
import org.jellyfin.androidtv.preference.UserPreferences
import org.jellyfin.androidtv.preference.UserSettingPreferences
import org.jellyfin.androidtv.ui.GridButton
import org.jellyfin.androidtv.ui.browsing.CompositeClickedListener
import org.jellyfin.androidtv.ui.browsing.CompositeSelectedListener
import org.jellyfin.androidtv.ui.itemhandling.BaseRowItem
import org.jellyfin.androidtv.ui.itemhandling.ItemLauncher
import org.jellyfin.androidtv.ui.itemhandling.ItemRowAdapter
import org.jellyfin.androidtv.ui.itemhandling.refreshItem
import org.jellyfin.androidtv.ui.navigation.Destinations
import org.jellyfin.androidtv.ui.navigation.NavigationRepository
import org.jellyfin.androidtv.ui.playback.AudioEventListener
import org.jellyfin.androidtv.ui.playback.MediaManager
import org.jellyfin.androidtv.ui.presentation.CardPresenter
import org.jellyfin.androidtv.ui.presentation.MutableObjectAdapter
import org.jellyfin.androidtv.ui.presentation.PositionableListRowPresenter
import org.jellyfin.androidtv.tvclient.DeviceAppsPublisher
import org.jellyfin.androidtv.tvclient.HomeFragmentAppsRow
import org.jellyfin.androidtv.tvclient.HomeFragmentDeviceSettingsRow
import org.jellyfin.androidtv.tvclient.HomeFragmentTop10Row
import org.jellyfin.androidtv.tvclient.HomeHeroState
import org.jellyfin.androidtv.tvclient.Top10
import org.jellyfin.androidtv.tvclient.HomeFragmentWorldsRow
import org.jellyfin.androidtv.tvclient.Worlds
import org.jellyfin.androidtv.tvclient.onWorldClicked
import org.jellyfin.androidtv.tvclient.GenreRows
import org.jellyfin.androidtv.tvclient.HomeRow
import org.jellyfin.androidtv.tvclient.onDeviceCardClicked
import org.jellyfin.androidtv.util.KeyProcessor
import org.jellyfin.playback.core.PlaybackManager
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.api.sockets.subscribe
import org.jellyfin.sdk.model.api.LibraryChangedMessage
import org.jellyfin.sdk.model.api.UserDataChangedMessage
import org.koin.android.ext.android.inject
import timber.log.Timber
import kotlin.time.Duration.Companion.seconds

class HomeRowsFragment : RowsSupportFragment(), AudioEventListener, View.OnKeyListener {
	private val api by inject<ApiClient>()
	private val backgroundService by inject<BackgroundService>()
	private val playbackManager by inject<PlaybackManager>()
	private val mediaManager by inject<MediaManager>()
	private val notificationsRepository by inject<NotificationsRepository>()
	private val userRepository by inject<UserRepository>()
	private val userPreferences by inject<UserPreferences>()
	private val userSettingPreferences by inject<UserSettingPreferences>()
	private val userViewsRepository by inject<UserViewsRepository>()
	private val dataRefreshService by inject<DataRefreshService>()
	private val customMessageRepository by inject<CustomMessageRepository>()
	private val navigationRepository by inject<NavigationRepository>()
	private val itemLauncher by inject<ItemLauncher>()
	private val keyProcessor by inject<KeyProcessor>()

	private val helper by lazy { HomeFragmentHelper(requireContext(), userRepository, userPreferences) }
	private val netflixStyle by lazy { userPreferences[HomeRow.heroPreference] }

	// Data
	private var currentItem: BaseRowItem? = null
	private var currentRow: ListRow? = null
	private var justLoaded = true

	// Special rows
	private val notificationsRow by lazy { NotificationsHomeFragmentRow(lifecycleScope, notificationsRepository) }
	private val nowPlaying by lazy { HomeFragmentNowPlayingRow(lifecycleScope, playbackManager, mediaManager) }

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)

		adapter = MutableObjectAdapter<Row>(PositionableListRowPresenter())
		// Jellyfin-TV-Client: Zeilen mit nur einem Titel als Banner
		org.jellyfin.androidtv.tvclient.SingleBanner.register(adapter)

		lifecycleScope.launch(Dispatchers.IO) {
			val currentUser = withTimeout(30.seconds) {
				userRepository.currentUser.filterNotNull().first()
			}

			// Jellyfin-TV-Client: feste Reihenfolge, jede Zeile einzeln abschaltbar (Einstellungen → Startseite)
			// Jellyfin-TV-Client: Empfehlungszeilen in der Reihenfolge der Tageszeit (Plugin ab 12.36)
			val homeRows = org.jellyfin.androidtv.tvclient.TvClientBehavior.reorder(
				HomeRow.enabled(userPreferences),
				{ row ->
					when (row) {
						HomeRow.RECOMMENDED_MOVIES -> "movies"
						HomeRow.RECOMMENDED_SERIES -> "series"
						HomeRow.RECOMMENDED_LIVE_TV -> "livetv"
						else -> null
					}
				},
				withTimeoutOrNull(1_500) { org.jellyfin.androidtv.tvclient.TvClientBehavior.daypartOrder() },
			)
			val liveTvAccess = currentUser.policy?.enableLiveTvAccess == true
			val sections = withTimeoutOrNull(3_000) { org.jellyfin.androidtv.tvclient.TvClientSections.config() } ?: org.jellyfin.androidtv.tvclient.TvClientSections.Config()

			// Check for coroutine cancellation
			if (!isActive) return@launch

			// App-Liste nur an den eigenen Jellyfin-Server melden, wenn die Zeile „Apps“ eingeschaltet ist
			if (HomeRow.APPS in homeRows) {
				val appContext = requireContext().applicationContext
				lifecycleScope.launch(Dispatchers.IO) { DeviceAppsPublisher.publish(appContext, api) }
			}

			// Jellyfin-TV-Client: alle Zeilen gleichzeitig vorbereiten (Top 10, Welten, Web-Abschnitte und
			// Genres brauchen eigene Abfragen) und in fester Reihenfolge einfügen, sobald sie fertig sind –
			// die oberen Zeilen erscheinen so, ohne auf die langsamste zu warten
			kotlinx.coroutines.coroutineScope {
				val pending = homeRows.map { homeRow ->
					async {
						when (homeRow) {
							HomeRow.RESUME -> listOf(helper.loadResumeVideo())
							HomeRow.NEXT_UP -> listOf(helper.loadNextUp())
							HomeRow.YEAR_REVIEW -> listOfNotNull(org.jellyfin.androidtv.tvclient.YearReview.homeRow())
							HomeRow.SEASONAL -> listOfNotNull(org.jellyfin.androidtv.tvclient.TvClientSections.seasonalRow())
							HomeRow.MOMENTS -> org.jellyfin.androidtv.tvclient.TvClientSections.momentRows()
							HomeRow.MOVIE_SERIES -> listOfNotNull(org.jellyfin.androidtv.tvclient.TvClientSections.movieSeriesRow(getString(org.jellyfin.androidtv.R.string.tvclient_home_movie_series)))
							// Titel und Live-TV-Schalter wie im Web (Plugin ab 12.48)
							HomeRow.RECOMMENDED_MOVIES -> listOf(helper.loadLocalRecommendations(LocalRecommendationsType.MOVIES, sections.moviesTitle))
							HomeRow.RECOMMENDED_SERIES -> listOf(helper.loadLocalRecommendations(LocalRecommendationsType.SERIES, sections.seriesTitle))
							HomeRow.RECOMMENDED_LIVE_TV -> if (liveTvAccess && sections.liveTvRow) listOf(helper.loadLocalRecommendations(LocalRecommendationsType.LIVE_TV, sections.liveTvTitle)) else emptyList()
							HomeRow.UPCOMING -> listOfNotNull(org.jellyfin.androidtv.tvclient.TvClientSections.upcomingRow(getString(org.jellyfin.androidtv.R.string.tvclient_home_upcoming)))
							HomeRow.DISCOVER -> org.jellyfin.androidtv.tvclient.TvClientSections.discoverRows()
							HomeRow.LIVE_TV -> if (liveTvAccess) listOf(HomeFragmentLiveTVRow(requireActivity(), userRepository), helper.loadOnNow()) else emptyList()
							HomeRow.TOP10 -> listOf(HomeFragmentTop10Row(Top10.load(api, currentUser)))
							HomeRow.WORLDS -> listOf(HomeFragmentWorldsRow(Worlds.available(api, currentUser.id)))
							HomeRow.LATEST_MEDIA -> listOf(helper.loadRecentlyAdded(userViewsRepository.views.first()))
							HomeRow.LIBRARIES -> listOf(HomeFragmentViewsRow(small = false))
							HomeRow.GENRES -> GenreRows.loadRows(api, currentUser.id)
							HomeRow.RESUME_AUDIO -> listOf(helper.loadResumeAudio())
							HomeRow.ACTIVE_RECORDINGS -> if (liveTvAccess) listOf(helper.loadLatestLiveTvRecordings()) else emptyList()
							HomeRow.APPS -> listOf(HomeFragmentAppsRow())
							HomeRow.DEVICE -> listOf(HomeFragmentDeviceSettingsRow())
						}
					}
				}

				// Netflix-Ansicht mit kleinen Querformat-Bildern ohne Titel darunter
				val cardPresenter = withContext(Dispatchers.Main) {
					val presenter = if (netflixStyle) CardPresenter(false, ImageType.THUMB, NETFLIX_CARD_HEIGHT) else CardPresenter()
					notificationsRow.addToRowsAdapter(requireContext(), presenter, adapter as MutableObjectAdapter<Row>)
					nowPlaying.addToRowsAdapter(requireContext(), presenter, adapter as MutableObjectAdapter<Row>)
					presenter
				}

				for (job in pending) {
					val rows = job.await()
					if (!isActive) return@coroutineScope
					withContext(Dispatchers.Main) {
						for (row in rows) row.addToRowsAdapter(requireContext(), cardPresenter, adapter as MutableObjectAdapter<Row>)
					}
				}

				// Jellyfin-TV-Client: ganz unten „Alle Titel durchstöbern“ (wie webOS und Web)
				withContext(Dispatchers.Main) {
					org.jellyfin.androidtv.tvclient.HomeFragmentAllTitlesRow().addToRowsAdapter(requireContext(), cardPresenter, adapter as MutableObjectAdapter<Row>)
				}
			}

			withContext(Dispatchers.Main) {
				// Wire up Live TV sibling rows so the On Now row removes the buttons row when empty
				@Suppress("UNCHECKED_CAST")
				val rowsAdapter = adapter as MutableObjectAdapter<Row>
				for (i in 0 until rowsAdapter.size()) {
					val listRow = rowsAdapter.get(i) as? ListRow ?: continue
					val itemAdapter = listRow.adapter as? ItemRowAdapter ?: continue
					if (itemAdapter.queryType == QueryType.LiveTvProgram && i > 0) {
						val previousRow = rowsAdapter.get(i - 1)
						if (previousRow != null) itemAdapter.setSiblingRow(previousRow)
					}
				}
			}
		}

		onItemViewClickedListener = CompositeClickedListener().apply {
			registerListener(ItemViewClickedListener())
			registerListener { _, item, _, _ -> onDeviceCardClicked(requireContext(), item) }
			registerListener { _, item, _, _ -> onWorldClicked(item) }
			registerListener { _, item, _, _ -> org.jellyfin.androidtv.tvclient.onAllTitlesClicked(item) }
			registerListener { _, item, _, _ -> org.jellyfin.androidtv.tvclient.onYearReviewClicked(item) }
			registerListener { _, item, _, _ -> org.jellyfin.androidtv.tvclient.onMovieSeriesClicked(item) }
			registerListener { _, item, _, _ -> org.jellyfin.androidtv.tvclient.onUpcomingClicked(requireContext(), item) }
			registerListener { _, item, _, _ -> org.jellyfin.androidtv.tvclient.onDiscoverClicked(requireContext(), item) }
			registerListener(notificationsRow::onItemClicked)
		}

		onItemViewSelectedListener = CompositeSelectedListener().apply {
			registerListener(ItemViewSelectedListener())
		}

		customMessageRepository.message
			.flowWithLifecycle(lifecycle, Lifecycle.State.RESUMED)
			.onEach { message ->
				when (message) {
					CustomMessage.RefreshCurrentItem -> refreshCurrentItem()
					else -> Unit
				}
			}.launchIn(lifecycleScope)

		lifecycleScope.launch {
			lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
				api.webSocket.subscribe<UserDataChangedMessage>()
					.onEach { refreshRows(force = true, delayed = false) }
					.launchIn(this)

				api.webSocket.subscribe<LibraryChangedMessage>()
					.onEach { refreshRows(force = true, delayed = false) }
					.launchIn(this)
			}
		}

		// Subscribe to Audio messages
		mediaManager.addAudioEventListener(this)
	}

	override fun onKey(v: View?, keyCode: Int, event: KeyEvent?): Boolean {
		if (event?.action != KeyEvent.ACTION_UP) return false
		// Jellyfin-TV-Client: langer OK-Druck (bzw. Menütaste) auf einer Sendung – „Seltener vorschlagen“ …
		val item = currentItem
		val program = item?.baseItem
		if ((keyCode == KeyEvent.KEYCODE_MENU || keyCode == KeyEvent.KEYCODE_BUTTON_Y) &&
			item?.baseRowType == org.jellyfin.androidtv.ui.itemhandling.BaseRowType.LiveTvProgram && program != null
		) {
			val row = currentRow
			org.jellyfin.androidtv.tvclient.LiveTvFeedback.showMenu(
				requireContext(), program,
				onApplied = { kind ->
					removeProgramCards(row, item, kind)
					org.jellyfin.androidtv.tvclient.LiveTvFeedback.consumePendingTitles()
				},
				onUndone = { refreshRows(force = true, delayed = false) },
			)
			return true
		}
		return keyProcessor.handleKey(keyCode, currentItem, activity)
	}

	/** Karte sofort entfernen; bei „Seltener“/„Nie mehr“ alle Ausstrahlungen derselben Sendung auf der Startseite. */
	private fun removeProgramCards(row: ListRow?, item: BaseRowItem, kind: org.jellyfin.androidtv.tvclient.LiveTvFeedback.Kind) {
		val program = item.baseItem ?: return
		val title = org.jellyfin.androidtv.tvclient.LiveTvFeedback.titleOf(program)
		if (kind == org.jellyfin.androidtv.tvclient.LiveTvFeedback.Kind.LESS_GENRE || title == null) {
			(row?.adapter as? ItemRowAdapter)?.remove(item)
		} else {
			repeat(adapter.size()) { i ->
				val rowAdapter = (adapter[i] as? ListRow)?.adapter as? ItemRowAdapter ?: return@repeat
				(0 until rowAdapter.size()).mapNotNull { rowAdapter.get(it) as? BaseRowItem }
					.filter { it.baseRowType == org.jellyfin.androidtv.ui.itemhandling.BaseRowType.LiveTvProgram }
					.filter { other -> other.baseItem?.let { org.jellyfin.androidtv.tvclient.LiveTvFeedback.titleOf(it) }.equals(title, ignoreCase = true) }
					.forEach { rowAdapter.remove(it) }
			}
		}
		if (currentItem === item) currentItem = null
	}

	override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
		super.onViewCreated(view, savedInstanceState)

		// Jellyfin-TV-Client: Netflix-Ansicht – die ausgewählte Zeile steht ganz oben, die Zeile davor
		// verschwindet vollständig unter dem Infobereich
		// Jellyfin-TV-Client: Zeilen nicht fokussierbar, solange das Banner beim Start den Fokus hält
		// (auch die Liste selbst, sonst nimmt sie den Fokus ohne sichtbare Auswahl an)
		HomeHeroState.rowsFocusBlocked
			.onEach { blocked ->
				verticalGridView?.apply {
					descendantFocusability = if (blocked) ViewGroup.FOCUS_BLOCK_DESCENDANTS else ViewGroup.FOCUS_AFTER_DESCENDANTS
					isFocusable = !blocked
				}
			}
			.launchIn(viewLifecycleOwner.lifecycleScope)

		// Fokus kommt in die Zeilen: Infobereich zeigt die dort ausgewählte Karte
		val focusListener = android.view.ViewTreeObserver.OnGlobalFocusChangeListener { _, newFocus ->
			val grid = verticalGridView ?: return@OnGlobalFocusChangeListener
			// Für die Trailer-Vorschau in den Reihen: nur solange eine Karte der Reihen den Fokus hat
			HomeHeroState.rowsFocused.value = newFocus != null && newFocus !== grid && isDescendant(grid, newFocus)
			if (newFocus != null && newFocus !== grid && isDescendant(grid, newFocus)) {
				HomeHeroState.world.value = selectedWorld
				HomeHeroState.card.value = selectedCard
				if (selectedWorld == null && selectedCard == null && selectedHeroItem != null && HomeHeroState.item.value?.id != selectedHeroItem?.id) HomeHeroState.item.value = selectedHeroItem
			}
		}
		view.viewTreeObserver.addOnGlobalFocusChangeListener(focusListener)
		viewLifecycleOwner.lifecycle.addObserver(object : androidx.lifecycle.DefaultLifecycleObserver {
			override fun onPause(owner: androidx.lifecycle.LifecycleOwner) {
				// Seite verlassen (Detailseite, Player): Vorschau aus
				HomeHeroState.rowsFocused.value = false
			}

			override fun onDestroy(owner: androidx.lifecycle.LifecycleOwner) {
				HomeHeroState.rowsFocused.value = false
				if (view.viewTreeObserver.isAlive) view.viewTreeObserver.removeOnGlobalFocusChangeListener(focusListener)
			}
		})

		if (netflixStyle) verticalGridView?.apply {
			windowAlignment = BaseGridView.WINDOW_ALIGN_NO_EDGE
			windowAlignmentOffset = 0
			windowAlignmentOffsetPercent = 0f
			itemAlignmentOffset = 0
			itemAlignmentOffsetPercent = 0f
		}
	}

	private fun isDescendant(parent: View, child: View): Boolean {
		var current: android.view.ViewParent? = child.parent
		while (current != null) {
			if (current === parent) return true
			current = current.parent
		}
		return false
	}

	override fun onResume() {
		super.onResume()

		//React to deletion
		if (currentRow != null && currentItem != null && currentItem?.baseItem != null && currentItem!!.baseItem!!.id == dataRefreshService.lastDeletedItemId) {
			(currentRow!!.adapter as ItemRowAdapter).remove(currentItem)
			currentItem = null
			dataRefreshService.lastDeletedItemId = null
		}

		// Jellyfin-TV-Client: auf der Sendungsseite „Seltener“/„Nie mehr“ gewählt – Karten gleich entfernen
		org.jellyfin.androidtv.tvclient.LiveTvFeedback.consumePendingTitles().takeIf { it.isNotEmpty() }?.let { titles ->
			repeat(adapter.size()) { i ->
				val rowAdapter = (adapter[i] as? ListRow)?.adapter as? ItemRowAdapter ?: return@repeat
				(0 until rowAdapter.size()).mapNotNull { rowAdapter.get(it) as? BaseRowItem }
					.filter { it.baseRowType == org.jellyfin.androidtv.ui.itemhandling.BaseRowType.LiveTvProgram }
					.filter { other -> other.baseItem?.let { org.jellyfin.androidtv.tvclient.LiveTvFeedback.titleOf(it)?.lowercase() } in titles }
					.forEach { rowAdapter.remove(it) }
			}
		}

		if (!justLoaded) {
			//Re-retrieve anything that needs it but delay slightly so we don't take away gui landing
			refreshCurrentItem()
			refreshRows()
		} else {
			justLoaded = false
		}

		// Update audio queue
		Timber.i("Updating audio queue in HomeFragment (onResume)")
		nowPlaying.update(requireContext(), adapter as MutableObjectAdapter<Row>)
	}

	override fun onQueueStatusChanged(hasQueue: Boolean) {
		if (activity == null || requireActivity().isFinishing) return

		Timber.i("Updating audio queue in HomeFragment (onQueueStatusChanged)")
		nowPlaying.update(requireContext(), adapter as MutableObjectAdapter<Row>)
	}

	private fun refreshRows(force: Boolean = false, delayed: Boolean = true) {
		lifecycleScope.launch(Dispatchers.IO) {
			if (delayed) delay(1.5.seconds)

			repeat(adapter.size()) { i ->
				val rowAdapter = (adapter[i] as? ListRow)?.adapter as? ItemRowAdapter
				if (force) rowAdapter?.Retrieve()
				else rowAdapter?.ReRetrieveIfNeeded()
			}
		}
	}

	private fun refreshCurrentItem() {
		val adapter = currentRow?.adapter as? ItemRowAdapter ?: return
		val item = currentItem ?: return

		Timber.i("Refresh item ${item.getFullName(requireContext())}")
		adapter.refreshItem(api, this, item)
	}

	override fun onDestroy() {
		super.onDestroy()

		mediaManager.removeAudioEventListener(this)
	}

	private inner class ItemViewClickedListener : OnItemViewClickedListener {
		override fun onItemClicked(
			itemViewHolder: Presenter.ViewHolder?,
			item: Any?,
			rowViewHolder: RowPresenter.ViewHolder?,
			row: Row?,
		) {
			if (item is GridButton) {
				when (item.id) {
					LiveTvOption.LIVE_TV_GUIDE_OPTION_ID -> navigationRepository.navigate(Destinations.liveTvGuide)
					LiveTvOption.LIVE_TV_SCHEDULE_OPTION_ID -> navigationRepository.navigate(Destinations.liveTvSchedule)
					LiveTvOption.LIVE_TV_RECORDINGS_OPTION_ID -> navigationRepository.navigate(Destinations.liveTvRecordings)
					LiveTvOption.LIVE_TV_SERIES_OPTION_ID -> navigationRepository.navigate(Destinations.liveTvSeriesRecordings)
				}
			}

			if (item !is BaseRowItem) return
			if (row !is ListRow) return
			@Suppress("UNCHECKED_CAST")
			itemLauncher.launch(item, row.adapter as MutableObjectAdapter<Any>, requireContext())
		}
	}

	private inner class ItemViewSelectedListener : OnItemViewSelectedListener {
		override fun onItemSelected(
			itemViewHolder: Presenter.ViewHolder?,
			item: Any?,
			rowViewHolder: RowPresenter.ViewHolder?,
			row: Row?,
		) {
			// Jellyfin-TV-Client: Infobereich oben (Netflix-Ansicht) zeigt den ausgewählten Titel – aber nur,
			// wenn die Zeilen den Fokus haben. Leanback wählt beim Laden schon die erste Karte aus; das darf
			// das Banner nicht überschreiben. Welt-Kacheln haben keinen eigenen Titel.
			// Nie auf leer setzen (Leanback meldet beim Neuaufbau der Zeilen auch „nichts ausgewählt“)
			(item as? BaseRowItem)?.baseItem?.let { selectedHeroItem = it }
			// Netflix-Ansicht: Die ausgewählte Reihe steht oben bündig – ohne Versatz rutschte ihr Titel nach oben
			// aus dem Bild (wirkte, als verschwinde er beim Fokus). Darum um die Höhe des Reihentitels tiefer ausrichten.
			if (netflixStyle) verticalGridView?.let { grid ->
				val header = rowViewHolder?.headerViewHolder?.view
				val offset = if (header != null && header.isVisible) header.height else 0
				if (grid.windowAlignmentOffset != offset) grid.windowAlignmentOffset = offset
			}
			// Für das Client-Log der Trailer-Vorschau: in welcher Reihe die Karte steht
			(row as? ListRow)?.headerItem?.name?.let { HomeHeroState.rowTitle.value = it }
			// Vorschau nur für den Titel, der wirklich zur ausgewählten Karte gehört (nicht für Entdecken-, Welt- oder
			// Radarr-Karten, bei denen der Infobereich noch den vorigen Titel zeigt)
			HomeHeroState.rowItemId.value = when (item) {
				is BaseRowItem -> item.baseItem?.id
				is org.jellyfin.androidtv.tvclient.TvClientSections.Upcoming -> item.series?.id
				is org.jellyfin.androidtv.tvclient.TvClientSections.MovieSeries -> item.next?.id
				is org.jellyfin.androidtv.tvclient.YearReviewLink -> item.topItem?.id
				else -> null
			}
			// Demnächst: Folge → Infobereich zeigt die Serie
			(item as? org.jellyfin.androidtv.tvclient.TvClientSections.Upcoming)?.series?.let { series ->
				selectedHeroItem = series
				selectedWorld = null
				if (verticalGridView?.hasFocus() == true) {
					HomeHeroState.world.value = null
					HomeHeroState.item.value = series
				}
			}
			// Filmreihe: Infobereich zeigt den nächsten Teil (mit „1 von 3 gesehen · Weiter mit Teil 2“)
			(item as? org.jellyfin.androidtv.tvclient.TvClientSections.MovieSeries)?.next?.let { next ->
				selectedHeroItem = next
				selectedWorld = null
				if (verticalGridView?.hasFocus() == true) {
					HomeHeroState.world.value = null
					HomeHeroState.item.value = next
				}
			}
			// Dein Kinojahr: Infobereich zeigt den meistgesehenen Titel statt des zuvor ausgewählten
			(item as? org.jellyfin.androidtv.tvclient.YearReviewLink)?.topItem?.let { top ->
				selectedHeroItem = top
				selectedWorld = null
				if (verticalGridView?.hasFocus() == true) {
					HomeHeroState.world.value = null
					HomeHeroState.item.value = top
				}
			}
			// Karte ohne Titel auf dem Server (Kinostart, Neuheit …): Infobereich zeigt ihre eigenen Angaben
			if (item != null) {
				selectedCard = context?.let { org.jellyfin.androidtv.tvclient.HeroCard.of(it, item) }
				if (selectedCard != null) selectedWorld = null
				if (verticalGridView?.hasFocus() == true) {
					if (selectedCard != null) HomeHeroState.world.value = null
					HomeHeroState.card.value = selectedCard
				}
			}
			// Welt-Kachel: Infobereich zeigt die Welt; sonst die ausgewählte Karte
			if (item is Worlds.World || item is BaseRowItem) selectedWorld = item as? Worlds.World
			if (verticalGridView?.hasFocus() == true) {
				if (item is Worlds.World) HomeHeroState.world.value = item
				else if (item is BaseRowItem) {
					HomeHeroState.world.value = null
					HomeHeroState.item.value = selectedHeroItem
				}
			}

			if (item !is BaseRowItem) {
				currentItem = null
				//fill in default background
				backgroundService.clearBackgrounds()
			} else {
				currentItem = item
				currentRow = row as ListRow

				val itemRowAdapter = row.adapter as? ItemRowAdapter
				itemRowAdapter?.loadMoreItemsIfNeeded(itemRowAdapter.indexOf(item))

				// In der Netflix-Ansicht zeigt der Infobereich das Bild selbst
				if (netflixStyle) backgroundService.clearBackgrounds() else backgroundService.setBackground(item.baseItem)
			}
		}
	}

	// Jellyfin-TV-Client: zuletzt ausgewählte Karte (für den Infobereich, sobald die Zeilen den Fokus bekommen)
	private var selectedHeroItem: org.jellyfin.sdk.model.api.BaseItemDto? = null
	private var selectedWorld: Worlds.World? = null
	private var selectedCard: org.jellyfin.androidtv.tvclient.HeroCard? = null

	private companion object {
		// Höhe der Querformat-Karten in der Netflix-Ansicht (dp)
		const val NETFLIX_CARD_HEIGHT = 95
	}
}
