package org.jellyfin.androidtv.tvclient

import kotlin.math.abs

/** Jellyfin-TV-Client: Nachricht zwischen zwei Fernsehern beim „Mitgucken“ (Argumente eines Jellyfin-Befehls). */
data class WatchTogetherMessage(
	val link: String,
	val kind: String,
	/** Sitzung und Name des Absenders. */
	val from: String,
	val name: String,
	val seq: Long,
	/** Letzte vom Partner verarbeitete Aktion. */
	val ack: Long = 0,
	val what: String = "",
	val item: String = "",
	val queue: List<String> = emptyList(),
	val positionMs: Long = 0,
	/** Serverzeit (ms), zu der [positionMs] galt. */
	val at: Long = 0,
	val playing: Boolean = false,
	/** Wiedergabe läuft ruhig – nur dann taugt die Position zum Angleichen. */
	val steady: Boolean = false,
	val speed: Float = 1f,
	/** Gerätekennung des Absenders („Immer zusammen“). */
	val device: String = "",
	/** Einladung ohne Zutun, weil die Geräte gekoppelt sind. */
	val auto: Boolean = false,
) {
	fun toArguments(): Map<String, String> = mapOf(
		KEY to VERSION,
		"QkLink" to link, "QkKind" to kind, "QkFrom" to from, "QkName" to name,
		"QkSeq" to seq.toString(), "QkAck" to ack.toString(), "QkWhat" to what,
		"QkItem" to item, "QkQueue" to queue.joinToString(","),
		"QkPosition" to positionMs.toString(), "QkAt" to at.toString(),
		"QkPlaying" to playing.toString(), "QkSteady" to steady.toString(), "QkSpeed" to speed.toString(),
		"QkDevice" to device, "QkAuto" to auto.toString(),
	)

	companion object {
		private const val KEY = "QkTogether"
		private const val VERSION = "1"

		const val INVITE = "invite"
		const val HELLO = "hello"
		const val STATE = "state"
		const val ACTION = "action"
		const val ALIVE = "alive"
		const val LEAVE = "leave"

		/** „Immer zusammen“ einrichten bzw. aufheben. */
		const val PAIR = "pair"
		const val UNPAIR = "unpair"
		const val ACK = "ack"

		/** Mit [LEAVE]: auch dort beenden. */
		const val STOP = "stop"

		const val PAUSE = "pause"
		const val PLAY = "play"
		const val SEEK = "seek"
		const val ITEM = "item"

		/** Live-TV: Der andere soll [positionMs] lang warten. */
		const val HOLD = "hold"

		fun isMessage(arguments: Map<String, String?>) = arguments.keys.any { it.equals(KEY, ignoreCase = true) }

		/** `null`: keine oder unvollständige Nachricht. */
		fun parse(arguments: Map<String, String?>): WatchTogetherMessage? {
			val values = arguments.mapKeys { it.key.lowercase() }
			fun text(key: String) = values[key.lowercase()].orEmpty()
			if (text(KEY) != VERSION) return null
			return WatchTogetherMessage(
				link = text("QkLink").ifBlank { return null },
				kind = text("QkKind").ifBlank { return null },
				from = text("QkFrom").ifBlank { return null },
				name = text("QkName"),
				seq = text("QkSeq").toLongOrNull() ?: return null,
				ack = text("QkAck").toLongOrNull() ?: 0,
				what = text("QkWhat"),
				item = text("QkItem"),
				queue = text("QkQueue").split(',').filter { it.isNotBlank() },
				positionMs = text("QkPosition").toLongOrNull()?.coerceAtLeast(0) ?: 0,
				at = text("QkAt").toLongOrNull() ?: 0,
				playing = text("QkPlaying").toBoolean(),
				steady = text("QkSteady").toBoolean(),
				speed = text("QkSpeed").toFloatOrNull()?.takeIf { it in 0.25f..4f } ?: 1f,
				device = text("QkDevice"),
				auto = text("QkAuto").toBoolean(),
			)
		}
	}
}

/** Jellyfin-TV-Client: Rechenteil des „Mitguckens“ (ohne Android, testbar). */
object WatchTogetherSync {
	/** So weit dürfen die Geräte auseinander sein, ohne dass angeglichen wird. */
	const val TOLERANCE_MS = 120L
	const val MAX_HOLD_MS = 8_000L
	const val MAX_NUDGE_MS = 1_000L
	const val NUDGE = 0.05f

	sealed interface Step {
		data object None : Step

		/** Zu weit vorn: so lange anhalten. */
		data class Hold(val ms: Long) : Step

		/** Etwas hinten: so lange minimal schneller. */
		data class Nudge(val ms: Long) : Step

		/** Zu weit weg: springen. */
		data object Seek : Step
	}

	/** Wo der andere Fernseher zur Serverzeit [now] steht. */
	fun expected(positionMs: Long, at: Long, speed: Float, now: Long): Long =
		positionMs + ((now - at).coerceAtLeast(0) * speed).toLong()

	/** [drift] > 0: dieses Gerät ist voraus. Durchgereichter Ton lässt kein anderes Tempo zu ([nudgeWorks] = false). */
	fun decide(drift: Long, nudgeWorks: Boolean): Step = when {
		abs(drift) <= TOLERANCE_MS -> Step.None
		drift in 1..MAX_HOLD_MS -> Step.Hold(drift)
		drift < 0 && -drift <= MAX_NUDGE_MS && nudgeWorks -> Step.Nudge((-drift / NUDGE).toLong())
		else -> Step.Seek
	}

	/** Vorlauf für den nächsten Sprung: Landete der letzte [drift] daneben, entsprechend mehr oder weniger. */
	fun nextLead(lead: Long, drift: Long): Long = (lead - drift + TOLERANCE_MS).coerceIn(0, 15_000)

	fun median(samples: List<Long>): Long = samples.sorted()[samples.size / 2]

	/** Abstand Serverzeit − Gerätezeit; es zählt die Messung mit der kürzesten Laufzeit. */
	data class ClockSample(val sent: Long, val received: Long, val replied: Long, val arrived: Long) {
		val roundTrip get() = (arrived - sent) - (replied - received)
		val offset get() = ((received - sent) + (replied - arrived)) / 2
	}

	fun clockOffset(samples: List<ClockSample>): Long? = samples.minByOrNull { it.roundTrip }?.offset
}
