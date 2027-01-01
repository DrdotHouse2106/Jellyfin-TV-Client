package org.jellyfin.androidtv.ui.playback.overlay.action

import android.content.Context
import android.view.Gravity
import android.view.View
import android.widget.PopupMenu
import android.widget.Toast
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.jellyfin.androidtv.R
import org.jellyfin.androidtv.tvclient.WatchTogether
import org.jellyfin.androidtv.ui.playback.PlaybackController
import org.jellyfin.androidtv.ui.playback.overlay.CustomPlaybackTransportControlGlue
import org.jellyfin.androidtv.ui.playback.overlay.VideoPlayerAdapter
import timber.log.Timber

/** Jellyfin-TV-Client: „Auf anderem Fernseher mitgucken“ – Gerät auswählen bzw. Verbindung beenden. */
class WatchTogetherAction(
	context: Context,
	customPlaybackTransportControlGlue: CustomPlaybackTransportControlGlue,
) : CustomAction(context, customPlaybackTransportControlGlue) {
	private var popup: PopupMenu? = null
	private var loading: Job? = null

	init {
		initializeWithIcon(R.drawable.ic_tvclient_together)
	}

	@Suppress("TooGenericExceptionCaught")
	override fun handleClickAction(
		playbackController: PlaybackController,
		videoPlayerAdapter: VideoPlayerAdapter,
		context: Context,
		view: View,
	) {
		dismissPopup()
		val pair = WatchTogether.pair
		if (pair != null) {
			show(videoPlayerAdapter, context, view, listOf(context.getString(R.string.tvclient_pair_stop, pair.name))) { WatchTogether.unpair() }
			return
		}
		val partner = WatchTogether.partnerName
		if (partner != null) {
			val labels = listOf(context.getString(R.string.tvclient_together_stop, partner), context.getString(R.string.tvclient_pair_with, partner))
			show(videoPlayerAdapter, context, view, labels) { if (it == 0) WatchTogether.leave() else WatchTogether.pairWithPartner() }
			return
		}
		loading = ProcessLifecycleOwner.get().lifecycleScope.launch {
			val targets = try {
				WatchTogether.targets()
			} catch (err: CancellationException) {
				throw err
			} catch (err: Exception) {
				Timber.w(err, "Mitgucken: Geräte nicht geladen")
				emptyList()
			}
			when {
				!view.isAttachedToWindow -> Unit
				targets.isEmpty() -> Toast.makeText(context, R.string.tvclient_together_none, Toast.LENGTH_LONG).show()
				else -> {
					// Erst alle einmalig, darunter alle fest gekoppelt
					val labels = targets.map { it.name } + targets.map { context.getString(R.string.tvclient_pair_with, it.name) }
					show(videoPlayerAdapter, context, view, labels) { WatchTogether.start(targets[it % targets.size], always = it >= targets.size) }
				}
			}
		}
	}

	private fun show(adapter: VideoPlayerAdapter, context: Context, view: View, labels: List<String>, onClick: (Int) -> Unit) {
		// Beim Schließen des Players ist das Overlay schon weg
		@Suppress("UNNECESSARY_SAFE_CALL")
		adapter.leanbackOverlayFragment?.setFading(false)
		popup = PopupMenu(context, view, Gravity.END).apply {
			labels.forEachIndexed { index, label -> menu.add(0, index, index, label) }
			setOnDismissListener {
				@Suppress("UNNECESSARY_SAFE_CALL")
				adapter.leanbackOverlayFragment?.setFading(true)
				popup = null
			}
			setOnMenuItemClickListener { item ->
				onClick(item.itemId)
				true
			}
		}
		popup?.show()
	}

	fun dismissPopup() {
		loading?.cancel()
		popup?.dismiss()
	}
}
