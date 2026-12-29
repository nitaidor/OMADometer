package com.omadometer.app

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.database.sqlite.SQLiteDatabase
import com.omadometer.app.data.backup.BackupManager
import com.omadometer.app.data.backup.RestoreResult
import com.omadometer.app.data.local.OmadDatabase
import com.omadometer.app.data.preferences.SettingsRepository
import com.omadometer.app.data.remote.AppUpdateManager
import com.omadometer.app.data.remote.CloudProxyFoodAiClient
import com.omadometer.app.data.remote.FeedbackClient
import com.omadometer.app.data.remote.FoodAiClient
import com.omadometer.app.data.remote.RoutingFoodAiClient
import com.omadometer.app.data.subscription.SubscriptionManager
import com.omadometer.app.di.FlavorComponents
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
import com.omadometer.app.ui.theme.syncApplicationNightMode
import com.omadometer.app.util.ImageStorageHelper
import java.io.File
import java.time.LocalDate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
    val updateManager: AppUpdateManager = FlavorComponents.createUpdateManager(application)
    val subscriptionManager: SubscriptionManager = FlavorComponents.createSubscriptionManager(
        application = application,
        settingsRepository = settingsRepository,
        foodAiClient = foodAiClient
    )
}

class OmadApplication : Application() {
    @Volatile
    lateinit var container: AppContainer
        private set

    @Volatile
    var isRestoring: Boolean = false

    suspend fun applyStagedRestoreAndReload(stagingDirPath: String): RestoreResult =
        withContext(Dispatchers.IO) {
            isRestoring = true
            val stagingDir = File(stagingDirPath)
            val ctx = container.settingsRepository.currentLocalizedContext()
            try {
                // Allow any already-dispatched Room or widget coroutine to settle before closing DB.
                delay(150)

                val dbLocal = File(stagingDir, BackupManager.DB_ENTRY)
                val settingsLocal = File(stagingDir, BackupManager.SETTINGS_ENTRY)
                val thumbsStaging = File(stagingDir, BackupManager.THUMBS_DIR_NAME)
                if (!dbLocal.isFile || !settingsLocal.isFile) {
                    return@withContext RestoreResult.Error(ctx.getString(R.string.backup_error_invalid_file))
                }

                runCatching { container.database.close() }

                val liveDbFile = getDatabasePath(BackupManager.DB_NAME)
                liveDbFile.parentFile?.mkdirs()
                File("${liveDbFile.absolutePath}-wal").delete()
                File("${liveDbFile.absolutePath}-shm").delete()
                dbLocal.copyTo(liveDbFile, overwrite = true)

                val liveThumbsDir = File(filesDir, BackupManager.THUMBS_DIR_NAME)
                if (liveThumbsDir.exists()) {
                    liveThumbsDir.deleteRecursively()
                }
                liveThumbsDir.mkdirs()
                thumbsStaging.listFiles()?.forEach { src ->
                    if (src.isFile) {
                        src.copyTo(File(liveThumbsDir, src.name), overwrite = true)
                    }
                }

                // Remap stored thumbnailPath values to this install's filesDir/meal_thumbs
                // so restored thumbnails load across different devices or Android user profiles.
                runCatching {
                    SQLiteDatabase.openDatabase(
                        liveDbFile.absolutePath,
                        null,
                        SQLiteDatabase.OPEN_READWRITE
                    ).use { sqlDb ->
                        val updates = mutableListOf<Pair<String, String>>()
                        sqlDb.rawQuery(
                            "SELECT id, thumbnailPath FROM meals WHERE thumbnailPath IS NOT NULL AND thumbnailPath != ''",
                            null
                        ).use { cursor ->
                            while (cursor.moveToNext()) {
                                val id = cursor.getString(0)
                                val oldPath = cursor.getString(1)
                                val newPath = BackupManager.remapThumbnailPath(oldPath, liveThumbsDir)
                                if (newPath != null && newPath != oldPath) {
                                    updates += id to newPath
                                }
                            }
                        }
                        if (updates.isNotEmpty()) {
                            sqlDb.beginTransaction()
                            try {
                                updates.forEach { (id, newPath) ->
                                    sqlDb.execSQL(
                                        "UPDATE meals SET thumbnailPath = ? WHERE id = ?",
                                        arrayOf(newPath, id)
                                    )
                                }
                                sqlDb.setTransactionSuccessful()
                            } finally {
                                sqlDb.endTransaction()
                            }
                        }
                    }
                }

                runCatching {
                    val imageLoader = coil3.SingletonImageLoader.get(this@OmadApplication)
                    imageLoader.memoryCache?.clear()
                    imageLoader.diskCache?.clear()
                }

                // Rebuild container on the freshly restored database before writing DataStore.
                container = AppContainer(this@OmadApplication)
                container.reminderScheduler.ensureNotificationChannel()

                container.settingsRepository.importPortableSettingsJson(
                    rawJson = settingsLocal.readText(),
                    notifyWidgetsAndLocale = false
                )

                val restoredSettings = container.settingsRepository.getCurrentSettings()
                syncApplicationNightMode(this@OmadApplication, restoredSettings.themePreference)
                container.reminderScheduler.rescheduleAll(
                    config = restoredSettings.omadSchedule,
                    timeFormat = restoredSettings.timeFormat
                )
                container.backupScheduler.rescheduleFromConfig(
                    config = restoredSettings.backupConfig,
                    settingsRepository = container.settingsRepository
                )

                RestoreResult.Success
            } catch (t: Throwable) {
                runCatching { container = AppContainer(this@OmadApplication) }
                RestoreResult.Error(
                    t.localizedMessage ?: ctx.getString(R.string.backup_error_invalid_file)
                )
            } finally {
                runCatching { stagingDir.deleteRecursively() }
                isRestoring = false
                com.omadometer.app.widget.OmadWidgetRefresher.refreshAll(this@OmadApplication)
            }
        }

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        container.reminderScheduler.ensureNotificationChannel()
        registerReceiver(
            object : BroadcastReceiver() {
                override fun onReceive(context: Context, intent: Intent?) {
                    if (!isRestoring) {
                        com.omadometer.app.widget.OmadWidgetRefresher.refreshAll(this@OmadApplication)
                    }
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
        if (!isRestoring) {
            com.omadometer.app.widget.OmadWidgetRefresher.refreshAll(this)
        }
    }
}