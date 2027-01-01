package org.jellyfin.androidtv.tvclient

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.TimestampAdjuster
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorsFactory
import androidx.media3.extractor.text.DefaultSubtitleParserFactory
import androidx.media3.extractor.text.SubtitleParser
import androidx.media3.extractor.ts.DefaultTsPayloadReaderFactory
import androidx.media3.extractor.ts.TsExtractor

/**
 * Jellyfin-TV-Client: Zeitmarke des Sendestroms (PTS) an der gerade gezeigten Stelle.
 *
 * Der Player zählt jeden Sender ab dem Einschalten von 0. Zwei Fernseher lassen sich nur über die Zeitmarken im
 * Strom selbst vergleichen. Dafür bekommt der TS-Leser einen eigenen [TimestampAdjuster], der den Abstand kennt.
 */
@OptIn(UnstableApi::class)
class LiveClock {
	@Volatile
	private var adjuster: TimestampAdjuster? = null

	/** Zeitmarke (ms) zur Player-Stelle [positionMs] oder -1, wenn kein TS-Strom läuft. */
	fun at(positionMs: Long): Long {
		val offset = adjuster?.timestampOffsetUs ?: return -1
		if (offset == C.TIME_UNSET) return -1
		return LiveSync.wrap((positionMs * 1_000 - offset) / 1_000)
	}

	fun wrap(base: ExtractorsFactory): ExtractorsFactory = object : ExtractorsFactory {
		override fun setSubtitleParserFactory(subtitleParserFactory: SubtitleParser.Factory): ExtractorsFactory {
			base.setSubtitleParserFactory(subtitleParserFactory)
			return this
		}

		override fun createExtractors() = replace(base.createExtractors())
		override fun createExtractors(uri: Uri, responseHeaders: Map<String, List<String>>) =
			replace(base.createExtractors(uri, responseHeaders))
	}

	private fun replace(extractors: Array<Extractor>) =
		Array(extractors.size) { i -> extractors[i].let { if (it is TsExtractor) tsExtractor() else it } }

	// Wie in DefaultExtractorsFactory, nur mit eigenem TimestampAdjuster
	private fun tsExtractor(): Extractor {
		val own = TimestampAdjuster(0)
		adjuster = own
		return TsExtractor(
			TsExtractor.MODE_SINGLE_PMT,
			0,
			DefaultSubtitleParserFactory(),
			own,
			DefaultTsPayloadReaderFactory(0, emptyList()),
			TsExtractor.DEFAULT_TIMESTAMP_SEARCH_BYTES * 3,
		)
	}
}
