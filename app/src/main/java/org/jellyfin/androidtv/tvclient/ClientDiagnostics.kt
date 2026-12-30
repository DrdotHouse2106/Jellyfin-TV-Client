package org.jellyfin.androidtv.tvclient

import android.os.Build
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jellyfin.androidtv.BuildConfig
import org.jellyfin.androidtv.preference.TelemetryPreferences
import org.jellyfin.androidtv.redactSecrets
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.api.client.extensions.clientLogApi
import org.koin.java.KoinJavaComponent
import timber.log.Timber

/**
 * Jellyfin-TV-Client: kurze Fehlermeldungen ins Client-Log des Servers (Dashboard → Protokolle), damit sich
 * Probleme am Fernseher (Player-Hänger, abgebrochene Trailer) auf dem Server nachvollziehen lassen.
 * Enthält nur Gerät, App-Version und technische Angaben: Zugangsdaten werden geschwärzt, Titel in „…“
 * ersetzt. Abschaltbar unter Einstellungen → Erweitert → Absturzberichte („Fehlerhinweise an den Server senden“).
 */
object ClientDiagnostics {
	/** Titel in Anführungszeichen („Tatort“, "Film") durch „…“ ersetzen – sie sagen etwas über das Sehverhalten. */
	fun redact(text: String, maxLength: Int = MAX_LENGTH): String = redactSecrets(text)
		.replace(Regex("„[^“\\n]*“"), "„…“")
		.replace(Regex("\"[^\"\\n]*\""), "\"…\"")
		.take(maxLength)

	private const val MAX_LENGTH = 2_000
	private const val MAX_PROTOCOL_LENGTH = 100_000

	/** Wartezeiten vor weiteren Versuchen: Beim Player-Fehler ist oft gerade der Server nicht erreichbar. */
	private val PROTOCOL_RETRIES_MS = listOf(30_000L, 120_000L)

	fun report(text: String) {
		Timber.w(text)
		upload(redact(text), emptyList())
	}

	/** Ausführliches Protokoll zu einem angezeigten Player-Fehler (mehrzeilig, siehe [ProblemReports.onErrorShown]). */
	fun reportProtocol(text: String) = upload(redact(text, MAX_PROTOCOL_LENGTH), PROTOCOL_RETRIES_MS)

	private fun upload(text: String, retriesMs: List<Long>) {
		val enabled = runCatching {
			KoinJavaComponent.get<TelemetryPreferences>(TelemetryPreferences::class.java)[TelemetryPreferences.diagnosticsEnabled]
		}.getOrDefault(false)
		if (!enabled) return
		val api = runCatching { KoinJavaComponent.get<ApiClient>(ApiClient::class.java) }.getOrNull() ?: return
		val token = api.accessToken ?: return
		val body = "Quallenkino ${BuildConfig.VERSION_NAME} (${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE})\n$text\n"
		runCatching {
			ProcessLifecycleOwner.get().lifecycleScope.launch(Dispatchers.IO) {
				for (wait in listOf(0L) + retriesMs) {
					delay(wait)
					// Inzwischen anderer Benutzer: nicht unter dessen Anmeldung senden
					if (api.accessToken != token) break
					val sent = runCatching { api.clientLogApi.logFile(body) }.onFailure { Timber.w(it, "Diagnose nicht übertragen") }
					if (sent.isSuccess) break
				}
			}
		}
	}
}
