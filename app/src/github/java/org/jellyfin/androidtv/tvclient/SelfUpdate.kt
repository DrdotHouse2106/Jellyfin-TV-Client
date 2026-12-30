package org.jellyfin.androidtv.tvclient

import android.app.Activity
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.FileProvider
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.longOrNull
import org.jellyfin.androidtv.BuildConfig
import org.jellyfin.androidtv.R
import org.jellyfin.androidtv.ui.playback.PlaybackControllerContainer
import org.jellyfin.preference.booleanPreference
import org.koin.java.KoinJavaComponent
import timber.log.Timber
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * Jellyfin-TV-Client: Selbst-Update ohne App-Store. Prüft die neueste Version in den GitHub-Releases,
 * lädt die APK herunter, prüft Prüfsumme und Signatur und startet die Installation (Android fragt
 * jedes Mal nach einer Bestätigung). Beim ersten Mal muss „Unbekannte Apps installieren“ für
 * Quallenkino erlaubt werden.
 */
object SelfUpdate {
	private const val OWNER = "DrdotHouse2106"
	private const val REPO = "$OWNER/Jellyfin-TV-Client"
	// Nach einer Umbenennung leitet GitHub diese Adresse auf api.github.com weiter (erlaubter Host); Downloads aus allen
	// Repos des Kontos sind erlaubt (Signaturprüfung bleibt)
	private const val LATEST_URL = "https://api.github.com/repos/$REPO/releases/latest"
	private const val CHANGELOG_URL = "https://raw.githubusercontent.com/$REPO/main/CHANGELOG-TV.md"
	private const val APK_NAME = "quallenkino.apk"
	private const val PREFS = "tvclient_update"
	private const val LAST_CHECK = "last_check"
	private const val TIMEOUT_MS = 15_000

	/** Beim Start automatisch nach Updates suchen (höchstens einmal am Tag). */
	val autoPreference = booleanPreference("pref_tvclient_update_auto", true)

	/** [minSdk]: Mindest-Android (API-Stufe) aus den Release-Notizen; null = keine Angabe (wie bisher: für alle). */
	data class Release(val version: String, val apkUrl: String, val size: Long?, val sha256: String?, val notes: String, val minSdk: Int? = null)

	private val json = Json { ignoreUnknownKeys = true }

	private val _available = MutableStateFlow<Release?>(null)

	/** Gefundene neue Version (für den Download-Knopf in der Navigation). */
	val available = _available.asStateFlow()

	/** Versionen vergleichen: „1.24.10“ > „1.24.9“; „v“ vorne und Zusätze („-beta“) werden ignoriert. */
	fun isNewer(remote: String, local: String): Boolean {
		fun parts(value: String) = value.trim().removePrefix("v").substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
		val a = parts(remote)
		val b = parts(local)
		for (i in 0 until maxOf(a.size, b.size)) {
			val x = a.getOrElse(i) { 0 }
			val y = b.getOrElse(i) { 0 }
			if (x != y) return x > y
		}
		return false
	}

	/**
	 * Mindest-Android eines Releases: Zeile „Mindest-Android: API 23“ in den Release-Notizen, die der Workflow
	 * tv-client-build.yaml aus der fertigen APK erzeugt. Fehlt sie (ältere Releases), gibt es keine Einschränkung.
	 */
	fun minSdkFromNotes(body: String?): Int? =
		Regex("(?im)^\\s*Mindest-Android:\\s*API\\s*(\\d{1,3})\\b").find(body.orEmpty())?.groupValues?.get(1)?.toIntOrNull()

	/** Läuft ein Release mit dieser Mindest-Angabe auf dem Gerät? Ohne Angabe: ja. */
	fun isSupported(minSdk: Int?, deviceSdk: Int = Build.VERSION.SDK_INT): Boolean = minSdk == null || deviceSdk >= minSdk

	/** „Android 6.0“ zu einer API-Stufe, für den Hinweis „braucht Android … oder neuer“. */
	fun androidName(sdk: Int): String = when (sdk) {
		21 -> "Android 5.0"
		22 -> "Android 5.1"
		23 -> "Android 6.0"
		24 -> "Android 7.0"
		25 -> "Android 7.1"
		26 -> "Android 8.0"
		27 -> "Android 8.1"
		28 -> "Android 9"
		29 -> "Android 10"
		30 -> "Android 11"
		31, 32 -> "Android 12"
		33 -> "Android 13"
		34 -> "Android 14"
		35 -> "Android 15"
		36 -> "Android 16"
		else -> "Android (API $sdk)"
	}

	/** Abschnitte aus CHANGELOG-TV.md, die neuer als die installierte Version sind (höchstens [limit]). */
	fun changesSince(changelog: String, local: String, limit: Int = 5): String = changelog
		.split(Regex("(?m)^## "))
		.drop(1)
		.filter { section -> isNewer(section.substringBefore(' ').substringBefore('\n'), local) }
		.take(limit)
		.joinToString("\n") { section ->
			val title = section.substringBefore('\n').trim()
			val body = section.substringAfter('\n').trim()
				// Markdown etwas vereinfachen
				.replace("**", "")
				.replace(Regex("`([^`]*)`"), "$1")
				.replace(Regex("(?m)^- "), "• ")
			"$title\n$body\n"
		}
		.trim()

	private fun get(url: String): String {
		val connection = URL(url).openConnection() as HttpURLConnection
		return try {
			connection.connectTimeout = TIMEOUT_MS
			connection.readTimeout = TIMEOUT_MS
			connection.setRequestProperty("Accept", "application/vnd.github+json")
			connection.setRequestProperty("User-Agent", "Quallenkino/${BuildConfig.VERSION_NAME}")
			if (connection.responseCode != HttpURLConnection.HTTP_OK) error("HTTP ${connection.responseCode}")
			// Release-Liste und Änderungen nur von der GitHub-API bzw. raw.githubusercontent.com (auch nach Weiterleitungen).
			// Bis 1.47.0 stand hier die Liste der Download-Hosts – jede Prüfung scheiterte seit 1.44.1
			if (!isAllowedApiHost(connection.url)) error("Unerwarteter Host ${connection.url.host}")
			connection.inputStream.bufferedReader().use { it.readText() }
		} finally {
			connection.disconnect()
		}
	}

	/**
	 * Neueste Version, wenn sie neuer als die installierte ist; sonst null. Braucht sie ein neueres Android als das
	 * Gerät hat ([Release.minSdk]), wird sie zurückgegeben, aber nirgends angeboten (siehe [isSupported]).
	 */
	suspend fun check(): Release? = withContext(Dispatchers.IO) {
		val release = json.parseToJsonElement(get(LATEST_URL)) as? JsonObject ?: return@withContext null
		val tag = (release["tag_name"] as? JsonPrimitive)?.content ?: return@withContext null
		if (!isNewer(tag, BuildConfig.VERSION_NAME)) return@withContext null
		val asset = (release["assets"] as? JsonArray).orEmpty()
			.mapNotNull { it as? JsonObject }
			.firstOrNull { (it["name"] as? JsonPrimitive)?.content == APK_NAME }
			?: return@withContext null
		// Nur Downloads aus den Releases dieses Repos auf GitHub (https)
		val url = (asset["browser_download_url"] as? JsonPrimitive)?.content?.takeIf(::isAllowedDownload) ?: return@withContext null
		val digest = (asset["digest"] as? JsonPrimitive)?.content?.takeIf { it.startsWith("sha256:") }?.removePrefix("sha256:")
		val notes = runCatching { changesSince(get(CHANGELOG_URL), BuildConfig.VERSION_NAME) }.getOrDefault("")
		val minSdk = minSdkFromNotes((release["body"] as? JsonPrimitive)?.content)
		Release(tag.removePrefix("v"), url, (asset["size"] as? JsonPrimitive)?.longOrNull, digest, notes, minSdk)
	}.also { _available.value = it?.takeIf { release -> isSupported(release.minSdk) } }

	private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

	private fun isPlaying(): Boolean = runCatching {
		val controller = KoinJavaComponent.get<PlaybackControllerContainer>(PlaybackControllerContainer::class.java).playbackController
		controller != null && (controller.isPlaying || controller.isPaused)
	}.getOrDefault(false)

	/**
	 * App-Stores, deren Installationen nur über den Store aktualisiert werden dürfen (Amazon Appstore).
	 * Nicht dabei: Paketinstaller, adb/Shell und „unbekannt“ – das sind APK-Installationen, die das Selbst-Update brauchen.
	 * Google Play bewusst nicht, solange Quallenkino dort nicht angeboten wird.
	 */
	private val STORES = setOf("com.amazon.venezia", "com.amazon.appmanager")

	/**
	 * Fingerabdruck (SHA-256) des Schlüssels, mit dem die GitHub-Releases signiert sind (öffentlich, kein Geheimnis).
	 * Der Amazon Appstore signiert die ausgelieferte App mit einem eigenen Schlüssel neu – eine so installierte App
	 * könnte ein GitHub-Update ohnehin nicht annehmen.
	 */
	private const val GITHUB_CERT_SHA256 = "ceb279eb1abcf4670e24120c0f02f8cd5455461de76218ead1a6de2ae8e9c41d"

	/**
	 * Aus einem Store installiert oder nicht mit dem GitHub-Schlüssel signiert? Dann gibt es kein Selbst-Update – die
	 * Stores erlauben keine Updates an ihnen vorbei. Zwei unabhängige Prüfungen: Installer (Amazon Appstore) und
	 * Signatur, falls der Installer fehlt oder anders heißt (z. B. bei der Ersteinrichtung eines Fire TV).
	 */
	fun isStoreInstall(context: Context): Boolean {
		val installer = runCatching {
			if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
				context.packageManager.getInstallSourceInfo(context.packageName).installingPackageName
			} else {
				@Suppress("DEPRECATION")
				context.packageManager.getInstallerPackageName(context.packageName)
			}
		}.getOrNull()
		val githubSigned = isGithubSigned(context)
		Timber.i("Selbst-Update: Installer=%s, GitHub-Signatur=%s", installer, githubSigned)
		return installer in STORES || !githubSigned
	}

	@Suppress("DEPRECATION")
	private fun isGithubSigned(context: Context): Boolean = runCatching {
		val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
		val info = context.packageManager.getPackageInfo(context.packageName, flags)
		val signers = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) info.signingInfo?.apkContentsSigners else info.signatures
		val digest = MessageDigest.getInstance("SHA-256")
		signers.orEmpty().any { sig -> digest.digest(sig.toByteArray()).joinToString("") { "%02x".format(it) } == GITHUB_CERT_SHA256 }
	}.getOrDefault(false)

	@Volatile private var checking = false

	/**
	 * Beim Öffnen und bei jeder Rückkehr in die App still prüfen (GitHub höchstens einmal am Tag) und bei einer
	 * neuen Version fragen – dieselbe Version höchstens alle 12 Stunden. Fernseher-Apps bleiben oft tagelang im
	 * Speicher; nur beim Start zu prüfen, ließ manche Geräte auf alten Versionen stehen.
	 */
	fun autoCheck(activity: Activity) {
		if (checking || isStoreInstall(activity)) return
		val owner = activity as? LifecycleOwner ?: return
		val enabled = runCatching {
			KoinJavaComponent.get<org.jellyfin.androidtv.preference.UserPreferences>(org.jellyfin.androidtv.preference.UserPreferences::class.java)[autoPreference]
		}.getOrDefault(true)
		if (!enabled) return
		checking = true
		owner.lifecycleScope.launch {
			// Erst die Startseite in Ruhe aufbauen lassen
			delay(4_000)
			if (isPlaying() || activity.isFinishing) return@launch
			val prefs = prefs(activity)
			// GitHub höchstens einmal am Tag fragen; dazwischen gilt die gemerkte neue Version. Nur eine gelungene
			// Prüfung zählt: Nach einem Fehlschlag (kein Netz, GitHub nicht erreichbar) bleibt die gemerkte Version
			// erhalten, und die App versucht es nach einer kurzen Pause wieder statt erst am nächsten Tag
			val now = System.currentTimeMillis()
			val checked = if (!shouldCheck(prefs.getLong(LAST_CHECK, 0), prefs.getLong(LAST_FAILURE, 0), now)) null else {
				runCatching { check() }
					.onSuccess {
						prefs.edit().putLong(LAST_CHECK, System.currentTimeMillis()).remove(LAST_FAILURE).apply()
						rememberRelease(activity, it?.takeIf { release -> isSupported(release.minSdk) })
					}
					.onFailure {
						Timber.w(it, "Update-Prüfung fehlgeschlagen")
						prefs.edit().putLong(LAST_FAILURE, System.currentTimeMillis()).apply()
					}
			}
			val release = if (checked?.isSuccess == true) checked.getOrNull()?.takeIf { isSupported(it.minSdk) }
			else cachedRelease(activity)?.takeIf { isNewer(it.version, BuildConfig.VERSION_NAME) }?.also { _available.value = it }
			if (release != null && !isPlaying() && !activity.isFinishing && shouldOffer(prefs, release.version)) {
				prefs.edit().putString(LAST_OFFER, "${release.version}|${System.currentTimeMillis()}").apply()
				offer(activity, release)
			}
		}.invokeOnCompletion { checking = false }
	}

	private const val LAST_OFFER = "last_offer"
	private const val OFFER_INTERVAL_MS = 12 * 60 * 60 * 1000L

	/** Dieselbe Version nicht bei jeder Rückkehr in die App erneut anbieten (testbar). */
	fun shouldOffer(lastOffer: String?, version: String, now: Long = System.currentTimeMillis()): Boolean {
		val (offered, at) = lastOffer?.split('|')?.takeIf { it.size == 2 } ?: return true
		return offered != version || now - (at.toLongOrNull() ?: 0) >= OFFER_INTERVAL_MS
	}

	private fun shouldOffer(prefs: android.content.SharedPreferences, version: String) = shouldOffer(prefs.getString(LAST_OFFER, null), version)

	private const val CHECK_INTERVAL_MS = 24 * 60 * 60 * 1000L
	private const val LAST_FAILURE = "last_failure"
	private const val RETRY_INTERVAL_MS = 30 * 60 * 1000L

	/**
	 * GitHub jetzt fragen? Nach einer gelungenen Prüfung erst wieder nach einem Tag, nach einer fehlgeschlagenen
	 * schon nach einer halben Stunde (testbar). Eine verstellte Uhr (Zeitpunkt in der Zukunft) sperrt nicht.
	 */
	fun shouldCheck(lastSuccess: Long, lastFailure: Long, now: Long = System.currentTimeMillis()): Boolean {
		if (lastSuccess in 1..now && now - lastSuccess < CHECK_INTERVAL_MS) return false
		return !(lastFailure in 1..now && now - lastFailure < RETRY_INTERVAL_MS)
	}

	private fun rememberRelease(context: Context, release: Release?) {
		prefs(context).edit().apply {
			if (release == null) {
				remove("release_version")
			} else {
				putString("release_version", release.version)
				putString("release_url", release.apkUrl)
				putLong("release_size", release.size ?: -1)
				putString("release_sha256", release.sha256)
				putString("release_notes", release.notes)
			}
		}.apply()
	}

	private fun cachedRelease(context: Context): Release? {
		val prefs = prefs(context)
		val version = prefs.getString("release_version", null) ?: return null
		// Gemerkte Adresse erneut prüfen (nur Releases auf GitHub)
		val url = prefs.getString("release_url", null)?.takeIf(::isAllowedDownload) ?: return null
		return Release(version, url, prefs.getLong("release_size", -1).takeIf { it > 0 }, prefs.getString("release_sha256", null), prefs.getString("release_notes", null).orEmpty())
	}

	/** „Nach Updates suchen“ in den Einstellungen. */
	fun manualCheck(activity: Activity) {
		if (isStoreInstall(activity)) return
		val owner = activity as? LifecycleOwner ?: return
		Toast.makeText(activity, R.string.tvclient_update_checking, Toast.LENGTH_SHORT).show()
		owner.lifecycleScope.launch {
			val result = runCatching { check() }
			result.onSuccess { release ->
				// Nur eine gelungene Prüfung merken; bei einem Fehlschlag bleibt die zuletzt gefundene Version stehen
				prefs(activity).edit().putLong(LAST_CHECK, System.currentTimeMillis()).remove(LAST_FAILURE).apply()
				rememberRelease(activity, release?.takeIf { isSupported(it.minSdk) })
				when {
					release == null -> Toast.makeText(activity, activity.getString(R.string.tvclient_update_current, BuildConfig.VERSION_NAME), Toast.LENGTH_LONG).show()
					// Neue Version braucht ein neueres Android: nicht anbieten (die Installation würde scheitern), aber sagen
					!isSupported(release.minSdk) -> Toast.makeText(
						activity,
						activity.getString(R.string.tvclient_update_too_old, release.version, androidName(release.minSdk ?: 0), BuildConfig.VERSION_NAME),
						Toast.LENGTH_LONG,
					).show()
					else -> offer(activity, release)
				}
			}.onFailure {
				Timber.w(it, "Update-Prüfung fehlgeschlagen")
				Toast.makeText(activity, R.string.tvclient_update_failed, Toast.LENGTH_LONG).show()
			}
		}
	}

	/** Hinweis „Update verfügbar“ mit den Änderungen. */
	fun offer(activity: Activity, release: Release) {
		AlertDialog.Builder(activity)
			.setTitle(activity.getString(R.string.tvclient_update_available, release.version))
			.setMessage(release.notes.ifBlank { activity.getString(R.string.tvclient_update_no_notes) })
			.setPositiveButton(R.string.tvclient_update_install) { _, _ -> install(activity, release) }
			.setNegativeButton(R.string.tvclient_update_later, null)
			.show()
	}

	/** Herunterladen (mit Fortschritt), prüfen und installieren. */
	fun install(activity: Activity, release: Release) {
		if (isStoreInstall(activity) || !isSupported(release.minSdk)) return
		val owner = activity as? LifecycleOwner ?: return
		if (!canInstall(activity)) return requestInstallPermission(activity)

		val progress = ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal).apply { max = 100 }
		val label = TextView(activity).apply { gravity = Gravity.CENTER }
		val layout = LinearLayout(activity).apply {
			orientation = LinearLayout.VERTICAL
			setPadding(64, 32, 64, 16)
			addView(progress)
			addView(label)
		}
		val dialog = AlertDialog.Builder(activity)
			.setTitle(activity.getString(R.string.tvclient_update_downloading, release.version))
			.setView(layout)
			.setCancelable(false)
			.show()

		owner.lifecycleScope.launch {
			val file = runCatching {
				download(activity, release) { percent ->
					launch(Dispatchers.Main) {
						progress.progress = percent
						label.text = "$percent %"
					}
				}
			}.onFailure { Timber.w(it, "Update konnte nicht geladen werden") }.getOrNull()
			// Android liest dafür die ganze APK, das dauert auf langsamen Geräten: nicht im Hauptthread
			val trusted = file != null && withContext(Dispatchers.IO) { sameSignature(activity, file) }
			dialog.dismiss()
			when {
				file == null -> Toast.makeText(activity, R.string.tvclient_update_failed, Toast.LENGTH_LONG).show()
				!trusted -> {
					file.delete()
					Toast.makeText(activity, R.string.tvclient_update_signature, Toast.LENGTH_LONG).show()
				}
				else -> startInstaller(activity, file)
			}
		}
	}

	/** Download-Adresse aus den Releases dieses Repos (testbar). */
	fun isAllowedDownload(url: String): Boolean =
		Regex("https://github\\.com/$OWNER/[A-Za-z0-9._-]+/releases/download/.+", RegexOption.IGNORE_CASE).matches(url)

	private val allowedHosts = setOf("github.com", "objects.githubusercontent.com", "release-assets.githubusercontent.com")
	private val apiHosts = setOf("api.github.com", "raw.githubusercontent.com")

	/** Endgültiger Host der APK nach Weiterleitungen (testbar). */
	fun isAllowedHost(url: URL): Boolean = url.protocol == "https" && url.host in allowedHosts

	/** Endgültiger Host der Release-Abfrage und der Änderungsliste (testbar). */
	fun isAllowedApiHost(url: URL): Boolean = url.protocol == "https" && url.host in apiHosts

	private suspend fun download(context: Context, release: Release, onProgress: (Int) -> Unit): File = withContext(Dispatchers.IO) {
		val dir = File(context.cacheDir, "updates").apply { mkdirs() }
		// Alte Downloads aufräumen
		dir.listFiles()?.forEach { it.delete() }
		val target = File(dir, "quallenkino-${release.version}.apk")
		val connection = URL(release.apkUrl).openConnection() as HttpURLConnection
		try {
			connection.connectTimeout = TIMEOUT_MS
			connection.readTimeout = TIMEOUT_MS * 2
			connection.instanceFollowRedirects = true
			if (connection.responseCode != HttpURLConnection.HTTP_OK) error("HTTP ${connection.responseCode}")
			// APK nur von GitHub-Hosts, auch nach Weiterleitungen (Release-Dateien liegen auf *.githubusercontent.com)
			if (!isAllowedHost(connection.url)) error("Unerwarteter Download-Host ${connection.url.host}")
			val total = release.size ?: connection.contentLengthLong.takeIf { it > 0 }
			val digest = MessageDigest.getInstance("SHA-256")
			var loaded = 0L
			var lastPercent = -1
			connection.inputStream.use { input ->
				target.outputStream().use { output ->
					val buffer = ByteArray(64 * 1024)
					while (true) {
						val read = input.read(buffer)
						if (read < 0) break
						output.write(buffer, 0, read)
						digest.update(buffer, 0, read)
						loaded += read
						val percent = if (total != null) (loaded * 100 / total).toInt().coerceIn(0, 100) else 0
						if (percent != lastPercent) {
							lastPercent = percent
							onProgress(percent)
						}
					}
				}
			}
			if (release.size != null && loaded != release.size) error("Größe stimmt nicht ($loaded statt ${release.size})")
			val actual = digest.digest().joinToString("") { "%02x".format(it) }
			// Ohne Prüfsumme von GitHub wird nicht installiert
			if (release.sha256 == null || !actual.equals(release.sha256, ignoreCase = true)) {
				target.delete()
				error("Prüfsumme stimmt nicht")
			}
			target
		} finally {
			connection.disconnect()
		}
	}

	@Suppress("DEPRECATION")
	private fun signatures(info: PackageInfo?): Set<String> {
		if (info == null) return emptySet()
		val list = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
			info.signingInfo?.apkContentsSigners?.toList().orEmpty()
		} else {
			info.signatures?.toList().orEmpty()
		}
		return list.map { it.toCharsString() }.toSet()
	}

	/** Gleiche App und gleiche Signatur wie die installierte – sonst würde Android das Update ablehnen. */
	@Suppress("DEPRECATION")
	private fun sameSignature(context: Context, file: File): Boolean = runCatching {
		val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
		// Android 9 und 10 lesen die Signatur einer APK-Datei nur mit GET_SIGNATURES ein; ohne das Flag bleibt auch
		// signingInfo leer, und jedes Update würde als „nicht von derselben Quelle“ verworfen
		val archive = context.packageManager.getPackageArchiveInfo(file.path, flags or PackageManager.GET_SIGNATURES) ?: return false
		if (archive.packageName != context.packageName) return false
		val installed = context.packageManager.getPackageInfo(context.packageName, flags)
		signaturesMatch(signatures(installed), signatures(archive), Build.VERSION.SDK_INT)
	}.onFailure { Timber.w(it, "Signatur des Updates nicht prüfbar") }.getOrDefault(false)

	/**
	 * Passt die Signatur der geladenen APK zur installierten App (testbar)? Nur sehr alte Geräte (vor Android 9) liefern
	 * für Archive manchmal keine Signaturen; dann prüft Android beim Installieren selbst, dass die Signatur zur
	 * installierten App passt. Ab Android 9 muss sie hier passen.
	 */
	fun signaturesMatch(installed: Set<String>, archive: Set<String>, sdk: Int): Boolean = when {
		installed.isEmpty() -> false
		archive.isEmpty() -> sdk < Build.VERSION_CODES.P
		else -> archive == installed
	}

	private fun canInstall(context: Context): Boolean =
		Build.VERSION.SDK_INT < Build.VERSION_CODES.O || context.packageManager.canRequestPackageInstalls()

	/** Einmalig „Unbekannte Apps installieren“ für Quallenkino erlauben (Fire TV: „Apps unbekannter Herkunft“). */
	private fun requestInstallPermission(activity: Activity) {
		AlertDialog.Builder(activity)
			.setTitle(R.string.tvclient_update_permission_title)
			.setMessage(R.string.tvclient_update_permission)
			.setPositiveButton(R.string.tvclient_update_permission_open) { _, _ ->
				val intents = buildList {
					if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
						add(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${activity.packageName}")))
					}
					add(Intent(Settings.ACTION_SECURITY_SETTINGS))
					add(Intent(Settings.ACTION_SETTINGS))
				}
				val opened = intents.any { intent ->
					try {
						activity.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
						true
					} catch (_: ActivityNotFoundException) {
						false
					} catch (_: SecurityException) {
						false
					}
				}
				if (!opened) Toast.makeText(activity, R.string.tvclient_update_permission, Toast.LENGTH_LONG).show()
			}
			.setNegativeButton(R.string.lbl_cancel, null)
			.show()
	}

	private fun startInstaller(activity: Activity, file: File) {
		val uri = FileProvider.getUriForFile(activity, "${activity.packageName}.updates", file)
		@Suppress("DEPRECATION")
		val intent = Intent(Intent.ACTION_INSTALL_PACKAGE)
			.setDataAndType(uri, "application/vnd.android.package-archive")
			.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
		try {
			activity.startActivity(intent)
		} catch (_: ActivityNotFoundException) {
			activity.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
				.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK))
		}
	}
}
