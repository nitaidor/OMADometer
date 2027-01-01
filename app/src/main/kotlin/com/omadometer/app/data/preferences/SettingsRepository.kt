package com.omadometer.app.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.omadometer.app.BuildConfig
import com.omadometer.app.data.remote.CloudProxyFoodAiClient
import com.omadometer.app.data.security.ApiKeyCrypto
import com.omadometer.app.data.security.SecretCipher
import com.omadometer.app.domain.model.ActivityLevel
import com.omadometer.app.domain.model.AiAccessMode
import com.omadometer.app.domain.model.AiProvider
import com.omadometer.app.domain.model.ApiKeyValidationStatus
import com.omadometer.app.domain.model.AppLanguage
import com.omadometer.app.domain.model.BackupConfig
import com.omadometer.app.domain.model.BackupFrequency
import com.omadometer.app.domain.model.BiologicalSex
import com.omadometer.app.domain.model.BuiltInAiConfig
import com.omadometer.app.domain.model.DashboardVisibilityConfig
import com.omadometer.app.domain.model.DateFormatPreference
import com.omadometer.app.domain.model.EatingWindow
import com.omadometer.app.domain.model.FirstDayOfWeekPreference
import com.omadometer.app.domain.model.MeasurementUnitPreference
import com.omadometer.app.domain.model.NutritionTargets
import com.omadometer.app.domain.model.OmadMode
import com.omadometer.app.domain.model.OmadScheduleConfig
import com.omadometer.app.domain.model.PortionViewMode
import com.omadometer.app.domain.model.SavedApiKeyUi
import com.omadometer.app.domain.model.ThemePreference
import com.omadometer.app.domain.model.TimeFormatPreference
import com.omadometer.app.domain.model.TimePeriodMode
import com.omadometer.app.domain.model.UserProfileConfig
import com.omadometer.app.util.AppLocaleHelper
import com.omadometer.app.widget.OmadWidgetRefresher
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val Context.omadSettingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "omadometer_settings"
)

@Serializable
data class SavedApiKeyRecord(
    val id: String,
    val friendlyName: String,
    val encryptedKeyBase64: String,
    val ivBase64: String,
    val last4Chars: String,
    val prefixHint: String,
    val createdAtEpochMs: Long,
    val provider: AiProvider = AiProvider.GEMINI,
    val validationStatus: ApiKeyValidationStatus = ApiKeyValidationStatus.UNCHECKED,
    val validationMessage: String? = null
)

@Serializable
private data class OmadSchedulePayload(
    val mode: OmadMode = OmadMode.OFF,
    val startMinutesOfDay: Int = 17 * 60,
    val endMinutesOfDay: Int? = 19 * 60,
    val eatingWindows: List<EatingWindow> = emptyList(),
    val notifyBeforeMealEnabled: Boolean = false,
    val mealLeadMinutes: List<Int> = listOf(15),
    val notifyBeforeWindowStartEnabled: Boolean = false,
    val windowStartLeadMinutes: List<Int> = listOf(15),
    val notifyBeforeWindowCloseEnabled: Boolean = false,
    val windowCloseLeadMinutes: List<Int> = listOf(15),
    val notifyWeighInEnabled: Boolean = false,
    val weighInReminderMinutesOfDay: Int = 8 * 60,
    val notifyDailySummaryEnabled: Boolean = false,
    val dailySummaryReminderMinutesOfDay: Int = 21 * 60
) {
    fun toDomain() = OmadScheduleConfig(
        mode = mode,
        startMinutesOfDay = startMinutesOfDay,
        endMinutesOfDay = endMinutesOfDay,
        eatingWindows = eatingWindows,
        notifyBeforeMealEnabled = notifyBeforeMealEnabled,
        mealLeadMinutes = mealLeadMinutes,
        notifyBeforeWindowStartEnabled = notifyBeforeWindowStartEnabled,
        windowStartLeadMinutes = windowStartLeadMinutes,
        notifyBeforeWindowCloseEnabled = notifyBeforeWindowCloseEnabled,
        windowCloseLeadMinutes = windowCloseLeadMinutes,
        notifyWeighInEnabled = notifyWeighInEnabled,
        weighInReminderMinutesOfDay = weighInReminderMinutesOfDay,
        notifyDailySummaryEnabled = notifyDailySummaryEnabled,
        dailySummaryReminderMinutesOfDay = dailySummaryReminderMinutesOfDay
    )

    companion object {
        fun fromDomain(config: OmadScheduleConfig) = OmadSchedulePayload(
            mode = config.mode,
            startMinutesOfDay = config.startMinutesOfDay,
            endMinutesOfDay = config.endMinutesOfDay,
            eatingWindows = config.eatingWindows,
            notifyBeforeMealEnabled = config.notifyBeforeMealEnabled,
            mealLeadMinutes = config.mealLeadMinutes,
            notifyBeforeWindowStartEnabled = config.notifyBeforeWindowStartEnabled,
            windowStartLeadMinutes = config.windowStartLeadMinutes,
            notifyBeforeWindowCloseEnabled = config.notifyBeforeWindowCloseEnabled,
            windowCloseLeadMinutes = config.windowCloseLeadMinutes,
            notifyWeighInEnabled = config.notifyWeighInEnabled,
            weighInReminderMinutesOfDay = config.weighInReminderMinutesOfDay,
            notifyDailySummaryEnabled = config.notifyDailySummaryEnabled,
            dailySummaryReminderMinutesOfDay = config.dailySummaryReminderMinutesOfDay
        )
    }
}

fun defaultAiAccessMode(hasSavedByokKeys: Boolean = false): AiAccessMode =
    if (BuildConfig.IS_PLAY_DISTRIBUTION && !hasSavedByokKeys) {
        AiAccessMode.BUILT_IN
    } else {
        AiAccessMode.BYOK
    }

fun shouldPersistAiModeSelection(
    targetMode: AiAccessMode,
    hasBuiltInConfigured: Boolean,
    hasByokKeys: Boolean
): Boolean = when (targetMode) {
    AiAccessMode.BUILT_IN -> hasBuiltInConfigured || !hasByokKeys
    AiAccessMode.BYOK -> hasByokKeys || !hasBuiltInConfigured
}

data class AppSettings(
    val aiAccessMode: AiAccessMode = defaultAiAccessMode(),
    val builtInAi: BuiltInAiConfig = BuiltInAiConfig(),
    val apiKeys: List<SavedApiKeyUi> = emptyList(),
    val activeApiKeyId: String? = null,
    val targets: NutritionTargets = NutritionTargets(),
    val dashboardVisibility: DashboardVisibilityConfig = DashboardVisibilityConfig(),
    val timeFormat: TimeFormatPreference = TimeFormatPreference.MATCH_SYSTEM,
    val dateFormat: DateFormatPreference = DateFormatPreference.MATCH_SYSTEM,
    val firstDayOfWeek: FirstDayOfWeekPreference = FirstDayOfWeekPreference.MATCH_SYSTEM,
    val themePreference: ThemePreference = ThemePreference.MATCH_SYSTEM,
    val measurementUnit: MeasurementUnitPreference = MeasurementUnitPreference.MATCH_SYSTEM,
    val userProfile: UserProfileConfig = UserProfileConfig(),
    val omadSchedule: OmadScheduleConfig = OmadScheduleConfig(),
    val portionViewMode: PortionViewMode = PortionViewMode.FRIENDLY,
    val languagePreference: AppLanguage = AppLanguage.SYSTEM,
    val weightZoomWeek: Float = 1f,
    val weightZoomMonth: Float = 1f,
    val weightZoomYear: Float = 1f,
    val weightPanWeek: Float = 0f,
    val weightPanMonth: Float = 0f,
    val weightPanYear: Float = 0f,
    val weightPeriodMode: TimePeriodMode = TimePeriodMode.WEEK,
    val calendarPeriodMode: TimePeriodMode = TimePeriodMode.MONTH,
    val backupConfig: BackupConfig = BackupConfig(),
    val legalConsentVersion: Int = 0
) {
    val hasAcceptedCurrentLegalConsent: Boolean
        get() = legalConsentVersion >= SettingsRepository.CURRENT_LEGAL_CONSENT_VERSION

    val hasActiveAiCredential: Boolean
        get() = when (aiAccessMode) {
            AiAccessMode.BUILT_IN -> builtInAi.isConfigured
            AiAccessMode.BYOK -> apiKeys.isNotEmpty()
        }

    fun weightZoomFor(mode: TimePeriodMode): Float = when (mode) {
        TimePeriodMode.WEEK -> weightZoomWeek
        TimePeriodMode.MONTH -> weightZoomMonth
        TimePeriodMode.YEAR -> weightZoomYear
    }

    fun weightPanFor(mode: TimePeriodMode): Float = when (mode) {
        TimePeriodMode.WEEK -> weightPanWeek
        TimePeriodMode.MONTH -> weightPanMonth
        TimePeriodMode.YEAR -> weightPanYear
    }
}

class SettingsRepository(
    context: Context,
    private val cipher: SecretCipher = ApiKeyCrypto()
) {
    private val appContext = context.applicationContext
    private val dataStore = appContext.omadSettingsDataStore
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private object Keys {
        val API_KEYS_JSON = stringPreferencesKey("encrypted_api_keys_json")
        val ACTIVE_KEY_ID = stringPreferencesKey("active_api_key_id")
        val AI_ACCESS_MODE = stringPreferencesKey("ai_access_mode")
        val BUILT_IN_USERNAME = stringPreferencesKey("built_in_username")
        val BUILT_IN_PASSWORD_ENC = stringPreferencesKey("built_in_password_enc")
        val BUILT_IN_PASSWORD_IV = stringPreferencesKey("built_in_password_iv")
        val PLAY_SUB_TOKEN_ENC = stringPreferencesKey("play_sub_token_enc")
        val PLAY_SUB_TOKEN_IV = stringPreferencesKey("play_sub_token_iv")
        val PLAY_SUB_PLAN_ID = stringPreferencesKey("play_sub_plan_id")
        val BUILT_IN_STATUS = stringPreferencesKey("built_in_status")
        val BUILT_IN_STATUS_MSG = stringPreferencesKey("built_in_status_msg")
        val BUILT_IN_DAILY_USED = intPreferencesKey("built_in_daily_used")
        val BUILT_IN_DAILY_LIMIT = intPreferencesKey("built_in_daily_limit")
        val TARGET_CALORIES = intPreferencesKey("target_calories")
        val TARGET_PROTEIN = intPreferencesKey("target_protein")
        val TARGET_CARBS = intPreferencesKey("target_carbs")
        val TARGET_FAT = intPreferencesKey("target_fat")
        val TARGET_CALORIES_BURNED = intPreferencesKey("target_calories_burned")
        val TARGET_RESTING_CALORIES = intPreferencesKey("target_resting_calories")
        val TARGET_DAILY_DEFICIT = intPreferencesKey("target_daily_deficit")
        val TARGET_ACTIVITY_PROTEIN_PCT = intPreferencesKey("target_activity_protein_pct")
        val TARGET_ACTIVITY_CARBS_PCT = intPreferencesKey("target_activity_carbs_pct")
        val TARGET_ACTIVITY_FAT_PCT = intPreferencesKey("target_activity_fat_pct")
        val SHOW_CALORIES = booleanPreferencesKey("show_calories")
        val SHOW_BASELINE = booleanPreferencesKey("show_baseline")
        val SHOW_ACTIVITY = booleanPreferencesKey("show_activity")
        val SHOW_DAILY_DEFICIT = booleanPreferencesKey("show_daily_deficit")
        val SHOW_PROTEIN = booleanPreferencesKey("show_protein")
        val SHOW_CARBS = booleanPreferencesKey("show_carbs")
        val SHOW_FAT = booleanPreferencesKey("show_fat")
        val SHOW_WEIGHT_GOAL = booleanPreferencesKey("show_weight_goal")
        val SHOW_FASTING_SCHEDULE = booleanPreferencesKey("show_fasting_schedule")
        val SHOW_DAILY_SUMMARY = booleanPreferencesKey("show_daily_summary")
        val SHOW_TODAY_TAB = booleanPreferencesKey("show_today_tab")
        val SHOW_WEIGHT_TAB = booleanPreferencesKey("show_weight_tab")
        val TIME_FORMAT = stringPreferencesKey("time_format")
        val DATE_FORMAT = stringPreferencesKey("date_format")
        val FIRST_DAY_OF_WEEK = stringPreferencesKey("first_day_of_week")
        val THEME_PREFERENCE = stringPreferencesKey("theme_preference")
        val MEASUREMENT_UNIT = stringPreferencesKey("measurement_unit")
        val USER_HEIGHT_CM = doublePreferencesKey("user_height_cm")
        val USER_BIRTH_DATE_ISO = stringPreferencesKey("user_birth_date_iso")
        val USER_SEX = stringPreferencesKey("user_sex")
        val USER_DESIRED_WEIGHT_KG = doublePreferencesKey("user_desired_weight_kg")
        val USER_ACTIVITY_LEVEL = stringPreferencesKey("user_activity_level")
        val AUTOMATIC_TARGETS_ENABLED = booleanPreferencesKey("automatic_targets_enabled")
        val AUTO_TARGETS_NOTES = stringPreferencesKey("auto_targets_notes")
        val OMAD_SCHEDULE_JSON = stringPreferencesKey("omad_schedule_json")
        val PORTION_VIEW_MODE = stringPreferencesKey("portion_view_mode")
        val LANGUAGE_PREFERENCE = stringPreferencesKey("language_preference")
        val WEIGHT_ZOOM_WEEK = floatPreferencesKey("weight_zoom_week")
        val WEIGHT_ZOOM_MONTH = floatPreferencesKey("weight_zoom_month")
        val WEIGHT_ZOOM_YEAR = floatPreferencesKey("weight_zoom_year")
        val WEIGHT_PAN_WEEK = floatPreferencesKey("weight_pan_week")
        val WEIGHT_PAN_MONTH = floatPreferencesKey("weight_pan_month")
        val WEIGHT_PAN_YEAR = floatPreferencesKey("weight_pan_year")
        val WEIGHT_PERIOD_MODE = stringPreferencesKey("weight_period_mode")
        val CALENDAR_PERIOD_MODE = stringPreferencesKey("calendar_period_mode")
        val BACKUP_FREQUENCY = stringPreferencesKey("backup_frequency")
        val BACKUP_MINUTES_OF_DAY = intPreferencesKey("backup_minutes_of_day")
        val BACKUP_DAY_OF_WEEK = stringPreferencesKey("backup_day_of_week")
        val BACKUP_FOLDER_URI = stringPreferencesKey("backup_folder_uri")
        val BACKUP_FOLDER_NAME = stringPreferencesKey("backup_folder_name")
        val BACKUP_LAST_AUTO_MS = longPreferencesKey("backup_last_auto_ms")
        val BACKUP_LAST_MANUAL_MS = longPreferencesKey("backup_last_manual_ms")
        val BACKUP_LAST_ERROR = stringPreferencesKey("backup_last_error")
        val BACKUP_NEXT_TRIGGER_MS = longPreferencesKey("backup_next_trigger_ms")
        val LEGAL_CONSENT_VERSION = intPreferencesKey("legal_consent_version")
        val LEGAL_CONSENT_ACCEPTED_AT_MS = longPreferencesKey("legal_consent_accepted_at_ms")
    }

    val settingsFlow: Flow<AppSettings> = dataStore.data.map { prefs ->
        parseSettings(prefs)
    }

    suspend fun getCurrentSettings(): AppSettings = settingsFlow.first()

    suspend fun addApiKey(
        plainKey: String,
        friendlyName: String?,
        provider: AiProvider = AiProvider.GEMINI
    ): SavedApiKeyUi {
        val trimmedKey = plainKey.trim()
        require(trimmedKey.isNotEmpty()) { "API key cannot be empty" }

        val encrypted = cipher.encrypt(trimmedKey)
        lateinit var createdUi: SavedApiKeyUi

        dataStore.edit { prefs ->
            val records = decodeKeyRecords(prefs[Keys.API_KEYS_JSON]).toMutableList()
            val resolvedName = friendlyName?.trim()?.takeIf { it.isNotEmpty() }
                ?: "${provider.displayName} #${records.size + 1}"
            val id = UUID.randomUUID().toString()
            val now = System.currentTimeMillis()
            val prefix = if (trimmedKey.length > 8) trimmedKey.take(4) else ""
            val last4 = trimmedKey.takeLast(minOf(4, trimmedKey.length))
            val record = SavedApiKeyRecord(
                id = id,
                friendlyName = resolvedName,
                encryptedKeyBase64 = encrypted.ciphertextBase64,
                ivBase64 = encrypted.ivBase64,
                last4Chars = last4,
                prefixHint = prefix,
                createdAtEpochMs = now,
                provider = provider,
                validationStatus = ApiKeyValidationStatus.UNCHECKED,
                validationMessage = null
            )
            records += record
            val activeId = prefs[Keys.ACTIVE_KEY_ID]?.takeIf { existing ->
                records.any { it.id == existing }
            } ?: id
            prefs[Keys.API_KEYS_JSON] = json.encodeToString(records)
            prefs[Keys.ACTIVE_KEY_ID] = activeId
            createdUi = record.toUi(isActive = activeId == id)
        }
        return createdUi
    }

    suspend fun renameApiKey(id: String, newFriendlyName: String) {
        val cleaned = newFriendlyName.trim()
        if (cleaned.isEmpty()) return
        dataStore.edit { prefs ->
            val records = decodeKeyRecords(prefs[Keys.API_KEYS_JSON]).map { record ->
                if (record.id == id) record.copy(friendlyName = cleaned) else record
            }
            prefs[Keys.API_KEYS_JSON] = json.encodeToString(records)
        }
    }

    suspend fun setActiveApiKey(id: String) {
        dataStore.edit { prefs ->
            val records = decodeKeyRecords(prefs[Keys.API_KEYS_JSON])
            if (records.any { it.id == id }) {
                prefs[Keys.ACTIVE_KEY_ID] = id
            }
        }
    }

    suspend fun updateApiKeyStatus(
        id: String,
        status: ApiKeyValidationStatus,
        message: String?
    ) {
        dataStore.edit { prefs ->
            val records = decodeKeyRecords(prefs[Keys.API_KEYS_JSON]).map { record ->
                if (record.id == id) {
                    record.copy(validationStatus = status, validationMessage = message)
                } else {
                    record
                }
            }
            prefs[Keys.API_KEYS_JSON] = json.encodeToString(records)
        }
    }

    suspend fun deleteApiKey(id: String) {
        dataStore.edit { prefs ->
            val remaining = decodeKeyRecords(prefs[Keys.API_KEYS_JSON]).filterNot { it.id == id }
            prefs[Keys.API_KEYS_JSON] = json.encodeToString(remaining)
            if (prefs[Keys.ACTIVE_KEY_ID] == id) {
                val nextId = remaining.firstOrNull()?.id
                if (nextId != null) {
                    prefs[Keys.ACTIVE_KEY_ID] = nextId
                } else {
                    prefs.remove(Keys.ACTIVE_KEY_ID)
                }
            }
        }
    }

    suspend fun getApiKeyWithProviderById(id: String): Pair<AiProvider, String>? {
        val prefs = dataStore.data.first()
        val records = decodeKeyRecords(prefs[Keys.API_KEYS_JSON])
        val target = records.firstOrNull { it.id == id } ?: return null
        val decrypted = runCatching {
            cipher.decrypt(target.encryptedKeyBase64, target.ivBase64)
        }.getOrNull() ?: return null
        return target.provider to decrypted
    }

    suspend fun updateAiAccessMode(mode: AiAccessMode) {
        dataStore.edit { prefs -> prefs[Keys.AI_ACCESS_MODE] = mode.name }
    }

    suspend fun recordLegalConsentAccepted(
        version: Int = CURRENT_LEGAL_CONSENT_VERSION,
        acceptedAtEpochMs: Long = System.currentTimeMillis()
    ) {
        dataStore.edit { prefs ->
            val existing = prefs[Keys.LEGAL_CONSENT_VERSION] ?: 0
            prefs[Keys.LEGAL_CONSENT_VERSION] = maxOf(existing, version)
            prefs[Keys.LEGAL_CONSENT_ACCEPTED_AT_MS] = acceptedAtEpochMs
        }
    }

    suspend fun saveBuiltInCredentials(username: String, plainPassword: String) {
        val cleanUser = username.trim().lowercase()
        require(cleanUser.isNotEmpty()) { "Username cannot be empty" }
        require(plainPassword.isNotEmpty()) { "Password cannot be empty" }
        val encrypted = cipher.encrypt(plainPassword)
        dataStore.edit { prefs ->
            prefs[Keys.BUILT_IN_USERNAME] = cleanUser
            prefs[Keys.BUILT_IN_PASSWORD_ENC] = encrypted.ciphertextBase64
            prefs[Keys.BUILT_IN_PASSWORD_IV] = encrypted.ivBase64
            prefs[Keys.BUILT_IN_STATUS] = ApiKeyValidationStatus.UNCHECKED.name
            prefs.remove(Keys.BUILT_IN_STATUS_MSG)
        }
    }

    suspend fun clearBuiltInCredentials() {
        dataStore.edit { prefs ->
            prefs.remove(Keys.BUILT_IN_USERNAME)
            prefs.remove(Keys.BUILT_IN_PASSWORD_ENC)
            prefs.remove(Keys.BUILT_IN_PASSWORD_IV)
            prefs.remove(Keys.BUILT_IN_STATUS)
            prefs.remove(Keys.BUILT_IN_STATUS_MSG)
            prefs.remove(Keys.BUILT_IN_DAILY_USED)
            prefs.remove(Keys.BUILT_IN_DAILY_LIMIT)
            fallbackToByokIfAvailable(prefs)
        }
    }

    suspend fun savePlaySubscriptionToken(purchaseToken: String, planId: String? = null) {
        val cleanToken = purchaseToken.trim()
        require(cleanToken.isNotEmpty()) { "Purchase token cannot be empty" }
        val existingToken = getPlaySubscriptionRawToken()
        val encrypted = cipher.encrypt(cleanToken)
        dataStore.edit { prefs ->
            prefs[Keys.PLAY_SUB_TOKEN_ENC] = encrypted.ciphertextBase64
            prefs[Keys.PLAY_SUB_TOKEN_IV] = encrypted.ivBase64
            if (!planId.isNullOrBlank()) {
                prefs[Keys.PLAY_SUB_PLAN_ID] = planId.trim()
            }
            if (existingToken != cleanToken) {
                prefs[Keys.BUILT_IN_STATUS] = ApiKeyValidationStatus.UNCHECKED.name
                prefs.remove(Keys.BUILT_IN_STATUS_MSG)
            }
        }
    }

    suspend fun clearPlaySubscriptionToken() {
        dataStore.edit { prefs ->
            prefs.remove(Keys.PLAY_SUB_TOKEN_ENC)
            prefs.remove(Keys.PLAY_SUB_TOKEN_IV)
            prefs.remove(Keys.PLAY_SUB_PLAN_ID)
            prefs.remove(Keys.BUILT_IN_STATUS)
            prefs.remove(Keys.BUILT_IN_STATUS_MSG)
            prefs.remove(Keys.BUILT_IN_DAILY_USED)
            prefs.remove(Keys.BUILT_IN_DAILY_LIMIT)
            fallbackToByokIfAvailable(prefs)
        }
    }

    private suspend fun getPlaySubscriptionRawToken(): String? {
        val prefs = dataStore.data.first()
        val enc = prefs[Keys.PLAY_SUB_TOKEN_ENC] ?: return null
        val iv = prefs[Keys.PLAY_SUB_TOKEN_IV] ?: return null
        return runCatching { cipher.decrypt(enc, iv) }.getOrNull()?.trim()?.takeIf { it.isNotEmpty() }
    }

    suspend fun getPlaySubscriptionEncodedToken(): String? {
        val raw = getPlaySubscriptionRawToken() ?: return null
        return CloudProxyFoodAiClient.encodePlayPurchaseToken(raw)
    }

    suspend fun updateBuiltInAiStatus(
        status: ApiKeyValidationStatus,
        message: String?,
        dailyUsed: Int? = null,
        dailyLimit: Int? = null
    ) {
        dataStore.edit { prefs ->
            prefs[Keys.BUILT_IN_STATUS] = status.name
            val cleanedMsg = message?.trim()?.takeIf { it.isNotEmpty() }
            if (cleanedMsg != null) {
                prefs[Keys.BUILT_IN_STATUS_MSG] = cleanedMsg
            } else {
                prefs.remove(Keys.BUILT_IN_STATUS_MSG)
            }
            if (dailyUsed != null && dailyUsed >= 0) {
                prefs[Keys.BUILT_IN_DAILY_USED] = dailyUsed
            }
            if (dailyLimit != null && dailyLimit > 0) {
                prefs[Keys.BUILT_IN_DAILY_LIMIT] = dailyLimit
            }
            if (status == ApiKeyValidationStatus.INVALID) {
                fallbackToByokIfAvailable(prefs)
            }
        }
    }

    private fun fallbackToByokIfAvailable(prefs: MutablePreferences) {
        val records = decodeKeyRecords(prefs[Keys.API_KEYS_JSON])
        if (records.isEmpty()) return
        val currentMode = prefs[Keys.AI_ACCESS_MODE]
            ?.let { raw -> runCatching { AiAccessMode.valueOf(raw) }.getOrNull() }
            ?: defaultAiAccessMode(hasSavedByokKeys = true)
        if (currentMode == AiAccessMode.BUILT_IN) {
            prefs[Keys.AI_ACCESS_MODE] = AiAccessMode.BYOK.name
        }
    }

    suspend fun updateBuiltInAiQuota(dailyUsed: Int, dailyLimit: Int) {
        dataStore.edit { prefs ->
            prefs[Keys.BUILT_IN_DAILY_USED] = dailyUsed.coerceAtLeast(0)
            if (dailyLimit > 0) {
                prefs[Keys.BUILT_IN_DAILY_LIMIT] = dailyLimit
            }
        }
    }

    suspend fun getBuiltInEncodedCredentials(): String? {
        if (BuildConfig.IS_PLAY_DISTRIBUTION) {
            return getPlaySubscriptionEncodedToken()
        }
        val prefs = dataStore.data.first()
        val username = prefs[Keys.BUILT_IN_USERNAME]?.trim()?.lowercase().orEmpty()
        val enc = prefs[Keys.BUILT_IN_PASSWORD_ENC] ?: return null
        val iv = prefs[Keys.BUILT_IN_PASSWORD_IV] ?: return null
        if (username.isEmpty()) return null
        val plain = runCatching { cipher.decrypt(enc, iv) }.getOrNull() ?: return null
        return CloudProxyFoodAiClient.encodeCredentials(username, plain)
    }

    suspend fun getActiveApiKeyWithProvider(): Pair<AiProvider, String>? {
        val prefs = dataStore.data.first()
        val records = decodeKeyRecords(prefs[Keys.API_KEYS_JSON])
        val mode = prefs[Keys.AI_ACCESS_MODE]
            ?.let { raw -> runCatching { AiAccessMode.valueOf(raw) }.getOrNull() }
            ?: defaultAiAccessMode(hasSavedByokKeys = records.isNotEmpty())
        if (mode == AiAccessMode.BUILT_IN) {
            val encoded = getBuiltInEncodedCredentials() ?: return null
            return AiProvider.BUILT_IN to encoded
        }
        if (records.isEmpty()) return null
        val activeId = prefs[Keys.ACTIVE_KEY_ID]
        val activeRecord = records.firstOrNull { it.id == activeId } ?: records.first()
        val decrypted = runCatching {
            cipher.decrypt(activeRecord.encryptedKeyBase64, activeRecord.ivBase64)
        }.getOrNull() ?: return null
        return activeRecord.provider to decrypted
    }

    suspend fun getPlainApiKeyById(id: String): String? =
        getApiKeyWithProviderById(id)?.second

    suspend fun getActivePlainApiKey(): String? =
        getActiveApiKeyWithProvider()?.second

    suspend fun updateTargets(targets: NutritionTargets) {
        dataStore.edit { prefs ->
            setOrRemoveInt(prefs, Keys.TARGET_CALORIES, targets.calories)
            setOrRemoveInt(prefs, Keys.TARGET_PROTEIN, targets.proteinGrams)
            setOrRemoveInt(prefs, Keys.TARGET_CARBS, targets.carbsGrams)
            setOrRemoveInt(prefs, Keys.TARGET_FAT, targets.fatGrams)
            setOrRemoveInt(prefs, Keys.TARGET_CALORIES_BURNED, targets.caloriesBurned)
            setOrRemoveInt(prefs, Keys.TARGET_RESTING_CALORIES, targets.restingCalories)
            setOrRemoveInt(prefs, Keys.TARGET_DAILY_DEFICIT, targets.dailyDeficitTarget)
            setOrRemoveInt(prefs, Keys.TARGET_ACTIVITY_PROTEIN_PCT, targets.activityProteinPct)
            setOrRemoveInt(prefs, Keys.TARGET_ACTIVITY_CARBS_PCT, targets.activityCarbsPct)
            setOrRemoveInt(prefs, Keys.TARGET_ACTIVITY_FAT_PCT, targets.activityFatPct)
        }
    }

    suspend fun updateDashboardVisibility(config: DashboardVisibilityConfig) {
        dataStore.edit { prefs ->
            prefs[Keys.SHOW_CALORIES] = config.showCalories
            prefs[Keys.SHOW_BASELINE] = config.showBaseline
            prefs[Keys.SHOW_ACTIVITY] = config.showActivity
            prefs[Keys.SHOW_DAILY_DEFICIT] = config.showDailyDeficit
            prefs[Keys.SHOW_PROTEIN] = config.showProtein
            prefs[Keys.SHOW_CARBS] = config.showCarbs
            prefs[Keys.SHOW_FAT] = config.showFat
            prefs[Keys.SHOW_WEIGHT_GOAL] = config.showWeightGoal
            prefs[Keys.SHOW_FASTING_SCHEDULE] = config.showFastingSchedule
            prefs[Keys.SHOW_DAILY_SUMMARY] = config.showDailySummary
            prefs[Keys.SHOW_TODAY_TAB] = config.showTodayTab
            prefs[Keys.SHOW_WEIGHT_TAB] = config.showWeightTab
        }
    }

    suspend fun updateTimeFormat(preference: TimeFormatPreference) {
        dataStore.edit { prefs -> prefs[Keys.TIME_FORMAT] = preference.name }
    }

    suspend fun updateDateFormat(preference: DateFormatPreference) {
        dataStore.edit { prefs -> prefs[Keys.DATE_FORMAT] = preference.name }
    }

    suspend fun updateFirstDayOfWeek(preference: FirstDayOfWeekPreference) {
        dataStore.edit { prefs -> prefs[Keys.FIRST_DAY_OF_WEEK] = preference.name }
    }

    suspend fun updateThemePreference(preference: ThemePreference) {
        dataStore.edit { prefs -> prefs[Keys.THEME_PREFERENCE] = preference.name }
    }

    suspend fun updateMeasurementUnit(preference: MeasurementUnitPreference) {
        dataStore.edit { prefs -> prefs[Keys.MEASUREMENT_UNIT] = preference.name }
    }

    suspend fun updateUserProfile(profile: UserProfileConfig) {
        dataStore.edit { prefs ->
            setOrRemoveDouble(prefs, Keys.USER_HEIGHT_CM, profile.heightCm)
            val dob = profile.birthDateIso?.trim()?.takeIf { it.isNotEmpty() }
            if (dob != null) {
                prefs[Keys.USER_BIRTH_DATE_ISO] = dob
            } else {
                prefs.remove(Keys.USER_BIRTH_DATE_ISO)
            }
            if (profile.sex != null) {
                prefs[Keys.USER_SEX] = profile.sex.name
            } else {
                prefs.remove(Keys.USER_SEX)
            }
            if (profile.activityLevel != null) {
                prefs[Keys.USER_ACTIVITY_LEVEL] = profile.activityLevel.wireName
            } else {
                prefs.remove(Keys.USER_ACTIVITY_LEVEL)
            }
            setOrRemoveDouble(prefs, Keys.USER_DESIRED_WEIGHT_KG, profile.desiredWeightKg)
            prefs[Keys.AUTOMATIC_TARGETS_ENABLED] = profile.automaticTargetsEnabled
            val notes = profile.autoTargetsNotes?.trim()?.takeIf { it.isNotEmpty() }
            if (notes != null) {
                prefs[Keys.AUTO_TARGETS_NOTES] = notes
            } else {
                prefs.remove(Keys.AUTO_TARGETS_NOTES)
            }
        }
    }

    suspend fun updateOmadSchedule(schedule: OmadScheduleConfig) {
        dataStore.edit { prefs ->
            prefs[Keys.OMAD_SCHEDULE_JSON] = json.encodeToString(OmadSchedulePayload.fromDomain(schedule))
        }
    }

    suspend fun updatePortionViewMode(mode: PortionViewMode) {
        dataStore.edit { prefs -> prefs[Keys.PORTION_VIEW_MODE] = mode.name }
    }

    suspend fun updateLanguagePreference(language: AppLanguage) {
        AppLocaleHelper.saveLanguage(appContext, language)
        dataStore.edit { prefs -> prefs[Keys.LANGUAGE_PREFERENCE] = language.code }
        OmadWidgetRefresher.refreshAll(appContext)
    }

    suspend fun updateWeightZoom(mode: TimePeriodMode, zoom: Float) {
        val clamped = zoom.takeIf { it.isFinite() }?.coerceIn(1f, 4f) ?: 1f
        val key = when (mode) {
            TimePeriodMode.WEEK -> Keys.WEIGHT_ZOOM_WEEK
            TimePeriodMode.MONTH -> Keys.WEIGHT_ZOOM_MONTH
            TimePeriodMode.YEAR -> Keys.WEIGHT_ZOOM_YEAR
        }
        dataStore.edit { prefs -> prefs[key] = clamped }
    }

    suspend fun updateWeightViewport(mode: TimePeriodMode, zoom: Float, panFraction: Float) {
        val clampedZoom = zoom.takeIf { it.isFinite() }?.coerceIn(1f, 4f) ?: 1f
        val clampedPan = if (clampedZoom <= 1.01f) {
            0f
        } else {
            panFraction.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0f
        }
        val zoomKey = when (mode) {
            TimePeriodMode.WEEK -> Keys.WEIGHT_ZOOM_WEEK
            TimePeriodMode.MONTH -> Keys.WEIGHT_ZOOM_MONTH
            TimePeriodMode.YEAR -> Keys.WEIGHT_ZOOM_YEAR
        }
        val panKey = when (mode) {
            TimePeriodMode.WEEK -> Keys.WEIGHT_PAN_WEEK
            TimePeriodMode.MONTH -> Keys.WEIGHT_PAN_MONTH
            TimePeriodMode.YEAR -> Keys.WEIGHT_PAN_YEAR
        }
        dataStore.edit { prefs ->
            prefs[zoomKey] = clampedZoom
            prefs[panKey] = clampedPan
        }
    }

    suspend fun updateWeightPeriodMode(mode: TimePeriodMode) {
        dataStore.edit { prefs -> prefs[Keys.WEIGHT_PERIOD_MODE] = mode.name }
    }

    suspend fun updateCalendarPeriodMode(mode: TimePeriodMode) {
        dataStore.edit { prefs -> prefs[Keys.CALENDAR_PERIOD_MODE] = mode.name }
    }

    suspend fun updateBackupSchedule(
        frequency: BackupFrequency,
        minutesOfDay: Int,
        dayOfWeek: java.time.DayOfWeek
    ) {
        dataStore.edit { prefs ->
            prefs[Keys.BACKUP_FREQUENCY] = frequency.name
            prefs[Keys.BACKUP_MINUTES_OF_DAY] = minutesOfDay.coerceIn(0, 1439)
            prefs[Keys.BACKUP_DAY_OF_WEEK] = dayOfWeek.name
        }
    }

    suspend fun updateBackupFolder(uri: String?, displayName: String?) {
        dataStore.edit { prefs ->
            if (uri.isNullOrBlank()) {
                prefs.remove(Keys.BACKUP_FOLDER_URI)
                prefs.remove(Keys.BACKUP_FOLDER_NAME)
            } else {
                prefs[Keys.BACKUP_FOLDER_URI] = uri
                if (!displayName.isNullOrBlank()) {
                    prefs[Keys.BACKUP_FOLDER_NAME] = displayName
                } else {
                    prefs.remove(Keys.BACKUP_FOLDER_NAME)
                }
            }
            prefs.remove(Keys.BACKUP_LAST_ERROR)
        }
    }

    suspend fun updateNextBackupTriggerEpochMs(epochMs: Long?) {
        dataStore.edit { prefs ->
            if (epochMs != null) {
                prefs[Keys.BACKUP_NEXT_TRIGGER_MS] = epochMs
            } else {
                prefs.remove(Keys.BACKUP_NEXT_TRIGGER_MS)
            }
        }
    }

    suspend fun recordAutoBackupSuccess(timestampMs: Long) {
        dataStore.edit { prefs ->
            prefs[Keys.BACKUP_LAST_AUTO_MS] = timestampMs
            prefs.remove(Keys.BACKUP_LAST_ERROR)
        }
    }

    suspend fun recordManualBackupSuccess(timestampMs: Long) {
        dataStore.edit { prefs ->
            prefs[Keys.BACKUP_LAST_MANUAL_MS] = timestampMs
        }
    }

    suspend fun recordBackupError(error: String?) {
        dataStore.edit { prefs ->
            if (error.isNullOrBlank()) {
                prefs.remove(Keys.BACKUP_LAST_ERROR)
            } else {
                prefs[Keys.BACKUP_LAST_ERROR] = error
            }
        }
    }

    @Serializable
    private data class PortableSettingsPayload(
        val aiAccessMode: AiAccessMode = AiAccessMode.BYOK,
        val targetCalories: Int? = null,
        val targetProteinGrams: Int? = null,
        val targetCarbsGrams: Int? = null,
        val targetFatGrams: Int? = null,
        val targetCaloriesBurned: Int? = null,
        val targetRestingCalories: Int? = null,
        val targetDailyDeficit: Int? = null,
        val targetActivityProteinPct: Int? = null,
        val targetActivityCarbsPct: Int? = null,
        val targetActivityFatPct: Int? = null,
        val showCalories: Boolean = true,
        val showBaseline: Boolean = true,
        val showActivity: Boolean = true,
        val showDailyDeficit: Boolean = true,
        val showProtein: Boolean = true,
        val showCarbs: Boolean = true,
        val showFat: Boolean = true,
        val showWeightGoal: Boolean = true,
        val showFastingSchedule: Boolean = true,
        val showDailySummary: Boolean = true,
        val showTodayTab: Boolean = true,
        val showWeightTab: Boolean = true,
        val timeFormat: TimeFormatPreference = TimeFormatPreference.MATCH_SYSTEM,
        val dateFormat: DateFormatPreference = DateFormatPreference.MATCH_SYSTEM,
        val firstDayOfWeek: FirstDayOfWeekPreference = FirstDayOfWeekPreference.MATCH_SYSTEM,
        val themePreference: ThemePreference = ThemePreference.MATCH_SYSTEM,
        val measurementUnit: MeasurementUnitPreference = MeasurementUnitPreference.MATCH_SYSTEM,
        val userHeightCm: Double? = null,
        val userBirthDateIso: String? = null,
        val userSex: BiologicalSex? = null,
        val userDesiredWeightKg: Double? = null,
        val userActivityLevel: ActivityLevel? = null,
        val automaticTargetsEnabled: Boolean = false,
        val autoTargetsNotes: String? = null,
        val omadSchedule: OmadSchedulePayload = OmadSchedulePayload(),
        val portionViewMode: PortionViewMode = PortionViewMode.FRIENDLY,
        val languageCode: String = AppLanguage.SYSTEM.code,
        val weightZoomWeek: Float = 1f,
        val weightZoomMonth: Float = 1f,
        val weightZoomYear: Float = 1f,
        val weightPanWeek: Float = 0f,
        val weightPanMonth: Float = 0f,
        val weightPanYear: Float = 0f,
        val weightPeriodMode: TimePeriodMode = TimePeriodMode.WEEK,
        val calendarPeriodMode: TimePeriodMode = TimePeriodMode.MONTH,
        val backupFrequency: BackupFrequency = BackupFrequency.OFF,
        val backupMinutesOfDay: Int = 3 * 60,
        val backupDayOfWeek: String = java.time.DayOfWeek.SUNDAY.name
    )

    /**
     * Exports all user preferences and profile/target/schedule/backup-schedule settings as JSON,
     * intentionally excluding encrypted BYOK API keys, OMADometer AI credentials, and device-bound folder URIs.
     */
    suspend fun exportPortableSettingsJson(): String {
        val current = getCurrentSettings()
        val payload = PortableSettingsPayload(
            aiAccessMode = current.aiAccessMode,
            targetCalories = current.targets.calories,
            targetProteinGrams = current.targets.proteinGrams,
            targetCarbsGrams = current.targets.carbsGrams,
            targetFatGrams = current.targets.fatGrams,
            targetCaloriesBurned = current.targets.caloriesBurned,
            targetRestingCalories = current.targets.restingCalories,
            targetDailyDeficit = current.targets.dailyDeficitTarget,
            targetActivityProteinPct = current.targets.activityProteinPct,
            targetActivityCarbsPct = current.targets.activityCarbsPct,
            targetActivityFatPct = current.targets.activityFatPct,
            showCalories = current.dashboardVisibility.showCalories,
            showBaseline = current.dashboardVisibility.showBaseline,
            showActivity = current.dashboardVisibility.showActivity,
            showDailyDeficit = current.dashboardVisibility.showDailyDeficit,
            showProtein = current.dashboardVisibility.showProtein,
            showCarbs = current.dashboardVisibility.showCarbs,
            showFat = current.dashboardVisibility.showFat,
            showWeightGoal = current.dashboardVisibility.showWeightGoal,
            showFastingSchedule = current.dashboardVisibility.showFastingSchedule,
            showDailySummary = current.dashboardVisibility.showDailySummary,
            showTodayTab = current.dashboardVisibility.showTodayTab,
            showWeightTab = current.dashboardVisibility.showWeightTab,
            timeFormat = current.timeFormat,
            dateFormat = current.dateFormat,
            firstDayOfWeek = current.firstDayOfWeek,
            themePreference = current.themePreference,
            measurementUnit = current.measurementUnit,
            userHeightCm = current.userProfile.heightCm,
            userBirthDateIso = current.userProfile.birthDateIso,
            userSex = current.userProfile.sex,
            userDesiredWeightKg = current.userProfile.desiredWeightKg,
            userActivityLevel = current.userProfile.activityLevel,
            automaticTargetsEnabled = current.userProfile.automaticTargetsEnabled,
            autoTargetsNotes = current.userProfile.autoTargetsNotes,
            omadSchedule = OmadSchedulePayload.fromDomain(current.omadSchedule),
            portionViewMode = current.portionViewMode,
            languageCode = current.languagePreference.code,
            weightZoomWeek = current.weightZoomWeek,
            weightZoomMonth = current.weightZoomMonth,
            weightZoomYear = current.weightZoomYear,
            weightPanWeek = current.weightPanWeek,
            weightPanMonth = current.weightPanMonth,
            weightPanYear = current.weightPanYear,
            weightPeriodMode = current.weightPeriodMode,
            calendarPeriodMode = current.calendarPeriodMode,
            backupFrequency = current.backupConfig.frequency,
            backupMinutesOfDay = current.backupConfig.minutesOfDay,
            backupDayOfWeek = current.backupConfig.dayOfWeek.name
        )
        return json.encodeToString(payload)
    }

    fun validatePortableSettingsJson(rawJson: String) {
        json.decodeFromString<PortableSettingsPayload>(rawJson)
    }

    /**
     * Imports portable settings JSON from a backup while preserving local encrypted API keys,
     * OMADometer AI credentials, and any device-local backup folder URI.
     */
    suspend fun importPortableSettingsJson(
        rawJson: String,
        notifyWidgetsAndLocale: Boolean = true
    ) {
        val p = json.decodeFromString<PortableSettingsPayload>(rawJson)
        val lang = AppLanguage.fromCode(p.languageCode)
        val backupDow = runCatching { java.time.DayOfWeek.valueOf(p.backupDayOfWeek) }
            .getOrDefault(java.time.DayOfWeek.SUNDAY)

        dataStore.edit { prefs ->
            prefs[Keys.AI_ACCESS_MODE] = p.aiAccessMode.name
            setOrRemoveInt(prefs, Keys.TARGET_CALORIES, p.targetCalories)
            setOrRemoveInt(prefs, Keys.TARGET_PROTEIN, p.targetProteinGrams)
            setOrRemoveInt(prefs, Keys.TARGET_CARBS, p.targetCarbsGrams)
            setOrRemoveInt(prefs, Keys.TARGET_FAT, p.targetFatGrams)
            setOrRemoveInt(prefs, Keys.TARGET_CALORIES_BURNED, p.targetCaloriesBurned)
            setOrRemoveInt(prefs, Keys.TARGET_RESTING_CALORIES, p.targetRestingCalories)
            setOrRemoveInt(prefs, Keys.TARGET_DAILY_DEFICIT, p.targetDailyDeficit)
            setOrRemoveInt(prefs, Keys.TARGET_ACTIVITY_PROTEIN_PCT, p.targetActivityProteinPct)
            setOrRemoveInt(prefs, Keys.TARGET_ACTIVITY_CARBS_PCT, p.targetActivityCarbsPct)
            setOrRemoveInt(prefs, Keys.TARGET_ACTIVITY_FAT_PCT, p.targetActivityFatPct)
            prefs[Keys.SHOW_CALORIES] = p.showCalories
            prefs[Keys.SHOW_BASELINE] = p.showBaseline
            prefs[Keys.SHOW_ACTIVITY] = p.showActivity
            prefs[Keys.SHOW_DAILY_DEFICIT] = p.showDailyDeficit
            prefs[Keys.SHOW_PROTEIN] = p.showProtein
            prefs[Keys.SHOW_CARBS] = p.showCarbs
            prefs[Keys.SHOW_FAT] = p.showFat
            prefs[Keys.SHOW_WEIGHT_GOAL] = p.showWeightGoal
            prefs[Keys.SHOW_FASTING_SCHEDULE] = p.showFastingSchedule
            prefs[Keys.SHOW_DAILY_SUMMARY] = p.showDailySummary
            prefs[Keys.SHOW_TODAY_TAB] = p.showTodayTab
            prefs[Keys.SHOW_WEIGHT_TAB] = p.showWeightTab
            prefs[Keys.TIME_FORMAT] = p.timeFormat.name
            prefs[Keys.DATE_FORMAT] = p.dateFormat.name
            prefs[Keys.FIRST_DAY_OF_WEEK] = p.firstDayOfWeek.name
            prefs[Keys.THEME_PREFERENCE] = p.themePreference.name
            prefs[Keys.MEASUREMENT_UNIT] = p.measurementUnit.name
            setOrRemoveDouble(prefs, Keys.USER_HEIGHT_CM, p.userHeightCm)
            if (p.userBirthDateIso.isNullOrBlank()) prefs.remove(Keys.USER_BIRTH_DATE_ISO) else prefs[Keys.USER_BIRTH_DATE_ISO] = p.userBirthDateIso
            if (p.userSex == null) prefs.remove(Keys.USER_SEX) else prefs[Keys.USER_SEX] = p.userSex.name
            setOrRemoveDouble(prefs, Keys.USER_DESIRED_WEIGHT_KG, p.userDesiredWeightKg)
            if (p.userActivityLevel == null) prefs.remove(Keys.USER_ACTIVITY_LEVEL) else prefs[Keys.USER_ACTIVITY_LEVEL] = p.userActivityLevel.wireName
            prefs[Keys.AUTOMATIC_TARGETS_ENABLED] = p.automaticTargetsEnabled
            if (p.autoTargetsNotes.isNullOrBlank()) prefs.remove(Keys.AUTO_TARGETS_NOTES) else prefs[Keys.AUTO_TARGETS_NOTES] = p.autoTargetsNotes.trim()
            prefs[Keys.OMAD_SCHEDULE_JSON] = json.encodeToString(p.omadSchedule)
            prefs[Keys.PORTION_VIEW_MODE] = p.portionViewMode.name
            prefs[Keys.LANGUAGE_PREFERENCE] = lang.code
            prefs[Keys.WEIGHT_ZOOM_WEEK] = p.weightZoomWeek.coerceIn(1f, 4f)
            prefs[Keys.WEIGHT_ZOOM_MONTH] = p.weightZoomMonth.coerceIn(1f, 4f)
            prefs[Keys.WEIGHT_ZOOM_YEAR] = p.weightZoomYear.coerceIn(1f, 4f)
            prefs[Keys.WEIGHT_PAN_WEEK] = p.weightPanWeek.coerceIn(0f, 1f)
            prefs[Keys.WEIGHT_PAN_MONTH] = p.weightPanMonth.coerceIn(0f, 1f)
            prefs[Keys.WEIGHT_PAN_YEAR] = p.weightPanYear.coerceIn(0f, 1f)
            prefs[Keys.WEIGHT_PERIOD_MODE] = p.weightPeriodMode.name
            prefs[Keys.CALENDAR_PERIOD_MODE] = p.calendarPeriodMode.name
            prefs[Keys.BACKUP_FREQUENCY] = p.backupFrequency.name
            prefs[Keys.BACKUP_MINUTES_OF_DAY] = p.backupMinutesOfDay.coerceIn(0, 1439)
            prefs[Keys.BACKUP_DAY_OF_WEEK] = backupDow.name
        }
        AppLocaleHelper.saveLanguage(appContext, lang)
        if (notifyWidgetsAndLocale) {
            AppLocaleHelper.syncSystemPerAppLocale(appContext, lang)
            OmadWidgetRefresher.refreshAll(appContext)
        }
    }

    fun currentLocalizedContext(): Context =
        AppLocaleHelper.localizedContext(appContext, AppLocaleHelper.readSavedLanguage(appContext))

    private fun parseSettings(prefs: Preferences): AppSettings {
        val records = decodeKeyRecords(prefs[Keys.API_KEYS_JSON])
        val activeId = prefs[Keys.ACTIVE_KEY_ID]?.takeIf { id -> records.any { it.id == id } }
            ?: records.firstOrNull()?.id

        val targets = NutritionTargets(
            calories = prefs[Keys.TARGET_CALORIES],
            proteinGrams = prefs[Keys.TARGET_PROTEIN],
            carbsGrams = prefs[Keys.TARGET_CARBS],
            fatGrams = prefs[Keys.TARGET_FAT],
            caloriesBurned = prefs[Keys.TARGET_CALORIES_BURNED],
            restingCalories = prefs[Keys.TARGET_RESTING_CALORIES],
            dailyDeficitTarget = prefs[Keys.TARGET_DAILY_DEFICIT],
            activityProteinPct = prefs[Keys.TARGET_ACTIVITY_PROTEIN_PCT],
            activityCarbsPct = prefs[Keys.TARGET_ACTIVITY_CARBS_PCT],
            activityFatPct = prefs[Keys.TARGET_ACTIVITY_FAT_PCT]
        )

        val visibility = DashboardVisibilityConfig(
            showCalories = prefs[Keys.SHOW_CALORIES] ?: true,
            showBaseline = prefs[Keys.SHOW_BASELINE] ?: true,
            showActivity = prefs[Keys.SHOW_ACTIVITY] ?: true,
            showDailyDeficit = prefs[Keys.SHOW_DAILY_DEFICIT] ?: true,
            showProtein = prefs[Keys.SHOW_PROTEIN] ?: true,
            showCarbs = prefs[Keys.SHOW_CARBS] ?: true,
            showFat = prefs[Keys.SHOW_FAT] ?: true,
            showWeightGoal = prefs[Keys.SHOW_WEIGHT_GOAL] ?: true,
            showFastingSchedule = prefs[Keys.SHOW_FASTING_SCHEDULE] ?: true,
            showDailySummary = prefs[Keys.SHOW_DAILY_SUMMARY] ?: true,
            showTodayTab = prefs[Keys.SHOW_TODAY_TAB] ?: true,
            showWeightTab = prefs[Keys.SHOW_WEIGHT_TAB] ?: true
        )

        val timeFormat = prefs[Keys.TIME_FORMAT]
            ?.let { raw -> runCatching { TimeFormatPreference.valueOf(raw) }.getOrNull() }
            ?: TimeFormatPreference.MATCH_SYSTEM

        val dateFormat = prefs[Keys.DATE_FORMAT]
            ?.let { raw -> runCatching { DateFormatPreference.valueOf(raw) }.getOrNull() }
            ?: DateFormatPreference.MATCH_SYSTEM

        val firstDayOfWeek = prefs[Keys.FIRST_DAY_OF_WEEK]
            ?.let { raw -> runCatching { FirstDayOfWeekPreference.valueOf(raw) }.getOrNull() }
            ?: FirstDayOfWeekPreference.MATCH_SYSTEM

        val themePreference = prefs[Keys.THEME_PREFERENCE]
            ?.let { raw -> runCatching { ThemePreference.valueOf(raw) }.getOrNull() }
            ?: ThemePreference.MATCH_SYSTEM

        val measurementUnit = prefs[Keys.MEASUREMENT_UNIT]
            ?.let { raw -> runCatching { MeasurementUnitPreference.valueOf(raw) }.getOrNull() }
            ?: MeasurementUnitPreference.MATCH_SYSTEM

        val userSex = prefs[Keys.USER_SEX]
            ?.let { raw -> runCatching { BiologicalSex.valueOf(raw) }.getOrNull() }

        val userActivityLevel = ActivityLevel.fromWireName(prefs[Keys.USER_ACTIVITY_LEVEL])

        val userProfile = UserProfileConfig(
            heightCm = prefs[Keys.USER_HEIGHT_CM],
            birthDateIso = prefs[Keys.USER_BIRTH_DATE_ISO],
            sex = userSex,
            desiredWeightKg = prefs[Keys.USER_DESIRED_WEIGHT_KG],
            activityLevel = userActivityLevel,
            automaticTargetsEnabled = prefs[Keys.AUTOMATIC_TARGETS_ENABLED] ?: false,
            autoTargetsNotes = prefs[Keys.AUTO_TARGETS_NOTES]?.trim()?.takeIf { it.isNotEmpty() }
        )

        val schedule = prefs[Keys.OMAD_SCHEDULE_JSON]
            ?.let { raw -> runCatching { json.decodeFromString<OmadSchedulePayload>(raw).toDomain() }.getOrNull() }
            ?: OmadScheduleConfig()

        val portionViewMode = prefs[Keys.PORTION_VIEW_MODE]
            ?.let { raw -> runCatching { PortionViewMode.valueOf(raw) }.getOrNull() }
            ?: PortionViewMode.FRIENDLY

        val languagePreference = AppLanguage.fromCode(prefs[Keys.LANGUAGE_PREFERENCE])

        val aiAccessMode = prefs[Keys.AI_ACCESS_MODE]
            ?.let { raw -> runCatching { AiAccessMode.valueOf(raw) }.getOrNull() }
            ?: defaultAiAccessMode(hasSavedByokKeys = records.isNotEmpty())

        val builtInUsername = prefs[Keys.BUILT_IN_USERNAME]?.trim()?.lowercase().orEmpty()
        val hasBuiltInPassword = !prefs[Keys.BUILT_IN_PASSWORD_ENC].isNullOrBlank() &&
            !prefs[Keys.BUILT_IN_PASSWORD_IV].isNullOrBlank()
        val builtInStatus = prefs[Keys.BUILT_IN_STATUS]
            ?.let { raw -> runCatching { ApiKeyValidationStatus.valueOf(raw) }.getOrNull() }
            ?: ApiKeyValidationStatus.UNCHECKED
        val hasPlaySubscription = !prefs[Keys.PLAY_SUB_TOKEN_ENC].isNullOrBlank() &&
            !prefs[Keys.PLAY_SUB_TOKEN_IV].isNullOrBlank()
        val builtInConfig = BuiltInAiConfig(
            username = builtInUsername,
            hasPassword = hasBuiltInPassword,
            hasPlaySubscription = hasPlaySubscription,
            playSubscriptionPlanId = prefs[Keys.PLAY_SUB_PLAN_ID],
            validationStatus = builtInStatus,
            validationMessage = prefs[Keys.BUILT_IN_STATUS_MSG],
            dailyUsed = prefs[Keys.BUILT_IN_DAILY_USED],
            dailyLimit = prefs[Keys.BUILT_IN_DAILY_LIMIT]
        )

        val weightZoomWeek = (prefs[Keys.WEIGHT_ZOOM_WEEK] ?: 1f).takeIf { it.isFinite() }?.coerceIn(1f, 4f) ?: 1f
        val weightZoomMonth = (prefs[Keys.WEIGHT_ZOOM_MONTH] ?: 1f).takeIf { it.isFinite() }?.coerceIn(1f, 4f) ?: 1f
        val weightZoomYear = (prefs[Keys.WEIGHT_ZOOM_YEAR] ?: 1f).takeIf { it.isFinite() }?.coerceIn(1f, 4f) ?: 1f
        val weightPanWeek = (prefs[Keys.WEIGHT_PAN_WEEK] ?: 0f).takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0f
        val weightPanMonth = (prefs[Keys.WEIGHT_PAN_MONTH] ?: 0f).takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0f
        val weightPanYear = (prefs[Keys.WEIGHT_PAN_YEAR] ?: 0f).takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0f
        val weightPeriodMode = prefs[Keys.WEIGHT_PERIOD_MODE]
            ?.let { raw -> runCatching { TimePeriodMode.valueOf(raw) }.getOrNull() }
            ?: TimePeriodMode.WEEK
        val calendarPeriodMode = prefs[Keys.CALENDAR_PERIOD_MODE]
            ?.let { raw -> runCatching { TimePeriodMode.valueOf(raw) }.getOrNull() }
            ?: TimePeriodMode.MONTH

        val backupFreq = prefs[Keys.BACKUP_FREQUENCY]
            ?.let { raw -> runCatching { BackupFrequency.valueOf(raw) }.getOrNull() }
            ?: BackupFrequency.OFF
        val backupMinutes = (prefs[Keys.BACKUP_MINUTES_OF_DAY] ?: (3 * 60)).coerceIn(0, 1439)
        val backupDow = prefs[Keys.BACKUP_DAY_OF_WEEK]
            ?.let { raw -> runCatching { java.time.DayOfWeek.valueOf(raw) }.getOrNull() }
            ?: java.time.DayOfWeek.SUNDAY
        val backupConfig = BackupConfig(
            frequency = backupFreq,
            minutesOfDay = backupMinutes,
            dayOfWeek = backupDow,
            folderUri = prefs[Keys.BACKUP_FOLDER_URI],
            folderDisplayName = prefs[Keys.BACKUP_FOLDER_NAME],
            lastAutoBackupEpochMs = prefs[Keys.BACKUP_LAST_AUTO_MS],
            lastManualBackupEpochMs = prefs[Keys.BACKUP_LAST_MANUAL_MS],
            lastBackupError = prefs[Keys.BACKUP_LAST_ERROR],
            nextBackupTriggerEpochMs = prefs[Keys.BACKUP_NEXT_TRIGGER_MS]
        )

        return AppSettings(
            aiAccessMode = aiAccessMode,
            builtInAi = builtInConfig,
            apiKeys = records.map { it.toUi(isActive = it.id == activeId) },
            activeApiKeyId = activeId,
            targets = targets,
            dashboardVisibility = visibility,
            timeFormat = timeFormat,
            dateFormat = dateFormat,
            firstDayOfWeek = firstDayOfWeek,
            themePreference = themePreference,
            measurementUnit = measurementUnit,
            userProfile = userProfile,
            omadSchedule = schedule,
            portionViewMode = portionViewMode,
            languagePreference = languagePreference,
            weightZoomWeek = weightZoomWeek,
            weightZoomMonth = weightZoomMonth,
            weightZoomYear = weightZoomYear,
            weightPanWeek = weightPanWeek,
            weightPanMonth = weightPanMonth,
            weightPanYear = weightPanYear,
            weightPeriodMode = weightPeriodMode,
            calendarPeriodMode = calendarPeriodMode,
            backupConfig = backupConfig,
            legalConsentVersion = prefs[Keys.LEGAL_CONSENT_VERSION] ?: 0
        )
    }

    private fun decodeKeyRecords(raw: String?): List<SavedApiKeyRecord> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching { json.decodeFromString<List<SavedApiKeyRecord>>(raw) }
            .getOrDefault(emptyList())
    }

    private fun SavedApiKeyRecord.toUi(isActive: Boolean): SavedApiKeyUi {
        val masked = if (prefixHint.isNotEmpty()) {
            "${prefixHint}\u2022\u2022\u2022\u2022${last4Chars}"
        } else {
            "\u2022\u2022\u2022\u2022${last4Chars}"
        }
        return SavedApiKeyUi(
            id = id,
            friendlyName = friendlyName,
            maskedPreview = masked,
            isActive = isActive,
            createdAtEpochMs = createdAtEpochMs,
            provider = provider,
            validationStatus = validationStatus,
            validationMessage = validationMessage
        )
    }

    private fun setOrRemoveInt(
        prefs: MutablePreferences,
        key: Preferences.Key<Int>,
        value: Int?
    ) {
        if (value != null && value >= 0) {
            prefs[key] = value
        } else {
            prefs.remove(key)
        }
    }

    private fun setOrRemoveDouble(
        prefs: MutablePreferences,
        key: Preferences.Key<Double>,
        value: Double?
    ) {
        if (value != null && value > 0.0 && value.isFinite()) {
            prefs[key] = value
        } else {
            prefs.remove(key)
        }
    }

    companion object {
        const val CURRENT_LEGAL_CONSENT_VERSION = 1
    }
}