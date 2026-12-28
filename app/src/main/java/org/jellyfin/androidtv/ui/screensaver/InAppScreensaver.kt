package org.jellyfin.androidtv.ui.screensaver

import androidx.activity.compose.LocalActivity
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import org.jellyfin.androidtv.integration.dream.composable.DreamHost
import org.jellyfin.androidtv.ui.InteractionTrackerViewModel
import org.jellyfin.androidtv.tvclient.ScreensaverDetails
import org.jellyfin.androidtv.ui.base.dialog.DialogBase
import org.jellyfin.androidtv.ui.navigation.Destinations
import org.jellyfin.androidtv.ui.navigation.NavigationRepository
import org.jellyfin.androidtv.ui.playback.PlaybackControllerContainer
import org.jellyfin.androidtv.util.isMediaSessionKeyEvent
import org.koin.androidx.compose.koinViewModel
import org.koin.compose.koinInject

@Composable
fun InAppScreensaver() {
	val interactionTrackerViewModel = koinViewModel<InteractionTrackerViewModel>()
	val visible by interactionTrackerViewModel.visible.collectAsState()
	val navigationRepository = koinInject<NavigationRepository>()
	val playbackControllerContainer = koinInject<PlaybackControllerContainer>()
	val activity = LocalActivity.current

	DialogBase(
		visible = visible,
		onDismissRequest = {
			interactionTrackerViewModel.notifyInteraction(canCancel = true, userInitiated = false)
		},
		scrimColor = Color.Black,
		enterTransition = fadeIn(tween(1_000)),
		exitTransition = fadeOut(tween(1_000)),
		modifier = Modifier
			.fillMaxSize()
			.clickable(
				interactionSource = remember { MutableInteractionSource() },
				indication = null,
			) {
				interactionTrackerViewModel.notifyInteraction(canCancel = true, userInitiated = false)
			}
			.onKeyEvent { event ->
				// Jellyfin-TV-Client: OK im Bildschirmschoner öffnet den gezeigten Titel. Liegt ein Player darunter
				// (z. B. pausiert), nur den Schoner schließen – eine Detailseite über dem Player brachte die App zum Hängen.
				if (ScreensaverDetails.isOk(event.nativeKeyEvent.keyCode)) {
					if (event.type == KeyEventType.KeyUp) {
						interactionTrackerViewModel.notifyInteraction(canCancel = true, userInitiated = true)
						val itemId = ScreensaverDetails.current.value
						val playerActive = playbackControllerContainer.playbackController?.hasFragment() == true
						if (itemId != null && !playerActive) navigationRepository.navigate(Destinations.itemDetails(itemId))
					}
					return@onKeyEvent true
				}
				if (event.nativeKeyEvent.isMediaSessionKeyEvent()) {
					// Forward media keys to the activity behind the screensaver window so the player can handle them
					activity?.dispatchKeyEvent(event.nativeKeyEvent) ?: false
				} else {
					interactionTrackerViewModel.notifyInteraction(
						canCancel = event.type == KeyEventType.KeyUp,
						userInitiated = true,
					)
					false
				}
			}
	) {
		DreamHost()
	}
}
