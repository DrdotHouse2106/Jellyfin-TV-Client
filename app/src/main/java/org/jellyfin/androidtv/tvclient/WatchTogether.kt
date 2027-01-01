package org.jellyfin.androidtv.tvclient

import android.content.Context
import android.os.SystemClock
import android.widget.Toast
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.jellyfin.androidtv.R
import org.jellyfin.androidtv.auth.repository.UserRepository
import org.jellyfin.androidtv.data.repository.ItemRepository
import org.jellyfin.androidtv.ui.playback.PlaybackController
import org.jellyfin.androidtv.ui.playback.PlaybackControllerContainer
import org.jellyfin.androidtv.ui.playback.PlaybackLauncher
import org.jellyfin.androidtv.ui.playback.VideoQueueManager
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.api.client.extensions.itemsApi
import org.jellyfin.sdk.api.client.extensions.sessionApi
import org.jellyfin.sdk.api.client.extensions.timeSyncApi
import org.jellyfin.sdk.api.client.extensions.userLibraryApi
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.GeneralCommand
import org.jellyfin.sdk.model.api.GeneralCommandType
import org.jellyfin.sdk.model.api.SessionInfoDto
import org.jellyfin.sdk.model.serializer.toUUIDOrNull
import org.koin.java.KoinJavaComponent
import timber.log.Timber
import java.time.ZoneId
import java.util.UUID
import kotlin.math.abs

/**
 * Jellyfin-TV-Client: „Auf anderem Fernseher mitgucken“.
 *
 * Der Fernseher, auf dem der Film schon läuft, gibt den Takt vor und meldet alle paar Sekunden seine Stelle; der andere
 * gleicht sich an (kurz anhalten, minimal schneller oder springen). Hakt der zweite, läuft der erste weiter. Pause,
 * Spulen und Titelwechsel gelten in beide Richtungen. Die Nachrichten laufen als Jellyfin-Befehl über den Server,
 * nur zwischen Geräten desselben Profils.
 *
 * „Immer zusammen“ ([WatchTogetherPair]): Gekoppelte Fernseher verbinden sich bei jeder Wiedergabe von selbst, sobald
 * auf beiden Quallenkino offen ist, und beenden auch zusammen.
 */
object WatchTogether {
	private const val TICK_MS = 500L
	private const val STATE_EVERY_MS = 3_000L
	private const val ALIVE_EVERY_MS = 10_000L
	private const val PARTNER_TIMEOUT_MS = 60_000L
	private const val CONFIRM_TIMEOUT_MS = 15_000L
	private const val LAUNCH_TIMEOUT_MS = 40_000L
	private const val NEXT_ITEM_TIMEOUT_MS = 120_000L
	private const val ACK_TIMEOUT_MS = 15_000L
	private const val CLOCK_EVERY_MS = 300_000L
	private const val MAX_QUEUE = 30
	private const val MAX_SEEKS = 4
	private const val PAIR_TICK_MS = 2_000L
	private const val PAIR_SEARCH_MS = 15_000L
	private const val PAIR_RETRY_MS = 60_000L
	private const val PAIR_FRESH_MS = 20_000L
	private const val PAIR_ACK_MS = 8_000L

	/** So lange nach dem Verlassen des Players warten: Geht das Gerät gerade aus, läuft der andere weiter. */
	private const val GONE_MS = 1_500L

	data class Target(val sessionId: String, val name: String)

	private class Link(
		val id: String,
		val own: Target,
		val partner: Target,
		val leader: Boolean,
		/** Ohne Zutun verbunden: keine Meldung, wenn der andere nicht antwortet. */
		val auto: Boolean = false,
	) {
		val startedAt = SystemClock.elapsedRealtime()
		var confirmed = !leader
		var heardAt = startedAt
		var sentAt = 0L

		var seq = 0L
		var partnerSeq = 0L
		var actionSeq = 0L
		var actionAt = 0L
		var partnerAction = 0L

		/** Solange zählt der Stand des anderen nicht (eigene Eingabe wird gerade erst gemeldet). */
		var ignoreUntil = 0L

		var ownItem: String? = null
		var queue: List<String> = emptyList()
		var launching: String? = null
		var launchUntil = 0L
		var completedItem: String? = null
		var completedAt = 0L

		/** Letzter Stand des führenden Geräts. */
		var remote: WatchTogetherMessage? = null
		val samples = mutableListOf<Long>()
		var settleUntil = 0L
		var lead = 1_500L
		var learnLead = false
		var nudgeWorks = true
		var nudgedFrom: Long? = null
		var seeks = 0

		var partnerDevice = ""
		/** Hier kam der Player wegen eines Fehlers nicht weiter. */
		var failed = false
		var goneAt = 0L
		var pairAsked = false
	}

	private var link: Link? = null
	private var ticker: Job? = null
	private var correction: Job? = null
	private var applying = false
	private var pairWatch: Job? = null
	private var pairRetryAt = 0L
	private var clockOffset = 0L
	private val sendLock = Mutex()

	private inline fun <reified T : Any> koin(): T = KoinJavaComponent.get(T::class.java)
	private val api get() = koin<ApiClient>()
	private val context get() = koin<Context>()
	private val scope get() = ProcessLifecycleOwner.get().lifecycleScope
	private val userId get() = koin<UserRepository>().currentUser.value?.id

	private fun controller(): PlaybackController? =
		koin<PlaybackControllerContainer>().playbackController?.takeIf { it.hasFragment() }

	private fun PlaybackController.itemId() = currentlyPlayingItem?.id?.toString()
	private fun serverNow() = System.currentTimeMillis() + clockOffset
	private fun toast(text: String) = Toast.makeText(context, text, Toast.LENGTH_LONG).show()

	/** Name des verbundenen Fernsehers oder `null`. */
	val partnerName: String? get() = link?.partner?.name

	/** Fest gekoppelter Fernseher dieses Profils oder `null`. */
	val pair: WatchTogetherPair? get() = userId?.let { WatchTogetherPair.load(context, it) }

	private fun savePair(pair: WatchTogetherPair?) {
		userId?.let { WatchTogetherPair.save(context, it, pair) }
	}

	private fun Link.isPaired() = partnerDevice.isNotEmpty() && pair?.device == partnerDevice

	// Auswahl und Verbindung

	/** Andere Geräte mit offenem Quallenkino und demselben Profil. */
	suspend fun targets(): List<Target> = sessions()
		.filter { it.deviceId != api.deviceInfo.id && it.client == api.clientInfo.name && it.supportsRemoteControl }
		.mapNotNull { it.toTarget() }
		.sortedBy { it.name }

	private suspend fun sessions(): List<SessionInfoDto> {
		val user = userId ?: return emptyList()
		return withContext(Dispatchers.IO) { api.sessionApi.getSessions().content }.filter { it.userId == user }
	}

	private fun SessionInfoDto.toTarget() = id?.let { Target(it, deviceName.orEmpty().ifBlank { "TV" }) }

	private suspend fun ownTarget(): Target? = sessions().firstOrNull { it.deviceId == api.deviceInfo.id }?.toTarget()

	fun start(target: Target, always: Boolean = false) = start(target, always, auto = false)

	private fun start(target: Target, always: Boolean, auto: Boolean) {
		scope.launch {
			leave(notify = false)
			val own = attempt { ownTarget() }
			attempt { syncClock() }
			val controller = controller()
			val item = controller?.itemId()
			if (own == null || controller == null || item == null) {
				if (!auto) toast(context.getString(R.string.tvclient_together_no_answer, target.name))
				return@launch
			}
			val new = Link(UUID.randomUUID().toString(), own, target, leader = true, auto = auto)
			new.pairAsked = always
			new.ownItem = item
			new.queue = currentQueue(item)
			link = new
			send(new, state(new, controller, WatchTogetherMessage.INVITE, WatchTogetherMessage.ITEM).copy(auto = auto))
			startTicker()
		}
	}

	/** Verbindung lösen; beide Fernseher spielen für sich weiter. */
	fun leave(notify: Boolean = true) {
		val old = link ?: return
		send(old, message(old, WatchTogetherMessage.LEAVE))
		unlink()
		if (notify) toast(context.getString(R.string.tvclient_together_ended))
	}

	/** Gekoppelt und hier bewusst beendet: Der andere beendet auch. */
	private fun leaveBoth(link: Link) {
		send(link, message(link, WatchTogetherMessage.LEAVE, WatchTogetherMessage.STOP))
		unlink()
	}

	// Immer zusammen

	/** Den gerade verbundenen Fernseher fest koppeln. */
	fun pairWithPartner() {
		val active = link ?: return
		if (!active.confirmed) {
			active.pairAsked = true
			return
		}
		active.pairAsked = false
		send(active, message(active, WatchTogetherMessage.PAIR))
		scope.launch {
			delay(PAIR_ACK_MS)
			if (link === active && !active.isPaired()) toast(context.getString(R.string.tvclient_together_no_answer, active.partner.name))
		}
	}

	/** Kopplung auf beiden Geräten aufheben; was läuft, läuft weiter. */
	fun unpair() {
		val old = pair ?: return
		savePair(null)
		leave(notify = false)
		toast(context.getString(R.string.tvclient_pair_off, old.name))
		scope.launch {
			val partner = attempt { sessions() }?.firstOrNull { it.deviceId == old.device }?.toTarget() ?: return@launch
			sendUnpair(partner.sessionId)
		}
	}

	private fun sendUnpair(sessionId: String) = sendTo(
		sessionId,
		WatchTogetherMessage(link = "pair", kind = WatchTogetherMessage.UNPAIR, from = api.deviceInfo.id, name = "", seq = 1, device = api.deviceInfo.id),
	)

	private fun onPaired(active: Link, message: WatchTogetherMessage) {
		if (message.device.isEmpty()) return
		savePair(WatchTogetherPair(message.device, active.partner.name))
		toast(context.getString(R.string.tvclient_pair_on, active.partner.name))
		if (message.what != WatchTogetherMessage.ACK) send(active, message(active, WatchTogetherMessage.PAIR, WatchTogetherMessage.ACK))
	}

	/** Läuft hier etwas und ist der gekoppelte Fernseher (auch erst später) erreichbar, kommt er dazu. */
	fun watchPair() {
		if (pairWatch?.isActive == true) return
		pairWatch = scope.launch {
			var seen: String? = null
			var freshUntil = 0L
			var searchAt = 0L
			while (true) {
				delay(PAIR_TICK_MS)
				val now = SystemClock.elapsedRealtime()
				val controller = controller()
				val item = controller?.itemId()
				if (controller == null || item == null) {
					seen = null
					continue
				}
				// Gemeinsam Gestartetes ist danach nicht „neu“
				if (link != null) {
					seen = item
					freshUntil = 0
					continue
				}
				if (item != seen) {
					seen = item
					freshUntil = now + PAIR_FRESH_MS
					searchAt = 0
				}
				if (now < searchAt || now < pairRetryAt || !controller.isSteadyPlayback) continue
				val paired = pair ?: continue
				searchAt = now + PAIR_SEARCH_MS
				val session = attempt { sessions() }.orEmpty()
					.firstOrNull { it.deviceId == paired.device && it.client == api.clientInfo.name && it.supportsRemoteControl }
				val target = session?.toTarget()
				val playing = session?.nowPlayingItem
				val partner = when {
					target == null -> WatchTogetherPair.Partner.MISSING
					playing == null -> WatchTogetherPair.Partner.IDLE
					playing.type == BaseItemKind.AUDIO -> WatchTogetherPair.Partner.MUSIC
					playing.id.toString() == item -> WatchTogetherPair.Partner.SAME_ITEM
					else -> WatchTogetherPair.Partner.OTHER_ITEM
				}
				if (target == null || link != null || !WatchTogetherPair.invites(partner, now < freshUntil, api.deviceInfo.id, paired.device)) continue
				if (target.name != paired.name) savePair(paired.copy(name = target.name))
				Timber.i("Mitgucken: gekoppelter Fernseher kommt dazu (%s)", partner)
				start(target, always = false, auto = true)
			}
		}
	}

	/** Player gab nach Fehlern auf: Der andere läuft weiter. */
	@JvmStatic
	fun onFailed() {
		link?.failed = true
	}

	private fun unlink() {
		stopCorrection()
		ticker?.cancel()
		ticker = null
		link = null
	}

	private fun currentQueue(item: String): List<String> {
		val ids = koin<VideoQueueManager>().getCurrentVideoQueue().map { it.id.toString() }
		return ids.drop(ids.indexOf(item).coerceAtLeast(0)).take(MAX_QUEUE).ifEmpty { listOf(item) }
	}

	private suspend fun syncClock() {
		val zone = ZoneId.systemDefault()
		val samples = (1..5).mapNotNull {
			attempt {
				val sent = System.currentTimeMillis()
				val time = withTimeout(3_000) { withContext(Dispatchers.IO) { api.timeSyncApi.getUtcTime().content } }
				WatchTogetherSync.ClockSample(
					sent = sent,
					received = time.requestReceptionTime.atZone(zone).toInstant().toEpochMilli(),
					replied = time.responseTransmissionTime.atZone(zone).toInstant().toEpochMilli(),
					arrived = System.currentTimeMillis(),
				)
			}
		}
		WatchTogetherSync.clockOffset(samples)?.let { clockOffset = it }
	}

	@Suppress("TooGenericExceptionCaught")
	private suspend fun <T> attempt(block: suspend () -> T): T? = try {
		block()
	} catch (err: TimeoutCancellationException) {
		Timber.w(err, "Mitgucken: Zeitüberschreitung")
		null
	} catch (err: CancellationException) {
		throw err
	} catch (err: Exception) {
		Timber.w(err, "Mitgucken: Anfrage fehlgeschlagen")
		null
	}

	// Senden

	private fun message(link: Link, kind: String, what: String = "") = WatchTogetherMessage(
		link = link.id, kind = kind, from = link.own.sessionId, name = link.own.name,
		seq = ++link.seq, ack = link.partnerAction, what = what, device = api.deviceInfo.id,
	)

	private fun state(link: Link, controller: PlaybackController, kind: String, what: String = "", position: Long? = null): WatchTogetherMessage {
		val item = controller.itemId().orEmpty()
		val clock = if (controller.isLiveTv) controller.liveClock else null
		val steady = what.isEmpty() && controller.isSteadyPlayback && (clock == null || clock >= 0)
		return message(link, kind, what).copy(
			item = item,
			queue = if (what == WatchTogetherMessage.ITEM) currentQueue(item) else emptyList(),
			positionMs = position ?: clock?.coerceAtLeast(0) ?: if (steady) controller.playerPosition else controller.currentPosition,
			at = serverNow(),
			playing = !controller.isPaused,
			steady = steady,
			speed = controller.playbackSpeed.takeIf { it > 0 } ?: 1f,
		)
	}

	private fun send(link: Link, message: WatchTogetherMessage) {
		link.sentAt = SystemClock.elapsedRealtime()
		sendTo(link.partner.sessionId, message)
	}

	private fun sendTo(sessionId: String, message: WatchTogetherMessage) {
		val user = userId ?: return
		// Ältere Fassungen zeigen nur diesen Hinweis an
		val hint = if (message.kind == WatchTogetherMessage.INVITE) mapOf("Text" to context.getString(R.string.tvclient_together_update)) else emptyMap()
		scope.launch {
			sendLock.withLock {
				attempt {
					withTimeout(5_000) {
						withContext(Dispatchers.IO) {
							api.sessionApi.sendFullGeneralCommand(
								sessionId,
								GeneralCommand(GeneralCommandType.DISPLAY_MESSAGE, user, hint + message.toArguments()),
							)
						}
					}
				}
			}
		}
	}

	// Eingaben auf diesem Gerät (vom PlaybackController)

	@JvmStatic
	fun onUserPause() {
		val active = link?.takeIf { !applying } ?: return
		stopCorrection()
		active.ignoreUntil = SystemClock.elapsedRealtime() + 1_500
		scope.launch {
			// Beim Verlassen des Players hält er auch kurz an – das ist keine Pause
			delay(300)
			val controller = controller() ?: return@launch
			if (link === active && controller.isPaused) report(active, WatchTogetherMessage.PAUSE)
			active.ignoreUntil = 0
		}
	}

	@JvmStatic
	fun onUserPlay() {
		link?.takeIf { !applying }?.let { report(it, WatchTogetherMessage.PLAY) }
	}

	@JvmStatic
	fun onUserSeek(position: Long) {
		val active = link?.takeIf { !applying } ?: return
		if (controller()?.isLiveTv == true) return
		stopCorrection()
		report(active, WatchTogetherMessage.SEEK, position)
	}

	/** Titel zu Ende: Der Player darf jetzt kurz weg sein („Nächste Folge“), ohne dass die Verbindung endet. */
	@JvmStatic
	fun onCompleted(itemId: UUID?) {
		val active = link ?: return
		active.completedItem = itemId?.toString()
		active.completedAt = SystemClock.elapsedRealtime()
	}

	private fun report(link: Link, what: String, position: Long? = null) {
		val controller = controller() ?: return
		val kind = if (link.leader) WatchTogetherMessage.STATE else WatchTogetherMessage.ACTION
		val message = state(link, controller, kind, what, position)
		if (!link.leader) {
			link.actionSeq = message.seq
			link.actionAt = SystemClock.elapsedRealtime()
		}
		send(link, if (what == WatchTogetherMessage.SEEK) message.copy(playing = true) else message)
	}

	// Empfangen

	fun isMessage(command: GeneralCommand) = WatchTogetherMessage.isMessage(command.arguments)

	suspend fun onMessage(command: GeneralCommand) = withContext(Dispatchers.Main) {
		// Nur vom eigenen Profil (den Absender trägt der Server ein)
		if (command.controllingUserId != userId) return@withContext
		val message = WatchTogetherMessage.parse(command.arguments) ?: return@withContext

		if (message.kind == WatchTogetherMessage.UNPAIR) {
			val old = pair?.takeIf { it.device == message.device } ?: return@withContext
			savePair(null)
			toast(context.getString(R.string.tvclient_pair_off, old.name))
			return@withContext
		}
		if (message.kind == WatchTogetherMessage.INVITE) {
			// Hier schon aufgehoben, dort noch nicht
			if (message.auto && (pair == null || pair?.device != message.device)) {
				sendUnpair(message.from)
				return@withContext
			}
			return@withContext accept(message)
		}

		val active = link?.takeIf { it.id == message.link } ?: return@withContext
		if (message.seq <= active.partnerSeq) return@withContext
		active.partnerSeq = message.seq
		active.heardAt = SystemClock.elapsedRealtime()
		if (message.device.isNotEmpty()) active.partnerDevice = message.device

		when (message.kind) {
			WatchTogetherMessage.HELLO -> if (!active.confirmed) {
				active.confirmed = true
				toast(context.getString(R.string.tvclient_together_started, active.partner.name))
				if (active.pairAsked) pairWithPartner()
			}
			WatchTogetherMessage.PAIR -> onPaired(active, message)
			WatchTogetherMessage.STATE -> if (!active.leader) onLeaderState(active, message)
			WatchTogetherMessage.ACTION -> if (active.leader) onFollowerAction(active, message)
			WatchTogetherMessage.LEAVE -> {
				val stop = message.what == WatchTogetherMessage.STOP && active.isPaired()
				unlink()
				if (stop) remotely { controller()?.endPlayback(true) }
				else toast(context.getString(R.string.tvclient_together_ended))
			}
		}
	}

	private suspend fun accept(message: WatchTogetherMessage) {
		if (message.item.toUUIDOrNull() == null) return
		leave(notify = false)
		val own = attempt { ownTarget() } ?: return
		attempt { syncClock() }
		val new = Link(message.link, own, Target(message.from, message.name.ifBlank { "TV" }), leader = false)
		new.partnerSeq = message.seq
		new.partnerDevice = message.device
		link = new
		send(new, message(new, WatchTogetherMessage.HELLO))
		toast(context.getString(R.string.tvclient_together_joined, new.partner.name))
		// Erst laden, dann takten: Ohne Player und ohne Ladevorgang gilt die Verbindung als beendet
		onLeaderState(new, message)
		startTicker()
	}

	private fun onLeaderState(link: Link, message: WatchTogetherMessage) {
		val now = SystemClock.elapsedRealtime()
		if (message.queue.isNotEmpty()) link.queue = message.queue
		// Eigene Eingabe ist noch unterwegs: Der Stand ist älter als sie
		if (now < link.ignoreUntil) return
		if (message.ack < link.actionSeq && now - link.actionAt < ACK_TIMEOUT_MS) return
		link.remote = message

		val controller = controller()
		if (controller == null || controller.itemId() != message.item) {
			// Hier schon zu Ende, dort läuft noch der Abspann
			if (message.item == link.completedItem && now - link.completedAt < NEXT_ITEM_TIMEOUT_MS) return
			if (message.item == link.launching && now < link.launchUntil) return
			launchItem(link, message)
			return
		}

		link.launching = null
		if (message.what == WatchTogetherMessage.SEEK && !controller.isLiveTv) {
			val target = WatchTogetherSync.expected(message.positionMs, message.at, message.speed, serverNow())
			if (abs(target - controller.currentPosition) > 1_000) seek(controller, target)
			return
		}
		if (!message.playing && !controller.isPaused && controller.isStartedPlayback) {
			stopCorrection()
			remotely { controller.pause() }
		} else if (message.playing && controller.isPaused) {
			remotely { controller.play(controller.currentPosition) }
		}
		if (correction?.isActive != true && abs(controller.playbackSpeed - message.speed) > 0.01f) controller.playbackSpeed = message.speed
	}

	private fun onFollowerAction(link: Link, message: WatchTogetherMessage) {
		link.partnerAction = message.seq
		val controller = controller()
		var what = ""
		var position: Long? = null
		if (message.what == WatchTogetherMessage.ITEM) {
			if (message.item.isNotEmpty() && controller?.itemId() != message.item) {
				if (message.queue.isNotEmpty()) link.queue = message.queue
				launchItem(link, message)
			}
		} else if (controller != null && controller.itemId() == message.item) when (message.what) {
			WatchTogetherMessage.PAUSE -> if (!controller.isPaused) remotely { controller.pause() }
			WatchTogetherMessage.PLAY -> if (controller.isPaused) remotely { controller.play(controller.currentPosition) }
			WatchTogetherMessage.HOLD -> if (controller.isLiveTv && !controller.isPaused) {
				stopCorrection()
				hold(link, controller, message.positionMs.coerceAtMost(LiveSync.MAX_WAIT_MS))
			}
			WatchTogetherMessage.SEEK -> if (!controller.isLiveTv) {
				seek(controller, message.positionMs)
				what = WatchTogetherMessage.SEEK
				position = message.positionMs
			}
		}
		// Sofort bestätigen, damit der andere nicht auf den nächsten Takt wartet
		val current = controller()
		if (current != null && link.launching == null) {
			val reply = state(link, current, WatchTogetherMessage.STATE, what, position)
			send(link, reply.copy(steady = false, playing = reply.playing || what == WatchTogetherMessage.SEEK))
		}
	}

	private inline fun remotely(block: () -> Unit) {
		applying = true
		try {
			block()
		} finally {
			applying = false
		}
	}

	private fun seek(controller: PlaybackController, position: Long) {
		stopCorrection()
		remotely { controller.seek(position) }
	}

	private fun launchItem(link: Link, message: WatchTogetherMessage) {
		link.launching = message.item
		link.launchUntil = SystemClock.elapsedRealtime() + LAUNCH_TIMEOUT_MS
		stopCorrection()
		val ids = link.queue.drop(link.queue.indexOf(message.item).coerceAtLeast(0))
			.takeIf { it.firstOrNull() == message.item } ?: listOf(message.item)
		scope.launch {
			val uuids = ids.mapNotNull { it.toUUIDOrNull() }
			val found = attempt {
				withContext(Dispatchers.IO) { api.itemsApi.getItems(ids = uuids, fields = ItemRepository.itemFields).content.items }
			}.orEmpty().associateBy { it.id }
			var items = uuids.mapNotNull { found[it] }
			// Sender: einzeln laden, die Liste liefert sie nicht vollständig
			val first = uuids.firstOrNull()
			if (first != null && (items.firstOrNull()?.id != first || items.first().type == BaseItemKind.TV_CHANNEL)) {
				val single = attempt { withContext(Dispatchers.IO) { api.userLibraryApi.getItem(first).content } }
				if (single != null) items = listOf(single)
			}
			if (WatchTogether.link !== link || link.launching != message.item) return@launch
			if (items.firstOrNull()?.id?.toString() != message.item) {
				Timber.w("Mitgucken: Titel nicht gefunden")
				leave()
				return@launch
			}
			val live = items.first().type == BaseItemKind.TV_CHANNEL
			val start = if (live) 0L else if (message.playing) WatchTogetherSync.expected(message.positionMs, message.at, message.speed, serverNow()) else message.positionMs
			koin<PlaybackLauncher>().launch(context, items, start.toInt(), controller() != null, 0)
		}
	}

	// Takt

	private fun startTicker() {
		ticker?.cancel()
		ticker = scope.launch {
			var clockAt = SystemClock.elapsedRealtime()
			while (true) {
				val active = link ?: break
				if (!tick(active)) break
				if (SystemClock.elapsedRealtime() - clockAt > CLOCK_EVERY_MS) {
					clockAt = SystemClock.elapsedRealtime()
					launch { attempt { syncClock() } }
				}
				delay(TICK_MS)
			}
		}
	}

	/** `false`: Verbindung beendet. */
	private fun tick(link: Link): Boolean {
		val now = SystemClock.elapsedRealtime()
		if (!link.confirmed && now - link.startedAt > CONFIRM_TIMEOUT_MS) {
			val name = link.partner.name
			leave(notify = false)
			if (link.auto) pairRetryAt = now + PAIR_RETRY_MS
			else toast(context.getString(R.string.tvclient_together_no_answer, name))
			return false
		}
		if (now - link.heardAt > PARTNER_TIMEOUT_MS) {
			leave()
			return false
		}

		val controller = controller()
		val item = controller?.itemId()
		if (controller == null || item == null) {
			val waiting = (link.launching != null && now < link.launchUntil) ||
				(link.completedAt > 0 && now - link.completedAt < NEXT_ITEM_TIMEOUT_MS)
			if (!waiting) {
				// Player verlassen: Der andere spielt für sich weiter, außer bei „Immer zusammen“
				if (link.goneAt == 0L) link.goneAt = now
				val paired = link.isPaired()
				if (paired && now - link.goneAt < GONE_MS) return true
				val visible = ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
				if (WatchTogetherPair.stopsPartner(paired, visible, link.launching != null, link.completedAt > 0, link.failed)) leaveBoth(link)
				else leave()
				return false
			}
			if (now - link.sentAt >= ALIVE_EVERY_MS) send(link, message(link, WatchTogetherMessage.ALIVE))
			return true
		}

		link.goneAt = 0
		if (item == link.launching) link.launching = null
		if (item != link.ownItem) {
			val changedHere = link.ownItem != null && link.launching == null && (link.leader || item != link.remote?.item)
			link.ownItem = item
			link.samples.clear()
			link.nudgeWorks = true
			link.nudgedFrom = null
			link.learnLead = false
			link.seeks = 0
			link.completedAt = 0
			if (changedHere || link.leader) report(link, WatchTogetherMessage.ITEM)
		}

		if (link.leader) {
			if (now - link.sentAt >= STATE_EVERY_MS) {
				// Beim Titelwechsel nicht mehr den alten Titel melden, sonst springt der andere zurück
				val settled = link.launching == null && (controller.isSteadyPlayback || controller.isPaused)
				send(link, if (settled) state(link, controller, WatchTogetherMessage.STATE) else message(link, WatchTogetherMessage.ALIVE))
			}
		} else {
			if (now - link.sentAt >= ALIVE_EVERY_MS) send(link, message(link, WatchTogetherMessage.ALIVE))
			align(link, controller, now)
		}
		return true
	}

	private fun align(link: Link, controller: PlaybackController, now: Long) {
		if (correction?.isActive == true) return
		val remote = link.remote
		val usable = remote != null && remote.steady && remote.playing && remote.item == link.ownItem && serverNow() - remote.at < 12_000
		if (remote == null || !usable || !controller.isSteadyPlayback) {
			link.samples.clear()
			if (!controller.isSteadyPlayback) link.settleUntil = now + 1_500
			return
		}
		if (now < link.settleUntil) return

		val expected = WatchTogetherSync.expected(remote.positionMs, remote.at, remote.speed, serverNow())
		val live = controller.isLiveTv
		if (live) {
			val clock = controller.liveClock
			if (clock < 0) return
			link.samples += LiveSync.drift(clock, expected)
		} else {
			link.samples += controller.playerPosition - expected
		}
		if (link.samples.size < 3) return
		val drift = WatchTogetherSync.median(link.samples)
		link.samples.clear()

		link.nudgedFrom?.let { before -> if (drift < before / 2) link.nudgeWorks = false }
		link.nudgedFrom = null
		if (link.learnLead) link.lead = WatchTogetherSync.nextLead(link.lead, drift)
		link.learnLead = false

		if (live) {
			alignLive(link, controller, now, drift, remote.speed)
			return
		}

		when (val step = WatchTogetherSync.decide(drift, link.nudgeWorks)) {
			WatchTogetherSync.Step.None -> link.seeks = 0
			is WatchTogetherSync.Step.Hold -> {
				Timber.i("Mitgucken: %d ms voraus, kurz anhalten", drift)
				hold(link, controller, step.ms)
			}
			is WatchTogetherSync.Step.Nudge -> nudge(link, controller, drift, step.ms, remote.speed)
			WatchTogetherSync.Step.Seek -> {
				val target = expected + link.lead
				// Kurz vor Schluss nicht mehr springen; klappt es mehrfach nicht, eine Minute Ruhe geben
				if (target > controller.duration - 15_000) return
				if (++link.seeks > MAX_SEEKS) {
					link.seeks = 0
					link.settleUntil = now + 60_000
					return
				}
				Timber.i("Mitgucken: %d ms daneben, Sprung mit %d ms Vorlauf", drift, link.lead)
				link.settleUntil = now + 1_500
				seek(controller, target)
				link.learnLead = true
			}
		}
	}

	/** Live-TV: Vorspulen geht nicht, also wartet immer der vordere. */
	private fun alignLive(link: Link, controller: PlaybackController, now: Long, drift: Long, speed: Float) {
		when (val step = LiveSync.decide(drift, link.nudgeWorks)) {
			LiveSync.Step.None -> link.seeks = 0
			is LiveSync.Step.Hold -> {
				Timber.i("Mitgucken: live %d ms voraus, kurz anhalten", drift)
				hold(link, controller, step.ms)
			}
			is LiveSync.Step.Nudge -> nudge(link, controller, drift, step.ms, speed)
			is LiveSync.Step.LeaderHold -> {
				if (++link.seeks > MAX_SEEKS) {
					link.seeks = 0
					link.settleUntil = now + 60_000
					return
				}
				Timber.i("Mitgucken: live %d ms zurück, der andere wartet", -drift)
				link.remote = null
				link.settleUntil = now + step.ms + 2_000
				report(link, WatchTogetherMessage.HOLD, step.ms)
			}
			LiveSync.Step.Lost -> {
				Timber.w("Mitgucken: live %d ms daneben, nicht vergleichbar", drift)
				link.settleUntil = now + 30_000
			}
		}
	}

	private fun hold(link: Link, controller: PlaybackController, ms: Long) = correct(link) {
		controller.setPlayerRunning(false)
		try {
			delay(ms)
		} finally {
			if (!controller.isPaused) controller.setPlayerRunning(true)
		}
	}

	private fun nudge(link: Link, controller: PlaybackController, drift: Long, ms: Long, speed: Float) {
		Timber.i("Mitgucken: %d ms zurück, etwas schneller", -drift)
		link.nudgedFrom = drift
		correct(link) {
			controller.playbackSpeed = speed * (1 + WatchTogetherSync.NUDGE)
			try {
				delay(ms)
			} finally {
				controller.playbackSpeed = speed
			}
		}
	}

	private fun correct(link: Link, block: suspend () -> Unit) {
		correction = scope.launch {
			block()
			link.settleUntil = SystemClock.elapsedRealtime() + 1_500
		}
	}

	private fun stopCorrection() {
		correction?.cancel()
		correction = null
		link?.samples?.clear()
		link?.nudgedFrom = null
		link?.learnLead = false
	}
}
