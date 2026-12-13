@file:OptIn(UnstableApi::class)

package org.jellyfin.playback.media3.exoplayer

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorInput
import androidx.media3.extractor.ExtractorsFactory
import androidx.media3.extractor.PositionHolder
import androidx.media3.extractor.mkv.MatroskaExtractor

/**
 * Jellyfin-TV-Client: Manche MKV-Dateien (mkvmerge, oft mit Schrift-Anhängen) nennen im ersten SeekHead
 * nur einen zweiten SeekHead am Dateiende, und erst dort steht die Lage der Cues. Media3 folgt dem nicht,
 * die Datei gilt dann als nicht spulbar: Fortsetzen und jedes Spulen beginnen wieder bei 0.
 * Hier wird der zweite SeekHead vorab gelesen und die Cues-Position an den MatroskaExtractor gegeben.
 */
fun ExtractorsFactory.withNestedSeekHeads(): ExtractorsFactory {
	val base = this
	return object : ExtractorsFactory {
		override fun createExtractors() = wrap(base.createExtractors())
		override fun createExtractors(uri: Uri, responseHeaders: Map<String, List<String>>) =
			wrap(base.createExtractors(uri, responseHeaders))

		private fun wrap(extractors: Array<Extractor>) =
			Array(extractors.size) { i -> extractors[i].let { if (it is MatroskaExtractor) NestedSeekHeadExtractor(it) else it } }
	}
}

private class NestedSeekHeadExtractor(private val mkv: MatroskaExtractor) : Extractor by mkv {
	private var done = cuesField == null
	private var segmentStart = C.INDEX_UNSET.toLong()
	private var nestedPosition = C.INDEX_UNSET.toLong()

	override fun read(input: ExtractorInput, seekPosition: PositionHolder): Int {
		if (!done) {
			val result = runCatching { prepare(input, seekPosition) }.getOrNull()
			input.resetPeekPosition()
			if (result != null) return result
			done = true
		}
		return mkv.read(input, seekPosition)
	}

	/** Liefert RESULT_SEEK, solange noch gesprungen werden muss, sonst null. */
	private fun prepare(input: ExtractorInput, seekPosition: PositionHolder): Int? {
		input.resetPeekPosition()
		if (nestedPosition == C.INDEX_UNSET.toLong()) {
			if (input.position != 0L) return null
			input.advancePeekPosition((element(input, ID_EBML) ?: return null).toInt())
			if (element(input, ID_SEGMENT) == null) return null
			segmentStart = input.peekPosition
			val entries = seekHead(input) ?: return null
			if (ID_CUES in entries) return null
			nestedPosition = segmentStart + (entries[ID_SEEK_HEAD] ?: return null)
			seekPosition.position = nestedPosition
			return Extractor.RESULT_SEEK
		}
		if (input.position != nestedPosition) return null
		seekHead(input)?.get(ID_CUES)?.let { cuesField?.setLong(mkv, segmentStart + it) }
		done = true
		seekPosition.position = 0
		return Extractor.RESULT_SEEK
	}

	/** Liest einen SeekHead an der Peek-Position: Element-ID → Position relativ zum Segment. */
	private fun seekHead(input: ExtractorInput): Map<Int, Long>? {
		val size = element(input, ID_SEEK_HEAD) ?: return null
		if (size !in 0..MAX_SEEK_HEAD) return null
		val end = input.peekPosition + size
		val entries = mutableMapOf<Int, Long>()
		while (input.peekPosition < end) {
			val id = vint(input, true).toInt()
			val length = vint(input, false)
			if (id != ID_SEEK) {
				input.advancePeekPosition(length.toInt())
				continue
			}
			val seekEnd = input.peekPosition + length
			var entryId = 0
			var entryPosition = -1L
			while (input.peekPosition < seekEnd) {
				val childId = vint(input, true).toInt()
				val childLength = vint(input, false).toInt()
				when (childId) {
					ID_SEEK_ID -> entryId = number(input, childLength).toInt()
					ID_SEEK_POSITION -> entryPosition = number(input, childLength)
					else -> input.advancePeekPosition(childLength)
				}
			}
			if (entryPosition >= 0) entries.putIfAbsent(entryId, entryPosition)
		}
		return entries
	}

	/** Liest den Kopf eines Elements mit erwarteter ID und gibt seine Größe zurück, sonst null. */
	private fun element(input: ExtractorInput, id: Int): Long? =
		if (vint(input, true).toInt() == id) vint(input, false) else null

	private fun vint(input: ExtractorInput, keepMarker: Boolean): Long {
		val first = number(input, 1).toInt()
		val length = Integer.numberOfLeadingZeros(first) - 23
		require(length in 1..8)
		var value = (if (keepMarker) first else first and (0xFF shr length)).toLong()
		repeat(length - 1) { value = (value shl 8) or number(input, 1) }
		return value
	}

	private fun number(input: ExtractorInput, length: Int): Long {
		require(length in 1..8)
		val bytes = ByteArray(length)
		input.peekFully(bytes, 0, length)
		return bytes.fold(0L) { acc, b -> (acc shl 8) or (b.toLong() and 0xFF) }
	}

	private companion object {
		const val ID_EBML = 0x1A45DFA3
		const val ID_SEGMENT = 0x18538067
		const val ID_SEEK_HEAD = 0x114D9B74
		const val ID_SEEK = 0x4DBB
		const val ID_SEEK_ID = 0x53AB
		const val ID_SEEK_POSITION = 0x53AC
		const val ID_CUES = 0x1C53BB6B
		const val MAX_SEEK_HEAD = 64 * 1024L

		val cuesField = runCatching {
			MatroskaExtractor::class.java.getDeclaredField("cuesContentPosition").apply { isAccessible = true }
		}.getOrNull()
	}
}
