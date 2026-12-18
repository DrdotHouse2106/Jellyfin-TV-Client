package org.jellyfin.androidtv.tvclient

import android.os.Bundle
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.Fragment
import androidx.fragment.compose.content
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.jellyfin.androidtv.R
import org.jellyfin.androidtv.ui.base.JellyfinTheme
import org.jellyfin.androidtv.ui.base.Text
import org.jellyfin.androidtv.ui.navigation.Destinations
import org.jellyfin.androidtv.ui.navigation.NavigationRepository
import org.jellyfin.androidtv.util.ImageHelper
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.api.client.extensions.itemsApi
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.request.GetItemsRequest
import org.koin.compose.koinInject
import java.time.LocalDate
import java.util.UUID

/**
 * Jellyfin-TV-Client: Seite „Dein Kinojahr“. Reihenfolge, Überschriften und Formate wie in der Web-Fassung
 * (siehe [YearReview]): Titel, Herkunft der Zahlen, Kennzahlen, Top-Titel, Genres, Besetzung, „Außerdem“, Fußnote.
 */
class YearReviewFragment : Fragment() {
	override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?) = content {
		JellyfinTheme {
			YearReviewScreen()
		}
	}
}

private const val PAGE = "yearreview"
private val Grey = Color(0xFFB3B3B3)

@Composable
private fun YearReviewScreen() {
	val api = koinInject<ApiClient>()
	val navigationRepository = koinInject<NavigationRepository>()
	val words = YearReview.words(LocalContext.current)
	var result by remember { mutableStateOf<YearReview.Result?>(null) }
	// Titel, die es auf dem Server noch gibt (für Bild und Sprung zur Detailseite)
	var items by remember { mutableStateOf<Map<UUID, BaseItemDto>>(emptyMap()) }
	val restoreKey = remember { PageFocus.take(PAGE) }
	val restore = remember { FocusRequester() }
	val start = remember { FocusRequester() }

	LaunchedEffect(Unit) {
		val loaded = YearReview.load()
		val ids = (loaded as? YearReview.Result.Loaded)?.review?.topItems.orEmpty().mapNotNull { it.id }
		if (ids.isNotEmpty()) items = withContext(Dispatchers.IO) {
			runCatching { api.itemsApi.getItems(GetItemsRequest(ids = ids)).content.items.associateBy { it.id } }.getOrDefault(emptyMap())
		}
		result = loaded
	}
	val review = (result as? YearReview.Result.Loaded)?.review
	LaunchedEffect(review) {
		if (review?.available == true) {
			delay(100)
			restoreFocus(restore, start, review.topItems.any { it.id?.toString() == restoreKey })
		}
	}

	Column(Modifier.fillMaxSize().background(Color.Black).padding(horizontal = 48.dp, vertical = 27.dp)) {
		val title = when {
			review == null -> stringResource(R.string.tvclient_year_menu)
			review.available && review.year == LocalDate.now().year -> stringResource(R.string.tvclient_year_title_so_far, review.year)
			else -> stringResource(R.string.tvclient_year_title, review.year)
		}
		Text(title, fontSize = 40.sp, fontWeight = FontWeight.Bold, color = Color.White)
		val subline = when {
			result == null -> stringResource(R.string.loading)
			review == null -> stringResource(R.string.tvclient_year_error)
			!review.available -> stringResource(R.string.tvclient_year_unavailable, review.year)
			else -> YearReview.subline(review, words)
		}
		Text(subline, fontSize = 18.sp, color = Grey, modifier = Modifier.padding(top = 6.dp))
		if (review?.available != true) return@Column

		val stats = YearReview.stats(review, words)
		val also = YearReview.alsoLines(review, words)
		val footnote = YearReview.footnote(review, words)
		// Der erste auswählbare Abschnitt bekommt den Fokus; alles ist auswählbar, damit die Seite mit dem Steuerkreuz rollt
		val firstSection = listOf(stats.isNotEmpty(), review.topItems.isNotEmpty(), review.topGenres.isNotEmpty(), review.topPeople.isNotEmpty(), true).indexOf(true)
		fun startModifier(section: Int): Modifier = if (section == firstSection) Modifier.focusRequester(start) else Modifier
		val rowFirst = remember { FocusRequester() }

		Column(Modifier.weight(1f).padding(top = 16.dp).verticalScroll(rememberScrollState())) {
			if (stats.isNotEmpty()) FocusBlock(startModifier(0)) {
				Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
					stats.forEach { stat -> StatTile(stat) }
				}
			}

			if (review.topItems.isNotEmpty()) {
				Heading(stringResource(R.string.tvclient_year_top_titles))
				val first = if (firstSection == 1) start else rowFirst
				val listState = rememberLazyListState()
				val scope = rememberCoroutineScope()
				val keys = review.topItems.map { it.id.toString() }
				RestoreRowScroll(listState, keys, restoreKey)
				MinimalScroll {
					LazyRow(
						state = listState,
						modifier = Modifier.focusRestorer(rowEntry(first, restore, keys, restoreKey)).focusGroup(),
						horizontalArrangement = Arrangement.spacedBy(16.dp),
						contentPadding = PaddingValues(12.dp),
					) {
						itemsIndexed(review.topItems) { index, entry ->
							var modifier = Modifier.width(190.dp)
							if (index == 0) modifier = modifier.focusRequester(first).firstItemScroll(listState, scope)
							if (entry.id != null && entry.id.toString() == restoreKey) modifier = modifier.focusRequester(restore)
							val item = entry.id?.let { items[it] }
							TopItemCard(entry, item, index + 1, YearReview.itemLine(entry, words), modifier) {
								// Gibt es den Titel auf dem Server nicht mehr: kein Sprung
								if (item != null) {
									PageFocus.set(PAGE, item.id.toString())
									navigationRepository.navigate(Destinations.itemDetails(item.id))
								}
							}
						}
					}
				}
			}

			if (review.topGenres.isNotEmpty()) {
				Heading(stringResource(R.string.tvclient_year_genres))
				FocusBlock(startModifier(2)) {
					Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
						review.topGenres.forEach { genre -> Pill("${genre.name} · ${YearReview.count(genre.count, words)}") }
					}
				}
			}

			if (review.topPeople.isNotEmpty()) {
				Heading(stringResource(R.string.tvclient_year_cast))
				FocusBlock(startModifier(3)) {
					Column { review.topPeople.forEach { person -> Line(YearReview.castLine(person, words)) } }
				}
			}

			if (also.isNotEmpty() || footnote != null) {
				if (also.isNotEmpty()) Heading(stringResource(R.string.tvclient_year_also))
				FocusBlock(startModifier(4)) {
					Column {
						also.forEach { Line(it) }
						if (footnote != null) Text(footnote, fontSize = 14.sp, lineHeight = 20.sp, color = Color(0xFF8A8F99), modifier = Modifier.padding(top = if (also.isEmpty()) 0.dp else 14.dp).widthIn(max = 760.dp))
					}
				}
			}
			Spacer(Modifier.height(24.dp))
		}
	}
}

@Composable
private fun Heading(text: String) {
	Text(text, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp, modifier = Modifier.padding(top = 22.dp, bottom = 4.dp))
}

@Composable
private fun Line(text: String) {
	Text(text, fontSize = 16.sp, lineHeight = 26.sp, color = Color(0xFFE5E5E5))
}

/** Auswählbarer Abschnitt ohne eigene Aktion – nur damit die Seite mit dem Steuerkreuz bis nach unten rollt. */
@Composable
private fun FocusBlock(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
	val interaction = remember { MutableInteractionSource() }
	val focused by interaction.collectIsFocusedAsState()
	val shape = RoundedCornerShape(10.dp)
	Box(
		modifier
			.padding(top = 4.dp)
			.focusable(interactionSource = interaction)
			.clip(shape)
			.border(2.dp, if (focused) Color.White.copy(alpha = 0.6f) else Color.Transparent, shape)
			.padding(12.dp)
	) { content() }
}

/** Kennzahl: große Zahl, darunter das Wort; „rund“ klein vor der Zahl. */
@Composable
private fun StatTile(stat: YearReview.Stat) {
	Column(
		Modifier.width(190.dp).clip(RoundedCornerShape(10.dp)).background(Color(0xFF141414)).padding(horizontal = 18.dp, vertical = 14.dp),
	) {
		Row(verticalAlignment = Alignment.Bottom) {
			if (stat.prefix != null) Text("${stat.prefix} ", fontSize = 16.sp, color = Grey, modifier = Modifier.padding(bottom = 7.dp))
			Text(stat.number, fontSize = 40.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1)
		}
		Text(stat.label, fontSize = 16.sp, color = Grey)
	}
}

@Composable
private fun Pill(text: String) {
	Box(Modifier.clip(RoundedCornerShape(10.dp)).background(Color.White.copy(alpha = 0.12f)).padding(horizontal = 16.dp, vertical = 8.dp)) {
		Text(text, fontSize = 16.sp, color = Color.White)
	}
}

/** Top-Titel: Rangziffer wie in „Top 10 bei euch“, Plakat, darunter Name und eine Zeile. */
@Composable
private fun TopItemCard(entry: YearReview.TopItem, item: BaseItemDto?, rank: Int, line: String, modifier: Modifier, onClick: () -> Unit) {
	val imageHelper = koinInject<ImageHelper>()
	val interaction = remember { MutableInteractionSource() }
	val focused by interaction.collectIsFocusedAsState()
	val url = remember(item?.id) { item?.let { imageHelper.getPrimaryImageUrl(it, height = 360) } }
	Column(modifier.clickable(interactionSource = interaction, indication = null, onClick = onClick)) {
		Box(Modifier.fillMaxWidth().height(150.dp)) {
			Text(
				rank.toString(),
				fontSize = 96.sp,
				fontWeight = FontWeight.Bold,
				color = Color(0xFF2B2B2B),
				style = TextStyle(shadow = Shadow(Color(0xFFD0D0D0), blurRadius = 6f)),
				modifier = Modifier.align(Alignment.BottomStart),
			)
			Box(
				Modifier
					.align(Alignment.CenterEnd)
					.width(100.dp)
					.height(150.dp)
					.scale(if (focused) 1.06f else 1f)
					.clip(RoundedCornerShape(4.dp))
					.background(Color(0xFF262626))
			) {
				if (url != null) {
					coil3.compose.AsyncImage(
						model = url,
						contentDescription = entry.name,
						imageLoader = koinInject<coil3.ImageLoader>(),
						contentScale = ContentScale.Crop,
						modifier = Modifier.fillMaxSize(),
					)
				} else {
					Text(entry.name, color = Grey, fontSize = 13.sp, textAlign = TextAlign.Center, maxLines = 5, overflow = TextOverflow.Ellipsis, modifier = Modifier.align(Alignment.Center).padding(6.dp))
				}
				Box(Modifier.fillMaxSize().border(3.dp, if (focused) Color.White else Color.Transparent, RoundedCornerShape(4.dp)))
			}
		}
		Spacer(Modifier.height(8.dp))
		Text(entry.name, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 14.sp, color = if (focused) Color.White else Color(0xFFE5E5E5))
		if (line.isNotEmpty()) Text(line, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 13.sp, color = Grey)
	}
}
