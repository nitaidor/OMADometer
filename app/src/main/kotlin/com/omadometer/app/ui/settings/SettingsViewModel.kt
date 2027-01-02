package com.omadometer.app.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.omadometer.app.R
import com.omadometer.app.data.local.SavedFoodConversionEntity
import com.omadometer.app.data.local.WeighInEntity
import com.omadometer.app.data.preferences.AppSettings
import com.omadometer.app.data.preferences.SettingsRepository
import com.omadometer.app.data.remote.CloudProxyFoodAiClient
import com.omadometer.app.data.remote.FoodAiClient
import com.omadometer.app.data.remote.GeminiApiException
import com.omadometer.app.data.remote.GeminiErrorKind
import com.omadometer.app.data.remote.SavedFoodScanDto
import com.omadometer.app.data.remote.SavedFoodScanMode
import com.omadometer.app.data.repository.AutoTargetsResult
import com.omadometer.app.data.repository.AutomaticTargetsManager
import com.omadometer.app.data.repository.FoodConversionStore
import com.omadometer.app.data.repository.FoodTranslationRepository
import com.omadometer.app.data.repository.MealRepository
import com.omadometer.app.data.repository.WeighInRepository
import com.omadometer.app.domain.logic.FoodNameNormalizer
import com.omadometer.app.domain.logic.SavedFoodMath
import com.omadometer.app.domain.logic.UnitConverter
import com.omadometer.app.domain.model.AiAccessMode
import com.omadometer.app.domain.model.AiProvider
import com.omadometer.app.domain.model.ApiKeyValidationStatus
import com.omadometer.app.domain.model.AppLanguage
import com.omadometer.app.domain.model.DashboardVisibilityConfig
import com.omadometer.app.domain.model.DateFormatPreference
import com.omadometer.app.domain.model.FirstDayOfWeekPreference
import com.omadometer.app.domain.model.FoodBaseline
import com.omadometer.app.domain.model.MeasurementUnitPreference
import com.omadometer.app.domain.model.NutritionTargets
import com.omadometer.app.domain.model.OmadScheduleConfig
import com.omadometer.app.domain.model.ThemePreference
import com.omadometer.app.domain.model.TimeFormatPreference
import com.omadometer.app.domain.model.UserProfileConfig
import com.omadometer.app.notifications.OmadReminderScheduler
import com.omadometer.app.util.AiErrorLocalizer
import com.omadometer.app.util.AppLocaleHelper
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

sealed interface SavedFoodSaveOutcome {
    data object Success : SavedFoodSaveOutcome
    data class Error(val message: String, val needsAiSettings: Boolean = false) : SavedFoodSaveOutcome
}

data class ScannedSavedFoodDraft(
    val id: String,
    val englishName: String,
    val localizedName: String,
    val englishFriendlyUnit: String,
    val localizedFriendlyUnit: String,
    val baseline: FoodBaseline,
    val isExistingDuplicate: Boolean,
    val selected: Boolean,
    val nameEdited: Boolean = false,
    val unitEdited: Boolean = false
)

sealed interface SavedFoodPhotoScanOutcome {
    data class Success(val drafts: List<ScannedSavedFoodDraft>) : SavedFoodPhotoScanOutcome
    data class Error(val message: String, val needsAiSettings: Boolean = false) : SavedFoodPhotoScanOutcome
}

sealed interface SavedFoodBatchSaveOutcome {
    data class Success(val savedCount: Int) : SavedFoodBatchSaveOutcome
    data class Error(val message: String, val needsAiSettings: Boolean = false) : SavedFoodBatchSaveOutcome
}

sealed interface LanguageSwitchState {
    data object Idle : LanguageSwitchState
    data class ConfirmTranslation(
        val targetLanguage: AppLanguage,
        val effectiveLanguage: AppLanguage,
        val savedFoodCount: Int,
        val requestCount: Int,
        val isBuiltInAi: Boolean,
        val missingTerms: List<String>
    ) : LanguageSwitchState
    data class Translating(
        val targetLanguage: AppLanguage,
        val effectiveLanguage: AppLanguage,
        val completedBatches: Int,
        val totalBatches: Int
    ) : LanguageSwitchState
    data class BlockedNoAi(
        val targetLanguage: AppLanguage,
        val effectiveLanguage: AppLanguage,
        val savedFoodCount: Int
    ) : LanguageSwitchState
    data class Error(
        val targetLanguage: AppLanguage,
        val message: String
    ) : LanguageSwitchState
}

private data class SettingsMetaUi(
    val isCalculating: Boolean,
    val statusMessage: String?,
    val statusMessageId: Long,
    val isBuiltInSigningIn: Boolean,
    val builtInSignInError: String?,
    val languageSwitchState: LanguageSwitchState
)

data class SettingsUiState(
    val isLoaded: Boolean = false,
    val settings: AppSettings = AppSettings(),
    val savedChartItems: List<SavedFoodConversionEntity> = emptyList(),
    val latestWeighIn: WeighInEntity? = null,
    val isAutoTargetsCalculating: Boolean = false,
    val statusMessage: String? = null,
    val statusMessageId: Long = 0L,
    val isBuiltInSigningIn: Boolean = false,
    val builtInSignInError: String? = null,
    val languageSwitchState: LanguageSwitchState = LanguageSwitchState.Idle
)

class SettingsViewModel(
    private val settingsRepository: SettingsRepository,
    private val mealRepository: MealRepository,
    private val foodConversionRepository: FoodConversionStore,
    private val foodTranslationRepository: FoodTranslationRepository,
    private val weighInRepository: WeighInRepository,
    private val foodAiClient: FoodAiClient,
    private val automaticTargetsManager: AutomaticTargetsManager,
    private val reminderScheduler: OmadReminderScheduler
) : ViewModel() {

    private var statusMessageSeq = 0L
    private val statusMessageFlow = MutableStateFlow<Pair<Long, String>?>(null)
    private val builtInSigningInFlow = MutableStateFlow(false)
    private val builtInSignInErrorFlow = MutableStateFlow<String?>(null)
    private val languageSwitchStateFlow = MutableStateFlow<LanguageSwitchState>(LanguageSwitchState.Idle)
    private var languageTranslationJob: Job? = null

    private fun emitStatus(message: String) {
        statusMessageSeq += 1L
        statusMessageFlow.value = statusMessageSeq to message
    }

    private val builtInAuthUiFlow = combine(
        builtInSigningInFlow,
        builtInSignInErrorFlow
    ) { isSigningIn, signInError -> isSigningIn to signInError }
    private val metaUiFlow = combine(
        automaticTargetsManager.isCalculating,
        statusMessageFlow,
        builtInAuthUiFlow,
        languageSwitchStateFlow
    ) { isCalculating, messageEvent, authUi, langState ->
        SettingsMetaUi(
            isCalculating = isCalculating,
            statusMessage = messageEvent?.second,
            statusMessageId = messageEvent?.first ?: 0L,
            isBuiltInSigningIn = authUi.first,
            builtInSignInError = authUi.second,
            languageSwitchState = langState
        )
    }
    private val settingsMutationMutex = Mutex()

    val uiState: StateFlow<SettingsUiState> = combine(
        settingsRepository.settingsFlow,
        foodConversionRepository.observeAll(),
        weighInRepository.observeLatestWeighInOverall(),
        metaUiFlow
    ) { settings, chartItems, latestWeighIn, meta ->
        SettingsUiState(
            isLoaded = true,
            settings = settings,
            savedChartItems = chartItems,
            latestWeighIn = latestWeighIn,
            isAutoTargetsCalculating = meta.isCalculating,
            statusMessage = meta.statusMessage,
            statusMessageId = meta.statusMessageId,
            isBuiltInSigningIn = meta.isBuiltInSigningIn,
            builtInSignInError = meta.builtInSignInError,
            languageSwitchState = meta.languageSwitchState
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SettingsUiState())

    private fun str(resId: Int, vararg formatArgs: Any): String {
        val ctx = settingsRepository.currentLocalizedContext()
        return if (formatArgs.isEmpty()) ctx.getString(resId) else ctx.getString(resId, *formatArgs)
    }

    fun dismissStatusMessage() {
        statusMessageFlow.value = null
    }

    fun showStatusMessage(message: String) {
        emitStatus(message)
    }

    fun updateAiAccessMode(mode: AiAccessMode) {
        viewModelScope.launch {
            settingsRepository.updateAiAccessMode(mode)
        }
    }

    fun clearBuiltInSignInError() {
        builtInSignInErrorFlow.value = null
    }

    fun signInBuiltInAi(username: String, password: String, onSuccess: () -> Unit) {
        val cleanUser = username.trim().lowercase()
        if (cleanUser.isEmpty() || password.isEmpty()) {
            builtInSignInErrorFlow.value = str(R.string.vm_empty_credentials)
            return
        }
        viewModelScope.launch {
            builtInSigningInFlow.value = true
            builtInSignInErrorFlow.value = null

            val encoded = CloudProxyFoodAiClient.encodeCredentials(cleanUser, password)
            val checkOutcome = runCatching {
                foodAiClient.validateApiKey(encoded, AiProvider.BUILT_IN)
            }
            val result = checkOutcome.getOrNull()
            if (result != null &&
                (result.status == ApiKeyValidationStatus.VALID ||
                    result.status == ApiKeyValidationStatus.RATE_LIMITED)
            ) {
                runCatching {
                    settingsRepository.saveBuiltInCredentials(cleanUser, password)
                    settingsRepository.updateBuiltInAiStatus(
                        status = result.status,
                        message = result.message
                    )
                    settingsRepository.updateAiAccessMode(AiAccessMode.BUILT_IN)
                }.onSuccess {
                    builtInSigningInFlow.value = false
                    builtInSignInErrorFlow.value = null
                    emitStatus(str(R.string.vm_signed_in_as, cleanUser))
                    onSuccess()
                }.onFailure { err ->
                    builtInSigningInFlow.value = false
                    builtInSignInErrorFlow.value = err.localizedMessage ?: str(R.string.vm_error_save_creds)
                }
            } else {
                val localizedCtx = settingsRepository.currentLocalizedContext()
                val errMsg = if (result != null) {
                    AiErrorLocalizer.localizeStatus(
                        context = localizedCtx,
                        status = result.status,
                        rawMessage = result.message,
                        isAccount = true
                    )
                } else {
                    AiErrorLocalizer.localizeNetworkOrServerMessage(
                        context = localizedCtx,
                        rawMessage = checkOutcome.exceptionOrNull()?.localizedMessage
                    ) ?: str(R.string.vm_invalid_credentials)
                }
                builtInSigningInFlow.value = false
                builtInSignInErrorFlow.value = errMsg
            }
        }
    }

    fun checkBuiltInAi() {
        viewModelScope.launch {
            verifyBuiltInAi(emitStatusSnackbar = true)
        }
    }

    fun signOutBuiltInAi() {
        viewModelScope.launch {
            settingsRepository.clearBuiltInCredentials()
            val updated = settingsRepository.getCurrentSettings()
            if (updated.aiAccessMode == AiAccessMode.BUILT_IN && updated.apiKeys.isNotEmpty()) {
                settingsRepository.updateAiAccessMode(AiAccessMode.BYOK)
            }
            builtInSignInErrorFlow.value = null
            emitStatus(str(R.string.vm_signed_out))
        }
    }

    private suspend fun verifyBuiltInAi(emitStatusSnackbar: Boolean = false) {
        settingsRepository.updateBuiltInAiStatus(
            status = ApiKeyValidationStatus.CHECKING,
            message = str(R.string.vm_verifying_account)
        )
        val encoded = settingsRepository.getBuiltInEncodedCredentials()
        if (encoded == null) {
            val msg = str(R.string.vm_error_decrypt_creds)
            settingsRepository.updateBuiltInAiStatus(
                status = ApiKeyValidationStatus.INVALID,
                message = msg
            )
            if (emitStatusSnackbar) emitStatus(msg)
            return
        }
        val result = foodAiClient.validateApiKey(encoded, AiProvider.BUILT_IN)
        settingsRepository.updateBuiltInAiStatus(
            status = result.status,
            message = result.message
        )
        if (emitStatusSnackbar &&
            result.status != ApiKeyValidationStatus.VALID
        ) {
            emitStatus(
                AiErrorLocalizer.localizeStatus(
                    context = settingsRepository.currentLocalizedContext(),
                    status = result.status,
                    rawMessage = result.message,
                    isAccount = true
                )
            )
        }
    }

    fun addApiKey(plainKey: String, friendlyName: String?, provider: AiProvider = AiProvider.GEMINI) {
        val trimmed = plainKey.trim()
        if (trimmed.isEmpty()) {
            emitStatus(str(R.string.vm_empty_api_key))
            return
        }
        viewModelScope.launch {
            runCatching {
                val created = settingsRepository.addApiKey(trimmed, friendlyName, provider)
                settingsRepository.updateAiAccessMode(AiAccessMode.BYOK)
                created
            }.onSuccess { created ->
                emitStatus(str(R.string.vm_saved_checking_key, created.friendlyName))
                verifyKeyById(created.id)
            }.onFailure { err ->
                emitStatus(err.localizedMessage ?: str(R.string.vm_error_encrypt_key))
            }
        }
    }

    fun renameApiKey(id: String, newName: String) {
        viewModelScope.launch {
            settingsRepository.renameApiKey(id, newName)
        }
    }

    fun setActiveApiKey(id: String) {
        viewModelScope.launch {
            settingsRepository.setActiveApiKey(id)
            verifyKeyById(id)
        }
    }

    fun checkApiKey(id: String) {
        viewModelScope.launch {
            verifyKeyById(id)
        }
    }

    fun checkActiveApiKey() {
        val activeId = uiState.value.settings.activeApiKeyId ?: return
        checkApiKey(activeId)
    }

    private suspend fun verifyKeyById(id: String) {
        settingsRepository.updateApiKeyStatus(
            id = id,
            status = ApiKeyValidationStatus.CHECKING,
            message = str(R.string.vm_checking_key)
        )
        val keyPair = settingsRepository.getApiKeyWithProviderById(id)
        if (keyPair == null) {
            settingsRepository.updateApiKeyStatus(
                id = id,
                status = ApiKeyValidationStatus.INVALID,
                message = str(R.string.vm_error_decrypt_key)
            )
            return
        }
        val (provider, plain) = keyPair
        val result = foodAiClient.validateApiKey(plain, provider)
        settingsRepository.updateApiKeyStatus(
            id = id,
            status = result.status,
            message = result.message
        )
    }

    fun deleteApiKey(id: String) {
        viewModelScope.launch {
            settingsRepository.deleteApiKey(id)
            val updated = settingsRepository.getCurrentSettings()
            if (updated.aiAccessMode == AiAccessMode.BYOK &&
                updated.apiKeys.isEmpty() &&
                updated.builtInAi.isUsable
            ) {
                settingsRepository.updateAiAccessMode(AiAccessMode.BUILT_IN)
            }
        }
    }

    fun updateUserProfile(updatedProfile: UserProfileConfig) {
        viewModelScope.launch {
            settingsRepository.updateUserProfile(updatedProfile)
            if (updatedProfile.automaticTargetsEnabled) {
                runAutoTargetsRecalculation(savedPrefix = str(R.string.vm_profile_saved))
            } else {
                emitStatus(str(R.string.vm_profile_saved))
            }
        }
    }

    fun setAutomaticTargetsEnabled(enabled: Boolean) {
        viewModelScope.launch {
            val current = settingsRepository.getCurrentSettings()
            val updated = current.userProfile.copy(automaticTargetsEnabled = enabled)
            settingsRepository.updateUserProfile(updated)
            if (enabled) {
                runAutoTargetsRecalculation(savedPrefix = null)
            } else {
                emitStatus(str(R.string.vm_auto_targets_disabled))
            }
        }
    }

    fun recalculateAutomaticTargetsNow() {
        viewModelScope.launch {
            runAutoTargetsRecalculation(savedPrefix = null)
        }
    }

    fun updateAutoTargetsNotes(notes: String?) {
        viewModelScope.launch {
            val cleaned = notes?.trim()?.takeIf { it.isNotEmpty() }
            val current = settingsRepository.getCurrentSettings()
            val updated = current.userProfile.copy(autoTargetsNotes = cleaned)
            settingsRepository.updateUserProfile(updated)
            if (updated.automaticTargetsEnabled) {
                runAutoTargetsRecalculation(savedPrefix = str(R.string.vm_ai_notes_saved))
            } else {
                emitStatus(str(R.string.vm_ai_notes_saved))
            }
        }
    }

    private suspend fun runAutoTargetsRecalculation(savedPrefix: String?) {
        when (val result = automaticTargetsManager.recalculateIfEnabled()) {
            AutoTargetsResult.Disabled -> {
                if (savedPrefix != null) emitStatus(savedPrefix)
            }
            is AutoTargetsResult.MissingProfile -> {
                val missingList = result.missingFields.joinToString(", ")
                emitStatus(
                    listOfNotNull(
                        savedPrefix,
                        str(R.string.vm_add_missing_targets, missingList)
                    ).joinToString(" ")
                )
            }
            is AutoTargetsResult.Updated -> {
                emitStatus(
                    listOfNotNull(
                        savedPrefix,
                        str(R.string.vm_ai_targets_updated)
                    ).joinToString(" ")
                )
            }
            is AutoTargetsResult.Failed -> {
                emitStatus(
                    listOfNotNull(
                        savedPrefix,
                        result.message
                    ).joinToString(" ")
                )
            }
        }
    }

    fun updateTargets(newTargets: NutritionTargets) {
        viewModelScope.launch {
            settingsMutationMutex.withLock {
                val current = settingsRepository.getCurrentSettings()
                mealRepository.updateTodayAndFreezePastDays(
                    today = LocalDate.now(),
                    previousSchedule = current.omadSchedule,
                    previousTargets = current.targets,
                    newSchedule = current.omadSchedule,
                    newTargets = newTargets
                )
                settingsRepository.updateTargets(newTargets)
                emitStatus(str(R.string.vm_daily_targets_saved))
            }
        }
    }

    fun updateDashboardVisibility(config: DashboardVisibilityConfig) {
        viewModelScope.launch {
            settingsRepository.updateDashboardVisibility(config)
        }
    }

    fun updateThemePreference(preference: ThemePreference) {
        viewModelScope.launch {
            settingsRepository.updateThemePreference(preference)
        }
    }

    fun updateMeasurementUnit(preference: MeasurementUnitPreference) {
        viewModelScope.launch {
            settingsRepository.updateMeasurementUnit(preference)
        }
    }

    fun updateTimeFormat(preference: TimeFormatPreference) {
        viewModelScope.launch {
            val current = settingsRepository.getCurrentSettings()
            settingsRepository.updateTimeFormat(preference)
            reminderScheduler.rescheduleAll(
                config = current.omadSchedule,
                timeFormat = preference
            )
        }
    }

    fun updateDateFormat(preference: DateFormatPreference) {
        viewModelScope.launch {
            settingsRepository.updateDateFormat(preference)
        }
    }

    fun updateFirstDayOfWeek(preference: FirstDayOfWeekPreference) {
        viewModelScope.launch {
            settingsRepository.updateFirstDayOfWeek(preference)
        }
    }

    fun updateOmadSchedule(newSchedule: OmadScheduleConfig) {
        viewModelScope.launch {
            settingsMutationMutex.withLock {
                val current = settingsRepository.getCurrentSettings()
                mealRepository.updateTodayAndFreezePastDays(
                    today = LocalDate.now(),
                    previousSchedule = current.omadSchedule,
                    previousTargets = current.targets,
                    newSchedule = newSchedule,
                    newTargets = current.targets
                )
                settingsRepository.updateOmadSchedule(newSchedule)
                reminderScheduler.rescheduleAll(
                    config = newSchedule,
                    timeFormat = current.timeFormat
                )
            }
        }
    }

    fun deleteSavedFood(normalizedName: String) {
        viewModelScope.launch {
            foodConversionRepository.deleteEntry(normalizedName)
        }
    }

    fun deleteSavedFoods(normalizedNames: List<String>) {
        if (normalizedNames.isEmpty()) return
        viewModelScope.launch {
            normalizedNames.forEach { name ->
                foodConversionRepository.deleteEntry(name)
            }
        }
    }

    fun clearSavedChart() {
        viewModelScope.launch {
            foodConversionRepository.clearAll()
            emitStatus(str(R.string.vm_saved_chart_cleared))
        }
    }

    suspend fun saveManualOrEditedSavedFood(
        existingEntity: SavedFoodConversionEntity?,
        enteredName: String,
        enteredFriendlyUnit: String,
        detailedAmount: Double?,
        detailedUnit: String,
        calories: Double?,
        proteinGrams: Double?,
        carbsGrams: Double?,
        fatGrams: Double?
    ): SavedFoodSaveOutcome {
        val cleanName = FoodTranslationRepository.canonicalKey(enteredName)
        val cleanUnit = FoodTranslationRepository.canonicalKey(enteredFriendlyUnit)
        if (cleanName.isEmpty()) {
            return SavedFoodSaveOutcome.Error(str(R.string.saved_chart_name_required))
        }
        if (cleanUnit.isEmpty()) {
            return SavedFoodSaveOutcome.Error(str(R.string.saved_chart_unit_required))
        }
        if (detailedAmount == null || !detailedAmount.isFinite() || detailedAmount <= 0.0) {
            return SavedFoodSaveOutcome.Error(str(R.string.saved_chart_amount_invalid))
        }
        val cal = (calories ?: 0.0).takeIf { it.isFinite() && it >= 0.0 } ?: 0.0
        val p = (proteinGrams ?: 0.0).takeIf { it.isFinite() && it >= 0.0 } ?: 0.0
        val c = (carbsGrams ?: 0.0).takeIf { it.isFinite() && it >= 0.0 } ?: 0.0
        val f = (fatGrams ?: 0.0).takeIf { it.isFinite() && it >= 0.0 } ?: 0.0

        val settings = settingsRepository.getCurrentSettings()
        val sysLocale = AppLocaleHelper.systemLocale()
        val effectiveLang = settings.languagePreference.resolveEffective(sysLocale)
        val localizedCtx = settingsRepository.currentLocalizedContext()

        val finalEnglishName: String
        val finalEnglishUnit: String
        var translationsToSave: Map<String, String> = emptyMap()

        if (effectiveLang == AppLanguage.EN) {
            finalEnglishName = cleanName
            finalEnglishUnit = cleanUnit
        } else {
            val currentTranslations = foodTranslationRepository.getTranslationsMap(effectiveLang)
            val prevLocName = existingEntity?.let {
                FoodTranslationRepository.localize(it.displayName, currentTranslations)
            }
            val prevLocUnit = existingEntity?.let {
                FoodTranslationRepository.localize(it.friendlyUnit, currentTranslations)
            }
            val nameChanged = existingEntity == null || cleanName != prevLocName
            val unitChanged = existingEntity == null || cleanUnit != prevLocUnit

            if (!nameChanged && !unitChanged && existingEntity != null) {
                finalEnglishName = existingEntity.displayName
                finalEnglishUnit = existingEntity.friendlyUnit
            } else {
                val termsToTranslate = buildList {
                    if (nameChanged) add(cleanName)
                    if (unitChanged) add(cleanUnit)
                }.distinct()
                val keyPair = settingsRepository.getActiveApiKeyWithProvider()
                if (!settings.hasActiveAiCredential || keyPair == null) {
                    return SavedFoodSaveOutcome.Error(
                        message = str(R.string.saved_chart_ai_required_to_translate),
                        needsAiSettings = true
                    )
                }
                val translatedMap = try {
                    foodAiClient.translateFoodTerms(
                        apiKey = keyPair.second,
                        englishTerms = termsToTranslate,
                        targetLanguage = AppLanguage.EN,
                        provider = keyPair.first
                    )
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (e: GeminiApiException) {
                    syncKeyStatusAfterLanguageError(settings, e.kind, e.message)
                    return SavedFoodSaveOutcome.Error(
                        message = AiErrorLocalizer.localizeException(
                            context = localizedCtx,
                            error = e,
                            isBuiltInMode = settings.aiAccessMode == AiAccessMode.BUILT_IN
                        ),
                        needsAiSettings = e.kind == GeminiErrorKind.UNAUTHORIZED
                    )
                } catch (e: Exception) {
                    return SavedFoodSaveOutcome.Error(
                        message = AiErrorLocalizer.localizeNetworkOrServerMessage(
                            context = localizedCtx,
                            rawMessage = e.localizedMessage
                        ) ?: str(R.string.saved_chart_translate_failed)
                    )
                }

                val enName = if (nameChanged) {
                    translatedMap[cleanName]?.let { FoodTranslationRepository.canonicalKey(it) }
                        ?.takeIf { it.isNotEmpty() }
                        ?: return SavedFoodSaveOutcome.Error(str(R.string.saved_chart_translate_failed))
                } else {
                    existingEntity!!.displayName
                }
                val enUnit = if (unitChanged) {
                    translatedMap[cleanUnit]?.let { FoodTranslationRepository.canonicalKey(it) }
                        ?.takeIf { it.isNotEmpty() }
                        ?: return SavedFoodSaveOutcome.Error(str(R.string.saved_chart_translate_failed))
                } else {
                    existingEntity!!.friendlyUnit
                }
                finalEnglishName = enName
                finalEnglishUnit = enUnit
                translationsToSave = buildMap {
                    if (nameChanged) put(enName, cleanName)
                    if (unitChanged) put(enUnit, cleanUnit)
                }
            }
        }

        val newNormalized = FoodNameNormalizer.normalize(finalEnglishName)
        if (newNormalized.isEmpty()) {
            return SavedFoodSaveOutcome.Error(str(R.string.saved_chart_name_required))
        }
        if (existingEntity == null || existingEntity.normalizedName != newNormalized) {
            val conflict = foodConversionRepository.getAllList()
                .firstOrNull { it.normalizedName == newNormalized }
            if (conflict != null) {
                return SavedFoodSaveOutcome.Error(str(R.string.saved_chart_duplicate_name))
            }
        }

        val baseline = SavedFoodMath.fromPerBasisToBaseline(
            friendlyUnit = finalEnglishUnit,
            amountPerFriendlyUnit = detailedAmount,
            displayUnit = detailedUnit,
            caloriesPerBasis = cal,
            proteinPerBasis = p,
            carbsPerBasis = c,
            fatPerBasis = f
        )

        foodConversionRepository.replaceEntry(
            oldNormalizedName = existingEntity?.normalizedName,
            newDisplayName = finalEnglishName,
            baseline = baseline
        )
        if (translationsToSave.isNotEmpty()) {
            foodTranslationRepository.saveTranslations(effectiveLang, translationsToSave)
        }
        return SavedFoodSaveOutcome.Success
    }

    suspend fun scanSavedFoodsFromPhoto(
        jpegBase64: String,
        mode: SavedFoodScanMode,
        userNote: String?
    ): SavedFoodPhotoScanOutcome {
        val settings = settingsRepository.getCurrentSettings()
        val sysLocale = AppLocaleHelper.systemLocale()
        val effectiveLang = settings.languagePreference.resolveEffective(sysLocale)
        val localizedCtx = settingsRepository.currentLocalizedContext()
        val keyPair = settingsRepository.getActiveApiKeyWithProvider()
        if (!settings.hasActiveAiCredential || keyPair == null) {
            return SavedFoodPhotoScanOutcome.Error(
                message = AiErrorLocalizer.localizeException(
                    context = localizedCtx,
                    error = GeminiApiException(
                        kind = GeminiErrorKind.MISSING_API_KEY,
                        message = "Missing AI credential"
                    ),
                    isBuiltInMode = settings.aiAccessMode == AiAccessMode.BUILT_IN
                ),
                needsAiSettings = true
            )
        }

        val dto = try {
            foodAiClient.scanSavedFoodsFromPhoto(
                apiKey = keyPair.second,
                jpegBase64 = jpegBase64,
                mimeType = "image/jpeg",
                mode = mode,
                userNote = userNote?.trim()?.takeIf { it.isNotEmpty() },
                provider = keyPair.first,
                targetLanguage = effectiveLang
            )
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (e: GeminiApiException) {
            syncKeyStatusAfterLanguageError(settings, e.kind, e.message)
            return SavedFoodPhotoScanOutcome.Error(
                message = AiErrorLocalizer.localizeException(
                    context = localizedCtx,
                    error = e,
                    isBuiltInMode = settings.aiAccessMode == AiAccessMode.BUILT_IN
                ),
                needsAiSettings = e.kind == GeminiErrorKind.UNAUTHORIZED
            )
        } catch (e: Exception) {
            return SavedFoodPhotoScanOutcome.Error(
                message = AiErrorLocalizer.localizeNetworkOrServerMessage(
                    context = localizedCtx,
                    rawMessage = e.localizedMessage
                ) ?: str(R.string.saved_chart_scan_empty_error)
            )
        }

        return buildSavedFoodDraftsOutcome(
            dto = dto,
            effectiveLang = effectiveLang,
            emptyErrorResId = R.string.saved_chart_scan_empty_error
        )
    }

    suspend fun scanSavedFoodsFromText(
        rawFoodsText: String,
        mode: SavedFoodScanMode
    ): SavedFoodPhotoScanOutcome {
        val trimmed = rawFoodsText.trim()
        if (trimmed.isEmpty()) {
            return SavedFoodPhotoScanOutcome.Error(str(R.string.saved_chart_text_empty_error))
        }

        val settings = settingsRepository.getCurrentSettings()
        val sysLocale = AppLocaleHelper.systemLocale()
        val effectiveLang = settings.languagePreference.resolveEffective(sysLocale)
        val localizedCtx = settingsRepository.currentLocalizedContext()
        val keyPair = settingsRepository.getActiveApiKeyWithProvider()
        if (!settings.hasActiveAiCredential || keyPair == null) {
            return SavedFoodPhotoScanOutcome.Error(
                message = AiErrorLocalizer.localizeException(
                    context = localizedCtx,
                    error = GeminiApiException(
                        kind = GeminiErrorKind.MISSING_API_KEY,
                        message = "Missing AI credential"
                    ),
                    isBuiltInMode = settings.aiAccessMode == AiAccessMode.BUILT_IN
                ),
                needsAiSettings = true
            )
        }

        val dto = try {
            foodAiClient.scanSavedFoodsFromText(
                apiKey = keyPair.second,
                rawFoodsText = trimmed,
                mode = mode,
                provider = keyPair.first,
                targetLanguage = effectiveLang
            )
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (e: GeminiApiException) {
            syncKeyStatusAfterLanguageError(settings, e.kind, e.message)
            return SavedFoodPhotoScanOutcome.Error(
                message = AiErrorLocalizer.localizeException(
                    context = localizedCtx,
                    error = e,
                    isBuiltInMode = settings.aiAccessMode == AiAccessMode.BUILT_IN
                ),
                needsAiSettings = e.kind == GeminiErrorKind.UNAUTHORIZED
            )
        } catch (e: Exception) {
            return SavedFoodPhotoScanOutcome.Error(
                message = AiErrorLocalizer.localizeNetworkOrServerMessage(
                    context = localizedCtx,
                    rawMessage = e.localizedMessage
                ) ?: str(R.string.saved_chart_text_empty_error)
            )
        }

        return buildSavedFoodDraftsOutcome(
            dto = dto,
            effectiveLang = effectiveLang,
            emptyErrorResId = R.string.saved_chart_text_empty_error
        )
    }

    private suspend fun buildSavedFoodDraftsOutcome(
        dto: SavedFoodScanDto,
        effectiveLang: AppLanguage,
        emptyErrorResId: Int
    ): SavedFoodPhotoScanOutcome {
        if (dto.items.isEmpty()) {
            return SavedFoodPhotoScanOutcome.Error(str(emptyErrorResId))
        }

        val existingByNorm = foodConversionRepository.getAllList().associateBy { it.normalizedName }
        val drafts = dto.items.mapIndexedNotNull { idx, item ->
            val enName = FoodTranslationRepository.canonicalKey(item.name)
            if (enName.isEmpty()) return@mapIndexedNotNull null
            val enUnit = FoodTranslationRepository.canonicalKey(item.friendlyUnit).ifEmpty { "serving" }
            val locName = if (effectiveLang != AppLanguage.EN) {
                item.nameLocalized?.trim()?.takeIf { it.isNotEmpty() } ?: enName
            } else {
                enName
            }
            val locUnit = if (effectiveLang != AppLanguage.EN) {
                item.friendlyUnitLocalized?.trim()?.takeIf { it.isNotEmpty() } ?: enUnit
            } else {
                enUnit
            }
            val rawBaseline = item.toBaseline()
            val factor = if (rawBaseline.friendlyAmount > 0.0) rawBaseline.friendlyAmount else 1.0
            val oneUnitBaseline = UnitConverter.canonicalizeFoodBaseline(
                rawBaseline.copy(
                    friendlyAmount = 1.0,
                    friendlyUnit = enUnit,
                    detailedAmount = rawBaseline.detailedAmount / factor,
                    calories = rawBaseline.calories / factor,
                    proteinGrams = rawBaseline.proteinGrams / factor,
                    carbsGrams = rawBaseline.carbsGrams / factor,
                    fatGrams = rawBaseline.fatGrams / factor
                )
            )
            val candidateKeys = FoodNameNormalizer.candidateKeys(enName)
            val isDuplicate = candidateKeys.any { existingByNorm.containsKey(it) }
            ScannedSavedFoodDraft(
                id = "${idx}_${enName}_${System.nanoTime()}",
                englishName = enName,
                localizedName = locName,
                englishFriendlyUnit = enUnit,
                localizedFriendlyUnit = locUnit,
                baseline = oneUnitBaseline,
                isExistingDuplicate = isDuplicate,
                selected = !isDuplicate
            )
        }

        if (drafts.isEmpty()) {
            return SavedFoodPhotoScanOutcome.Error(str(emptyErrorResId))
        }
        return SavedFoodPhotoScanOutcome.Success(drafts)
    }

    suspend fun saveScannedSavedFoods(
        drafts: List<ScannedSavedFoodDraft>
    ): SavedFoodBatchSaveOutcome {
        val selected = drafts.filter { it.selected }
        if (selected.isEmpty()) {
            return SavedFoodBatchSaveOutcome.Success(0)
        }

        val settings = settingsRepository.getCurrentSettings()
        val sysLocale = AppLocaleHelper.systemLocale()
        val effectiveLang = settings.languagePreference.resolveEffective(sysLocale)
        val localizedCtx = settingsRepository.currentLocalizedContext()

        val termsToTranslate = if (effectiveLang != AppLanguage.EN) {
            buildList {
                selected.forEach { d ->
                    if (d.nameEdited) add(FoodTranslationRepository.canonicalKey(d.localizedName))
                    if (d.unitEdited) add(FoodTranslationRepository.canonicalKey(d.localizedFriendlyUnit))
                }
            }.filter { it.isNotEmpty() }.distinct()
        } else {
            emptyList()
        }

        val translatedToEnglish: Map<String, String> = if (termsToTranslate.isNotEmpty()) {
            val keyPair = settingsRepository.getActiveApiKeyWithProvider()
            if (!settings.hasActiveAiCredential || keyPair == null) {
                return SavedFoodBatchSaveOutcome.Error(
                    message = str(R.string.saved_chart_ai_required_to_translate),
                    needsAiSettings = true
                )
            }
            try {
                foodAiClient.translateFoodTerms(
                    apiKey = keyPair.second,
                    englishTerms = termsToTranslate,
                    targetLanguage = AppLanguage.EN,
                    provider = keyPair.first
                )
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (e: GeminiApiException) {
                syncKeyStatusAfterLanguageError(settings, e.kind, e.message)
                return SavedFoodBatchSaveOutcome.Error(
                    message = AiErrorLocalizer.localizeException(
                        context = localizedCtx,
                        error = e,
                        isBuiltInMode = settings.aiAccessMode == AiAccessMode.BUILT_IN
                    ),
                    needsAiSettings = e.kind == GeminiErrorKind.UNAUTHORIZED
                )
            } catch (e: Exception) {
                return SavedFoodBatchSaveOutcome.Error(
                    message = AiErrorLocalizer.localizeNetworkOrServerMessage(
                        context = localizedCtx,
                        rawMessage = e.localizedMessage
                    ) ?: str(R.string.saved_chart_translate_failed)
                )
            }
        } else {
            emptyMap()
        }

        val translationsToSave = linkedMapOf<String, String>()
        var savedCount = 0
        for (draft in selected) {
            val cleanLocName = FoodTranslationRepository.canonicalKey(draft.localizedName)
            val cleanLocUnit = FoodTranslationRepository.canonicalKey(draft.localizedFriendlyUnit)
            if (cleanLocName.isEmpty() || cleanLocUnit.isEmpty()) continue

            val finalEnName = when {
                effectiveLang == AppLanguage.EN -> cleanLocName
                draft.nameEdited -> translatedToEnglish[cleanLocName]
                    ?.let { FoodTranslationRepository.canonicalKey(it) }
                    ?.takeIf { it.isNotEmpty() }
                    ?: return SavedFoodBatchSaveOutcome.Error(str(R.string.saved_chart_translate_failed))
                else -> draft.englishName
            }
            val finalEnUnit = when {
                effectiveLang == AppLanguage.EN -> cleanLocUnit
                draft.unitEdited -> translatedToEnglish[cleanLocUnit]
                    ?.let { FoodTranslationRepository.canonicalKey(it) }
                    ?.takeIf { it.isNotEmpty() }
                    ?: return SavedFoodBatchSaveOutcome.Error(str(R.string.saved_chart_translate_failed))
                else -> draft.englishFriendlyUnit
            }

            val finalBaseline = UnitConverter.canonicalizeFoodBaseline(
                draft.baseline.copy(friendlyUnit = finalEnUnit)
            )
            foodConversionRepository.saveFromAddLookup(finalEnName, finalBaseline)
            if (effectiveLang != AppLanguage.EN) {
                translationsToSave[finalEnName] = cleanLocName
                translationsToSave[finalEnUnit] = cleanLocUnit
            }
            savedCount++
        }

        if (effectiveLang != AppLanguage.EN && translationsToSave.isNotEmpty()) {
            foodTranslationRepository.saveTranslations(effectiveLang, translationsToSave)
        }
        return SavedFoodBatchSaveOutcome.Success(savedCount)
    }

    fun dismissLanguageDialog() {
        if (languageSwitchStateFlow.value !is LanguageSwitchState.Translating) {
            languageSwitchStateFlow.value = LanguageSwitchState.Idle
        }
    }

    fun requestLanguageChange(targetLanguage: AppLanguage) {
        if (languageSwitchStateFlow.value is LanguageSwitchState.Translating) return
        viewModelScope.launch {
            val settings = settingsRepository.getCurrentSettings()
            if (targetLanguage == settings.languagePreference) return@launch

            val sysLocale = AppLocaleHelper.systemLocale()
            val effectiveCurrent = settings.languagePreference.resolveEffective(sysLocale)
            val effectiveTarget = targetLanguage.resolveEffective(sysLocale)

            if (effectiveTarget == AppLanguage.EN || effectiveTarget == effectiveCurrent) {
                commitLanguageChange(targetLanguage, settings.omadSchedule, settings.timeFormat)
                return@launch
            }

            val savedFoods = foodConversionRepository.getAllList()
            val summary = foodTranslationRepository.analyzeMissingSavedFoods(savedFoods, effectiveTarget)
            if (summary.missingTerms.isEmpty()) {
                commitLanguageChange(targetLanguage, settings.omadSchedule, settings.timeFormat)
                return@launch
            }

            if (!settings.hasActiveAiCredential) {
                languageSwitchStateFlow.value = LanguageSwitchState.BlockedNoAi(
                    targetLanguage = targetLanguage,
                    effectiveLanguage = effectiveTarget,
                    savedFoodCount = summary.affectedSavedFoodCount
                )
                return@launch
            }

            languageSwitchStateFlow.value = LanguageSwitchState.ConfirmTranslation(
                targetLanguage = targetLanguage,
                effectiveLanguage = effectiveTarget,
                savedFoodCount = summary.affectedSavedFoodCount,
                requestCount = summary.batchCount,
                isBuiltInAi = settings.aiAccessMode == AiAccessMode.BUILT_IN,
                missingTerms = summary.missingTerms
            )
        }
    }

    fun confirmLanguageSwitch() {
        val confirm = languageSwitchStateFlow.value as? LanguageSwitchState.ConfirmTranslation ?: return
        languageTranslationJob?.cancel()
        languageTranslationJob = viewModelScope.launch {
            val settings = settingsRepository.getCurrentSettings()
            val keyPair = settingsRepository.getActiveApiKeyWithProvider()
            if (keyPair == null) {
                languageSwitchStateFlow.value = LanguageSwitchState.BlockedNoAi(
                    targetLanguage = confirm.targetLanguage,
                    effectiveLanguage = confirm.effectiveLanguage,
                    savedFoodCount = confirm.savedFoodCount
                )
                return@launch
            }
            val (provider, apiKey) = keyPair

            languageSwitchStateFlow.value = LanguageSwitchState.Translating(
                targetLanguage = confirm.targetLanguage,
                effectiveLanguage = confirm.effectiveLanguage,
                completedBatches = 0,
                totalBatches = confirm.requestCount.coerceAtLeast(1)
            )

            try {
                foodTranslationRepository.translateMissingSavedFoods(
                    apiKey = apiKey,
                    provider = provider,
                    missingTerms = confirm.missingTerms,
                    targetLanguage = confirm.effectiveLanguage,
                    onBatchProgress = { done, total ->
                        languageSwitchStateFlow.value = LanguageSwitchState.Translating(
                            targetLanguage = confirm.targetLanguage,
                            effectiveLanguage = confirm.effectiveLanguage,
                            completedBatches = done,
                            totalBatches = total.coerceAtLeast(1)
                        )
                    }
                )
                languageSwitchStateFlow.value = LanguageSwitchState.Idle
                commitLanguageChange(
                    targetLanguage = confirm.targetLanguage,
                    schedule = settings.omadSchedule,
                    timeFormat = settings.timeFormat
                )
            } catch (cancel: CancellationException) {
                languageSwitchStateFlow.value = LanguageSwitchState.Idle
                throw cancel
            } catch (e: GeminiApiException) {
                syncKeyStatusAfterLanguageError(settings, e.kind, e.message)
                languageSwitchStateFlow.value = LanguageSwitchState.Error(
                    targetLanguage = confirm.targetLanguage,
                    message = AiErrorLocalizer.localizeException(
                        context = settingsRepository.currentLocalizedContext(),
                        error = e,
                        isBuiltInMode = settings.aiAccessMode == AiAccessMode.BUILT_IN
                    )
                )
            } catch (e: Exception) {
                languageSwitchStateFlow.value = LanguageSwitchState.Error(
                    targetLanguage = confirm.targetLanguage,
                    message = e.localizedMessage ?: str(R.string.lang_switch_error_fallback)
                )
            }
        }
    }

    fun cancelLanguageSwitch() {
        languageTranslationJob?.cancel()
        languageTranslationJob = null
        languageSwitchStateFlow.value = LanguageSwitchState.Idle
    }

    private suspend fun commitLanguageChange(
        targetLanguage: AppLanguage,
        schedule: OmadScheduleConfig,
        timeFormat: TimeFormatPreference
    ) {
        settingsRepository.updateLanguagePreference(targetLanguage)
        reminderScheduler.rescheduleAll(
            config = schedule,
            timeFormat = timeFormat
        )
    }

    private suspend fun syncKeyStatusAfterLanguageError(
        settings: AppSettings,
        kind: GeminiErrorKind,
        message: String
    ) {
        if (settings.aiAccessMode == AiAccessMode.BUILT_IN) {
            when (kind) {
                GeminiErrorKind.UNAUTHORIZED -> settingsRepository.updateBuiltInAiStatus(
                    status = ApiKeyValidationStatus.INVALID,
                    message = message
                )
                GeminiErrorKind.RATE_LIMITED -> settingsRepository.updateBuiltInAiStatus(
                    status = ApiKeyValidationStatus.RATE_LIMITED,
                    message = message
                )
                else -> Unit
            }
        } else {
            val activeId = settings.activeApiKeyId ?: return
            when (kind) {
                GeminiErrorKind.UNAUTHORIZED -> settingsRepository.updateApiKeyStatus(
                    id = activeId,
                    status = ApiKeyValidationStatus.INVALID,
                    message = message
                )
                GeminiErrorKind.RATE_LIMITED -> settingsRepository.updateApiKeyStatus(
                    id = activeId,
                    status = ApiKeyValidationStatus.RATE_LIMITED,
                    message = message
                )
                else -> Unit
            }
        }
    }

    class Factory(
        private val settingsRepository: SettingsRepository,
        private val mealRepository: MealRepository,
        private val foodConversionRepository: FoodConversionStore,
        private val foodTranslationRepository: FoodTranslationRepository,
        private val weighInRepository: WeighInRepository,
        private val foodAiClient: FoodAiClient,
        private val automaticTargetsManager: AutomaticTargetsManager,
        private val reminderScheduler: OmadReminderScheduler
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return SettingsViewModel(
                settingsRepository = settingsRepository,
                mealRepository = mealRepository,
                foodConversionRepository = foodConversionRepository,
                foodTranslationRepository = foodTranslationRepository,
                weighInRepository = weighInRepository,
                foodAiClient = foodAiClient,
                automaticTargetsManager = automaticTargetsManager,
                reminderScheduler = reminderScheduler
            ) as T
        }
    }
}