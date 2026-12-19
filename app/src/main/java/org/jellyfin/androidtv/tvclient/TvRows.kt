package org.jellyfin.androidtv.tvclient

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/**
 * Jellyfin-TV-Client: Reihen nur so weit scrollen, wie nötig (statt das ausgewählte Element zu
 * zentrieren). So bleibt das erste Element an seinem Platz, wie in den Jellyfin-Zeilen.
 */
@OptIn(ExperimentalFoundationApi::class)
private class MinimalBringIntoViewSpec(private val margin: Float) : BringIntoViewSpec {
	// Mit Rand (wie der Innenabstand der Reihen), sonst klebt die Karte am Rand und die Fokus-Vergrößerung
	// wird abgeschnitten. Am Anfang bzw. Ende der Reihe begrenzt die Liste selbst.
	override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
		val trailing = offset + size
		return when {
			offset >= 0 && trailing <= containerSize -> 0f
			offset < 0 || size > containerSize -> offset - margin
			else -> trailing - containerSize + margin
		}
	}
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MinimalScroll(content: @Composable () -> Unit) {
	val margin = with(androidx.compose.ui.platform.LocalDensity.current) { 12.dp.toPx() }
	val spec = androidx.compose.runtime.remember(margin) { MinimalBringIntoViewSpec(margin) }
	CompositionLocalProvider(LocalBringIntoViewSpec provides spec, content = content)
}

/** Wird das erste Element ausgewählt, die Reihe ganz an den Anfang scrollen (inklusive Innenabstand). */
fun androidx.compose.ui.Modifier.firstItemScroll(
	state: androidx.compose.foundation.lazy.LazyListState,
	scope: kotlinx.coroutines.CoroutineScope,
) = this.then(androidx.compose.ui.Modifier.onFocusChanged { focus ->
	if (focus.hasFocus || focus.isFocused) scope.launch {
		kotlinx.coroutines.delay(50)
		state.scrollToItem(0, 0)
	}
})

/**
 * Zuletzt gewählte Karte je Seite (Personen-, Welt-, Filmreihen-Seite). Die Seiten werden nach „Zurück“
 * neu aufgebaut und laden ihre Reihen nach – ohne Merker landete der Fokus wieder am Seitenanfang
 * (z. B. auf der Biografie) statt auf dem eben geöffneten Titel.
 */
object PageFocus {
	private val keys = mutableMapOf<String, String>()

	fun set(page: String, key: String) {
		keys[page] = key
	}

	/** Einmalig abholen – ein späteres neues Öffnen der Seite beginnt wieder oben. */
	fun take(page: String): String? = keys.remove(page)

	private val chronologicalPages = mutableSetOf<String>()

	/** Welt-Seite: zuletzt gewählte Sortierung („Chronologisch“), damit sie nach „Zurück“ erhalten bleibt. */
	fun chronological(page: String) = page in chronologicalPages

	fun setChronological(page: String, value: Boolean) {
		if (value) chronologicalPages += page else chronologicalPages -= page
	}
}

/** Reihe zur wiederherzustellenden Karte scrollen, damit sie zusammengesetzt ist und den Fokus bekommen kann. */
@Composable
fun RestoreRowScroll(state: androidx.compose.foundation.lazy.LazyListState, keys: List<String>, restoreKey: String?) {
	androidx.compose.runtime.LaunchedEffect(restoreKey, keys.size) {
		val index = if (restoreKey == null) -1 else keys.indexOf(restoreKey)
		if (index > 0) state.scrollToItem(index)
	}
}

/**
 * focusRestorer für eine Reihe („von oben kommend auf [first]“) – aber nicht, solange nach „Zurück“ die gemerkte
 * Karte dieser Reihe den Fokus bekommen soll. Auch requestFocus() auf eine Karte „betritt“ die Reihe, und der
 * focusRestorer leitet dann auf seine gespeicherte bzw. erste Karte um (in Lazy-Reihen trifft das die erste).
 */
@Composable
fun androidx.compose.ui.Modifier.rowFocusRestorer(first: androidx.compose.ui.focus.FocusRequester, keys: List<String>, restoreKey: String?): androidx.compose.ui.Modifier {
	var restoring by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(restoreKey != null && restoreKey in keys) }
	androidx.compose.runtime.LaunchedEffect(restoring) {
		if (restoring) {
			kotlinx.coroutines.delay(2000)
			restoring = false
		}
	}
	return if (restoring) this else this.focusRestorer(first)
}

/** Fokus auf die gemerkte Karte, sofern sie noch auf der Seite ist ([present]); sonst auf das übliche erste Element. */
suspend fun restoreFocus(restore: androidx.compose.ui.focus.FocusRequester, fallback: androidx.compose.ui.focus.FocusRequester?, present: Boolean) {
	if (present) {
		// Erst nach dem Scrollen der Reihe ist die Karte da; beim ersten Versuch hat die Ansicht evtl. noch keinen Fokus
		repeat(3) { attempt ->
			kotlinx.coroutines.delay(150)
			val ok = runCatching { restore.requestFocus() }.getOrDefault(false)
			android.util.Log.i("Quallenkino", "Fokus wiederherstellen: Versuch ${attempt + 1} ${if (ok) "ok" else "fehlgeschlagen"}")
			if (ok) return
		}
	}
	if (fallback != null) runCatching { fallback.requestFocus() }
}
