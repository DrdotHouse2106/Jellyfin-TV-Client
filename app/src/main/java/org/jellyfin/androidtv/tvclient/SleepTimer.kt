package org.jellyfin.androidtv.tvclient

import android.app.AlertDialog
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.widget.Toast
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.jellyfin.androidtv.R
import org.jellyfin.androidtv.ui.playback.PlaybackController
import org.jellyfin.androidtv.ui.playback.PlaybackControllerContainer
import org.koin.java.KoinJavaComponent
import timber.log.Timber

/**
 * Jellyfin-TV-Client: Einschlaf-Timer (Schnelleinstellungen und Player-Menü, dieselben Stufen wie in der
 * Fernbedienung). Nach der gewählten Zeit hält die App die Wiedergabe an; eine Minute vorher erscheint ein Hinweis
 * mit „Weiterschauen“. „Bis zum Ende der Folge“ spielt die laufende Folge zu Ende und startet keine weitere.
 * Nach dem Anhalten greift die vorhandene Ruhe-Logik (InteractionTrackerViewModel): Ohne Eingabe beendet sie die
 * pausierte Wiedergabe und lässt das Gerät schlafen.
 */
object SleepTimer {
	/** Stufen in Minuten. */
	val MINUTES = listOf(15, 30, 45, 60, 90)

	/** Auswahl „Bis zum Ende der Folge“ (statt einer Minutenzahl). */
	const val END_OF_EPISODE = -1

	/** So lange vor dem Anhalten erscheint der Hinweis. */
	const val WARN_MS = 60_000L

	/** „Bis zum Ende der Folge“ gilt höchstens so lange – ein vergessener Timer beendet nicht den nächsten Abend. */
	const val END_OF_EPISODE_MAX_MS = 6 * 60 * 60 * 1000L

	/** Laufender Timer. [choice]: Minuten oder [END_OF_EPISODE]; [endsAt] bzw. [setAt] in elapsedRealtime-Millisekunden. */
	data class State(val choice: Int, val setAt: Long, val endsAt: Long = 0)

	enum class Phase { RUNNING, WARNING, DUE }

	private val _state = MutableStateFlow<State?>(null)
	val state = _state.asStateFlow()

	/** Wo der Timer gerade steht (testbar). */
	fun phase(endsAt: Long, now: Long, warnMs: Long = WARN_MS): Phase = when {
		now >= endsAt -> Phase.DUE
		now >= endsAt - warnMs -> Phase.WARNING
		else -> Phase.RUNNING
	}

	/** Verbleibende Minuten, aufgerundet („noch 1 Min.“ bis zur letzten Sekunde). */
	fun remainingMinutes(endsAt: Long, now: Long): Int = (((endsAt - now).coerceAtLeast(0) + 59_999) / 60_000).toInt()

	/** Gilt „Bis zum Ende der Folge“ noch? (testbar) */
	fun endOfEpisodeActive(state: State?, now: Long): Boolean =
		state != null && state.choice == END_OF_EPISODE && now - state.setAt in 0..END_OF_EPISODE_MAX_MS

	private val handler by lazy { Handler(Looper.getMainLooper()) }
	private val tick = Runnable { onTick() }
	private var dialog: AlertDialog? = null

	private fun controller(): PlaybackController? = runCatching {
		KoinJavaComponent.get<PlaybackControllerContainer>(PlaybackControllerContainer::class.java).playbackController
	}.getOrNull()

	/** Timer stellen: Minuten, [END_OF_EPISODE] oder 0 für „Aus“. */
	fun set(choice: Int) {
		cancel()
		val now = SystemClock.elapsedRealtime()
		when {
			choice == END_OF_EPISODE -> _state.value = State(choice, now)
			choice > 0 -> {
				_state.value = State(choice, now, now + choice * 60_000L)
				schedule()
			}
		}
	}

	fun cancel() {
		handler.removeCallbacks(tick)
		runCatching { dialog?.dismiss() }
		dialog = null
		_state.value = null
	}

	private fun schedule() {
		val current = _state.value?.takeIf { it.choice > 0 } ?: return
		val now = SystemClock.elapsedRealtime()
		val wait = when (phase(current.endsAt, now)) {
			Phase.RUNNING -> current.endsAt - WARN_MS - now
			Phase.WARNING -> current.endsAt - now
			Phase.DUE -> 0
		}
		handler.removeCallbacks(tick)
		handler.postDelayed(tick, wait.coerceAtLeast(0))
	}

	private fun onTick() {
		val current = _state.value?.takeIf { it.choice > 0 } ?: return
		val controller = controller()
		when (phase(current.endsAt, SystemClock.elapsedRealtime())) {
			Phase.RUNNING -> schedule()
			Phase.WARNING -> {
				if (dialog == null && controller?.isPlaying == true) showWarning(controller)
				schedule()
			}
			Phase.DUE -> {
				cancel()
				// Läuft gerade nichts, ist der Timer einfach abgelaufen
				if (controller?.isPlaying == true) pause(controller)
			}
		}
	}

	private fun pause(controller: PlaybackController) {
		Timber.i("Einschlaf-Timer: Wiedergabe angehalten")
		controller.pause()
		controller.fragment?.context?.let { Toast.makeText(it, R.string.tvclient_sleep_paused, Toast.LENGTH_LONG).show() }
	}

	/** Hinweis kurz vor dem Anhalten – mit den Dialogen der App (wie „Technisches Problem?“). */
	private fun showWarning(controller: PlaybackController) {
		val context = controller.fragment?.context ?: return
		dialog = runCatching {
			AlertDialog.Builder(context)
				.setTitle(R.string.tvclient_sleep_title)
				.setMessage(R.string.tvclient_sleep_warning)
				.setPositiveButton(R.string.tvclient_sleep_continue) { _, _ -> cancel() }
				.setNegativeButton(R.string.tvclient_sleep_pause_now) { _, _ ->
					cancel()
					controller()?.takeIf { it.isPlaying }?.let(::pause)
				}
				.setOnDismissListener { dialog = null }
				.show()
		}.getOrNull()
	}

	/**
	 * Aus dem Player am Ende eines Titels: true = „Bis zum Ende der Folge“ war gestellt – nicht weiterspielen.
	 * Der Timer ist danach aus.
	 */
	@JvmStatic
	fun consumeEndOfEpisode(): Boolean {
		val active = endOfEpisodeActive(_state.value, SystemClock.elapsedRealtime())
		if (_state.value?.choice == END_OF_EPISODE) cancel()
		if (active) Timber.i("Einschlaf-Timer: Ende der Folge – es wird nicht weitergespielt")
		return active
	}
}
