package org.jellyfin.androidtv.tvclient

import android.content.Context
import android.os.Build
import org.jellyfin.androidtv.BuildConfig
import org.jellyfin.sdk.model.api.MediaSourceInfo
import org.jellyfin.sdk.model.api.MediaStreamType
import timber.log.Timber

/**
 * Jellyfin-TV-Client: Gerätegedächtnis für Decoder-Hänger. Hängt die Wiedergabe und hilft „Bild umwandeln“
 * (siehe PlaybackController.onDecoderStall), merkt sich das Gerät die Kombination aus Codec, Auflösungsstufe,
 * HDR-Art und Bittiefe. Titel mit derselben Kombination lässt die App danach sofort vom Server umwandeln, statt
 * wieder 6 bis 20 Sekunden zu hängen. Das Gedächtnis gilt nur für dieses Gerät, ist in den Schnelleinstellungen
 * sichtbar und löschbar und verfällt mit jedem App- oder Geräte-Update – ein behobener Fehler bremst so nicht ewig.
 */
object DecoderMemory {
	private const val PREFS = "tvclient_decoder_memory"
	private const val KEYS = "keys"
	private const val STAMP = "stamp"

	/** So lange muss die umgewandelte Wiedergabe laufen, bevor die Kombination gemerkt wird. */
	const val CONFIRM_MS = 30_000L

	/** Auflösungsstufe nach der Breite (Kinoformate wie 1920×800 zählen so als 1080); ohne Breite nach der Höhe. */
	fun resolutionStep(width: Int?, height: Int?): String? {
		val w = width?.takeIf { it > 0 } ?: height?.takeIf { it > 0 }?.let { it * 16 / 9 } ?: return null
		return when {
			w <= 960 -> "sd"
			w <= 1280 -> "720"
			w <= 1920 -> "1080"
			w <= 2560 -> "1440"
			w <= 4096 -> "2160"
			else -> "4320"
		}
	}

	/** Schlüssel einer Kombination, z. B. „av1|2160|hdr10|10“; null, wenn Codec oder Auflösung fehlen. */
	fun keyOf(codec: String?, width: Int?, height: Int?, range: String?, bitDepth: Int?): String? {
		val name = codec?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: return null
		val step = resolutionStep(width, height) ?: return null
		val hdr = range?.trim()?.lowercase()?.takeIf { it.isNotEmpty() && it != "unknown" } ?: "sdr"
		return "$name|$step|$hdr|${bitDepth?.takeIf { it > 0 } ?: 8}"
	}

	/** Schlüssel für die Bildspur einer Medienquelle (die Angaben beschreiben die Datei, auch wenn umgewandelt wird). */
	@JvmStatic
	fun keyOf(source: MediaSourceInfo?): String? {
		val video = source?.mediaStreams?.firstOrNull { it.type == MediaStreamType.VIDEO } ?: return null
		return keyOf(video.codec, video.width, video.height, video.videoRangeType.serialName, video.bitDepth)
	}

	/** „AV1 2160p HDR10 10 Bit“ – für die Schnelleinstellungen. */
	fun describe(key: String): String {
		val parts = key.split('|')
		if (parts.size != 4) return key
		val step = if (parts[1] == "sd") "SD" else "${parts[1]}p"
		return listOfNotNull(parts[0].uppercase(), step, parts[2].uppercase().takeIf { it != "SDR" }, "${parts[3]} Bit").joinToString(" ")
	}

	/** Gemerkte Kombinationen gelten nur für den Stand, mit dem sie entstanden sind (testbar). */
	fun valid(keys: Set<String>, savedStamp: String?, currentStamp: String): Set<String> =
		if (savedStamp == currentStamp) keys else emptySet()

	private fun stamp() = "${BuildConfig.VERSION_NAME}|${Build.VERSION.INCREMENTAL}"

	private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

	/** Gemerkte Kombinationen; nach einem App- oder Geräte-Update ist die Liste leer. */
	fun known(context: Context): Set<String> {
		val prefs = prefs(context)
		return valid(prefs.getStringSet(KEYS, null).orEmpty(), prefs.getString(STAMP, null), stamp())
	}

	/** Diese Medienquelle gleich umwandeln lassen? */
	@JvmStatic
	fun knows(context: Context?, source: MediaSourceInfo?): Boolean {
		if (context == null) return false
		val key = keyOf(source) ?: return false
		return runCatching { key in known(context) }.getOrDefault(false)
	}

	fun remember(context: Context, key: String) {
		val keys = known(context)
		if (key in keys) return
		prefs(context).edit().putStringSet(KEYS, keys + key).putString(STAMP, stamp()).apply()
		val text = "Decoder-Gedächtnis: ${describe(key)} hängt auf diesem Gerät – solche Titel wandelt der Server ab jetzt sofort um"
		Timber.i(text)
		ClientDiagnostics.report(text)
	}

	fun forget(context: Context) = prefs(context).edit().clear().apply()

	/** Probelauf nach einem Decoder-Hänger; null, wenn sich die Kombination nicht bestimmen lässt. */
	@JvmStatic
	fun trial(source: MediaSourceInfo?): Trial? = keyOf(source)?.let(::Trial)

	/**
	 * Läuft die umgewandelte Wiedergabe nach einem Hänger wirklich? Erst nach [CONFIRM_MS] Wiedergabe gilt
	 * „Bild umwandeln hat geholfen“. Pausen und Unterbrechungen (Abstand über 2 s) zählen nicht mit.
	 */
	class Trial(val key: String) {
		private var lastTick = 0L
		private var playedMs = 0L

		/** Bei jedem Fortschritt der laufenden Wiedergabe aufrufen (alle 500 ms); true = jetzt merken. */
		fun tick(now: Long): Boolean {
			if (lastTick != 0L && now - lastTick in 1..2_000) playedMs += now - lastTick
			lastTick = now
			return playedMs >= CONFIRM_MS
		}

		/** Aus dem Player (Java): bei bestätigtem Probelauf merken. true = erledigt, Probelauf beenden. */
		fun confirm(context: Context?, now: Long): Boolean {
			if (!tick(now)) return false
			if (context != null) runCatching { remember(context, key) }
			return true
		}
	}
}
