package com.omadometer.app.data.repository

import androidx.room.withTransaction
import com.omadometer.app.data.local.ActivityDao
import com.omadometer.app.data.local.DailyDaySnapshotDao
import com.omadometer.app.data.local.DailyDaySnapshotEntity
import com.omadometer.app.data.local.MealDao
import com.omadometer.app.data.local.MealEntity
import com.omadometer.app.data.local.MealItemEntity
import com.omadometer.app.data.local.MealWithItems
import com.omadometer.app.data.local.OmadDatabase
import com.omadometer.app.data.local.WeighInDao
import com.omadometer.app.domain.logic.UnitConverter
import com.omadometer.app.domain.model.DayScheduleAndTargets
import com.omadometer.app.domain.model.EatingWindow
import com.omadometer.app.domain.model.FoodBaseline
import com.omadometer.app.domain.model.NutritionTargets
import com.omadometer.app.domain.model.NutritionTotals
import com.omadometer.app.domain.model.OmadMode
import com.omadometer.app.domain.model.OmadScheduleConfig
import java.io.File
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val snapshotJson = Json { ignoreUnknownKeys = true }

class MealRepository(
    private val database: OmadDatabase,
    private val mealDao: MealDao = database.mealDao(),
    private val snapshotDao: DailyDaySnapshotDao = database.dailyDaySnapshotDao(),
    private val activityDao: ActivityDao = database.activityDao(),
    private val weighInDao: WeighInDao = database.weighInDao()
) {
    private val snapshotMutex = Mutex()

    fun observeMealsForDate(dateIso: String): Flow<List<MealWithItems>> =
        mealDao.observeMealsWithItemsForDate(dateIso)

    fun observeMealsInRange(startDateIso: String, endDateIso: String): Flow<List<MealWithItems>> =
        mealDao.observeMealsWithItemsInRange(startDateIso, endDateIso)

    fun observeMealWithItems(mealId: String): Flow<MealWithItems?> =
        mealDao.observeMealWithItems(mealId)

    fun observeDaySnapshot(dateIso: String): Flow<DayScheduleAndTargets?> =
        snapshotDao.observeSnapshot(dateIso).map { it?.toDomain() }

    fun observeSnapshotsInRange(
        startDateIso: String,
        endDateIso: String
    ): Flow<Map<String, DayScheduleAndTargets>> =
        snapshotDao.observeSnapshotsInRange(startDateIso, endDateIso)
            .map { list -> list.associate { it.dateIso to it.toDomain() } }

    suspend fun getMealWithItems(mealId: String): MealWithItems? =
        mealDao.getMealWithItems(mealId)

    suspend fun saveMeal(
        meal: MealEntity,
        items: List<MealItemEntity>,
        fallbackSchedule: OmadScheduleConfig,
        fallbackTargets: NutritionTargets
    ) {
        database.withTransaction {
            mealDao.saveMealWithItems(meal, items)
            snapshotDao.insertIfAbsent(
                createSnapshotEntity(meal.dateIso, fallbackSchedule, fallbackTargets)
            )
        }
    }

    suspend fun deleteMeal(mealId: String) {
        val existing = mealDao.getMeal(mealId)
        mealDao.deleteMealById(mealId)
        val thumb = existing?.thumbnailPath
        if (!thumb.isNullOrBlank()) {
            runCatching { File(thumb).delete() }
        }
    }

    /**
     * Ensures today has an initialized snapshot without altering any already-recorded past dates.
     */
    suspend fun ensureTodayInitialized(
        today: LocalDate,
        schedule: OmadScheduleConfig,
        targets: NutritionTargets
    ) = snapshotMutex.withLock {
        database.withTransaction {
            backfillMissingPastDays(
                today = today,
                scheduleForPastDays = schedule,
                targetsForPastDays = targets
            )
            snapshotDao.insertIfAbsent(
                createSnapshotEntity(today.toString(), schedule, targets)
            )
        }
    }

    /**
     * Freezes any unrecorded past days up to yesterday with the *previous* schedule/targets,
     * then updates *today* with the new schedule/targets so past dates stay immutable.
     */
    suspend fun updateTodayAndFreezePastDays(
        today: LocalDate,
        previousSchedule: OmadScheduleConfig,
        previousTargets: NutritionTargets,
        newSchedule: OmadScheduleConfig,
        newTargets: NutritionTargets
    ) = snapshotMutex.withLock {
        database.withTransaction {
            backfillMissingPastDays(
                today = today,
                scheduleForPastDays = previousSchedule,
                targetsForPastDays = previousTargets
            )
            snapshotDao.upsertSnapshot(
                createSnapshotEntity(today.toString(), newSchedule, newTargets)
            )
        }
    }

    private suspend fun backfillMissingPastDays(
        today: LocalDate,
        scheduleForPastDays: OmadScheduleConfig,
        targetsForPastDays: NutritionTargets
    ) {
        val earliestSnap = snapshotDao.getEarliestSnapshotDate()?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        val earliestMeal = mealDao.getEarliestMealDate()?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        val earliestActivity = activityDao.getEarliestActivityDate()?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        val earliestWeighIn = weighInDao.getEarliestWeighInDate()?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        val earliest = listOfNotNull(earliestSnap, earliestMeal, earliestActivity, earliestWeighIn).minOrNull() ?: return
        val yesterday = today.minusDays(1)
        if (earliest.isAfter(yesterday)) return

        val boundedStart = if (ChronoUnit.DAYS.between(earliest, yesterday) > MAX_BACKFILL_DAYS) {
            yesterday.minusDays(MAX_BACKFILL_DAYS)
        } else {
            earliest
        }

        val toInsert = mutableListOf<DailyDaySnapshotEntity>()
        var cursor = boundedStart
        while (!cursor.isAfter(yesterday)) {
            toInsert += createSnapshotEntity(cursor.toString(), scheduleForPastDays, targetsForPastDays)
            cursor = cursor.plusDays(1)
        }
        if (toInsert.isNotEmpty()) {
            snapshotDao.insertAllIfAbsent(toInsert)
        }
    }

    companion object {
        private const val MAX_BACKFILL_DAYS = 365L
        private val snapshotJson = Json { ignoreUnknownKeys = true }

        fun createSnapshotEntity(
            dateIso: String,
            schedule: OmadScheduleConfig,
            targets: NutritionTargets
        ): DailyDaySnapshotEntity {
            val isWindow = schedule.mode == OmadMode.EATING_WINDOW
            val resolvedWindows = if (isWindow) schedule.resolvedEatingWindows() else emptyList()
            val primaryStart = if (isWindow) resolvedWindows.first().startMinutesOfDay else schedule.startMinutesOfDay
            val primaryEnd = if (isWindow) resolvedWindows.first().endMinutesOfDay else schedule.endMinutesOfDay
            return DailyDaySnapshotEntity(
                dateIso = dateIso,
                mode = schedule.mode.name,
                startMinutesOfDay = primaryStart,
                endMinutesOfDay = primaryEnd,
                targetCalories = targets.calories,
                targetProteinGrams = targets.proteinGrams,
                targetCarbsGrams = targets.carbsGrams,
                targetFatGrams = targets.fatGrams,
                targetCaloriesBurned = targets.caloriesBurned,
                restingCalories = targets.restingCalories,
                dailyDeficitTarget = targets.dailyDeficitTarget,
                activityProteinPct = targets.activityProteinPct,
                activityCarbsPct = targets.activityCarbsPct,
                activityFatPct = targets.activityFatPct,
                eatingWindowsJson = if (isWindow) snapshotJson.encodeToString(resolvedWindows) else null
            )
        }

        fun computeTotals(meals: List<MealWithItems>): NutritionTotals {
            var calories = 0.0
            var protein = 0.0
            var carbs = 0.0
            var fat = 0.0
            for (mealWithItems in meals) {
                for (item in mealWithItems.items) {
                    calories += item.baselineCalories * item.scaleFactor
                    protein += item.baselineProteinGrams * item.scaleFactor
                    carbs += item.baselineCarbsGrams * item.scaleFactor
                    fat += item.baselineFatGrams * item.scaleFactor
                }
            }
            return NutritionTotals(calories, protein, carbs, fat)
        }
    }
}

fun DailyDaySnapshotEntity.toDomain(): DayScheduleAndTargets {
    val parsedMode = runCatching { OmadMode.valueOf(mode) }.getOrDefault(OmadMode.OFF)
    val parsedWindows = eatingWindowsJson
        ?.takeIf { it.isNotBlank() }
        ?.let { raw ->
            runCatching { snapshotJson.decodeFromString<List<EatingWindow>>(raw) }
                .getOrDefault(emptyList())
        }
        .orEmpty()
    return DayScheduleAndTargets(
        dateIso = dateIso,
        mode = parsedMode,
        startMinutesOfDay = startMinutesOfDay,
        endMinutesOfDay = endMinutesOfDay,
        targets = NutritionTargets(
            calories = targetCalories,
            proteinGrams = targetProteinGrams,
            carbsGrams = targetCarbsGrams,
            fatGrams = targetFatGrams,
            caloriesBurned = targetCaloriesBurned,
            restingCalories = restingCalories,
            dailyDeficitTarget = dailyDeficitTarget,
            activityProteinPct = activityProteinPct,
            activityCarbsPct = activityCarbsPct,
            activityFatPct = activityFatPct
        ),
        eatingWindows = parsedWindows
    )
}

fun MealItemEntity.toBaseline(): FoodBaseline = UnitConverter.canonicalizeFoodBaseline(
    FoodBaseline(
        friendlyAmount = baselineFriendlyAmount,
        friendlyUnit = friendlyUnit,
        detailedAmount = baselineDetailedAmount,
        detailedUnit = detailedUnit,
        calories = baselineCalories,
        proteinGrams = baselineProteinGrams,
        carbsGrams = baselineCarbsGrams,
        fatGrams = baselineFatGrams
    )
)