package org.jellyfin.androidtv.tvclient

import android.app.Activity
import android.content.Context
import android.widget.Toast
import androidx.core.content.edit
import com.amazon.device.iap.PurchasingListener
import com.amazon.device.iap.PurchasingService
import com.amazon.device.iap.model.FulfillmentResult
import com.amazon.device.iap.model.ProductDataResponse
import com.amazon.device.iap.model.ProductType
import com.amazon.device.iap.model.PurchaseResponse
import com.amazon.device.iap.model.PurchaseUpdatesResponse
import com.amazon.device.iap.model.Receipt
import com.amazon.device.iap.model.UserDataResponse
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.jellyfin.androidtv.R
import timber.log.Timber
import java.util.concurrent.TimeUnit

/**
 * Jellyfin-TV-Client, Amazon-Variante: „Entwicklung unterstützen“ über Amazons In-App-Kauf.
 * Ein Kauf schaltet nichts frei, er ist nur ein Dank (Herz bzw. Abzeichen „Unterstützer“).
 */
object Support {
	data class Product(val sku: String, val title: String, val price: String, val subscription: Boolean)

	private const val SUBSCRIPTION = "de.drdothouse.jellyfintv.unterstuetzer.monatlich"
	private val SKUS = setOf("de.drdothouse.jellyfintv.danke1", "de.drdothouse.jellyfintv.danke2", "de.drdothouse.jellyfintv.danke3", SUBSCRIPTION)
	private const val PREFS = "tvclient_support"
	private val HINT_PAUSE = TimeUnit.DAYS.toMillis(180)
	private val THANKS_PAUSE = TimeUnit.DAYS.toMillis(365)
	private const val HINT_AFTER_OPENS = 10

	private val _products = MutableStateFlow<List<Product>>(emptyList())
	/** Angebotene Produkte mit Preis aus dem Appstore; leer, solange Amazon nichts liefert. */
	val products = _products.asStateFlow()

	private val _supporter = MutableStateFlow(false)
	/** Aktives Abo „Unterstützer“. */
	val supporter = _supporter.asStateFlow()

	private val _thanked = MutableStateFlow(false)
	/** Irgendwann etwas gekauft (für das Herz in den Schnelleinstellungen). */
	val thanked = _thanked.asStateFlow()

	private var registered = false
	private lateinit var appContext: Context

	private fun prefs() = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

	/** Beim Öffnen der Startseite: Amazon anbinden, Käufe abgleichen, selten einen Hinweis zeigen. */
	fun onResume(activity: Activity) {
		appContext = activity.applicationContext
		_thanked.value = prefs().getLong("last_purchase", 0) > 0
		if (!registered) {
			registered = true
			runCatching {
				PurchasingService.registerListener(appContext, listener)
				PurchasingService.getUserData()
				PurchasingService.getProductData(SKUS)
				PurchasingService.getPurchaseUpdates(false)
			}.onFailure { Timber.w(it, "Amazon-Kauf nicht verfügbar") }
		}
		maybeShowHint(activity)
	}

	fun buy(sku: String) {
		runCatching { PurchasingService.purchase(sku) }.onFailure { Timber.w(it, "Kauf nicht gestartet") }
	}

	/** Abos verwalten: Amazon bietet keinen direkten Sprung, daher der Weg als Hinweis. */
	fun manage(activity: Activity) {
		android.app.AlertDialog.Builder(activity)
			.setTitle(R.string.tvclient_support_manage)
			.setMessage(R.string.tvclient_support_manage_text)
			.setPositiveButton(R.string.lbl_ok, null)
			.show()
	}

	/** Käufe wiederherstellen: alle Belege neu von Amazon holen. */
	fun restore() {
		_supporter.value = false
		runCatching { PurchasingService.getPurchaseUpdates(true) }
	}

	private fun maybeShowHint(activity: Activity) {
		val prefs = prefs()
		val opens = prefs.getInt("opens", 0) + 1
		prefs.edit { putInt("opens", opens) }
		val now = System.currentTimeMillis()
		val quiet = _supporter.value || _products.value.isEmpty() || opens < HINT_AFTER_OPENS ||
			now - prefs.getLong("last_hint", 0) < HINT_PAUSE || now - prefs.getLong("last_purchase", 0) < THANKS_PAUSE
		if (quiet) return
		prefs.edit { putLong("last_hint", now) }
		Toast.makeText(activity, R.string.tvclient_support_hint, Toast.LENGTH_LONG).show()
	}

	private fun handle(receipt: Receipt) {
		when (receipt.productType) {
			ProductType.SUBSCRIPTION -> _supporter.value = !receipt.isCanceled || _supporter.value
			else -> if (!receipt.isCanceled) {
				prefs().edit { putLong("last_purchase", maxOf(prefs().getLong("last_purchase", 0), receipt.purchaseDate?.time ?: System.currentTimeMillis())) }
				_thanked.value = true
			}
		}
		// Belege bestätigen, sonst liefert Amazon sie immer wieder
		runCatching { PurchasingService.notifyFulfillment(receipt.receiptId, FulfillmentResult.FULFILLED) }
	}

	private val listener = object : PurchasingListener {
		override fun onUserDataResponse(response: UserDataResponse) = Unit

		override fun onProductDataResponse(response: ProductDataResponse) {
			if (response.requestStatus != ProductDataResponse.RequestStatus.SUCCESSFUL) return
			_products.value = response.productData.values
				.map { Product(it.sku, it.title, it.price, it.productType == ProductType.SUBSCRIPTION) }
				.sortedWith(compareBy({ it.subscription }, { it.sku }))
		}

		override fun onPurchaseResponse(response: PurchaseResponse) {
			when (response.requestStatus) {
				PurchaseResponse.RequestStatus.SUCCESSFUL -> {
					handle(response.receipt)
					Toast.makeText(appContext, R.string.tvclient_support_thanks, Toast.LENGTH_LONG).show()
				}
				PurchaseResponse.RequestStatus.ALREADY_PURCHASED -> _supporter.value = true
				else -> Unit
			}
		}

		override fun onPurchaseUpdatesResponse(response: PurchaseUpdatesResponse) {
			if (response.requestStatus != PurchaseUpdatesResponse.RequestStatus.SUCCESSFUL) return
			response.receipts.forEach(::handle)
			if (response.hasMore()) PurchasingService.getPurchaseUpdates(false)
		}
	}
}
