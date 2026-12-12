package org.jellyfin.androidtv.tvclient

import android.view.KeyEvent
import android.view.ViewGroup
import android.widget.ImageView
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.findViewTreeCompositionContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.leanback.widget.ObjectAdapter
import androidx.leanback.widget.Presenter
import androidx.leanback.widget.PresenterSelector
import androidx.leanback.widget.SinglePresenterSelector
import androidx.lifecycle.findViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.findViewTreeSavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import kotlinx.coroutines.flow.MutableStateFlow
import org.jellyfin.androidtv.ui.base.JellyfinTheme
import org.jellyfin.androidtv.ui.base.Text
import org.jellyfin.androidtv.ui.composable.AsyncImage
import org.jellyfin.androidtv.ui.itemhandling.BaseItemDtoBaseRowItem
import org.jellyfin.androidtv.util.apiclient.getUrl
import org.jellyfin.androidtv.util.getActivity
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.model.api.BaseItemKind
import org.koin.compose.koinInject
import java.lang.ref.WeakReference

/**
 * Jellyfin-TV-Client: Eine Startseiten-Zeile mit nur einem Titel zeigt ihn als breites Banner
 * (Hintergrundbild, Titel, Beschreibung) statt einer einzelnen kleinen Karte.
 */
object SingleBanner {
	private var homeRows: WeakReference<ObjectAdapter>? = null
	private val original = java.util.WeakHashMap<ObjectAdapter, PresenterSelector>()
	private val banner by lazy { SinglePresenterSelector(BannerPresenter()) }

	/** Die Zeilen der Startseite; nur deren Zeilen werden zum Banner. */
	fun register(rows: ObjectAdapter) {
		homeRows = WeakReference(rows)
	}

	/** Nach dem Laden einer Zeile: bei genau einem Film bzw. einer Serie mit Hintergrundbild Banner, sonst Karten. */
	@JvmStatic
	fun apply(row: ObjectAdapter, parent: Any?) {
		if (parent == null || parent !== homeRows?.get()) return
		val item = (row.takeIf { it.size() == 1 }?.get(0) as? BaseItemDtoBaseRowItem)?.baseItem
		val single = item != null && item.type in TYPES && heroBackdropImage(item) != null
		if (single && row.presenterSelector !== banner) {
			original[row] = row.presenterSelector
			row.presenterSelector = banner
		} else if (!single && row.presenterSelector === banner) {
			original.remove(row)?.let { row.presenterSelector = it }
		}
	}

	private val TYPES = setOf(BaseItemKind.MOVIE, BaseItemKind.SERIES, BaseItemKind.EPISODE)
}

private class BannerPresenter : Presenter() {
	override fun onCreateViewHolder(parent: ViewGroup): ViewHolder {
		val item = MutableStateFlow<BaseItemDtoBaseRowItem?>(null)
		val focused = MutableStateFlow(false)
		val view = ComposeView(parent.context).apply {
			setParentCompositionContext(parent.findViewTreeCompositionContext())
			setViewTreeLifecycleOwner(parent.findViewTreeLifecycleOwner())
			setViewTreeSavedStateRegistryOwner(parent.findViewTreeSavedStateRegistryOwner())
			isFocusable = true
			isFocusableInTouchMode = true
			setOnLongClickListener {
				context.getActivity()?.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MENU)) ?: false
			}
			onFocusChangeListener = android.view.View.OnFocusChangeListener { _, hasFocus -> focused.value = hasFocus }
			setContent {
				val current by item.collectAsState()
				val isFocused by focused.collectAsState()
				current?.baseItem?.let { Banner(it, isFocused) }
			}
		}
		return BannerViewHolder(view, item)
	}

	override fun onBindViewHolder(viewHolder: ViewHolder, item: Any?) {
		(viewHolder as BannerViewHolder).item.value = item as? BaseItemDtoBaseRowItem
	}

	override fun onUnbindViewHolder(viewHolder: ViewHolder) {
		(viewHolder as BannerViewHolder).item.value = null
	}

	private class BannerViewHolder(view: ComposeView, val item: MutableStateFlow<BaseItemDtoBaseRowItem?>) : ViewHolder(view)
}

@androidx.compose.runtime.Composable
private fun Banner(item: org.jellyfin.sdk.model.api.BaseItemDto, focused: Boolean) {
	val api = koinInject<ApiClient>()
	val backdrop = heroBackdropImage(item)
	// Breite der Zeile abzüglich Seitenleiste und Rand
	val width = (LocalConfiguration.current.screenWidthDp - 150).coerceAtLeast(400).dp
	val shape = JellyfinTheme.shapes.medium
	Box(
		modifier = Modifier
			.size(width, 230.dp)
			.clip(shape)
			.border(if (focused) 3.dp else 0.dp, if (focused) Color.White else Color.Transparent, shape)
	) {
		if (backdrop != null) AsyncImage(
			url = backdrop.getUrl(api, maxWidth = 1280),
			blurHash = backdrop.blurHash,
			aspectRatio = 16f / 9f,
			scaleType = ImageView.ScaleType.CENTER_CROP,
			modifier = Modifier.fillMaxSize(),
		)
		Box(
			Modifier
				.fillMaxSize()
				.background(Brush.horizontalGradient(0f to Color.Black.copy(alpha = 0.85f), 0.6f to Color.Transparent))
		)
		Column(
			modifier = Modifier
				.fillMaxHeight()
				.fillMaxWidth(0.55f)
				.padding(24.dp)
				.align(Alignment.CenterStart),
			verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
		) {
			Text(
				text = item.seriesName?.takeIf { item.type == BaseItemKind.EPISODE } ?: item.name.orEmpty(),
				color = Color.White,
				fontSize = 24.sp,
				fontWeight = FontWeight.Bold,
				maxLines = 2,
				overflow = TextOverflow.Ellipsis,
			)
			val info = listOfNotNull(item.productionYear?.toString(), item.genres?.take(2)?.joinToString(" / ")?.takeIf { it.isNotEmpty() })
			if (info.isNotEmpty()) Text(text = info.joinToString(" · "), color = Color.White.copy(alpha = 0.75f), fontSize = 14.sp)
			item.overview?.let {
				Text(
					text = it,
					color = Color.White.copy(alpha = 0.9f),
					fontSize = 14.sp,
					maxLines = 3,
					overflow = TextOverflow.Ellipsis,
					modifier = Modifier.padding(top = 8.dp),
				)
			}
		}
	}
}
