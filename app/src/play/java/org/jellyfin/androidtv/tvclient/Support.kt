package org.jellyfin.androidtv.tvclient

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.core.content.edit
import com.android.billingclient.api.AcknowledgePurchaseParams
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClient.ProductType
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.ConsumeParams
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.jellyfin.androidtv.R
import timber.log.Timber
import java.lang.ref.WeakReference
import java.util.concurrent.TimeUnit

/**
 * Jellyfin-TV-Client, Google-Play-Variante: „Entwicklung unterstützen“ über Google Play Billing.
 * Ein Kauf schaltet nichts frei, er ist nur ein Dank (Herz bzw. Abzeichen „Unterstützer“).
 */
object Support {
	data class Product(val sku: String, val title: String, val price: String, val subscription: Boolean)

	private const val SUBSCRIPTION = "de.drdothouse.jellyfintv.unterstuetzer"
	private val THANKS = listOf("de.drdothouse.jellyfintv.danke1", "de.drdothouse.jellyfintv.danke2", "de.drdothouse.jellyfintv.danke3")
	private const val PREFS = "tvclient_support"
	private val HINT_PAUSE = TimeUnit.DAYS.toMillis(180)
	private val THANKS_PAUSE = TimeUnit.DAYS.toMillis(365)
	private const val HINT_AFTER_OPENS = 10

	private val _products = MutableStateFlow<List<Product>>(emptyList())
	val products = _products.asStateFlow()

	private val _supporter = MutableStateFlow(false)
	val supporter = _supporter.asStateFlow()

	private val _thanked = MutableStateFlow(false)
	val thanked = _thanked.asStateFlow()

	private val details = mutableMapOf<String, ProductDetails>()
	private var client: BillingClient? = null
	private var activity: WeakReference<Activity>? = null
	private lateinit var appContext: Context

	private fun prefs() = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

	/** Beim Öffnen der Startseite: Google Play anbinden, Käufe abgleichen, selten einen Hinweis zeigen. */
	fun onResume(activity: Activity) {
		this.activity = WeakReference(activity)
		appContext = activity.applicationContext
		_thanked.value = prefs().getLong("last_purchase", 0) > 0
		val billing = client ?: BillingClient.newBuilder(appContext)
			.setListener { result, purchases -> if (result.ok) purchases?.forEach { handle(it, fresh = true) } }
			.enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
			.enableAutoServiceReconnection()
			.build()
			.also { client = it }
		if (billing.isReady) restore()
		else runCatching {
			billing.startConnection(object : BillingClientStateListener {
				override fun onBillingSetupFinished(result: BillingResult) {
					if (!result.ok) return
					loadProducts()
					restore()
				}

				override fun onBillingServiceDisconnected() = Unit
			})
		}.onFailure { Timber.w(it, "Google Play Billing nicht verfügbar") }
		maybeShowHint(activity)
	}

	fun buy(sku: String) {
		val product = details[sku] ?: return
		val offer = product.subscriptionOfferDetails?.firstOrNull()?.offerToken
		val params = BillingFlowParams.ProductDetailsParams.newBuilder().setProductDetails(product)
			.apply { if (offer != null) setOfferToken(offer) }
			.build()
		activity?.get()?.let { client?.launchBillingFlow(it, BillingFlowParams.newBuilder().setProductDetailsParamsList(listOf(params)).build()) }
	}

	/** Käufe wiederherstellen: aktive Abos und offene Einmalkäufe bei Google Play abfragen. */
	fun restore() {
		val billing = client ?: return
		billing.queryPurchasesAsync(QueryPurchasesParams.newBuilder().setProductType(ProductType.SUBS).build()) { result, purchases ->
			if (result.ok) _supporter.value = purchases.any { it.purchaseState == Purchase.PurchaseState.PURCHASED }
			purchases.forEach { handle(it, fresh = false) }
		}
		billing.queryPurchasesAsync(QueryPurchasesParams.newBuilder().setProductType(ProductType.INAPP).build()) { _, purchases ->
			purchases.forEach { handle(it, fresh = false) }
		}
	}

	/** Abos verwalten: Abo-Seite von Google Play öffnen. */
	fun manage(activity: Activity) {
		val uri = Uri.parse("https://play.google.com/store/account/subscriptions?sku=$SUBSCRIPTION&package=${activity.packageName}")
		runCatching { activity.startActivity(Intent(Intent.ACTION_VIEW, uri)) }
			.onFailure { Toast.makeText(activity, R.string.tvclient_support_manage_play, Toast.LENGTH_LONG).show() }
	}

	private fun loadProducts() {
		query(THANKS, ProductType.INAPP)
		query(listOf(SUBSCRIPTION), ProductType.SUBS)
	}

	private fun query(ids: List<String>, type: String) {
		val products = ids.map { QueryProductDetailsParams.Product.newBuilder().setProductId(it).setProductType(type).build() }
		client?.queryProductDetailsAsync(QueryProductDetailsParams.newBuilder().setProductList(products).build()) { result, response ->
			if (!result.ok) return@queryProductDetailsAsync
			response.productDetailsList.forEach { details[it.productId] = it }
			_products.value = details.values.mapNotNull { it.toProduct() }.sortedWith(compareBy({ it.subscription }, { it.sku }))
		}
	}

	private fun ProductDetails.toProduct(): Product? {
		val subscription = productType == ProductType.SUBS
		val price = if (subscription) subscriptionOfferDetails?.firstOrNull()?.pricingPhases?.pricingPhaseList?.lastOrNull()?.formattedPrice
		else oneTimePurchaseOfferDetails?.formattedPrice
		return price?.let { Product(productId, name, it, subscription) }
	}

	private fun handle(purchase: Purchase, fresh: Boolean) {
		if (purchase.purchaseState != Purchase.PurchaseState.PURCHASED) return
		val billing = client ?: return
		if (SUBSCRIPTION in purchase.products) {
			_supporter.value = true
			// Bestätigen, sonst erstattet Google den Kauf nach drei Tagen
			if (!purchase.isAcknowledged) billing.acknowledgePurchase(AcknowledgePurchaseParams.newBuilder().setPurchaseToken(purchase.purchaseToken).build()) {}
		} else {
			prefs().edit { putLong("last_purchase", maxOf(prefs().getLong("last_purchase", 0), purchase.purchaseTime)) }
			_thanked.value = true
			// Verbrauchen, damit der Dank erneut kaufbar ist
			billing.consumeAsync(ConsumeParams.newBuilder().setPurchaseToken(purchase.purchaseToken).build()) { _, _ -> }
		}
		if (fresh) Toast.makeText(appContext, R.string.tvclient_support_thanks, Toast.LENGTH_LONG).show()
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

	private val BillingResult.ok get() = responseCode == BillingClient.BillingResponseCode.OK
}
