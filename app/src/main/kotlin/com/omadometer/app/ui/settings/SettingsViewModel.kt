package com.omadometer.app.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.omadometer.app.data.local.SavedFoodConversionEntity
import com.omadometer.app.data.local.WeighInEntity
import com.omadometer.app.data.preferences.AppSettings
import com.omadometer.app.data.preferences.SettingsRepository
import com.omadometer.app.data.remote.CloudProxyFoodAiClient
import com.omadometer.app.data.remote.FoodAiClient
import com.omadometer.app.data.repository.AutoTargetsResult
import com.omadometer.app.data.repository.AutomaticTargetsManager
import com.omadometer.app.data.repository.FoodConversionStore
import com.omadometer.app.data.repository.MealRepository
import com.omadometer.app.data.repository.WeighInRepository
import com.omadometer.app.domain.model.AiAccessMode
import com.omadometer.app.domain.model.AiProvider
import com.omadometer.app.domain.model.ApiKeyValidationStatus
import com.omadometer.app.domain.model.DashboardVisibilityConfig
import com.omadometer.app.domain.model.DateFormatPreference
import com.omadometer.app.domain.model.MeasurementUnitPreference
import com.omadometer.app.domain.model.NutritionTargets
import com.omadometer.app.domain.model.OmadScheduleConfig
import com.omadometer.app.domain.model.ThemePreference
import com.omadometer.app.domain.model.TimeFormatPreference
import com.omadometer.app.domain.model.UserProfileConfig
import com.omadometer.app.notifications.OmadReminderScheduler
import java.time.LocalDate
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class SettingsUiState(
    val isLoaded: Boolean = false,
    val settings: AppSettings = AppSettings(),
    val savedChartItems: List<SavedFoodConversionEntity> = emptyList(),
    val latestWeighIn: WeighInEntity? = null,
    val isAutoTargetsCalculating: Boolean = false,
    val statusMessage: String? = null,
    val isBuiltInSigningIn: Boolean = false,
    val builtInSignInError: String? = null
)

class SettingsViewModel(
    private val settingsRepository: SettingsRepository,
    private val mealRepository: MealRepository,
    private val foodConversionRepository: FoodConversionStore,
    private val weighInRepository: WeighInRepository,
    private val foodAiClient: FoodAiClient,
    private val automaticTargetsManager: AutomaticTargetsManager,
    private val reminderScheduler: OmadReminderScheduler
) : ViewModel() {

    private val statusMessageFlow = MutableStateFlow<String?>(null)
    private val builtInSigningInFlow = MutableStateFlow(false)
    private val builtInSignInErrorFlow = MutableStateFlow<String?>(null)
    private val builtInAuthUiFlow = combine(
        builtInSigningInFlow,
        builtInSignInErrorFlow
    ) { isSigningIn, signInError -> isSigningIn to signInError }
    private val metaUiFlow = combine(
        automaticTargetsManager.isCalculating,
        statusMessageFlow,
        builtInAuthUiFlow
    ) { isCalculating, message, authUi ->
        Triple(isCalculating, message, authUi)
    }
    private val settingsMutationMutex = Mutex()

    val uiState: StateFlow<SettingsUiState> = combine(
        settingsRepository.settingsFlow,
        foodConversionRepository.observeAll(),
        weighInRepository.observeLatestWeighInOverall(),
        metaUiFlow
    ) { settings, chartItems, latestWeighIn, (isCalculating, message, authUi) ->
        SettingsUiState(
            isLoaded = true,
            settings = settings,
            savedChartItems = chartItems,
            latestWeighIn = latestWeighIn,
            isAutoTargetsCalculating = isCalculating,
            statusMessage = message,
            isBuiltInSigningIn = authUi.first,
            builtInSignInError = authUi.second
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SettingsUiState())

    fun dismissStatusMessage() {
        statusMessageFlow.value = null
    }

    fun showStatusMessage(message: String) {
        statusMessageFlow.value = message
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
            builtInSignInErrorFlow.value = "Username and password cannot be empty."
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
                }.onSuccess {
                    builtInSigningInFlow.value = false
                    builtInSignInErrorFlow.value = null
                    statusMessageFlow.value = "Signed in as $cleanUser."
                    onSuccess()
                }.onFailure { err ->
                    builtInSigningInFlow.value = false
                    builtInSignInErrorFlow.value = err.localizedMessage ?: "Could not save encrypted credentials."
                }
            } else {
                val errMsg = result?.message?.takeIf { it.isNotBlank() }
                    ?: checkOutcome.exceptionOrNull()?.localizedMessage?.takeIf { it.isNotBlank() }
                    ?: "Invalid username or password."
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
            builtInSignInErrorFlow.value = null
            statusMessageFlow.value = "Signed out of Built-in AI."
        }
    }

    private suspend fun verifyBuiltInAi(emitStatusSnackbar: Boolean = false) {
        settingsRepository.updateBuiltInAiStatus(
            status = ApiKeyValidationStatus.CHECKING,
            message = "Verifying Built-in AI account..."
        )
        val encoded = settingsRepository.getBuiltInEncodedCredentials()
        if (encoded == null) {
            val msg = "Could not decrypt stored credentials."
            settingsRepository.updateBuiltInAiStatus(
                status = ApiKeyValidationStatus.INVALID,
                message = msg
            )
            if (emitStatusSnackbar) statusMessageFlow.value = msg
            return
        }
        val result = foodAiClient.validateApiKey(encoded, AiProvider.BUILT_IN)
        settingsRepository.updateBuiltInAiStatus(
            status = result.status,
            message = result.message
        )
        if (emitStatusSnackbar &&
            result.status != ApiKeyValidationStatus.VALID &&
            result.message.isNotBlank()
        ) {
            statusMessageFlow.value = result.message
        }
    }

    fun addApiKey(plainKey: String, friendlyName: String?, provider: AiProvider = AiProvider.GEMINI) {
        val trimmed = plainKey.trim()
        if (trimmed.isEmpty()) {
            statusMessageFlow.value = "API key cannot be empty."
            return
        }
        viewModelScope.launch {
            runCatching {
                settingsRepository.addApiKey(trimmed, friendlyName, provider)
            }.onSuccess { created ->
                statusMessageFlow.value = "Saved \"${created.friendlyName}\". Checking key..."
                verifyKeyById(created.id)
            }.onFailure { err ->
                statusMessageFlow.value = err.localizedMessage ?: "Could not encrypt API key."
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
            message = "Checking API key..."
        )
        val keyPair = settingsRepository.getApiKeyWithProviderById(id)
        if (keyPair == null) {
            settingsRepository.updateApiKeyStatus(
                id = id,
                status = ApiKeyValidationStatus.INVALID,
                message = "Could not decrypt stored key."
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
        }
    }

    fun updateUserProfile(updatedProfile: UserProfileConfig) {
        viewModelScope.launch {
            settingsRepository.updateUserProfile(updatedProfile)
            if (updatedProfile.automaticTargetsEnabled) {
                runAutoTargetsRecalculation(savedPrefix = "Profile saved.")
            } else {
                statusMessageFlow.value = "Profile saved."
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
                statusMessageFlow.value = "Automatic targets disabled. You can edit targets manually."
            }
        }
    }

    fun recalculateAutomaticTargetsNow() {
        viewModelScope.launch {
            runAutoTargetsRecalculation(savedPrefix = null)
        }
    }

    private suspend fun runAutoTargetsRecalculation(savedPrefix: String?) {
        when (val result = automaticTargetsManager.recalculateIfEnabled()) {
            AutoTargetsResult.Disabled -> {
                if (savedPrefix != null) statusMessageFlow.value = savedPrefix
            }
            is AutoTargetsResult.MissingProfile -> {
                val missingList = result.missingFields.joinToString(", ")
                statusMessageFlow.value = listOfNotNull(
                    savedPrefix,
                    "Add $missingList to calculate automatic targets."
                ).joinToString(" ")
            }
            is AutoTargetsResult.Updated -> {
                statusMessageFlow.value = listOfNotNull(
                    savedPrefix,
                    "AI daily targets updated."
                ).joinToString(" ")
            }
            is AutoTargetsResult.Failed -> {
                statusMessageFlow.value = listOfNotNull(
                    savedPrefix,
                    result.message
                ).joinToString(" ")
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
                statusMessageFlow.value = "Daily targets saved."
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
            statusMessageFlow.value = "Saved conversion chart cleared."
        }
    }

    class Factory(
        private val settingsRepository: SettingsRepository,
        private val mealRepository: MealRepository,
        private val foodConversionRepository: FoodConversionStore,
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
                weighInRepository = weighInRepository,
                foodAiClient = foodAiClient,
                automaticTargetsManager = automaticTargetsManager,
                reminderScheduler = reminderScheduler
            ) as T
        }
    }
}