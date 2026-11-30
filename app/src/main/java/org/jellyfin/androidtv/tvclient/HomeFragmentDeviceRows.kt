package org.jellyfin.androidtv.tvclient

import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.findViewTreeCompositionContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.leanback.widget.ArrayObjectAdapter
import androidx.leanback.widget.HeaderItem
import androidx.leanback.widget.ListRow
import androidx.leanback.widget.Presenter
import androidx.leanback.widget.Row
import androidx.lifecycle.findViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.findViewTreeSavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import org.jellyfin.androidtv.R
import org.jellyfin.androidtv.ui.base.JellyfinTheme
import org.jellyfin.androidtv.ui.base.Text
import org.jellyfin.androidtv.ui.composable.item.ItemCard
import org.jellyfin.androidtv.ui.composable.item.ItemPreview
import org.jellyfin.androidtv.ui.home.HomeFragmentRow
import org.jellyfin.androidtv.ui.presentation.CardPresenter
import org.jellyfin.androidtv.ui.presentation.MutableObjectAdapter

/**
 * Jellyfin-TV-Client: Zeile „Apps“ mit den installierten Apps des Fernsehers.
 */
class HomeFragmentAppsRow : HomeFragmentRow {
	override fun addToRowsAdapter(context: Context, cardPresenter: CardPresenter, rowsAdapter: MutableObjectAdapter<Row>) {
		val apps = DeviceApps.getApps(context)
		if (apps.isEmpty()) return

		val adapter = ArrayObjectAdapter(DeviceCardPresenter())
		adapter.addAll(0, apps)
		rowsAdapter.add(ListRow(HeaderItem(context.getString(R.string.tvclient_row_apps)), adapter))
	}
}

/**
 * Jellyfin-TV-Client: Zeile „Gerät“ mit Abkürzungen in die Einstellungen des Fernsehers.
 */
class HomeFragmentDeviceSettingsRow : HomeFragmentRow {
	override fun addToRowsAdapter(context: Context, cardPresenter: CardPresenter, rowsAdapter: MutableObjectAdapter<Row>) {
		val shortcuts = DeviceApps.getSettingsShortcuts(context)
		if (shortcuts.isEmpty()) return

		val adapter = ArrayObjectAdapter(DeviceCardPresenter())
		adapter.addAll(0, shortcuts)
		rowsAdapter.add(ListRow(HeaderItem(context.getString(R.string.tvclient_row_device)), adapter))
	}
}

/**
 * Klick auf eine Karte der Zeilen „Apps“ / „Gerät“. Gibt true zurück, wenn die Karte dazu gehört.
 */
fun onDeviceCardClicked(context: Context, item: Any?): Boolean = when (item) {
	is DeviceApps.App -> {
		DeviceApps.launch(context, item.packageName)
		true
	}

	is DeviceApps.SettingsShortcut -> {
		DeviceApps.openSettings(context, item)
		true
	}

	else -> false
}

/** Karte für eine App oder eine Geräte-Abkürzung: Bild im Querformat, Name darunter. */
private class DeviceCardPresenter : Presenter() {
	override fun onCreateViewHolder(parent: ViewGroup): ViewHolder {
		val view = ComposeView(parent.context).apply {
			setParentCompositionContext(parent.findViewTreeCompositionContext())
			setViewTreeLifecycleOwner(parent.findViewTreeLifecycleOwner())
			setViewTreeSavedStateRegistryOwner(parent.findViewTreeSavedStateRegistryOwner())
			isFocusable = true
			isFocusableInTouchMode = true
		}
		return ViewHolder(view)
	}

	override fun onBindViewHolder(viewHolder: ViewHolder, item: Any?) {
		val view = viewHolder.view as ComposeView
		val context = view.context
		val (drawable, title, crop) = when (item) {
			is DeviceApps.App -> Triple(DeviceApps.getImage(context, item.packageName), item.label, DeviceApps.hasBanner(context, item.packageName))
			is DeviceApps.SettingsShortcut -> Triple(ContextCompat.getDrawable(context, item.icon), context.getString(item.title), false)
			else -> return
		}
		val focused = mutableStateOf(view.isFocused)
		view.onFocusChangeListener = View.OnFocusChangeListener { _, hasFocus -> focused.value = hasFocus }
		view.setContent {
			ItemPreview(
				card = {
					ItemCard(
						image = {
							AndroidView(
								factory = { ImageView(it) },
								update = {
									it.scaleType = if (crop) ImageView.ScaleType.CENTER_CROP else ImageView.ScaleType.FIT_CENTER
									it.setImageDrawable(drawable)
								},
								// Symbole mit Rand, damit sie nicht die ganze Kachel füllen
								modifier = if (crop) Modifier.fillMaxSize() else Modifier.fillMaxSize(if (item is DeviceApps.App) 0.8f else 0.4f).align(Alignment.Center),
							)
						},
						modifier = Modifier.size(CARD_WIDTH.dp, CARD_HEIGHT.dp)
							.then(if (focused.value) Modifier.border(2.dp, Color.White, JellyfinTheme.shapes.medium) else Modifier),
					)
				},
				title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
			)
		}
	}

	override fun onUnbindViewHolder(viewHolder: ViewHolder) = Unit

	companion object {
		private const val CARD_WIDTH = 224
		private const val CARD_HEIGHT = 126
	}
}
