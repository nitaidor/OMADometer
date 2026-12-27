package com.omadometer.app.di

import android.app.Application
import com.omadometer.app.data.preferences.SettingsRepository
import com.omadometer.app.data.remote.AppUpdateManager
import com.omadometer.app.data.remote.FoodAiClient
import com.omadometer.app.data.remote.NoOpAppUpdateManager
import com.omadometer.app.data.subscription.PlayBillingSubscriptionManager
import com.omadometer.app.data.subscription.SubscriptionManager

object FlavorComponents {
    fun createUpdateManager(application: Application): AppUpdateManager =
        NoOpAppUpdateManager()

    fun createSubscriptionManager(
        application: Application,
        settingsRepository: SettingsRepository,
        foodAiClient: FoodAiClient
    ): SubscriptionManager = PlayBillingSubscriptionManager(
        application = application,
        settingsRepository = settingsRepository,
        foodAiClient = foodAiClient
    )
}
