package com.omadometer.app.data.subscription

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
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
import com.omadometer.app.R
import com.omadometer.app.data.preferences.SettingsRepository
import com.omadometer.app.data.remote.CloudProxyFoodAiClient
import com.omadometer.app.data.remote.FoodAiClient
import com.omadometer.app.domain.model.AiAccessMode
import com.omadometer.app.domain.model.AiProvider
import com.omadometer.app.domain.model.ApiKeyValidationStatus
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume

class PlayBillingSubscriptionManager(
    private val application: Application,
    private val settingsRepository: SettingsRepository,
    private val foodAiClient: FoodAiClient
) : SubscriptionManager {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val refreshMutex = Mutex()

    private val _uiState = MutableStateFlow(SubscriptionUiState(isSupported = true))
    override val uiState: StateFlow<SubscriptionUiState> = _uiState.asStateFlow()

    @Volatile
    private var cachedProductDetails: ProductDetails? = null

    @Volatile
    private var lastRefreshMs: Long = 0L

    @Volatile
    private var pendingPurchasedPlanId: String? = null

    private val purchasesUpdatedListener = PurchasesUpdatedListener { billingResult, purchases ->
        handlePurchasesUpdate(billingResult, purchases)
    }

    private val billingClient: BillingClient = BillingClient.newBuilder(application)
        .setListener(purchasesUpdatedListener)
        .enablePendingPurchases(
            PendingPurchasesParams.newBuilder()
                .enableOneTimeProducts()
                .build()
        )
        .enableAutoServiceReconnection()
        .build()

    override fun refreshOnForeground() {
        val now = System.currentTimeMillis()
        if (now - lastRefreshMs < FOREGROUND_REFRESH_THROTTLE_MS) return
        refreshAll(isUserRestore = false)
    }

    override fun refreshAll(isUserRestore: Boolean) {
        scope.launch {
            refreshMutex.withLock {
                _uiState.update { it.copy(isLoading = true, errorMessage = null) }
                try {
                    val connected = ensureConnected()
                    if (!connected) {
                        val ctx = settingsRepository.currentLocalizedContext()
                        _uiState.update {
                            it.copy(
                                isLoading = false,
                                errorMessage = if (isUserRestore) {
                                    ctx.getString(R.string.play_sub_error_billing_unavailable)
                                } else {
                                    null
                                }
                            )
                        }
                        return@withLock
                    }

                    lastRefreshMs = System.currentTimeMillis()
                    val offers = loadProductOffersLocked()
                    syncPurchasesLocked(
                        isUserRestore = isUserRestore,
                        isNewPurchase = false,
                        availableOffers = offers
                    )
                } catch (_: Throwable) {
                    val ctx = settingsRepository.currentLocalizedContext()
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            errorMessage = if (isUserRestore) {
                                ctx.getString(R.string.play_sub_error_generic)
                            } else {
                                null
                            }
                        )
                    }
                }
            }
        }
    }

    override fun launchPurchase(activity: Activity, offerToken: String) {
        scope.launch {
            _uiState.update { it.copy(isPurchasing = true, errorMessage = null, statusMessage = null) }
            val connected = ensureConnected()
            if (!connected) {
                val ctx = settingsRepository.currentLocalizedContext()
                _uiState.update {
                    it.copy(
                        isPurchasing = false,
                        errorMessage = ctx.getString(R.string.play_sub_error_billing_unavailable)
                    )
                }
                return@launch
            }

            val details = cachedProductDetails ?: run {
                loadProductOffersLocked()
                cachedProductDetails
            }
            if (details == null) {
                val ctx = settingsRepository.currentLocalizedContext()
                _uiState.update {
                    it.copy(
                        isPurchasing = false,
                        errorMessage = ctx.getString(R.string.play_sub_plans_unavailable)
                    )
                }
                return@launch
            }

            val chosenOffer = _uiState.value.offers.firstOrNull { it.offerToken == offerToken }
            pendingPurchasedPlanId = chosenOffer?.basePlanId

            val productDetailsParams = BillingFlowParams.ProductDetailsParams.newBuilder()
                .setProductDetails(details)
                .setOfferToken(offerToken)
                .build()
            val flowParams = BillingFlowParams.newBuilder()
                .setProductDetailsParamsList(listOf(productDetailsParams))
                .build()

            val result = withContext(Dispatchers.Main) {
                billingClient.launchBillingFlow(activity, flowParams)
            }
            if (result.responseCode != BillingClient.BillingResponseCode.OK) {
                if (result.responseCode == BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED) {
                    _uiState.update { it.copy(isPurchasing = false) }
                    refreshAll(isUserRestore = true)
                } else {
                    val ctx = settingsRepository.currentLocalizedContext()
                    _uiState.update {
                        it.copy(
                            isPurchasing = false,
                            errorMessage = if (result.responseCode == BillingClient.BillingResponseCode.USER_CANCELED) {
                                null
                            } else {
                                ctx.getString(R.string.play_sub_error_generic)
                            }
                        )
                    }
                }
            }
        }
    }

    override fun openManageSubscriptions(context: Context) {
        val intent = Intent(
            Intent.ACTION_VIEW,
            Uri.parse(SubscriptionConstants.MANAGE_SUBSCRIPTIONS_URL)
        ).apply {
            if (context !is Activity) {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
        runCatching { context.startActivity(intent) }
    }

    override fun clearMessages() {
        _uiState.update { it.copy(errorMessage = null, statusMessage = null) }
    }

    private fun handlePurchasesUpdate(
        billingResult: BillingResult,
        purchases: List<Purchase>?
    ) {
        val ctx = settingsRepository.currentLocalizedContext()
        when (billingResult.responseCode) {
            BillingClient.BillingResponseCode.OK -> {
                scope.launch {
                    refreshMutex.withLock {
                        val subPurchases = purchases.orEmpty().filter {
                            it.products.contains(SubscriptionConstants.PRODUCT_ID)
                        }
                        if (subPurchases.isNotEmpty()) {
                            processMatchedPurchasesLocked(
                                subPurchases = subPurchases,
                                isUserRestore = false,
                                isNewPurchase = true,
                                availableOffers = _uiState.value.offers
                            )
                        } else {
                            syncPurchasesLocked(
                                isUserRestore = false,
                                isNewPurchase = true,
                                availableOffers = _uiState.value.offers
                            )
                        }
                        _uiState.update { it.copy(isPurchasing = false) }
                    }
                }
            }
            BillingClient.BillingResponseCode.USER_CANCELED -> {
                _uiState.update { it.copy(isPurchasing = false) }
            }
            BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED -> {
                _uiState.update { it.copy(isPurchasing = false) }
                refreshAll(isUserRestore = true)
            }
            else -> {
                _uiState.update {
                    it.copy(
                        isPurchasing = false,
                        errorMessage = ctx.getString(R.string.play_sub_error_generic)
                    )
                }
            }
        }
    }

    private suspend fun ensureConnected(): Boolean {
        if (billingClient.isReady) return true
        return suspendCancellableCoroutine { continuation ->
            val resumed = AtomicBoolean(false)
            billingClient.startConnection(object : BillingClientStateListener {
                override fun onBillingSetupFinished(billingResult: BillingResult) {
                    if (resumed.compareAndSet(false, true) && continuation.isActive) {
                        continuation.resume(
                            billingResult.responseCode == BillingClient.BillingResponseCode.OK
                        )
                    }
                }

                override fun onBillingServiceDisconnected() {
                    if (resumed.compareAndSet(false, true) && continuation.isActive) {
                        continuation.resume(false)
                    }
                }
            })
        }
    }

    private suspend fun loadProductOffersLocked(): List<SubscriptionPlanOffer> {
        val product = QueryProductDetailsParams.Product.newBuilder()
            .setProductId(SubscriptionConstants.PRODUCT_ID)
            .setProductType(BillingClient.ProductType.SUBS)
            .build()
        val params = QueryProductDetailsParams.newBuilder()
            .setProductList(listOf(product))
            .build()

        val result = billingClient.queryProductDetails(params)
        if (result.billingResult.responseCode != BillingClient.BillingResponseCode.OK) {
            return _uiState.value.offers
        }
        val details = result.productDetailsList
            .orEmpty()
            .firstOrNull { it.productId == SubscriptionConstants.PRODUCT_ID }
            ?: run {
                cachedProductDetails = null
                return emptyList()
            }
        cachedProductDetails = details

        val rawOffers = details.subscriptionOfferDetails.orEmpty()
        val offersByBasePlan = linkedMapOf<String, SubscriptionPlanOffer>()

        rawOffers.forEach { offerDetail ->
            val phases = offerDetail.pricingPhases.pricingPhaseList
            if (phases.isEmpty()) return@forEach

            val recurringPhase = phases.lastOrNull { it.priceAmountMicros > 0L } ?: phases.last()
            val period = resolveBillingPeriod(offerDetail.basePlanId, recurringPhase.billingPeriod)
                ?: return@forEach

            val trialPhase = phases.firstOrNull { it.priceAmountMicros == 0L }
            val trialDays = trialPhase?.let { parseIsoDurationDays(it.billingPeriod) }

            val mapped = SubscriptionPlanOffer(
                basePlanId = offerDetail.basePlanId,
                offerToken = offerDetail.offerToken,
                period = period,
                formattedPrice = recurringPhase.formattedPrice,
                billingPeriodIso = recurringPhase.billingPeriod,
                freeTrialDays = trialDays,
                freeTrialPeriodIso = trialPhase?.billingPeriod
            )

            val existing = offersByBasePlan[offerDetail.basePlanId]
            if (existing == null || (existing.freeTrialPeriodIso == null && mapped.freeTrialPeriodIso != null)) {
                offersByBasePlan[offerDetail.basePlanId] = mapped
            }
        }

        return offersByBasePlan.values.sortedBy {
            when (it.period) {
                SubscriptionBillingPeriod.MONTHLY -> 0
                SubscriptionBillingPeriod.YEARLY -> 1
            }
        }
    }

    private suspend fun syncPurchasesLocked(
        isUserRestore: Boolean,
        isNewPurchase: Boolean,
        availableOffers: List<SubscriptionPlanOffer>
    ) {
        val params = QueryPurchasesParams.newBuilder()
            .setProductType(BillingClient.ProductType.SUBS)
            .build()
        val purchasesResult = billingClient.queryPurchasesAsync(params)
        if (purchasesResult.billingResult.responseCode != BillingClient.BillingResponseCode.OK) {
            val ctx = settingsRepository.currentLocalizedContext()
            _uiState.update {
                it.copy(
                    isLoading = false,
                    offers = availableOffers,
                    errorMessage = if (isUserRestore) {
                        ctx.getString(R.string.play_sub_error_generic)
                    } else {
                        null
                    }
                )
            }
            return
        }

        val subPurchases = purchasesResult.purchasesList.filter {
            it.products.contains(SubscriptionConstants.PRODUCT_ID)
        }
        processMatchedPurchasesLocked(
            subPurchases = subPurchases,
            isUserRestore = isUserRestore,
            isNewPurchase = isNewPurchase,
            availableOffers = availableOffers
        )
    }

    private suspend fun processMatchedPurchasesLocked(
        subPurchases: List<Purchase>,
        isUserRestore: Boolean,
        isNewPurchase: Boolean,
        availableOffers: List<SubscriptionPlanOffer>
    ) {
        val ctx = settingsRepository.currentLocalizedContext()
        val activePurchase = subPurchases.firstOrNull {
            it.purchaseState == Purchase.PurchaseState.PURCHASED
        }
        val pendingPurchase = subPurchases.firstOrNull {
            it.purchaseState == Purchase.PurchaseState.PENDING
        }

        if (activePurchase != null) {
            if (!activePurchase.isAcknowledged) {
                val ackParams = AcknowledgePurchaseParams.newBuilder()
                    .setPurchaseToken(activePurchase.purchaseToken)
                    .build()
                billingClient.acknowledgePurchase(ackParams)
            }

            val currentSettings = settingsRepository.getCurrentSettings()
            val detectedPlanId = detectActivePlanId(currentSettings.builtInAi.playSubscriptionPlanId)
            settingsRepository.savePlaySubscriptionToken(
                purchaseToken = activePurchase.purchaseToken,
                planId = detectedPlanId
            )

            if (isNewPurchase ||
                isUserRestore ||
                (currentSettings.aiAccessMode != AiAccessMode.BUILT_IN && currentSettings.apiKeys.isEmpty())
            ) {
                settingsRepository.updateAiAccessMode(AiAccessMode.BUILT_IN)
            }

            settingsRepository.updateBuiltInAiStatus(
                status = ApiKeyValidationStatus.CHECKING,
                message = ctx.getString(R.string.play_sub_verifying)
            )
            val encodedToken = CloudProxyFoodAiClient.encodePlayPurchaseToken(activePurchase.purchaseToken)
            val validationResult = runCatching {
                foodAiClient.validateApiKey(encodedToken, AiProvider.BUILT_IN)
            }.getOrNull()
            if (validationResult != null) {
                settingsRepository.updateBuiltInAiStatus(
                    status = validationResult.status,
                    message = validationResult.message
                )
            }

            val statusMsg = when {
                isNewPurchase -> ctx.getString(R.string.play_sub_activated)
                isUserRestore -> ctx.getString(R.string.play_sub_restored)
                else -> null
            }

            _uiState.update {
                it.copy(
                    isLoading = false,
                    isPurchasing = false,
                    isSubscribed = true,
                    isPendingPurchase = false,
                    activePlanId = detectedPlanId,
                    autoRenewing = activePurchase.isAutoRenewing,
                    offers = availableOffers,
                    statusMessage = statusMsg
                )
            }
        } else if (pendingPurchase != null) {
            _uiState.update {
                it.copy(
                    isLoading = false,
                    isPurchasing = false,
                    isSubscribed = false,
                    isPendingPurchase = true,
                    offers = availableOffers
                )
            }
        } else {
            val currentSettings = settingsRepository.getCurrentSettings()
            if (currentSettings.builtInAi.hasPlaySubscription) {
                settingsRepository.clearPlaySubscriptionToken()
            }
            if (currentSettings.aiAccessMode == AiAccessMode.BUILT_IN && currentSettings.apiKeys.isNotEmpty()) {
                settingsRepository.updateAiAccessMode(AiAccessMode.BYOK)
            }
            _uiState.update {
                it.copy(
                    isLoading = false,
                    isPurchasing = false,
                    isSubscribed = false,
                    isPendingPurchase = false,
                    activePlanId = null,
                    autoRenewing = null,
                    offers = availableOffers,
                    statusMessage = if (isUserRestore) {
                        ctx.getString(R.string.play_sub_none_found)
                    } else {
                        null
                    }
                )
            }
        }
    }

    private fun resolveBillingPeriod(basePlanId: String, isoPeriod: String): SubscriptionBillingPeriod? {
        return when {
            basePlanId.equals(SubscriptionConstants.BASE_PLAN_MONTHLY, ignoreCase = true) ->
                SubscriptionBillingPeriod.MONTHLY
            basePlanId.equals(SubscriptionConstants.BASE_PLAN_YEARLY, ignoreCase = true) ->
                SubscriptionBillingPeriod.YEARLY
            isoPeriod == "P1M" -> SubscriptionBillingPeriod.MONTHLY
            isoPeriod == "P1Y" -> SubscriptionBillingPeriod.YEARLY
            else -> null
        }
    }

    private fun parseIsoDurationDays(iso: String): Int? {
        val match = ISO_PERIOD_REGEX.matchEntire(iso.trim().uppercase()) ?: return null
        val amount = match.groupValues[1].toIntOrNull() ?: return null
        return when (match.groupValues[2]) {
            "D" -> amount
            "W" -> amount * 7
            "M" -> amount * 30
            "Y" -> amount * 365
            else -> null
        }
    }

    private fun detectActivePlanId(existingPlanId: String?): String? {
        val pending = pendingPurchasedPlanId
        if (!pending.isNullOrBlank()) {
            pendingPurchasedPlanId = null
            return pending
        }
        if (!existingPlanId.isNullOrBlank()) return existingPlanId
        return null
    }

    companion object {
        private const val FOREGROUND_REFRESH_THROTTLE_MS = 30_000L
        private val ISO_PERIOD_REGEX = Regex("""^P(\d+)([DWMY])$""")
    }
}
