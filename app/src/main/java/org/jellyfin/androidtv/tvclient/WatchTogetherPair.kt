package org.jellyfin.androidtv.tvclient

import android.content.Context
import java.util.UUID

/** Jellyfin-TV-Client: „Immer zusammen“ – fest gekoppelter zweiter Fernseher, je Profil gespeichert. */
data class WatchTogetherPair(val device: String, val name: String) {
	enum class Partner { MISSING, IDLE, SAME_ITEM, OTHER_ITEM, MUSIC }

	companion object {
		private const val NAME = "tvclient_together"

		private fun prefs(context: Context) = context.getSharedPreferences(NAME, Context.MODE_PRIVATE)

		fun load(context: Context, user: UUID): WatchTogetherPair? {
			val device = prefs(context).getString("device_$user", null)?.ifBlank { null } ?: return null
			return WatchTogetherPair(device, prefs(context).getString("name_$user", null).orEmpty().ifBlank { "TV" })
		}

		fun save(context: Context, user: UUID, pair: WatchTogetherPair?) = prefs(context).edit().apply {
			if (pair == null) remove("device_$user").remove("name_$user")
			else putString("device_$user", pair.device).putString("name_$user", pair.name)
		}.apply()

		/**
		 * Soll dieses Gerät den gekoppelten Fernseher jetzt dazuholen? Was gerade erst gestartet wurde ([fresh]), gilt
		 * für beide. Läuft dort schon dasselbe, verbindet genau eines der Geräte.
		 */
		fun invites(partner: Partner, fresh: Boolean, ownDevice: String, partnerDevice: String): Boolean = when (partner) {
			Partner.MISSING, Partner.MUSIC -> false
			Partner.IDLE -> true
			Partner.SAME_ITEM -> ownDevice < partnerDevice
			Partner.OTHER_ITEM -> fresh
		}

		/** Player verlassen: auch den anderen beenden? Nur wenn hier jemand bewusst zurückging, nicht beim Ausschalten. */
		fun stopsPartner(paired: Boolean, appVisible: Boolean, launching: Boolean, completed: Boolean, failed: Boolean) =
			paired && appVisible && !launching && !completed && !failed
	}
}
