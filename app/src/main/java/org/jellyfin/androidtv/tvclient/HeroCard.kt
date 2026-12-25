package org.jellyfin.androidtv.tvclient

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.jellyfin.androidtv.R
import org.jellyfin.androidtv.ui.base.Text
import org.koin.compose.koinInject

/**
 * Jellyfin-TV-Client: Infobereich der Startseite für Karten ohne eigenen Titel auf dem Server (Kinostarts, Neuheiten,
 * angekündigte Filme, „Alle Titel“, Apps). Ohne das blieb dort der zuvor ausgewählte Titel stehen.
 */
data class HeroCard(
	val title: String,
	val reason: String? = null,
	val facts: String? = null,
	val overview: String? = null,
	val imageUrl: String? = null,
) {
	companion object {
		/** Angaben der Karte; null bei Karten mit eigenem Titel (Bibliothek, Serie, Welt). */
		fun of(context: Context, item: Any?): HeroCard? = when (item) {
			is TvClientSections.Discover -> HeroCard(
				title = item.title,
				reason = item.reason ?: item.releaseText,
				facts = listOfNotNull(item.year?.toString(), item.facts.takeIf { it.isNotEmpty() }).joinToString("  ·  "),
				overview = item.overview,
				imageUrl = item.imageUrl,
			)

			is TvClientSections.Upcoming -> if (item.series != null) null else HeroCard(
				title = item.title,
				reason = item.subtitle,
				facts = item.year?.toString(),
				overview = item.overview,
				imageUrl = item.imageUrl,
			)

			is AllTitlesLink -> HeroCard(context.getString(R.string.tvclient_all_titles))
			is DeviceApps.App -> HeroCard(item.label)
			is DeviceApps.SettingsShortcut -> HeroCard(context.getString(item.title))
			else -> null
		}
	}
}

@Composable
fun HeroCardBackdrop(card: HeroCard) {
	Box(Modifier.fillMaxSize().background(Color.Black)) {
		val url = card.imageUrl ?: return@Box
		Box(Modifier.align(Alignment.TopEnd).fillMaxWidth(0.7f).fillMaxHeight(0.68f)) {
			coil3.compose.AsyncImage(
				model = url,
				contentDescription = null,
				imageLoader = koinInject<coil3.ImageLoader>(),
				contentScale = ContentScale.Crop,
				modifier = Modifier.fillMaxSize(),
			)
			// Nach links und unten in Schwarz auslaufen lassen, wie bei den Titeln
			Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(0f to Color.Black, 0.35f to Color.Black.copy(alpha = 0.55f), 0.7f to Color.Transparent)))
			Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.5f to Color.Transparent, 1f to Color.Black)))
		}
	}
}

@Composable
fun HeroCardContent(card: HeroCard) {
	Column(
		modifier = Modifier.fillMaxWidth(0.5f).padding(start = 28.dp, top = 28.dp),
		verticalArrangement = Arrangement.spacedBy(8.dp),
	) {
		Text(card.title, fontSize = 34.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
		card.reason?.takeIf { it.isNotBlank() }?.let {
			Text(it, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Color(RecommendationReasons.COLOR), maxLines = 1, overflow = TextOverflow.Ellipsis)
		}
		card.facts?.takeIf { it.isNotBlank() }?.let {
			Text(it, fontSize = 15.sp, color = Color(0xFFB8BFCC), maxLines = 1, overflow = TextOverflow.Ellipsis)
		}
		card.overview?.let(::cleanOverview)?.takeIf { it.isNotBlank() }?.let {
			Text(it, fontSize = 15.sp, lineHeight = 21.sp, color = Color(0xFFDDE1E8), maxLines = 2, overflow = TextOverflow.Ellipsis)
		}
	}
}
