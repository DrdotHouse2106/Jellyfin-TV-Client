package org.jellyfin.androidtv.ui

import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.lifecycle.ViewModel
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.jellyfin.androidtv.preference.UserPreferences
import org.jellyfin.androidtv.ui.playback.PlaybackControllerContainer
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemKind
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes

class InteractionTrackerViewModel(
	private val userPreferences: UserPreferences,
	private val playbackControllerContainer: PlaybackControllerContainer
) : ViewModel() {
	// Screensaver

	private var timer: Job? = null
	private var locks = 0

	// Jellyfin-TV-Client: lange keine Eingabe → Gerät darf schlafen (siehe notifyInteraction). Nicht in onCleared
	// abbrechen: Koin liefert immer dieselbe Instanz (single im AppModule), sie lebt nach einem Benutzerwechsel weiter.
	private var idleTimer: Job? = null
	private var idleExpired = false

	// Still Watching

	private var isWatchingEpisodes = false
	private var episodeCount = 0
	private var watchTime = 0L
	private var episodeWasInterrupted: Boolean = false

	// Preferences

	private val inAppEnabled get() = userPreferences[UserPreferences.screensaverInAppEnabled]
	private val timeout get() = userPreferences[UserPreferences.screensaverInAppTimeout].milliseconds
	private val stillWatchingBehavior get() = userPreferences[UserPreferences.stillWatchingBehavior]

	// State

	private val _screensaverVisible = MutableStateFlow(false)
	val visible get() = _screensaverVisible.asStateFlow()

	private val _keepScreenOn = MutableStateFlow(inAppEnabled)
	val keepScreenOn get() = _keepScreenOn.asStateFlow()

	var activityPaused: Boolean = false
		set(value) {
			field = value
			notifyInteraction(canCancel = true, userInitiated = false)
		}

	init {
		notifyInteraction(canCancel = true, userInitiated = false)
	}

	fun getShowStillWatching(): Boolean {
		if (!stillWatchingBehavior.enabled) return false

		if (stillWatchingBehavior.episodeCount > 0 && episodeCount >= stillWatchingBehavior.episodeCount) return true
		if (stillWatchingBehavior.minDuration > Duration.ZERO && watchTime.milliseconds >= stillWatchingBehavior.minDuration) return true

		return false
	}

	fun notifyStartSession(item: BaseItemDto, items: List<BaseItemDto>) {
		// No need to track when only watching 1 episode
		if (item.type == BaseItemKind.EPISODE && items.size > 1) {
			resetSession()
			episodeWasInterrupted = false
		}
	}

	fun notifyStillWatching() {
		resetSession()
	}

	fun onEpisodeWatched() {
		if (!episodeWasInterrupted) episodeCount++
		watchTime += playbackControllerContainer.playbackController?.duration ?: 0
		episodeWasInterrupted = false
	}

	fun notifyStart(item: BaseItemDto) {
		if (item.type == BaseItemKind.EPISODE) isWatchingEpisodes = true
	}

	fun notifyInteraction(canCancel: Boolean, userInitiated: Boolean) {
		// Cancel pending screensaver timer (if any)
		timer?.cancel()

		// Jellyfin-TV-Client: Bildschirm nicht endlos wachhalten. Nach IDLE_LIMIT ohne Eingabe gibt die
		// App den Wakelock frei (außer während einer laufenden Wiedergabe) und beendet eine pausierte
		// Wiedergabe, damit Stick und Jellyfin-Sitzung schlafen können.
		if (userInitiated) idleExpired = false
		if (userInitiated || idleTimer?.isActive != true) {
			idleTimer?.cancel()
			idleTimer = ProcessLifecycleOwner.get().lifecycleScope.launch {
				delay(IDLE_LIMIT)
				onIdleLimit()
			}
		}
		if (idleExpired) {
			_keepScreenOn.value = isVideoPlaying()
			return
		}

		// If watching episodes, reset episode count and watch time
		if (isWatchingEpisodes && userInitiated) {
			resetSession()
			episodeWasInterrupted = true
		}

		// Hide screensaver when interacted with allowed cancellation or when disabled
		if (_screensaverVisible.value && (canCancel || !inAppEnabled || activityPaused)) {
			_screensaverVisible.value = false
		}

		// Create new timer to show screensaver when enabled
		if (inAppEnabled && !activityPaused && locks == 0) {
			timer = ProcessLifecycleOwner.get().lifecycleScope.launch {
				delay(timeout)
				_screensaverVisible.value = true
			}
		}

		// Update KEEP_SCREEN_ON flag value
		_keepScreenOn.value = inAppEnabled || locks > 0
	}

	/**
	 * Create a lock that prevents the screensaver for running until the returned function is called
	 * or the lifecycle is destroyed.
	 *
	 * @return Function to cancel the lock
	 */
	fun addLifecycleLock(lifecycle: Lifecycle): () -> Unit {
		if (lifecycle.currentState == Lifecycle.State.DESTROYED) return {}

		val lock = ScreensaverLock(lifecycle)
		lock.activate()
		return lock::cancel
	}

	private inner class ScreensaverLock(private val lifecycle: Lifecycle) : LifecycleEventObserver {
		private var active: Boolean = false

		override fun onStateChanged(source: LifecycleOwner, event: Lifecycle.Event) {
			if (event == Lifecycle.Event.ON_DESTROY) cancel()
		}

		fun activate() {
			if (active) return
			lifecycle.addObserver(this)
			locks++
			notifyInteraction(canCancel = true, userInitiated = false)
			active = true
		}

		fun cancel() {
			if (!active) return
			locks--
			lifecycle.removeObserver(this)
			notifyInteraction(canCancel = false, userInitiated = false)
			active = false
		}
	}

	private fun isVideoPlaying() = playbackControllerContainer.playbackController?.isPlaying == true

	private fun onIdleLimit() {
		if (isVideoPlaying()) {
			// Film läuft: weiter wachhalten und später erneut prüfen
			idleTimer = ProcessLifecycleOwner.get().lifecycleScope.launch {
				delay(IDLE_LIMIT)
				onIdleLimit()
			}
			return
		}
		idleExpired = true
		// Pausierte Wiedergabe beenden und beim Server abmelden
		playbackControllerContainer.playbackController?.takeIf { it.isPaused }?.endPlayback(true)
		_keepScreenOn.value = false
	}

	private fun resetSession() {
		watchTime = 0L
		episodeCount = 0
	}

	companion object {
		/** So lange ohne Eingabe (und ohne laufende Wiedergabe) bleibt der Bildschirm höchstens an. */
		val IDLE_LIMIT = 30.minutes
	}
}
