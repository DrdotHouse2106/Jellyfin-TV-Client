package org.jellyfin.androidtv.tvclient

import android.app.ActivityManager
import android.content.Context
import org.jellyfin.androidtv.preference.UserPreferences
import org.jellyfin.preference.booleanPreference
import org.jellyfin.preference.enumPreference

/**
 * Jellyfin-TV-Client: ASS/SSA-Untertitel mit allen Effekten (libass: Schriften aus der MKV, Positionen, Signs,
 * Karaoke, Animationen) oder als einfacher Text (Media3, wie bis 1.40.2). Beides ohne Einbrennen auf dem Server.
 */
object SubtitleEffects {
	enum class Mode { AUTO, ON, OFF }

	val modePreference = enumPreference("pref_tvclient_subtitle_effects", Mode.AUTO)

	/** „Automatisch“ hat auf diesem Gerät beim Abspielen zu viele Bilder verloren – dann einfacher Text. */
	val autoDisabledPreference = booleanPreference("pref_tvclient_subtitle_effects_auto_off", false)

	/** So viele verlorene Bilder (bei laufenden Effekt-Untertiteln) innerhalb von [DROPPED_FRAMES_WINDOW_MS] gelten als „zu schwach“. */
	const val DROPPED_FRAMES_LIMIT = 60
	const val DROPPED_FRAMES_WINDOW_MS = 60_000L

	/** Effekte für diese Wiedergabe einschalten? */
	@JvmStatic
	fun enabled(context: Context, prefs: UserPreferences): Boolean = when (prefs[modePreference]) {
		Mode.ON -> true
		Mode.OFF -> false
		// Eigenbau mit libass 0.17.5 (third_party/libass-android): „Automatisch“ zeigt wieder alle Effekte und
		// schaltet bei verlorenen Bildern auf einfachen Text zurück
		Mode.AUTO -> LIBASS_SAFE && !prefs[autoDisabledPreference] && !lowRam(context)
	}

	/** Gebündelte libass ohne bekannte Sicherheitslücken (Eigenbau mit libass 0.17.5, siehe third_party/libass-android). */
	const val LIBASS_SAFE = true

	/** Grenzen für libass: höchstens Full-HD-Fläche pro Bild, kleinerer Glyphen-/Bild-Cache als die Vorgabe. */
	@JvmStatic
	fun handlerConfig(): io.github.peerless2012.ass.media.AssHandlerConfig =
		io.github.peerless2012.ass.media.AssHandlerConfig(5_000, 64, 1920 * 1080)

	internal fun lowRam(context: Context): Boolean = runCatching {
		(context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).isLowRamDevice
	}.getOrDefault(false)

	/** Automatisch auf diesem Gerät abschalten (einmal) und den Grund ins Client-Log schreiben. */
	@JvmStatic
	fun disableAuto(prefs: UserPreferences, droppedFrames: Int) {
		if (prefs[modePreference] != Mode.AUTO || prefs[autoDisabledPreference]) return
		prefs[autoDisabledPreference] = true
		ClientDiagnostics.report("Untertitel-Effekte: $droppedFrames verlorene Bilder – „Automatisch“ zeigt auf diesem Gerät ab jetzt einfachen Text")
	}
}

/**
 * Verlorene Bilder in einem gleitenden Zeitfenster zählen (Vorgabe: je Minute). Einzelne Ruckler über einen langen
 * Abend verteilt schalten die Effekte so nicht mehr ab – nur ein Gerät, das dauerhaft nicht hinterherkommt.
 */
class DroppedFrameWindow(
	private val windowMs: Long = SubtitleEffects.DROPPED_FRAMES_WINDOW_MS,
	private val limit: Int = SubtitleEffects.DROPPED_FRAMES_LIMIT,
) {
	private val events = ArrayDeque<Pair<Long, Int>>()

	/** Verlorene Bilder im aktuellen Fenster. */
	var count = 0
		private set

	/** [dropped] Bilder zum Zeitpunkt [now] (ms) verloren; true = Grenze im Fenster erreicht. */
	fun add(dropped: Int, now: Long): Boolean {
		events.addLast(now to dropped)
		count += dropped
		while (events.isNotEmpty() && now - events.first().first >= windowMs) count -= events.removeFirst().second
		return count >= limit
	}
}
