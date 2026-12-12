package org.jellyfin.androidtv.tvclient


/**
 * Jellyfin-TV-Client: erkennt einen hängenden Player – die Wiedergabe läuft laut Player, aber die Position
 * steht (z. B. eingefrorenes Bild nach dem Fortsetzen, wenn der Ton-Passthrough nicht wieder anläuft).
 * Beim ersten Hänger lädt der Player das Medium an derselben Stelle frisch (neue Decoder);
 * jeder Hänger landet im Client-Log des Servers (Dashboard → Protokolle), damit er sich nachvollziehen lässt.
 */
class PlaybackStallWatch(private val onRecover: (positionMs: Long) -> Unit) {
	companion object {
		/** So lange darf die Position bei laufender Wiedergabe stehen, bevor es als Hänger gilt. */
		const val STALL_MS = 8_000L
	}

	private var lastPosition = -1L
	private var lastMoveAt = 0L
	private var recoveries = 0
	private var reported = false

	/** Neuer Titel bzw. neu geladener Datenstrom: wieder ein Neuansatz frei (sonst galt der erste Hänger des Abends für alle Folgen). */
	fun newTitle() {
		recoveries = 0
		reset()
	}

	/** Neue Wiedergabe bzw. nach Pause: von vorn zählen. */
	fun reset() {
		lastPosition = -1L
		lastMoveAt = 0L
		reported = false
	}

	/** Alle 500 ms aus der Fortschrittsschleife, nur während der Player „spielt“. */
	fun check(positionMs: Long, now: Long, details: () -> String) {
		if (positionMs != lastPosition || lastMoveAt == 0L) {
			lastPosition = positionMs
			lastMoveAt = now
			reported = false
			return
		}
		if (reported || now - lastMoveAt < STALL_MS) return
		reported = true
		val action = if (recoveries == 0) "frisch laden an derselben Stelle" else "kein weiterer Neuansatz"
		val text = "Player hängt: Position steht seit ${(now - lastMoveAt) / 1000} s bei $positionMs ms trotz laufender Wiedergabe – $action. ${details()}"
		report(text)
		if (recoveries == 0) {
			recoveries++
			lastMoveAt = now
			onRecover(positionMs)
		}
	}

	private fun report(text: String) {
		ClientDiagnostics.report(text)
		// Auch in einen späteren Problembericht („Problem melden“)
		ProblemReports.onPlayerError(IllegalStateException(text))
	}
}
