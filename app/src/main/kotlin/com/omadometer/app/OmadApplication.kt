package com.omadometer.app

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import com.omadometer.app.data.backup.BackupManager
import com.omadometer.app.data.local.OmadDatabase
import com.omadometer.app.data.preferences.SettingsRepository
import com.omadometer.app.data.remote.CloudProxyFoodAiClient
import com.omadometer.app.data.remote.FeedbackClient
import com.omadometer.app.data.remote.FoodAiClient
import com.omadometer.app.data.remote.GitHubUpdateManager
import com.omadometer.app.data.remote.RoutingFoodAiClient
import com.omadometer.app.data.repository.ActivityRepository
import com.omadometer.app.data.repository.AutomaticTargetsManager
import com.omadometer.app.data.repository.DailySummaryRepository
import com.omadometer.app.data.repository.FoodConversionRepository
import com.omadometer.app.data.repository.FoodConversionStore
import com.omadometer.app.data.repository.FoodTranslationRepository
import com.omadometer.app.data.repository.MealRepository
import com.omadometer.app.data.repository.WeighInRepository
import com.omadometer.app.notifications.BackupScheduler
import com.omadometer.app.notifications.OmadReminderScheduler
import com.omadometer.app.util.ImageStorageHelper
import java.time.LocalDate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class AppContainer(application: Application) {
    val database: OmadDatabase = OmadDatabase.create(application)
    val settingsRepository: SettingsRepository = SettingsRepository(application)
    val foodConversionRepository: FoodConversionStore = FoodConversionRepository(database.foodConversionDao())
    val mealRepository: MealRepository = MealRepository(database)
    val activityRepository: ActivityRepository = ActivityRepository(database)
    val weighInRepository: WeighInRepository = WeighInRepository(database.weighInDao())
    private val containerScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val builtInAiClient: FoodAiClient = CloudProxyFoodAiClient(
        onQuotaUpdated = { used, limit ->
            containerScope.launch {
                settingsRepository.updateBuiltInAiQuota(used, limit)
            }
        }
    )
    val foodAiClient: FoodAiClient = RoutingFoodAiClient(builtInClient = builtInAiClient)
    val foodTranslationRepository: FoodTranslationRepository = FoodTranslationRepository(
        dao = database.textTranslationDao(),
        foodAiClient = foodAiClient
    )
    val feedbackClient: FeedbackClient = FeedbackClient()
    val automaticTargetsManager: AutomaticTargetsManager = AutomaticTargetsManager(
        settingsRepository = settingsRepository,
        mealRepository = mealRepository,
        weighInRepository = weighInRepository,
        foodAiClient = foodAiClient
    )
    val dailySummaryRepository: DailySummaryRepository = DailySummaryRepository(
        database = database,
        settingsRepository = settingsRepository,
        foodAiClient = foodAiClient
    )
    val imageStorageHelper: ImageStorageHelper = ImageStorageHelper(application)
    val reminderScheduler: OmadReminderScheduler = OmadReminderScheduler(application)
    val backupManager: BackupManager = BackupManager(application, database, settingsRepository)
    val backupScheduler: BackupScheduler = BackupScheduler(application)
    val updateManager: GitHubUpdateManager = GitHubUpdateManager(application)
}

class OmadApplication : Application() {
    @Volatile
    lateinit var container: AppContainer
        private set

    fun reloadAfterRestore() {
        runCatching { container.database.close() }
        runCatching {
            val imageLoader = coil3.SingletonImageLoader.get(this)
            imageLoader.memoryCache?.clear()
            imageLoader.diskCache?.clear()
        }
        container = AppContainer(this)
        container.reminderScheduler.ensureNotificationChannel()
        com.omadometer.app.widget.OmadWidgetRefresher.refreshAll(this)
    }

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        container.reminderScheduler.ensureNotificationChannel()
        registerReceiver(
            object : BroadcastReceiver() {
                override fun onReceive(context: Context, intent: Intent?) {
                    com.omadometer.app.widget.OmadWidgetRefresher.refreshAll(this@OmadApplication)
                }
            },
            IntentFilter(Intent.ACTION_CONFIGURATION_CHANGED)
        )
        appScope.launch {
            val settings = container.settingsRepository.getCurrentSettings()
            container.mealRepository.ensureTodayInitialized(
                today = LocalDate.now(),
                schedule = settings.omadSchedule,
                targets = settings.targets
            )
            container.backupScheduler.applyScheduleAndCheckMissed(
                settingsRepository = container.settingsRepository,
                runCatchUpIfMissed = true
            )
            com.omadometer.app.widget.OmadWidgetRefresher.refreshAll(this@OmadApplication)
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        com.omadometer.app.widget.OmadWidgetRefresher.refreshAll(this)
    }
}