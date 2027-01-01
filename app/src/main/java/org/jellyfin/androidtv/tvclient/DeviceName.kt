package org.jellyfin.androidtv.tvclient

import android.app.AlertDialog
import android.content.Context
import android.os.Build
import android.provider.Settings
import android.text.InputFilter
import android.text.InputType
import android.widget.EditText
import org.jellyfin.androidtv.R
import org.jellyfin.androidtv.util.sdk.isUsable
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.model.DeviceInfo
import org.koin.java.KoinJavaComponent

/**
 * Jellyfin-TV-Client: Name dieses Geräts, wie ihn der Server und andere Fernseher sehen („Auf anderem Fernseher
 * mitgucken“, Handy-Fernbedienung, Dashboard). Beim Anmelden und in den Einstellungen änderbar; ohne eigenen Namen
 * gilt der Gerätename des Systems.
 */
object DeviceName {
	const val MAX_LENGTH = 40
	private const val KEY = "name"

	/** Name aus den Systemeinstellungen; das SDK liest ihn erst ab Android 7.1. */
	private const val SYSTEM_NAME = "device_name"

	private fun context() = runCatching { KoinJavaComponent.get<Context>(Context::class.java) }.getOrNull()
	private fun prefs(context: Context) = context.getSharedPreferences("tvclient_device_name", Context.MODE_PRIVATE)

	/** Steuerzeichen und doppelte Leerzeichen entfernen, kürzen. Leer = kein eigener Name. */
	fun clean(text: String?): String? = text.orEmpty()
		.map { if (it.isISOControl()) ' ' else it }.joinToString("")
		.trim().replace(Regex(" {2,}"), " ")
		.take(MAX_LENGTH).trim()
		.ifEmpty { null }

	private fun system(context: Context): String? =
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N_MR1) null
		else clean(runCatching { Settings.Global.getString(context.contentResolver, SYSTEM_NAME) }.getOrNull())

	/** Geräteangaben mit dem gewählten Namen. */
	fun named(info: DeviceInfo): DeviceInfo {
		val context = context() ?: return info
		val name = clean(prefs(context).getString(KEY, null)) ?: system(context) ?: return info
		return info.copy(name = name)
	}

	private fun save(context: Context, default: DeviceInfo, text: String) {
		// Der Systemname wird nicht als eigener Name gespeichert, damit Änderungen dort weiter ankommen
		val name = clean(text).takeIf { it != (system(context) ?: default.name) }
		prefs(context).edit().apply { if (name == null) remove(KEY) else putString(KEY, name) }.apply()

		// Schon angemeldet: ab der nächsten Anfrage gilt der neue Name
		val api = KoinJavaComponent.get<ApiClient>(ApiClient::class.java)
		if (api.isUsable) api.update(deviceInfo = api.deviceInfo.copy(name = named(default).name))
	}

	/** Eingabe (klassischer Dialog, damit die Bildschirmtastatur zuverlässig erscheint). Leer = Name des Systems. */
	fun edit(context: Context, default: DeviceInfo, onChanged: (String) -> Unit) {
		val input = EditText(context).apply {
			setText(named(default).name)
			hint = system(context) ?: default.name
			inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
			filters = arrayOf(InputFilter.LengthFilter(MAX_LENGTH))
			setSingleLine()
			setSelection(text.length)
		}
		AlertDialog.Builder(context)
			.setTitle(R.string.tvclient_device_name)
			.setMessage(R.string.tvclient_device_name_hint)
			.setView(input)
			.setPositiveButton(R.string.lbl_save) { _, _ ->
				save(context, default, input.text.toString())
				onChanged(named(default).name)
			}
			.setNegativeButton(R.string.lbl_cancel, null)
			.show()
	}
}
