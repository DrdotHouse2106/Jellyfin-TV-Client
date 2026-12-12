package org.jellyfin.androidtv.ui.playback.overlay.action

import android.content.Context
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.widget.PopupMenu
import org.jellyfin.androidtv.R
import org.jellyfin.androidtv.tvclient.SleepTimer
import org.jellyfin.androidtv.ui.playback.PlaybackController
import org.jellyfin.androidtv.ui.playback.overlay.CustomPlaybackTransportControlGlue
import org.jellyfin.androidtv.ui.playback.overlay.VideoPlayerAdapter

/** Jellyfin-TV-Client: „Einschlaf-Timer“ im Player – dieselben Stufen wie in den Schnelleinstellungen. */
class SleepTimerAction(
	context: Context,
	customPlaybackTransportControlGlue: CustomPlaybackTransportControlGlue,
) : CustomAction(context, customPlaybackTransportControlGlue) {
	private var popup: PopupMenu? = null

	init {
		initializeWithIcon(R.drawable.ic_time)
	}

	override fun handleClickAction(
		playbackController: PlaybackController,
		videoPlayerAdapter: VideoPlayerAdapter,
		context: Context,
		view: View,
	) {
		videoPlayerAdapter.leanbackOverlayFragment.setFading(false)
		dismissPopup()
		val current = SleepTimer.state.value
		// Bei Live-TV gibt es keine „Folge“, die enden könnte
		val choices = listOf(0) + SleepTimer.MINUTES + if (playbackController.isLiveTv) emptyList() else listOf(SleepTimer.END_OF_EPISODE)
		popup = PopupMenu(context, view, Gravity.END).apply {
			choices.forEachIndexed { index, choice ->
				val label = when (choice) {
					0 -> context.getString(R.string.tvclient_quick_off)
					SleepTimer.END_OF_EPISODE -> context.getString(R.string.tvclient_sleep_end_of_episode)
					else -> context.getString(R.string.tvclient_quick_minutes, choice.toString())
				}
				// Beim laufenden Timer steht die Restzeit dabei
				val remaining = current?.takeIf { it.choice == choice && choice > 0 }
					?.let { " (" + context.getString(R.string.tvclient_sleep_remaining, SleepTimer.remainingMinutes(it.endsAt, SystemClock.elapsedRealtime())) + ")" }
				menu.add(0, index, index, label + remaining.orEmpty())
			}
			menu.setGroupCheckable(0, true, true)
			menu.getItem(choices.indexOf(current?.choice ?: 0).coerceAtLeast(0)).isChecked = true
			setOnDismissListener {
				videoPlayerAdapter.leanbackOverlayFragment.setFading(true)
				popup = null
			}
			setOnMenuItemClickListener { item ->
				SleepTimer.set(choices[item.itemId])
				true
			}
		}
		popup?.show()
	}

	fun dismissPopup() {
		popup?.dismiss()
	}
}
