package org.jellyfin.androidtv.ui.composable.compat

import android.content.Context
import android.view.View
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.withStarted
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import org.jellyfin.androidtv.ui.browsing.DestinationFragmentView
import org.jellyfin.androidtv.ui.navigation.NavigationAction
import org.jellyfin.androidtv.ui.navigation.NavigationRepository
import org.koin.compose.koinInject

@Composable
fun AppNavigationHost(
	modifier: Modifier = Modifier,
	navigationRepository: NavigationRepository = koinInject(),
) {
	val factory = remember { AppNavigationHostViewFactory() }
	val lifecycle = LocalLifecycleOwner.current.lifecycle

	val canGoBack by remember {
		navigationRepository.currentAction.map { navigationRepository.canGoBack }.distinctUntilChanged()
	}.collectAsState(navigationRepository.canGoBack)

	// Jellyfin-TV-Client: Auch der Verlauf der Ansicht zählt – sonst landete „Zurück“ beim Launcher, obwohl noch eine
	// Seite darunter lag
	BackHandler(canGoBack || factory.canGoBack) {
		if (!navigationRepository.goBack()) factory.view.goBack()
	}

	AndroidView(
		factory = factory,
		modifier = modifier,
	)

	LaunchedEffect(navigationRepository, lifecycle) {
		// Jeden Schritt der Reihe nach ausführen (collectLatest verwarf im Hintergrund wartende)
		navigationRepository.currentAction.collect { action ->
			lifecycle.withStarted {
				when (action) {
					is NavigationAction.NavigateFragment -> factory.view.navigate(action)
					// Nichts mehr darunter: zur Startseite statt auf der Seite hängen zu bleiben
					NavigationAction.GoBack -> if (!factory.view.goBack()) navigationRepository.reset(clearHistory = true)
					NavigationAction.Nothing -> Unit
				}
			}
		}
	}
}

private class AppNavigationHostViewFactory : (Context) -> View {
	private var _view: DestinationFragmentView? = null

	val view get() = requireNotNull(_view)

	var canGoBack by mutableStateOf(false)
		private set

	override operator fun invoke(
		context: Context
	): View = DestinationFragmentView(context).also { view ->
		_view = view
		view.onHistoryChanged = { canGoBack = it > 1 }
	}
}
