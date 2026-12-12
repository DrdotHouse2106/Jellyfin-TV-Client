package org.jellyfin.androidtv.tvclient

import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemKind

/**
 * Jellyfin-TV-Client: Kinomitschnitt am Dateinamen erkennen. Radarr hängt die Qualität an den Namen
 * („Film (2026) CAM.mkv“); ersetzt Radarr die Datei durch eine bessere, verschwindet die Markierung von selbst.
 */
object CamRelease {
	private val pattern = Regex("""\b(CAM|TELESYNC|TELECINE|WORKPRINT|DVDSCR|REGIONAL)\b""")

	fun isCam(item: BaseItemDto?): Boolean {
		if (item?.type != BaseItemKind.MOVIE) return false
		val path = item.path ?: item.mediaSources?.firstOrNull()?.path ?: return false
		return pattern.containsMatchIn(path.substringAfterLast('/').substringAfterLast('\\').substringBeforeLast('.'))
	}
}
