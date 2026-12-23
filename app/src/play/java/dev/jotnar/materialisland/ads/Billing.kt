package dev.jotnar.materialisland.ads

import android.app.Activity
import android.content.Context
import android.util.Log
import com.android.billingclient.api.AcknowledgePurchaseParams
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.PurchasesUpdatedListener
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Compra única «Quitar anuncios» con Google Play Billing.
 *
 * El producto se crea en Play Console → Monetizar → Productos → Productos únicos, con el ID [PRODUCT].
 * Mientras no exista, [price] queda en null y la app no ofrece la compra.
 *
 * El estado se guarda en local para no enseñar anuncios mientras Play responde, pero la respuesta de
 * Play manda: si la compra se reembolsa, los anuncios vuelven.
 */
object Billing : PurchasesUpdatedListener {
    const val PRODUCT = "remove_ads"
    private const val TAG = "Billing"
    private const val PREFS = "ads"

    private val _removed = MutableStateFlow(false)
    private val _price = MutableStateFlow<String?>(null)
    private val _pending = MutableStateFlow(false)

    /** true si el usuario compró «Quitar anuncios». */
    val removed: StateFlow<Boolean> = _removed
    /** Precio en la moneda del usuario, o null si Play aún no lo ha dado (o el producto no existe). */
    val price: StateFlow<String?> = _price
    /** Pago pendiente (por ejemplo, en efectivo en una tienda): se completa más tarde. */
    val pending: StateFlow<Boolean> = _pending

    private var client: BillingClient? = null
    private var details: ProductDetails? = null
    private lateinit var app: Context

    fun init(ctx: Context) {
        if (client != null) return
        app = ctx.applicationContext
        _removed.value = prefs().getBoolean("removed", false)
        client = BillingClient.newBuilder(app)
            .setListener(this)
            .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
            .enableAutoServiceReconnection()
            .build()
            .also { it.startConnection(connection) }
    }

    private val connection = object : BillingClientStateListener {
        override fun onBillingSetupFinished(result: BillingResult) {
            if (result.responseCode != BillingClient.BillingResponseCode.OK) {
                Log.w(TAG, "setup: ${result.debugMessage}")
                return
            }
            refresh()
            queryDetails()
        }

        override fun onBillingServiceDisconnected() = Unit // enableAutoServiceReconnection vuelve a conectar
    }

    /** Vuelve a leer las compras de Play (también sirve de «Restaurar compra»). */
    fun refresh() {
        val c = client ?: return
        c.queryPurchasesAsync(
            QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.INAPP).build(),
        ) { result, purchases ->
            if (result.responseCode == BillingClient.BillingResponseCode.OK) handle(purchases, authoritative = true)
        }
    }

    private fun queryDetails() {
        val c = client ?: return
        val product = QueryProductDetailsParams.Product.newBuilder()
            .setProductId(PRODUCT).setProductType(BillingClient.ProductType.INAPP).build()
        c.queryProductDetailsAsync(QueryProductDetailsParams.newBuilder().setProductList(listOf(product)).build()) { result, res ->
            if (result.responseCode != BillingClient.BillingResponseCode.OK) return@queryProductDetailsAsync
            details = res.productDetailsList.firstOrNull { it.productId == PRODUCT }
            _price.value = details?.oneTimePurchaseOfferDetails?.formattedPrice
        }
    }

    /** Abre la hoja de pago de Play. No hace nada si el producto aún no está disponible. */
    fun buy(activity: Activity) {
        val c = client ?: return
        val d = details ?: return
        val params = BillingFlowParams.newBuilder()
            .setProductDetailsParamsList(listOf(BillingFlowParams.ProductDetailsParams.newBuilder().setProductDetails(d).build()))
            .build()
        c.launchBillingFlow(activity, params)
    }

    override fun onPurchasesUpdated(result: BillingResult, purchases: MutableList<Purchase>?) {
        when (result.responseCode) {
            BillingClient.BillingResponseCode.OK -> handle(purchases.orEmpty(), authoritative = false)
            BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED -> refresh()
            else -> Unit // cancelado por el usuario u otro error: no cambia nada
        }
    }

    private fun handle(purchases: List<Purchase>, authoritative: Boolean) {
        val ours = purchases.filter { PRODUCT in it.products }
        val owned = ours.any { it.purchaseState == Purchase.PurchaseState.PURCHASED }
        _pending.value = ours.any { it.purchaseState == Purchase.PurchaseState.PENDING }
        // Play reembolsa la compra si no se confirma en 3 días.
        ours.filter { it.purchaseState == Purchase.PurchaseState.PURCHASED && !it.isAcknowledged }.forEach { p ->
            client?.acknowledgePurchase(AcknowledgePurchaseParams.newBuilder().setPurchaseToken(p.purchaseToken).build()) { r ->
                if (r.responseCode != BillingClient.BillingResponseCode.OK) Log.w(TAG, "acknowledge: ${r.debugMessage}")
            }
        }
        if (owned || authoritative) set(owned)
    }

    private fun set(v: Boolean) {
        _removed.value = v
        prefs().edit().putBoolean("removed", v).apply()
    }

    internal fun prefs() = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
