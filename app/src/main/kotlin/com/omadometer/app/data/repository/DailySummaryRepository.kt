package com.omadometer.app.data.repository

import com.omadometer.app.R
import com.omadometer.app.data.local.ActivityDao
import com.omadometer.app.data.local.DailyDaySnapshotDao
import com.omadometer.app.data.local.DailySummaryDao
import com.omadometer.app.data.local.DailySummaryEntity
import com.omadometer.app.data.local.MealDao
import com.omadometer.app.data.local.OmadDatabase
import com.omadometer.app.data.local.WeighInDao
import com.omadometer.app.data.preferences.AppSettings
import com.omadometer.app.data.preferences.SettingsRepository
import com.omadometer.app.data.remote.FoodAiClient
import com.omadometer.app.data.remote.GeminiApiException
import com.omadometer.app.data.remote.GeminiErrorKind
import com.omadometer.app.domain.logic.DailySummaryContextBuilder
import com.omadometer.app.domain.logic.DailySummaryContextInput
import com.omadometer.app.domain.logic.PriorDailySummaryContext
import com.omadometer.app.domain.logic.UnitConverter
import com.omadometer.app.domain.model.AiAccessMode
import com.omadometer.app.domain.model.ApiKeyValidationStatus
import com.omadometer.app.domain.model.AppLanguage
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

@Serializable
data class DailySummaryFollowUp(
    val id: String,
    val question: String,
    val answer: String,
    val createdAtEpochMs: Long
)

class DailySummaryRepository(
    database: OmadDatabase,
    private val settingsRepository: SettingsRepository,
    private val foodAiClient: FoodAiClient,
    private val dailySummaryDao: DailySummaryDao = database.dailySummaryDao(),
    private val mealDao: MealDao = database.mealDao(),
    private val activityDao: ActivityDao = database.activityDao(),
    private val weighInDao: WeighInDao = database.weighInDao(),
    private val snapshotDao: DailyDaySnapshotDao = database.dailyDaySnapshotDao()
) {
    private val json = Json { ignoreUnknownKeys = true }

    fun observeSummary(dateIso: String): Flow<DailySummaryEntity?> =
        dailySummaryDao.observeSummary(dateIso)

    suspend fun getSummary(dateIso: String): DailySummaryEntity? =
        dailySummaryDao.getSummary(dateIso)

    suspend fun deleteSummary(dateIso: String) {
        dailySummaryDao.deleteSummary(dateIso)
    }

    suspend fun hasAnyEntriesForDate(dateIso: String): Boolean {
        return mealDao.countMealsForDate(dateIso) > 0 ||
            activityDao.countActivitiesForDate(dateIso) > 0 ||
            weighInDao.countWeighInsForDate(dateIso) > 0
    }

    suspend fun generateAndSaveSummary(
        dateIso: String,
        todayDate: LocalDate = LocalDate.now()
    ): DailySummaryEntity {
        val targetDate = LocalDate.parse(dateIso)
        require(!targetDate.isAfter(todayDate)) { "Cannot generate Daily Summary for a future date." }

        val settings = settingsRepository.getCurrentSettings()
        val activeKeyPair = settingsRepository.getActiveApiKeyWithProvider()
            ?: throw GeminiApiException(
                kind = GeminiErrorKind.MISSING_API_KEY,
                message = "No active AI credentials configured."
            )
        val (provider, apiKey) = activeKeyPair
        val targetIso = targetDate.toString()
        val effectiveLang = settings.languagePreference.resolveEffective()
        val isImperial = UnitConverter.isImperial(settings.measurementUnit)

        val contextJson = buildContextJson(
            targetDate = targetDate,
            todayDate = todayDate,
            settings = settings,
            effectiveLang = effectiveLang,
            isImperial = isImperial
        )

        val dto = try {
            foodAiClient.generateDailySummary(
                apiKey = apiKey,
                summaryContextJson = contextJson,
                targetLanguage = effectiveLang,
                isImperial = isImperial,
                provider = provider
            )
        } catch (e: GeminiApiException) {
            syncActiveKeyStatus(e.kind, e.message)
            throw e
        }

        syncActiveKeyStatus(null, null)

        val tipsCleaned = dto.actionableTips
            .map { it.trim() }
            .filter { it.isNotEmpty() }

        val entity = DailySummaryEntity(
            dateIso = targetIso,
            headline = dto.headline.trim(),
            overview = dto.overview.trim(),
            dailyMeals = dto.dailyMeals.trim(),
            scheduleAndTargets = dto.scheduleAndTargets.trim(),
            activity = dto.activity?.trim()?.takeIf { it.isNotEmpty() },
            weightAndGoal = dto.weightAndGoal?.trim()?.takeIf { it.isNotEmpty() },
            actionableTipsJson = json.encodeToString(tipsCleaned),
            generatedAtEpochMs = System.currentTimeMillis(),
            languageCode = effectiveLang.code.ifBlank { AppLanguage.EN.code },
            followUpsJson = "[]"
        )
        dailySummaryDao.upsertSummary(entity)
        return entity
    }

    suspend fun askFollowUpQuestion(
        dateIso: String,
        question: String,
        todayDate: LocalDate = LocalDate.now()
    ): DailySummaryEntity {
        val trimmedQuestion = question.trim()
        require(trimmedQuestion.isNotEmpty()) { "Question cannot be empty." }

        val existing = dailySummaryDao.getSummary(dateIso)
            ?: throw IllegalStateException("No saved Daily Summary found for $dateIso.")

        val targetDate = LocalDate.parse(dateIso)
        val settings = settingsRepository.getCurrentSettings()
        val activeKeyPair = settingsRepository.getActiveApiKeyWithProvider()
            ?: throw GeminiApiException(
                kind = GeminiErrorKind.MISSING_API_KEY,
                message = "No active AI credentials configured."
            )
        val (provider, apiKey) = activeKeyPair

        val effectiveLang = settings.languagePreference.resolveEffective()
        val isImperial = UnitConverter.isImperial(settings.measurementUnit)

        val contextJson = buildContextJson(
            targetDate = targetDate,
            todayDate = todayDate,
            settings = settings,
            effectiveLang = effectiveLang,
            isImperial = isImperial
        )

        val existingFollowUps = parseFollowUps(existing)
        val summaryJson = buildJsonObject {
            put("headline", existing.headline)
            put("overview", existing.overview)
            put("daily_meals", existing.dailyMeals)
            put("schedule_and_targets", existing.scheduleAndTargets)
            if (existing.activity != null) put("activity", existing.activity) else put("activity", JsonNull)
            if (existing.weightAndGoal != null) put("weight_and_goal", existing.weightAndGoal) else put("weight_and_goal", JsonNull)
            put(
                "actionable_tips",
                JsonArray(parseActionableTips(existing).map { JsonPrimitive(it) })
            )
        }.toString()

        val previousFollowUpsJson = buildJsonArray {
            existingFollowUps.forEach { item ->
                add(buildJsonObject {
                    put("question", item.question)
                    put("answer", item.answer)
                })
            }
        }.toString()

        val dto = try {
            foodAiClient.askDailySummaryFollowUp(
                apiKey = apiKey,
                summaryContextJson = contextJson,
                summaryJson = summaryJson,
                previousFollowUpsJson = previousFollowUpsJson,
                question = trimmedQuestion,
                targetLanguage = effectiveLang,
                isImperial = isImperial,
                provider = provider
            )
        } catch (e: GeminiApiException) {
            syncActiveKeyStatus(e.kind, e.message)
            throw e
        }

        syncActiveKeyStatus(null, null)

        val newEntry = DailySummaryFollowUp(
            id = UUID.randomUUID().toString(),
            question = trimmedQuestion,
            answer = dto.answer.trim(),
            createdAtEpochMs = System.currentTimeMillis()
        )
        val updated = existing.copy(
            followUpsJson = json.encodeToString(existingFollowUps + newEntry)
        )
        dailySummaryDao.upsertSummary(updated)
        return updated
    }

    suspend fun deleteFollowUp(dateIso: String, followUpId: String) {
        val existing = dailySummaryDao.getSummary(dateIso) ?: return
        val remaining = parseFollowUps(existing).filterNot { it.id == followUpId }
        dailySummaryDao.upsertSummary(
            existing.copy(followUpsJson = json.encodeToString(remaining))
        )
    }

    private suspend fun buildContextJson(
        targetDate: LocalDate,
        todayDate: LocalDate,
        settings: AppSettings,
        effectiveLang: AppLanguage,
        isImperial: Boolean
    ): String {
        val windowStartIso = targetDate.minusDays((DailySummaryContextBuilder.WINDOW_DAYS - 1).toLong()).toString()
        val targetIso = targetDate.toString()

        val mealsInWindow = mealDao.getMealsWithItemsInRange(windowStartIso, targetIso)
        val lastMealBeforeTarget = mealDao.getLastMealBeforeDate(targetIso)
        val activitiesInWindow = activityDao.getActivitiesInRange(windowStartIso, targetIso)
        val recentWeighIns = weighInDao.getLastWeighInsUpToDate(
            endDateIso = targetIso,
            limit = DailySummaryContextBuilder.MAX_WEIGH_INS
        )
        val snapshots = snapshotDao.getSnapshotsInRange(windowStartIso, targetIso)
            .associate { it.dateIso to it.toDomain() }
        val priorSummaries = dailySummaryDao.getSummariesBeforeDateInRange(windowStartIso, targetIso)
            .map { entity ->
                PriorDailySummaryContext(
                    dateIso = entity.dateIso,
                    headline = entity.headline,
                    overview = entity.overview,
                    actionableTips = parseActionableTips(entity),
                    followUps = parseFollowUps(entity).map { it.question to it.answer }
                )
            }

        return DailySummaryContextBuilder.buildContextJson(
            DailySummaryContextInput(
                targetDate = targetDate,
                todayDate = todayDate,
                mealsInWindow = mealsInWindow,
                lastMealBeforeTargetDate = lastMealBeforeTarget,
                activitiesInWindow = activitiesInWindow,
                recentWeighInsUpToTarget = recentWeighIns,
                snapshotsInWindow = snapshots,
                liveScheduleForToday = settings.omadSchedule,
                liveTargetsForToday = settings.targets,
                userProfile = settings.userProfile,
                isImperial = isImperial,
                targetLanguage = effectiveLang,
                priorSummariesInWindow = priorSummaries
            )
        )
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
        private val tipsJson = Json { ignoreUnknownKeys = true }

        fun parseActionableTips(entity: DailySummaryEntity): List<String> =
            runCatching {
                tipsJson.decodeFromString<List<String>>(entity.actionableTipsJson)
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
            }.getOrDefault(emptyList())

        fun parseFollowUps(entity: DailySummaryEntity): List<DailySummaryFollowUp> =
            runCatching {
                tipsJson.decodeFromString<List<DailySummaryFollowUp>>(entity.followUpsJson)
                    .filter { it.question.isNotBlank() && it.answer.isNotBlank() }
            }.getOrDefault(emptyList())
    }
}
