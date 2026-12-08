package com.gopinath.medreminder.billing

import android.app.Activity
import android.content.Context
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
import com.android.billingclient.api.acknowledgePurchase
import com.android.billingclient.api.queryProductDetails
import com.android.billingclient.api.queryPurchasesAsync
import com.google.firebase.remoteconfig.FirebaseRemoteConfig
import com.gopinath.medreminder.BuildConfig
import com.gopinath.medreminder.data.prefs.SettingsRepository
import com.gopinath.medreminder.sync.FirebaseGateway
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.tasks.await
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume

data class PremiumOffer(val title: String, val price: String, val period: String, val offerToken: String, val badge: String?)

data class PaywallState(
    val loading: Boolean = true,
    val offers: List<PremiumOffer> = emptyList(),
    val message: String? = null,
    val headline: String = "MedReminder Premium",
)

/**
 * Google Play Billing for the Premium subscription. Prices come from Play (set in Play Console),
 * and which base plans / labels to show comes from Firebase Remote Config, so pricing and
 * presentation can change without an app update.
 */
@Singleton
class BillingManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settings: SettingsRepository,
    private val firebase: FirebaseGateway,
) : PurchasesUpdatedListener {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow(PaywallState())
    val state: StateFlow<PaywallState> = _state
    private var productDetails: ProductDetails? = null

    private val client: BillingClient = BillingClient.newBuilder(context)
        .setListener(this)
        .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
        .enableAutoServiceReconnection()
        .build()

    private suspend fun connect(): Boolean {
        if (client.isReady) return true
        return suspendCancellableCoroutine { cont ->
            client.startConnection(object : BillingClientStateListener {
                override fun onBillingSetupFinished(result: BillingResult) { if (cont.isActive) cont.resume(result.responseCode == BillingClient.BillingResponseCode.OK) }
                override fun onBillingServiceDisconnected() { if (cont.isActive) cont.resume(false) }
            })
        }
    }

    /** Restores an existing subscription (reinstall / new device). */
    fun refreshEntitlement() = scope.launch {
        if (!connect()) return@launch
        val res = client.queryPurchasesAsync(QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.SUBS).build())
        val active = res.purchasesList.any { it.purchaseState == Purchase.PurchaseState.PURCHASED && BuildConfig.PREMIUM_PRODUCT_ID in it.products }
        res.purchasesList.forEach { acknowledge(it) }
        settings.setPremiumEntitled(active)
    }

    fun loadOffers() = scope.launch {
        _state.value = PaywallState(loading = true)
        val remote = remoteLabels()
        if (!connect()) {
            _state.value = PaywallState(loading = false, message = "Google Play isn't available right now. Try again later.", headline = remote.first); return@launch
        }
        val params = QueryProductDetailsParams.newBuilder().setProductList(
            listOf(QueryProductDetailsParams.Product.newBuilder().setProductId(BuildConfig.PREMIUM_PRODUCT_ID).setProductType(BillingClient.ProductType.SUBS).build()),
        ).build()
        val result = client.queryProductDetails(params)
        val details = result.productDetailsList?.firstOrNull()
        productDetails = details
        if (details == null) {
            _state.value = PaywallState(loading = false, message = "Premium isn't available for this install yet. Builds from Google Play can subscribe.", headline = remote.first); return@launch
        }
        val hidden = remote.second
        val offers = details.subscriptionOfferDetails.orEmpty().filter { it.basePlanId !in hidden }.map { o ->
            val phase = o.pricingPhases.pricingPhaseList.last()
            PremiumOffer(
                title = if (phase.billingPeriod.endsWith("Y")) "Yearly" else "Monthly",
                price = phase.formattedPrice,
                period = if (phase.billingPeriod.endsWith("Y")) "per year" else "per month",
                offerToken = o.offerToken,
                badge = o.offerTags.firstOrNull(),
            )
        }
        _state.value = PaywallState(loading = false, offers = offers, headline = remote.first)
    }

    fun launch(activity: Activity, offer: PremiumOffer) {
        val details = productDetails ?: return
        val params = BillingFlowParams.newBuilder().setProductDetailsParamsList(
            listOf(BillingFlowParams.ProductDetailsParams.newBuilder().setProductDetails(details).setOfferToken(offer.offerToken).build()),
        ).build()
        client.launchBillingFlow(activity, params)
    }

    override fun onPurchasesUpdated(result: BillingResult, purchases: MutableList<Purchase>?) {
        if (result.responseCode == BillingClient.BillingResponseCode.OK && purchases != null) {
            scope.launch {
                purchases.forEach { acknowledge(it) }
                if (purchases.any { it.purchaseState == Purchase.PurchaseState.PURCHASED }) settings.setPremiumEntitled(true)
            }
        } else if (result.responseCode != BillingClient.BillingResponseCode.USER_CANCELED) {
            _state.value = _state.value.copy(message = "Purchase didn't complete: ${result.debugMessage.ifBlank { "please try again" }}")
        }
    }

    private suspend fun acknowledge(p: Purchase) {
        if (p.purchaseState == Purchase.PurchaseState.PURCHASED && !p.isAcknowledged) {
            client.acknowledgePurchase(AcknowledgePurchaseParams.newBuilder().setPurchaseToken(p.purchaseToken).build())
        }
    }

    /** headline text + base plan ids to hide, from Remote Config (defaults when unavailable). */
    private suspend fun remoteLabels(): Pair<String, Set<String>> {
        if (!firebase.isConfigured) return "MedReminder Premium" to emptySet()
        return runCatching {
            val rc = FirebaseRemoteConfig.getInstance()
            rc.setDefaultsAsync(mapOf("paywall_headline" to "MedReminder Premium", "paywall_hidden_base_plans" to "")).await()
            rc.fetchAndActivate().await()
            rc.getString("paywall_headline") to rc.getString("paywall_hidden_base_plans").split(',').map { it.trim() }.filter { it.isNotEmpty() }.toSet()
        }.getOrDefault("MedReminder Premium" to emptySet())
    }
}
