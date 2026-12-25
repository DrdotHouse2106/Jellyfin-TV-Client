package org.jellyfin.androidtv.tvclient

import android.os.Bundle
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.Fragment
import androidx.fragment.compose.content
import coil3.request.allowHardware
import coil3.toBitmap
import kotlinx.coroutines.delay
import org.jellyfin.androidtv.R
import org.jellyfin.androidtv.auth.repository.UserRepository
import org.jellyfin.androidtv.ui.base.JellyfinTheme
import org.jellyfin.androidtv.ui.base.Text
import org.jellyfin.androidtv.ui.navigation.Destinations
import org.jellyfin.androidtv.ui.navigation.NavigationRepository
import org.jellyfin.androidtv.util.ImageHelper
import org.jellyfin.androidtv.util.apiclient.getUrl
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.model.api.BaseItemDto
import org.koin.compose.koinInject

/** Jellyfin-TV-Client: Seite einer Welt (z. B. Marvel) mit eigenem Hintergrund und Reihen. */
class WorldFragment : Fragment() {
	companion object {
		const val ARG_KEY = "world_key"
	}

	override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?) = content {
		JellyfinTheme {
			WorldScreen(requireArguments().getString(ARG_KEY).orEmpty())
		}
	}
}

@Composable
private fun WorldScreen(key: String) {
	val api = koinInject<ApiClient>()
	val userRepository = koinInject<UserRepository>()
	val navigationRepository = koinInject<NavigationRepository>()
	val context = LocalContext.current
	var world by remember { mutableStateOf<Worlds.World?>(null) }
	var sections by remember { mutableStateOf<List<Worlds.Section>?>(null) }
	val firstFocus = remember { FocusRequester() }
	// Zurück von einer Detailseite: wieder auf die zuletzt gewählte Karte
	val page = "world-$key"
	val returnFocus = rememberReturnFocus()
	var restoreKey by remember(returnFocus) { mutableStateOf(returnFocus.restoreKey) }
	// Nach „Alle anzeigen“: Reihe und Platz, an dem jetzt der erste aufgeklappte Titel steht
	var expandedAt by remember { mutableStateOf<Pair<Int, Int>?>(null) }
	var pageFocused by remember { mutableStateOf(false) }
	var focusSetFor by remember { mutableStateOf<Any?>(null) }
	val restore = remember { FocusRequester() }
	// „Chronologisch (Handlungszeit)“ (Plugin ab 12.55); Standard Erscheinungsjahr, bleibt nach „Zurück“ erhalten
	var chronological by remember { mutableStateOf(PageFocus.chronological(page)) }
	var chronoSections by remember { mutableStateOf<List<Worlds.Section>?>(null) }
	// Fehlende Titel (Plugin ab 12.60) nur mit verknüpftem Jellyseerr – im Hintergrund, die Seite wartet nicht
	var missing by remember { mutableStateOf<Worlds.Missing?>(null) }
	var seerr by remember { mutableStateOf(false) }
	// Abschnitte, in denen „Alle anzeigen“ die wenig bekannten fehlenden Titel aufgeklappt hat
	var expanded by remember { mutableStateOf(emptySet<String>()) }
	LaunchedEffect(world) {
		val current = world ?: return@LaunchedEffect
		seerr = runCatching { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { Jellyseerr.detect(api) } }.getOrNull() != null
		if (seerr) missing = runCatching { Worlds.missing(api, current) }.getOrNull()
	}
	val chronology = missing?.chronology ?: world?.chronology.orEmpty()
	LaunchedEffect(chronological, world, missing) {
		PageFocus.setChronological(page, chronological)
		val current = world ?: return@LaunchedEffect
		if (!chronological) return@LaunchedEffect
		val userId = userRepository.currentUser.value?.id ?: return@LaunchedEffect
		chronoSections = Worlds.chronologySections(api, userId, current, context.getString(R.string.tvclient_world_chronological), missing)
	}
	// Normale Ansicht: Abschnitte vom Plugin zeigen ihre fehlenden Titel hinter den eigenen (persönlich sortiert);
	// ohne Abschnitte am Ende „Noch nicht in der Bibliothek“. Wenig bekannte erst nach „Alle anzeigen“.
	val missingTitle = stringResource(R.string.tvclient_world_missing_row)
	val moreLabel: (Int) -> String = { n -> context.resources.getQuantityString(R.plurals.tvclient_world_show_more, n, n) }
	val normal = sections?.let { list ->
		val inSections = list.any { it.pendingGaps.isNotEmpty() }
		val extra = missing?.takeIf { !inSections }?.let { Worlds.missingSection(missingTitle, it) }
		val withExtra = if (extra != null) list + extra else list
		withExtra
			.map { section -> if (seerr) Worlds.withMissing(section, section.key in expanded, moreLabel) else section.copy(pendingGaps = emptyList()) }
			.filter { it.items.isNotEmpty() }
	}
	val shown = if (chronological && chronology.isNotEmpty()) chronoSections else normal

	LaunchedEffect(key) {
		val userId = userRepository.currentUser.value?.id ?: run { sections = emptyList(); return@LaunchedEffect }
		val found = Worlds.find(api, userId, key) ?: run { sections = emptyList(); return@LaunchedEffect }
		world = found
		val labels = Worlds.Labels(
			forYou = context.getString(R.string.tvclient_world_for_you),
			latest = context.getString(R.string.tvclient_world_latest),
			movies = context.getString(R.string.lbl_movies),
			series = context.getString(R.string.tvclient_world_series, found.name),
		)
		sections = Worlds.sections(api, userId, found, labels)
	}
	LaunchedEffect(shown, returnFocus) {
		if (!shown.isNullOrEmpty()) {
			val unfolded = expandedAt?.let { (row, index) -> shown.getOrNull(row)?.items?.getOrNull(index)?.let { "$row:${it.id}" } }
			expandedAt = null
			if (unfolded != null) restoreKey = unfolded
			delay(100)
			val present = shown.orEmpty().withIndex().any { (row, section) -> section.items.any { "$row:${it.id}" == restoreKey } }
			// Nachgeladene fehlende Titel ändern die Reihen – dabei niemandem den Fokus wegnehmen
			val state = listOf(returnFocus, chronological, restoreKey, present)
			if (pageFocused && focusSetFor == state) return@LaunchedEffect
			restoreFocus(restore, firstFocus, present)
			focusSetFor = state
		}
	}

	val accent = Color(world?.definition?.color ?: 0xFF333333)
	// Hintergrund: Bild des ersten Titels mit Hintergrundbild
	val backdrop = (shown ?: sections).orEmpty().asSequence().flatMap { it.items.asSequence() }.firstNotNullOfOrNull(::heroBackdropImage)

	Box(Modifier.fillMaxSize().onFocusChanged { pageFocused = it.hasFocus }.background(Color.Black)) {
		if (backdrop != null) {
			Box(Modifier.align(Alignment.TopEnd).fillMaxWidth(0.7f).fillMaxHeight(0.6f)) {
				coil3.compose.AsyncImage(
					model = backdrop.getUrl(api, maxWidth = 1280),
					contentDescription = null,
					imageLoader = koinInject<coil3.ImageLoader>(),
					contentScale = ContentScale.Crop,
					modifier = Modifier.fillMaxSize(),
				)
				Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(0f to Color.Black, 0.45f to Color.Black.copy(alpha = 0.5f), 0.8f to Color.Transparent)))
				Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.4f to Color.Transparent, 1f to Color.Black)))
			}
		}

		// Kopf (Logo/Name) bleibt fest oben, nur die Reihen darunter scrollen – sonst schiebt der Fokus auf
		// die erste Reihe den Namen aus dem Bild
		Column(Modifier.fillMaxSize().padding(horizontal = 48.dp, vertical = 27.dp)) {
			// Kopf: Logo des Studios, sonst der Name
			val current = world
			var logoLoaded by remember(current?.imageUrl) { mutableStateOf(false) }
			var logoDark by remember(current?.imageUrl) { mutableStateOf(false) }
			if (current?.imageUrl != null) {
				val request = remember(current.imageUrl) {
					coil3.request.ImageRequest.Builder(context).data(current.imageUrl).allowHardware(false).build()
				}
				coil3.compose.AsyncImage(
					model = request,
					contentDescription = current.name,
					imageLoader = koinInject<coil3.ImageLoader>(),
					contentScale = ContentScale.Fit,
					alignment = Alignment.CenterStart,
					onSuccess = { state ->
						logoLoaded = true
						logoDark = LogoTint.isDark(state.result.image.toBitmap())
					},
					// Nur dunkle Logos weiß einfärben, farbige/helle bleiben unverändert
					colorFilter = if (logoDark) androidx.compose.ui.graphics.ColorFilter.tint(Color.White) else null,
					modifier = Modifier.heightIn(max = 90.dp).widthIn(max = 320.dp),
				)
			}
			// Name immer zeigen (ein dunkles Logo wäre auf dem dunklen Hintergrund unsichtbar)
			Text(
				current?.name.orEmpty(),
				fontSize = if (logoLoaded) 22.sp else 40.sp,
				fontWeight = FontWeight.Bold,
				color = Color.White,
				modifier = Modifier.padding(top = if (logoLoaded) 6.dp else 0.dp),
			)
			// „42 Titel · 3 fehlen“ wie im Web
			val missingCount = missing?.items?.size ?: 0
			if (current != null && missingCount > 0) {
				Text(
					stringResource(
						R.string.tvclient_world_count_missing,
						current.count,
						androidx.compose.ui.res.pluralStringResource(R.plurals.tvclient_world_missing_count, missingCount, missingCount),
					),
					fontSize = 15.sp,
					color = Color(0xFFB3B3B3),
					modifier = Modifier.padding(top = 4.dp),
				)
			}
			// Farbe der Welt nur als schmaler Akzent unter dem Namen
			Box(Modifier.padding(top = 8.dp).width(64.dp).height(3.dp).clip(RoundedCornerShape(2.dp)).background(accent))
			// Umschalter nur, wenn die Welt eine Chronologie hat
			if (chronology.any { it.itemId != null || it.missing }) {
				Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
					OrderButton(stringResource(R.string.tvclient_world_order_year), active = !chronological) { chronological = false }
					OrderButton(stringResource(R.string.tvclient_world_order_chrono), active = chronological) { chronological = true }
				}
			}
			Spacer(Modifier.height(16.dp))
			// Beschnitten, damit die Reihen nicht unter den Kopf laufen
			Column(Modifier.weight(1f).clipToBounds().verticalScroll(rememberScrollState())) {
				when {
					shown == null -> Text(stringResource(R.string.loading), color = Color(0xFFB3B3B3))
					shown.isEmpty() -> Text(stringResource(R.string.tvclient_world_empty), color = Color(0xFFB3B3B3))
					else -> shown.forEachIndexed { index, section ->
						WorldRow(index, section, if (index == 0) firstFocus else null, restoreKey, restore) { itemKey, item, gap ->
							// „Alle anzeigen (n weitere)“: wenig bekannte fehlende Titel dieser Reihe aufklappen
							if (section.showMoreIndex != null && section.items.getOrNull(section.showMoreIndex)?.id == item.id) {
								expandedAt = index to section.showMoreIndex
								expanded = expanded + section.key
								return@WorldRow
							}
							returnFocus.set(itemKey)
							// Fehlender Titel: Entdecken-Fenster (Im Abo, Kinotermin, „Anfragen …“, Trailer)
							if (gap != null) onDiscoverClicked(context, gap)
							else navigationRepository.navigate(Destinations.itemDetails(item.id))
						}
					}
				}
				Spacer(Modifier.height(24.dp))
			}
		}
	}
}

@Composable
private fun WorldRow(
	row: Int,
	section: Worlds.Section,
	focus: FocusRequester?,
	restoreKey: String?,
	restore: FocusRequester,
	onClick: (String, BaseItemDto, TvClientSections.Discover?) -> Unit,
) {
	Spacer(Modifier.height(16.dp))
	Text(section.title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp)
	Spacer(Modifier.height(4.dp))
	val first = remember { FocusRequester() }
	val listState = rememberLazyListState()
	val scope = rememberCoroutineScope()
	// Schlüssel je Reihe, denn ein Titel kann in mehreren Reihen stehen
	val keys = remember(section.items) { section.items.map { "$row:${it.id}" } }
	RestoreRowScroll(listState, keys, restoreKey)
	MinimalScroll {
		LazyRow(
			state = listState,
			modifier = Modifier.rowFocusRestorer(first, keys, restoreKey).focusGroup(),
			horizontalArrangement = Arrangement.spacedBy(16.dp),
			contentPadding = PaddingValues(12.dp),
		) {
			// Ein Titel kann in der Chronologie mehrfach vorkommen (z. B. verschiedene Staffeln)
			itemsIndexed(section.items, key = { index, item -> "$index-${item.id}" }) { index, item ->
				val itemKey = "$row:${item.id}"
				var modifier = Modifier.width(120.dp)
				if (itemKey == restoreKey) modifier = modifier.focusRequester(restore)
				if (item == section.items.first()) {
					modifier = modifier.focusRequester(first).firstItemScroll(listState, scope)
					if (focus != null) modifier = modifier.focusRequester(focus)
				}
				val gap = section.gaps?.getOrNull(index)
				PosterCard(item, modifier, section.captions?.getOrNull(index), gap) { onClick(itemKey, item, gap) }
			}
		}
	}
}

@Composable
private fun PosterCard(item: BaseItemDto, modifier: Modifier, caption: String? = null, gap: TvClientSections.Discover? = null, onClick: () -> Unit) {
	val imageHelper = koinInject<ImageHelper>()
	val interaction = remember { MutableInteractionSource() }
	val focused by interaction.collectIsFocusedAsState()
	// Fehlender Titel: Plakat von TMDb statt vom eigenen Server
	val url = remember(item.id, gap) { if (gap != null) gap.posterUrl ?: gap.imageUrl else imageHelper.getPrimaryImageUrl(item, height = 360) }
	Column(modifier.clickable(interactionSource = interaction, indication = null, onClick = onClick)) {
		Box(
			Modifier
				.fillMaxWidth()
				.aspectRatio(2f / 3f)
				.scale(if (focused) 1.06f else 1f)
				.clip(RoundedCornerShape(6.dp))
				.background(Color(0xFF262626))
		) {
			if (url != null) {
				coil3.compose.AsyncImage(
					model = url,
					contentDescription = item.name,
					imageLoader = koinInject<coil3.ImageLoader>(),
					contentScale = ContentScale.Crop,
					// Fehlt in der Bibliothek: abgedunkelt, beim Fokus etwas heller
					alpha = if (gap == null) 1f else if (focused) 0.7f else 0.4f,
					modifier = Modifier.fillMaxSize(),
				)
			} else {
				Text(
					item.name.orEmpty(),
					color = Color(0xFFB3B3B3),
					textAlign = TextAlign.Center,
					modifier = Modifier.align(Alignment.Center).padding(8.dp),
				)
			}
			if (gap != null) {
				Text(
					stringResource(R.string.tvclient_world_missing_badge),
					color = Color.White,
					fontSize = 12.sp,
					fontWeight = FontWeight.Bold,
					modifier = Modifier.align(Alignment.TopStart).padding(6.dp)
						.clip(RoundedCornerShape(4.dp)).background(Color(0xFF5A5A5A)).padding(horizontal = 6.dp, vertical = 2.dp),
				)
			}
			Box(Modifier.fillMaxSize().border(3.dp, if (focused) Color.White else Color.Transparent, RoundedCornerShape(6.dp)))
		}
		Spacer(Modifier.height(8.dp))
		Box(Modifier.height(38.dp)) {
			Text(
				item.name.orEmpty(),
				maxLines = 2,
				overflow = TextOverflow.Ellipsis,
				fontSize = 14.sp,
				lineHeight = 18.sp,
				color = if (focused) Color.White else Color(0xFFB3B3B3),
			)
		}
		// Chronologie: Handlungszeit und ggf. Staffeln, z. B. „2256–2258 · Staffel 1–2“
		caption?.let {
			Text(it, maxLines = 2, overflow = TextOverflow.Ellipsis, fontSize = 12.sp, lineHeight = 15.sp, color = Color(0xFF8A8F99))
		}
	}
}

@Composable
private fun OrderButton(label: String, active: Boolean, onClick: () -> Unit) {
	val interaction = remember { MutableInteractionSource() }
	val focused by interaction.collectIsFocusedAsState()
	Box(
		Modifier
			.clip(RoundedCornerShape(8.dp))
			.background(if (focused) Color.White else Color.White.copy(alpha = if (active) 0.28f else 0.12f))
			.clickable(interactionSource = interaction, indication = null, onClick = onClick)
			.padding(horizontal = 18.dp, vertical = 8.dp)
	) {
		Text((if (active) "✓  " else "") + label, color = if (focused) Color.Black else Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
	}
}
