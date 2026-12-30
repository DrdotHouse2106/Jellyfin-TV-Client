package org.jellyfin.androidtv.tvclient

/**
 * Jellyfin-TV-Client: Spulen, wenn der Server das Bild unverändert übernimmt und nur Ton oder Container umwandelt (HLS).
 *
 * Die Abspielliste des Servers schneidet den Film alle rund sechs Sekunden ab Filmanfang. Startet die Umwandlung mitten
 * im Film, zählt sie ab dort neu: Ein Stück enthält dann Inhalt, der mehrere Sekunden später liegt, als die Liste angibt.
 * Beim nächsten Sprung richtet der Player seine Zeit nach der Liste – Bild und Ton laufen vor, externe Untertitel
 * kommen entsprechend zu spät. Deshalb wird der Stream nach dem Spulen ab der neuen Stelle neu angefordert.
 */
object HlsSeek {
	private val reasons = Regex("[?&]TranscodeReasons=([^&]*)", RegexOption.IGNORE_CASE)

	/** Reine Entscheidung (testbar) anhand der vom Server gelieferten Adresse. */
	@JvmStatic
	fun needsReload(mediaUrl: String?): Boolean {
		if (mediaUrl == null || !mediaUrl.substringBefore('?').endsWith(".m3u8", ignoreCase = true)) return false
		// Wird das Bild neu kodiert, setzt der Server die Schnitte selbst gleichmäßig – dort passt die Liste
		val list = reasons.find(mediaUrl)?.groupValues?.get(1).orEmpty()
		return list.replace("%20", "").split(",", "%2C", "%2c").none { it.trim(' ', '+').startsWith("Video", ignoreCase = true) }
	}
}
