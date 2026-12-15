package org.jellyfin.androidtv.tvclient

import android.app.Activity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Jellyfin-TV-Client, GitHub-Variante: kein In-App-Kauf. Unterstützen geht hier über den PayPal-Knopf im Repo.
 * Gleiche Schnittstelle wie in der Amazon-Variante.
 */
object Support {
	data class Product(val sku: String, val title: String, val price: String, val subscription: Boolean)

	val products: StateFlow<List<Product>> = MutableStateFlow(emptyList())
	val supporter: StateFlow<Boolean> = MutableStateFlow(false)
	val thanked: StateFlow<Boolean> = MutableStateFlow(false)

	fun onResume(activity: Activity) = Unit
	fun buy(sku: String) = Unit
	fun restore() = Unit
	fun manage(activity: Activity) = Unit
}
