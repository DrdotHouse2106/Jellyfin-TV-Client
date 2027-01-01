package org.jellyfin.androidtv.tvclient

/**
 * Jellyfin-TV-Client: Wie oft und wann ein abgerissener Live-Sendestrom neu verbunden wird.
 * Höchstens [MAX_TRIES] Mal kurz hintereinander, damit ein toter Sender nicht endlos lädt.
 */
class LiveReconnect {
	private val tries = ArrayDeque<Long>()

	/** Wartezeit in ms bis zum nächsten Verbinden oder -1, wenn es zu oft nacheinander abriss. */
	fun next(now: Long): Long {
		while (tries.isNotEmpty() && now - tries.first() > WINDOW_MS) tries.removeFirst()
		if (tries.size >= MAX_TRIES) return -1
		val wait = if (tries.isEmpty()) FIRST_WAIT_MS else tries.size * NEXT_WAIT_MS
		tries.addLast(now)
		return wait
	}

	companion object {
		const val MAX_TRIES = 5
		const val WINDOW_MS = 120_000L
		const val FIRST_WAIT_MS = 300L
		const val NEXT_WAIT_MS = 2_000L
	}
}
