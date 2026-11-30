package com.snigtus.dost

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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

internal data class PremiumBillingState(
    val products: List<ProductDetails> = emptyList(),
    val isLoading: Boolean = true,
    val isBusy: Boolean = false,
    val isPremium: Boolean = false,
    val isCipher: Boolean = false,
    val message: String? = null
)

internal data class PremiumEntitlement(
    val isActive: Boolean,
    val isLifetime: Boolean,
    val expiresAtEpochSeconds: Long?
)

internal class PremiumBillingManager(
    context: Context,
    private val authRepository: FirebaseAuthRepository,
    private val onEntitlementChanged: (Boolean) -> Unit
) : PurchasesUpdatedListener {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mutableState = MutableStateFlow(PremiumBillingState())
    val state: StateFlow<PremiumBillingState> = mutableState.asStateFlow()

    private val billingClient = BillingClient.newBuilder(appContext)
        .setListener(this)
        .enablePendingPurchases(
            PendingPurchasesParams.newBuilder()
                .enableOneTimeProducts()
                .build()
        )
        .enableAutoServiceReconnection()
        .build()

    fun start() {
        scope.launch {
            try {
                val active = authRepository.hasPremiumEntitlement()
                val cipherActive = authRepository.hasPlanEntitlement(CIPHER_PRODUCT_ID)
                mutableState.value = mutableState.value.copy(isPremium = active, isCipher = cipherActive)
                onEntitlementChanged(active)
                connect()
                val products = queryProducts(authRepository.hasAdultEligibility())
                mutableState.value = mutableState.value.copy(
                    products = products,
                    isLoading = false,
                    isPremium = active,
                    isCipher = cipherActive,
                    message = if (products.isEmpty()) "Paid plans are not available right now." else null
                )
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                mutableState.value = mutableState.value.copy(
                    isLoading = false,
                    message = error.message ?: "Could not connect to Google Play."
                )
            }
        }
    }

    fun purchase(activity: Activity, productId: String, selectedOfferToken: String? = null) {
        if (!BuildConfig.DOST_PREMIUM_ENABLED) {
            mutableState.value = mutableState.value.copy(message = "Explore Plus purchases are not available yet.")
            return
        }
        val product = mutableState.value.products.firstOrNull { it.productId == productId }
        if (product == null) {
            mutableState.value = mutableState.value.copy(message = "This Explore Plus plan is unavailable.")
            return
        }
        val uid = authRepository.currentAccount?.uid
        if (uid.isNullOrBlank()) {
            mutableState.value = mutableState.value.copy(message = "Sign in before purchasing Explore Plus.")
            return
        }
        val offerToken = if (product.productType == BillingClient.ProductType.SUBS) {
            selectedOfferToken
                ?: product.subscriptionOfferDetails?.firstOrNull()?.offerToken
        } else {
            null
        }
        if (product.productType == BillingClient.ProductType.SUBS && offerToken.isNullOrBlank()) {
            mutableState.value = mutableState.value.copy(message = "This subscription offer is unavailable.")
            return
        }
        scope.launch {
            try {
                val oldShieldPurchase = if (productId in SHIELD_PRODUCT_IDS) {
                    queryPurchases(BillingClient.ProductType.SUBS).firstOrNull { purchase ->
                        purchase.purchaseState == Purchase.PurchaseState.PURCHASED
                            && purchase.products.any { it in SHIELD_PRODUCT_IDS && it != productId }
                    }
                } else {
                    null
                }
                val productParams = BillingFlowParams.ProductDetailsParams.newBuilder()
                    .setProductDetails(product)
                    .apply {
                        offerToken?.let(::setOfferToken)
                        oldShieldPurchase?.let { oldPurchase ->
                            val oldProductId = oldPurchase.products.first {
                                it in SHIELD_PRODUCT_IDS && it != productId
                            }
                            setSubscriptionProductReplacementParams(
                                BillingFlowParams.ProductDetailsParams.SubscriptionProductReplacementParams.newBuilder()
                                    .setOldProductId(oldProductId)
                                    .setReplacementMode(
                                        if (productId == SHIELD_BUSINESS_PRODUCT_ID) {
                                            BillingFlowParams.ProductDetailsParams.SubscriptionProductReplacementParams.ReplacementMode.CHARGE_PRORATED_PRICE
                                        } else {
                                            BillingFlowParams.ProductDetailsParams.SubscriptionProductReplacementParams.ReplacementMode.DEFERRED
                                        }
                                    )
                                    .build()
                            )
                        }
                    }
                    .build()
                val params = BillingFlowParams.newBuilder()
                    .setProductDetailsParamsList(listOf(productParams))
                    .setObfuscatedAccountId(obfuscatedAccountId(uid))
                    .apply {
                        oldShieldPurchase?.let { oldPurchase ->
                            setSubscriptionUpdateParams(
                                BillingFlowParams.SubscriptionUpdateParams.newBuilder()
                                    .setOldPurchaseToken(oldPurchase.purchaseToken)
                                    .build()
                            )
                        }
                    }
                    .build()
                val result = billingClient.launchBillingFlow(activity, params)
                if (result.responseCode != BillingClient.BillingResponseCode.OK) {
                    mutableState.value = mutableState.value.copy(
                        message = result.debugMessage.ifBlank { "Google Play could not start the purchase." }
                    )
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                mutableState.value = mutableState.value.copy(
                    message = error.message ?: "Google Play could not start the purchase."
                )
            }
        }
    }

    fun restorePurchases() {
        scope.launch {
            mutableState.value = mutableState.value.copy(isBusy = true, message = null)
            try {
                val purchases = queryPurchases(BillingClient.ProductType.SUBS) +
                    queryPurchases(BillingClient.ProductType.INAPP)
                if (purchases.isEmpty()) {
                    mutableState.value = mutableState.value.copy(
                        isBusy = false,
                        message = "No Explore Plus purchases were found for this Google Play account."
                    )
                } else {
                    verifyAndAcknowledge(purchases.distinctBy { it.purchaseToken })
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                mutableState.value = mutableState.value.copy(
                    isBusy = false,
                    message = error.message ?: "Could not restore purchases."
                )
            }
        }
    }

    fun close() {
        scope.cancel()
        billingClient.endConnection()
    }

    override fun onPurchasesUpdated(result: BillingResult, purchases: MutableList<Purchase>?) {
        when (result.responseCode) {
            BillingClient.BillingResponseCode.OK -> {
                val verifiedPurchases = purchases.orEmpty()
                if (verifiedPurchases.isEmpty()) {
                    mutableState.value = mutableState.value.copy(message = "Google Play returned no purchase.")
                } else {
                    scope.launch {
                        try {
                            verifyAndAcknowledge(verifiedPurchases)
                        } catch (error: CancellationException) {
                            throw error
                        } catch (error: Exception) {
                            mutableState.value = mutableState.value.copy(
                                isBusy = false,
                                message = error.message ?: "Purchase verification failed. Try Restore purchases."
                            )
                        }
                    }
                }
            }
            BillingClient.BillingResponseCode.USER_CANCELED -> Unit
            else -> mutableState.value = mutableState.value.copy(
                message = result.debugMessage.ifBlank { "Google Play could not complete the purchase." }
            )
        }
    }

    private suspend fun connect() {
        if (billingClient.isReady) return
        suspendCancellableCoroutine<Unit> { continuation ->
            billingClient.startConnection(object : BillingClientStateListener {
                override fun onBillingSetupFinished(result: BillingResult) {
                    if (!continuation.isActive) return
                    if (result.responseCode == BillingClient.BillingResponseCode.OK) {
                        continuation.resume(Unit)
                    } else {
                        continuation.resumeWithException(
                            IOException(result.debugMessage.ifBlank { "Google Play Billing is unavailable." })
                        )
                    }
                }

                override fun onBillingServiceDisconnected() {
                    if (continuation.isActive) {
                        continuation.resumeWithException(IOException("Google Play disconnected. Try again."))
                    }
                }
            })
            continuation.invokeOnCancellation {
                if (billingClient.isReady) billingClient.endConnection()
            }
        }
    }

    private suspend fun queryProducts(adultEligible: Boolean): List<ProductDetails> =
        suspendCancellableCoroutine { continuation ->
            val products = listOf(
                BillingClient.ProductType.SUBS to EXPLORE_PLUS_PRODUCT_ID,
                BillingClient.ProductType.INAPP to EXPLORE_PLUS_LIFETIME_PRODUCT_ID,
                BillingClient.ProductType.SUBS to CIPHER_PRODUCT_ID,
                BillingClient.ProductType.SUBS to SHIELD_TEAM_PRODUCT_ID,
                BillingClient.ProductType.SUBS to SHIELD_BUSINESS_PRODUCT_ID,
                BillingClient.ProductType.SUBS to PLUS_BUNDLE_PRODUCT_ID
            ).map { (type, id) ->
                QueryProductDetailsParams.Product.newBuilder()
                    .setProductId(id)
                    .setProductType(type)
                    .build()
            }
            val params = QueryProductDetailsParams.newBuilder()
                .setProductList(products)
                .build()
            billingClient.queryProductDetailsAsync(params) { result, detailsResult ->
                if (!continuation.isActive) return@queryProductDetailsAsync
                if (result.responseCode == BillingClient.BillingResponseCode.OK) {
                    continuation.resume(detailsResult.productDetailsList.filter { product ->
                        adultEligible || product.productId !in ADULT_ONLY_PRODUCT_IDS
                    })
                } else {
                    continuation.resumeWithException(
                        IOException(result.debugMessage.ifBlank { "Could not load Explore Plus plans." })
                    )
                }
            }
        }

    private suspend fun queryPurchases(productType: String): List<Purchase> =
        suspendCancellableCoroutine { continuation ->
            val params = QueryPurchasesParams.newBuilder()
                .setProductType(productType)
                .build()
            billingClient.queryPurchasesAsync(params) { result, purchases ->
                if (!continuation.isActive) return@queryPurchasesAsync
                if (result.responseCode == BillingClient.BillingResponseCode.OK) {
                    continuation.resume(purchases)
                } else {
                    continuation.resumeWithException(
                        IOException(result.debugMessage.ifBlank { "Could not query Google Play purchases." })
                    )
                }
            }
        }

    private suspend fun verifyAndAcknowledge(purchases: List<Purchase>) {
        mutableState.value = mutableState.value.copy(isBusy = true, message = null)
        val uid = authRepository.currentAccount?.uid
            ?: throw IOException("Sign in again to restore Explore Plus.")
        var verified = false
        val verifiedProducts = mutableSetOf<String>()
        purchases.forEach { purchase ->
            when (purchase.purchaseState) {
                Purchase.PurchaseState.PENDING -> {
                    mutableState.value = mutableState.value.copy(
                        isBusy = false,
                        message = "Payment is pending. Explore Plus starts after Google confirms payment."
                    )
                }
                Purchase.PurchaseState.PURCHASED -> {
                    val productId = purchase.products.firstOrNull { it in PREMIUM_PRODUCT_IDS }
                        ?: throw IOException("Google Play returned an unrecognized Explore Plus product.")
                    verifyPurchase(uid, productId, purchase.purchaseToken)
                    if (!purchase.isAcknowledged) acknowledge(purchase.purchaseToken)
                    verifiedProducts += productId
                    verified = true
                }
                else -> Unit
            }
        }
        if (!verified) return
        val active = authRepository.hasPremiumEntitlement(forceRefresh = true)
        val cipherActive = authRepository.hasPlanEntitlement(CIPHER_PRODUCT_ID, forceRefresh = true)
        val planActive = verifiedProducts.any { authRepository.hasPlanEntitlement(it, forceRefresh = true) }
        if (!planActive) throw IOException("The verified plan entitlement was not returned by Firebase.")
        mutableState.value = mutableState.value.copy(
            isBusy = false,
            isPremium = active,
            isCipher = cipherActive,
            message = null
        )
        onEntitlementChanged(active)
    }

    private suspend fun verifyPurchase(uid: String, productId: String, purchaseToken: String) {
        val idToken = authRepository.currentIdToken()
        withContext(Dispatchers.IO) {
            val connection = (URL("$PREMIUM_API_ROOT/premium_verify.php").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 10_000
                readTimeout = 20_000
                instanceFollowRedirects = false
                doOutput = true
                setRequestProperty("Accept", "application/json")
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                setRequestProperty("Authorization", "Bearer $idToken")
            }
            try {
                val body = JSONObject()
                    .put("uid", uid)
                    .put("product_id", productId)
                    .put("purchase_token", purchaseToken)
                connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
                val status = connection.responseCode
                val response = (if (status in 200..299) connection.inputStream else connection.errorStream)
                    ?.bufferedReader(Charsets.UTF_8)
                    ?.use { it.readText().take(MAX_RESPONSE_CHARS) }
                    .orEmpty()
                val json = try {
                    JSONObject(response)
                } catch (error: Exception) {
                    throw IOException("Premium verification returned an invalid response.", error)
                }
                if (status !in 200..299 || json.optBoolean("premium") != true) {
                    throw IOException(json.optString("error").ifBlank {
                        "Premium purchase could not be verified (HTTP $status)."
                    })
                }
            } finally {
                connection.disconnect()
            }
        }
    }

    private suspend fun acknowledge(purchaseToken: String) {
        suspendCancellableCoroutine<Unit> { continuation ->
            val params = AcknowledgePurchaseParams.newBuilder()
                .setPurchaseToken(purchaseToken)
                .build()
            billingClient.acknowledgePurchase(params) { result ->
                if (!continuation.isActive) return@acknowledgePurchase
                if (result.responseCode == BillingClient.BillingResponseCode.OK) {
                    continuation.resume(Unit)
                } else {
                    continuation.resumeWithException(
                        IOException(result.debugMessage.ifBlank { "Google Play could not acknowledge the purchase." })
                    )
                }
            }
        }
    }

    private fun obfuscatedAccountId(uid: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest("dost-premium-v1\n$uid".toByteArray(Charsets.UTF_8))
            .joinToString("") { byte -> "%02x".format(byte) }

    private companion object {
        const val EXPLORE_PLUS_PRODUCT_ID = "dost_explore_plus"
        const val EXPLORE_PLUS_LIFETIME_PRODUCT_ID = "dost_explore_plus_lifetime"
        const val CIPHER_PRODUCT_ID = "dost_cipher"
        const val SHIELD_TEAM_PRODUCT_ID = "dost_shield_team"
        const val SHIELD_BUSINESS_PRODUCT_ID = "dost_shield_business"
        const val PLUS_BUNDLE_PRODUCT_ID = "dost_plus"
        val SHIELD_PRODUCT_IDS = setOf(SHIELD_TEAM_PRODUCT_ID, SHIELD_BUSINESS_PRODUCT_ID)
        val ADULT_ONLY_PRODUCT_IDS = setOf(
            EXPLORE_PLUS_PRODUCT_ID,
            EXPLORE_PLUS_LIFETIME_PRODUCT_ID,
            PLUS_BUNDLE_PRODUCT_ID,
            SHIELD_TEAM_PRODUCT_ID,
            SHIELD_BUSINESS_PRODUCT_ID
        )
        val PREMIUM_PRODUCT_IDS = setOf(
            EXPLORE_PLUS_PRODUCT_ID,
            EXPLORE_PLUS_LIFETIME_PRODUCT_ID,
            CIPHER_PRODUCT_ID,
            SHIELD_TEAM_PRODUCT_ID,
            SHIELD_BUSINESS_PRODUCT_ID,
            PLUS_BUNDLE_PRODUCT_ID
        )
        const val PREMIUM_API_ROOT = "https://bisque-bear-900175.hostingersite.com/api"
        const val MAX_RESPONSE_CHARS = 32_768
    }
}
