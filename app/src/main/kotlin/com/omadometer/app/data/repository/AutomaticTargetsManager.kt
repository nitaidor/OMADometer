package com.omadometer.app.data.repository

import android.content.Context
import com.omadometer.app.R
import com.omadometer.app.data.preferences.SettingsRepository
import com.omadometer.app.data.remote.FoodAiClient
import com.omadometer.app.data.remote.GeminiApiException
import com.omadometer.app.data.remote.GeminiErrorKind
import com.omadometer.app.domain.logic.UnitConverter
import com.omadometer.app.domain.model.AiAccessMode
import com.omadometer.app.domain.model.ApiKeyValidationStatus
import com.omadometer.app.domain.model.NutritionTargets
import com.omadometer.app.domain.model.UserProfileConfig
import com.omadometer.app.util.AiErrorLocalizer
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

        val ctx = settingsRepository.currentLocalizedContext()
        val latestWeightKg = weighInRepository.getLatestWeighInOverall()?.weightKg
        val missing = missingProfileFields(profile, latestWeightKg, ctx)
        if (missing.isNotEmpty()) {
            return@withLock AutoTargetsResult.MissingProfile(missing)
        }

        val ageYears = UnitConverter.computeAgeYears(profile.birthDateIso)
            ?: return@withLock AutoTargetsResult.MissingProfile(listOf(ctx.getString(R.string.profile_field_dob)))
        val heightCm = profile.heightCm!!
        val sex = profile.sex!!
        val activityLevel = profile.activityLevel
            ?: return@withLock AutoTargetsResult.MissingProfile(listOf(ctx.getString(R.string.profile_activity_level)))
        val currentWeightKg = latestWeightKg!!

        val activeKeyPair = settingsRepository.getActiveApiKeyWithProvider()
            ?: return@withLock AutoTargetsResult.Failed(
                ctx.getString(R.string.auto_targets_no_key)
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
                activityLevel = activityLevel,
                userNotes = profile.autoTargetsNotes,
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
            AutoTargetsResult.Failed(
                AiErrorLocalizer.localizeException(
                    context = ctx,
                    error = e,
                    isBuiltInMode = settings.aiAccessMode == AiAccessMode.BUILT_IN
                )
            )
        } catch (e: Exception) {
            AutoTargetsResult.Failed(
                e.localizedMessage ?: ctx.getString(R.string.auto_targets_failed)
            )
        } finally {
            _isCalculating.value = false
        }
    }

    private suspend fun syncActiveKeyStatus(kind: GeminiErrorKind?, message: String?) {
        val currentSettings = settingsRepository.getCurrentSettings()
        val ctx = settingsRepository.currentLocalizedContext()
        if (currentSettings.aiAccessMode == AiAccessMode.BUILT_IN) {
            when (kind) {
                null -> settingsRepository.updateBuiltInAiStatus(
                    status = ApiKeyValidationStatus.VALID,
                    message = ctx.getString(R.string.vm_account_verified)
                )
                GeminiErrorKind.UNAUTHORIZED -> settingsRepository.updateBuiltInAiStatus(
                    status = ApiKeyValidationStatus.INVALID,
                    message = message ?: ctx.getString(R.string.vm_invalid_credentials)
                )
                GeminiErrorKind.RATE_LIMITED -> settingsRepository.updateBuiltInAiStatus(
                    status = ApiKeyValidationStatus.RATE_LIMITED,
                    message = message ?: ctx.getString(R.string.vm_daily_fair_use_reached)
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
                message = ctx.getString(R.string.vm_key_valid_working)
            )
            GeminiErrorKind.UNAUTHORIZED -> settingsRepository.updateApiKeyStatus(
                id = activeId,
                status = ApiKeyValidationStatus.INVALID,
                message = message ?: ctx.getString(R.string.vm_key_rejected)
            )
            GeminiErrorKind.RATE_LIMITED -> settingsRepository.updateApiKeyStatus(
                id = activeId,
                status = ApiKeyValidationStatus.RATE_LIMITED,
                message = message ?: ctx.getString(R.string.vm_rate_limit_reached)
            )
            else -> Unit
        }
    }

    companion object {
        fun missingProfileFields(
            profile: UserProfileConfig,
            latestWeightKg: Double?,
            context: Context? = null
        ): List<String> = buildList {
            if (latestWeightKg == null || latestWeightKg <= 0.0) {
                add(context?.getString(R.string.profile_field_weighin) ?: "Weigh-in")
            }
            if (profile.heightCm == null || profile.heightCm <= 0.0) {
                add(context?.getString(R.string.profile_field_height) ?: "Height")
            }
            if (UnitConverter.computeAgeYears(profile.birthDateIso) == null) {
                add(context?.getString(R.string.profile_field_dob) ?: "Date of birth")
            }
            if (profile.sex == null) {
                add(context?.getString(R.string.profile_field_sex) ?: "Sex")
            }
            if (profile.activityLevel == null) {
                add(context?.getString(R.string.profile_activity_level) ?: "Daily Lifestyle Activity")
            }
        }
    }
}