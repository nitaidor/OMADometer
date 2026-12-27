package com.omadometer.app.data.subscription

import android.app.Activity
import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object SubscriptionConstants {
    const val PRODUCT_ID = "omadometer_ai"
    const val BASE_PLAN_MONTHLY = "monthly"
    const val BASE_PLAN_YEARLY = "yearly"
    const val MANAGE_SUBSCRIPTIONS_URL =
        "https://play.google.com/store/account/subscriptions?sku=omadometer_ai&package=com.omadometer.app"
}

enum class SubscriptionBillingPeriod {
    MONTHLY,
    YEARLY
}

data class SubscriptionPlanOffer(
    val basePlanId: String,
    val offerToken: String,
    val period: SubscriptionBillingPeriod,
    val formattedPrice: String,
    val billingPeriodIso: String,
    val freeTrialDays: Int? = null,
    val freeTrialPeriodIso: String? = null
)

data class SubscriptionUiState(
    val isSupported: Boolean = false,
    val isLoading: Boolean = false,
    val isPurchasing: Boolean = false,
    val isSubscribed: Boolean = false,
    val isPendingPurchase: Boolean = false,
    val activePlanId: String? = null,
    val autoRenewing: Boolean? = null,
    val offers: List<SubscriptionPlanOffer> = emptyList(),
    val errorMessage: String? = null,
    val statusMessage: String? = null
)

interface SubscriptionManager {
    val uiState: StateFlow<SubscriptionUiState>
    fun refreshOnForeground()
    fun refreshAll(isUserRestore: Boolean = false)
    fun launchPurchase(activity: Activity, offerToken: String)
    fun openManageSubscriptions(context: Context)
    fun clearMessages()
}

class NoOpSubscriptionManager : SubscriptionManager {
    override val uiState: StateFlow<SubscriptionUiState> =
        MutableStateFlow(SubscriptionUiState(isSupported = false)).asStateFlow()

    override fun refreshOnForeground() = Unit
    override fun refreshAll(isUserRestore: Boolean) = Unit
    override fun launchPurchase(activity: Activity, offerToken: String) = Unit
    override fun openManageSubscriptions(context: Context) = Unit
    override fun clearMessages() = Unit
}
