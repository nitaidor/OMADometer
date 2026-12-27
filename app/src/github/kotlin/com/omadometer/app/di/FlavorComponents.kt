package com.omadometer.app.di

import android.app.Application
import com.omadometer.app.data.preferences.SettingsRepository
import com.omadometer.app.data.remote.AppUpdateManager
import com.omadometer.app.data.remote.FoodAiClient
import com.omadometer.app.data.remote.GitHubUpdateManager
import com.omadometer.app.data.subscription.NoOpSubscriptionManager
import com.omadometer.app.data.subscription.SubscriptionManager

object FlavorComponents {
    fun createUpdateManager(application: Application): AppUpdateManager =
        GitHubUpdateManager(application)

    fun createSubscriptionManager(
        application: Application,
        settingsRepository: SettingsRepository,
        foodAiClient: FoodAiClient
    ): SubscriptionManager = NoOpSubscriptionManager()
}
