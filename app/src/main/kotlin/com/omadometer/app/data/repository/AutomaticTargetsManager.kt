package com.omadometer.app.data.repository

import com.omadometer.app.data.preferences.SettingsRepository
import com.omadometer.app.data.remote.FoodAiClient
import com.omadometer.app.data.remote.GeminiApiException
import com.omadometer.app.data.remote.GeminiErrorKind
import com.omadometer.app.domain.logic.UnitConverter
import com.omadometer.app.domain.model.AiAccessMode
import com.omadometer.app.domain.model.ApiKeyValidationStatus
import com.omadometer.app.domain.model.NutritionTargets
import com.omadometer.app.domain.model.UserProfileConfig
import java.time.LocalDate
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

sealed interface AutoTargetsResult {
    data object Disabled : AutoTargetsResult
    data class MissingProfile(val missingFields: List<String>) : AutoTargetsResult
    data class Updated(val targets: NutritionTargets) : AutoTargetsResult
    data class Failed(val message: String) : AutoTargetsResult
}

class AutomaticTargetsManager(
    private val settingsRepository: SettingsRepository,
    private val mealRepository: MealRepository,
    private val weighInRepository: WeighInRepository,
    private val foodAiClient: FoodAiClient
) {
    private val mutex = Mutex()
    private val _isCalculating = MutableStateFlow(false)
    val isCalculating: StateFlow<Boolean> = _isCalculating.asStateFlow()

    suspend fun recalculateIfEnabled(): AutoTargetsResult = mutex.withLock {
        val settings = settingsRepository.getCurrentSettings()
        val profile = settings.userProfile
        if (!profile.automaticTargetsEnabled) {
            return@withLock AutoTargetsResult.Disabled
        }

        val latestWeightKg = weighInRepository.getLatestWeighInOverall()?.weightKg
        val missing = missingProfileFields(profile, latestWeightKg)
        if (missing.isNotEmpty()) {
            return@withLock AutoTargetsResult.MissingProfile(missing)
        }

        val ageYears = UnitConverter.computeAgeYears(profile.birthDateIso)
            ?: return@withLock AutoTargetsResult.MissingProfile(listOf("Date of birth"))
        val heightCm = profile.heightCm!!
        val sex = profile.sex!!
        val currentWeightKg = latestWeightKg!!

        val activeKeyPair = settingsRepository.getActiveApiKeyWithProvider()
            ?: return@withLock AutoTargetsResult.Failed(
                "No active OMADometer account or API key configured. Sign in or add a key in Settings to calculate automatic targets."
            )
        val (provider, apiKey) = activeKeyPair

        _isCalculating.value = true
        try {
            val dto = foodAiClient.calculateNutritionTargets(
                apiKey = apiKey,
                sex = sex,
                ageYears = ageYears,
                heightCm = heightCm,
                currentWeightKg = currentWeightKg,
                desiredWeightKg = profile.desiredWeightKg,
                provider = provider
            )
            syncActiveKeyStatus(null, null)

            val newTargets = dto.toNutritionTargets()
            val latestSettings = settingsRepository.getCurrentSettings()
            mealRepository.updateTodayAndFreezePastDays(
                today = LocalDate.now(),
                previousSchedule = latestSettings.omadSchedule,
                previousTargets = latestSettings.targets,
                newSchedule = latestSettings.omadSchedule,
                newTargets = newTargets
            )
            settingsRepository.updateTargets(newTargets)
            AutoTargetsResult.Updated(newTargets)
        } catch (e: GeminiApiException) {
            syncActiveKeyStatus(e.kind, e.message)
            AutoTargetsResult.Failed(e.message)
        } catch (e: Exception) {
            AutoTargetsResult.Failed(
                e.localizedMessage ?: "Failed to calculate automatic nutrition targets."
            )
        } finally {
            _isCalculating.value = false
        }
    }

    private suspend fun syncActiveKeyStatus(kind: GeminiErrorKind?, message: String?) {
        val currentSettings = settingsRepository.getCurrentSettings()
        if (currentSettings.aiAccessMode == AiAccessMode.BUILT_IN) {
            when (kind) {
                null -> settingsRepository.updateBuiltInAiStatus(
                    status = ApiKeyValidationStatus.VALID,
                    message = "Account verified."
                )
                GeminiErrorKind.UNAUTHORIZED -> settingsRepository.updateBuiltInAiStatus(
                    status = ApiKeyValidationStatus.INVALID,
                    message = message ?: "Invalid Built-in AI username or password."
                )
                GeminiErrorKind.RATE_LIMITED -> settingsRepository.updateBuiltInAiStatus(
                    status = ApiKeyValidationStatus.RATE_LIMITED,
                    message = message ?: "Daily fair-use limit reached."
                )
                else -> Unit
            }
            return
        }
        val activeId = currentSettings.activeApiKeyId ?: return
        when (kind) {
            null -> settingsRepository.updateApiKeyStatus(
                id = activeId,
                status = ApiKeyValidationStatus.VALID,
                message = "Key is valid and working."
            )
            GeminiErrorKind.UNAUTHORIZED -> settingsRepository.updateApiKeyStatus(
                id = activeId,
                status = ApiKeyValidationStatus.INVALID,
                message = message ?: "API key rejected."
            )
            GeminiErrorKind.RATE_LIMITED -> settingsRepository.updateApiKeyStatus(
                id = activeId,
                status = ApiKeyValidationStatus.RATE_LIMITED,
                message = message ?: "Rate limit reached."
            )
            else -> Unit
        }
    }

    companion object {
        fun missingProfileFields(
            profile: UserProfileConfig,
            latestWeightKg: Double?
        ): List<String> = buildList {
            if (latestWeightKg == null || latestWeightKg <= 0.0) add("Weigh-in")
            if (profile.heightCm == null || profile.heightCm <= 0.0) add("Height")
            if (UnitConverter.computeAgeYears(profile.birthDateIso) == null) add("Date of birth")
            if (profile.sex == null) add("Sex")
        }
    }
}