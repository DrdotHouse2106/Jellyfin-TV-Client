package org.jellyfin.androidtv.tvclient

import kotlin.math.abs

/**
 * Jellyfin-TV-Client: Rechenteil des „Mitguckens“ bei Live-TV (ohne Android, testbar).
 * Vorspulen geht dort nicht: Wer voraus ist, wartet – auch der führende Fernseher.
 */
object LiveSync {
	/** Zeitmarken im Sendestrom haben 33 Bit bei 90 kHz und beginnen nach gut 26 Stunden von vorn. */
	const val WRAP_MS = (1L shl 33) / 90

	/** Weiter auseinander gehören die Zeitmarken nicht zum selben Strom. */
	const val MAX_WAIT_MS = 30_000L

	sealed interface Step {
		data object None : Step

		/** Dieses Gerät ist voraus: so lange anhalten. */
		data class Hold(val ms: Long) : Step

		/** Etwas hinten: so lange minimal schneller. */
		data class Nudge(val ms: Long) : Step

		/** Hinten: Der führende Fernseher soll so lange warten. */
		data class LeaderHold(val ms: Long) : Step

		/** Nicht vergleichbar. */
		data object Lost : Step
	}

	fun wrap(ms: Long): Long = ms.mod(WRAP_MS)

	/** Vorsprung von [own] gegenüber [other], auch über den Neubeginn der Zeitmarken hinweg. */
	fun drift(own: Long, other: Long): Long = (own - other + WRAP_MS / 2).mod(WRAP_MS) - WRAP_MS / 2

	fun decide(drift: Long, nudgeWorks: Boolean): Step = when {
		abs(drift) <= WatchTogetherSync.TOLERANCE_MS -> Step.None
		abs(drift) > MAX_WAIT_MS -> Step.Lost
		drift > 0 -> Step.Hold(drift)
		-drift <= WatchTogetherSync.MAX_NUDGE_MS && nudgeWorks -> Step.Nudge((-drift / WatchTogetherSync.NUDGE).toLong())
		else -> Step.LeaderHold(-drift)
	}
}
