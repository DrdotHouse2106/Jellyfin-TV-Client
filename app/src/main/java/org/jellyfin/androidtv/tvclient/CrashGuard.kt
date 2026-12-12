package org.jellyfin.androidtv.tvclient

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import org.jellyfin.androidtv.R

/**
 * Jellyfin-TV-Client: Ausweg, wenn eine Version gleich nach dem Start abstürzt. Dann erreicht man die Einstellungen
 * nicht mehr und käme ohne Rechner nicht an ein Update. Stürzt die App zweimal hintereinander in der ersten Minute
 * ab, bietet der Startbildschirm die Update-Prüfung an (nur bei der GitHub-Fassung; im Store aktualisiert der Store).
 */
object CrashGuard {
	const val EARLY_MS = 60_000L
	const val LIMIT = 2
	private const val PREFS = "tvclient_crash_guard"
	private const val COUNT = "early_crashes"

	@Volatile
	private var startedAt = 0L
	private var installed = false

	/** Zählt nur ein Absturz kurz nach dem Start (testbar). */
	fun isEarly(startedAt: Long, crashedAt: Long, earlyMs: Long = EARLY_MS): Boolean = crashedAt - startedAt in 0 until earlyMs

	fun shouldOffer(earlyCrashes: Int, storeInstall: Boolean): Boolean = !storeInstall && earlyCrashes >= LIMIT

	private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

	/** Vom Startbildschirm: Abstürze mitzählen und [proceed] ausführen – nach wiederholtem Absturz erst nach der Rückfrage. */
	@JvmStatic
	fun start(activity: Activity, proceed: Runnable) {
		val prefs = prefs(activity)
		startedAt = SystemClock.elapsedRealtime()
		if (!installed) {
			installed = true
			val previous = Thread.getDefaultUncaughtExceptionHandler()
			Thread.setDefaultUncaughtExceptionHandler { thread, error ->
				// commit: der Prozess endet gleich
				if (isEarly(startedAt, SystemClock.elapsedRealtime())) runCatching { prefs.edit().putInt(COUNT, prefs.getInt(COUNT, 0) + 1).commit() }
				previous?.uncaughtException(thread, error)
			}
		}

		fun go() {
			startedAt = SystemClock.elapsedRealtime()
			// Eine Minute ohne Absturz: Zähler zurück
			Handler(Looper.getMainLooper()).postDelayed({ prefs.edit().remove(COUNT).apply() }, EARLY_MS)
			proceed.run()
		}

		if (!shouldOffer(prefs.getInt(COUNT, 0), SelfUpdate.isStoreInstall(activity))) return go()
		val dialog = AlertDialog.Builder(activity)
			.setTitle(R.string.tvclient_crash_title)
			.setMessage(R.string.tvclient_crash_message)
			.setPositiveButton(R.string.tvclient_update_check, null)
			.setNegativeButton(R.string.tvclient_crash_start) { _, _ -> go() }
			.setOnCancelListener { go() }
			.show()
		// Der Dialog bleibt während der Suche stehen; ein gefundenes Update legt sich darüber
		dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener { SelfUpdate.manualCheck(activity) }
	}
}
