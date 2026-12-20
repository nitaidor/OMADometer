package com.omadometer.app.domain.logic

import com.omadometer.app.data.local.ActivityEntity
import com.omadometer.app.data.local.MealEntity
import com.omadometer.app.data.local.MealWithItems
import com.omadometer.app.data.local.WeighInEntity
import com.omadometer.app.domain.model.AppLanguage
import com.omadometer.app.domain.model.DayScheduleAndTargets
import com.omadometer.app.domain.model.NutritionTargets
import com.omadometer.app.domain.model.OmadMode
import com.omadometer.app.domain.model.OmadScheduleConfig
import com.omadometer.app.domain.model.UserProfileConfig
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.Locale
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

data class DailySummaryContextInput(
    val targetDate: LocalDate,
    val todayDate: LocalDate,
    val mealsInWindow: List<MealWithItems>,
    val lastMealBeforeTargetDate: MealEntity?,
    val activitiesInWindow: List<ActivityEntity>,
    val recentWeighInsUpToTarget: List<WeighInEntity>,
    val snapshotsInWindow: Map<String, DayScheduleAndTargets>,
    val liveScheduleForToday: OmadScheduleConfig,
    val liveTargetsForToday: NutritionTargets,
    val userProfile: UserProfileConfig,
    val isImperial: Boolean,
    val targetLanguage: AppLanguage
)

object DailySummaryContextBuilder {

    const val WINDOW_DAYS = 7
    const val MAX_WEIGH_INS = 30

    fun buildContextJson(input: DailySummaryContextInput): String {
        val targetDate = input.targetDate
        val windowStart = targetDate.minusDays((WINDOW_DAYS - 1).toLong())
        val effectiveLang = input.targetLanguage.resolveEffective()

        // Defensively slice everything strictly to <= targetDate (and window >= windowStart for meals/activities)
        val mealsInWindow = input.mealsInWindow
            .filter { m ->
                val d = parseDate(m.meal.dateIso) ?: return@filter false
                !d.isBefore(windowStart) && !d.isAfter(targetDate)
            }
            .sortedWith(compareBy({ it.meal.dateIso }, { it.meal.minutesOfDay }, { it.meal.timestampEpochMs }))

        val activitiesInWindow = input.activitiesInWindow
            .filter { a ->
                val d = parseDate(a.dateIso) ?: return@filter false
                !d.isBefore(windowStart) && !d.isAfter(targetDate)
            }
            .sortedWith(compareBy({ it.dateIso }, { it.minutesOfDay }, { it.timestampEpochMs }))

        val lastMealBeforeTarget = input.lastMealBeforeTargetDate?.takeIf { m ->
            val d = parseDate(m.dateIso) ?: return@takeIf false
            d.isBefore(targetDate)
        }

        val weighInsChronological = input.recentWeighInsUpToTarget
            .filter { w ->
                val d = parseDate(w.dateIso) ?: return@filter false
                !d.isAfter(targetDate)
            }
            .sortedWith(compareByDescending<WeighInEntity> { it.dateIso }
                .thenByDescending { it.minutesOfDay }
                .thenByDescending { it.timestampEpochMs })
            .take(MAX_WEIGH_INS)
            .reversed()

        val mealsByDate = mealsInWindow.groupBy { it.meal.dateIso }
        val activitiesByDate = activitiesInWindow.groupBy { it.dateIso }
        val targetDateIso = targetDate.toString()

        val latestWeighIn = weighInsChronological.lastOrNull()
        val hasTargetWeighIn = weighInsChronological.any { it.dateIso == targetDateIso }

        val targetDayMeals = mealsByDate[targetDateIso].orEmpty()
        val targetDayActivities = activitiesByDate[targetDateIso].orEmpty()
        val targetScheduleAndTargets = resolveScheduleAndTargets(targetDateIso, input)
        val targetTotals = computeDayTotals(targetDayMeals, targetDayActivities)
        val fastHours = computeFastHoursBeforeFirstMeal(lastMealBeforeTarget, targetDayMeals, targetDate)
        val adherence = computeEatingWindowAdherence(targetScheduleAndTargets, targetDayMeals)

        // Seven-day logged averages (only counting days with >=1 meal for intake, >=1 activity for burn)
        val mealDayTotals = mealsByDate.values.map { computeMealListTotals(it) }
        val activityDayBurns = activitiesByDate.values.map { list -> list.sumOf { it.caloriesBurned.coerceAtLeast(0.0) } }

        val payload = buildJsonObject {
            put("target_date", targetDateIso)
            put("window_start_date", windowStart.toString())
            put("preferred_units", if (input.isImperial) "imperial" else "metric")
            put("response_language", effectiveLang.englishName)

            put("profile", buildProfileJson(input.userProfile, targetDate, latestWeighIn, input.isImperial))

            put("target_day_summary", buildJsonObject {
                put("date", targetDateIso)
                put("has_meals", targetDayMeals.isNotEmpty())
                put("has_activities", targetDayActivities.isNotEmpty())
                put("has_weigh_in", hasTargetWeighIn)
                put("schedule", buildScheduleJson(targetScheduleAndTargets))
                put("targets", buildTargetsJson(targetScheduleAndTargets?.targets))
                put("totals", buildDayTotalsJson(targetTotals))
                put("target_deltas", buildTargetDeltasJson(targetTotals, targetScheduleAndTargets?.targets))
                putNullableDouble("fast_hours_before_first_meal", fastHours?.let { round1(it) })
                putNullableString("eating_window_adherence", adherence)
            })

            put("seven_day_context", buildJsonObject {
                put("logged_meal_days_count", mealDayTotals.size)
                put("logged_activity_days_count", activityDayBurns.size)
                putNullableDouble(
                    "avg_daily_calories_eaten_on_logged_days",
                    mealDayTotals.takeIf { it.isNotEmpty() }?.let { list -> round1(list.sumOf { it.calories } / list.size) }
                )
                putNullableDouble(
                    "avg_daily_protein_g_on_logged_days",
                    mealDayTotals.takeIf { it.isNotEmpty() }?.let { list -> round1(list.sumOf { it.protein } / list.size) }
                )
                putNullableDouble(
                    "avg_daily_carbs_g_on_logged_days",
                    mealDayTotals.takeIf { it.isNotEmpty() }?.let { list -> round1(list.sumOf { it.carbs } / list.size) }
                )
                putNullableDouble(
                    "avg_daily_fat_g_on_logged_days",
                    mealDayTotals.takeIf { it.isNotEmpty() }?.let { list -> round1(list.sumOf { it.fat } / list.size) }
                )
                putNullableDouble(
                    "avg_daily_calories_burned_on_logged_days",
                    activityDayBurns.takeIf { it.isNotEmpty() }?.let { list -> round1(list.sum() / list.size) }
                )

                put("days", buildJsonArray {
                    var cursor = windowStart
                    while (!cursor.isAfter(targetDate)) {
                        val dateIso = cursor.toString()
                        val dayMeals = mealsByDate[dateIso].orEmpty()
                        val dayActivities = activitiesByDate[dateIso].orEmpty()
                        if (cursor == targetDate || dayMeals.isNotEmpty() || dayActivities.isNotEmpty()) {
                            val daySched = resolveScheduleAndTargets(dateIso, input)
                            val dayTotals = computeDayTotals(dayMeals, dayActivities)
                            add(buildJsonObject {
                                put("date", dateIso)
                                put("is_target_day", cursor == targetDate)
                                put("schedule", buildScheduleJson(daySched))
                                put("targets", buildTargetsJson(daySched?.targets))
                                put("totals", buildDayTotalsJson(dayTotals))
                                put("meals", buildMealsArray(dayMeals, input.isImperial))
                                put("activities", buildActivitiesArray(dayActivities))
                            })
                        }
                        cursor = cursor.plusDays(1)
                    }
                })
            })

            put("weigh_in_history_up_to_target", buildJsonArray {
                for (w in weighInsChronological) {
                    add(buildJsonObject {
                        put("date", w.dateIso)
                        put("time", formatMinutes24(w.minutesOfDay))
                        put("weight_kg", round2(w.weightKg))
                        put("weight_display", UnitConverter.formatWeight(w.weightKg, input.isImperial, maxDecimals = 1))
                    })
                }
            })
        }

        return payload.toString()
    }

    private fun buildProfileJson(
        profile: UserProfileConfig,
        targetDate: LocalDate,
        latestWeighIn: WeighInEntity?,
        isImperial: Boolean
    ): JsonObject = buildJsonObject {
        // Strictly send computed integer age as of targetDate, NEVER birthDateIso.
        val ageYears = UnitConverter.computeAgeYears(profile.birthDateIso, today = targetDate)
        putNullableString("biological_sex", profile.sex?.displayName)
        putNullableInt("age_years", ageYears)
        putNullableDouble("height_cm", profile.heightCm?.let { round1(it) })
        putNullableString("height_display", profile.heightCm?.let { UnitConverter.formatHeight(it, isImperial) })
        putNullableDouble("desired_weight_kg", profile.desiredWeightKg?.let { round2(it) })
        putNullableString(
            "desired_weight_display",
            profile.desiredWeightKg?.let { UnitConverter.formatWeight(it, isImperial, maxDecimals = 1) }
        )
        if (latestWeighIn != null) {
            put("latest_weight_up_to_target", buildJsonObject {
                put("date", latestWeighIn.dateIso)
                put("time", formatMinutes24(latestWeighIn.minutesOfDay))
                put("weight_kg", round2(latestWeighIn.weightKg))
                put("weight_display", UnitConverter.formatWeight(latestWeighIn.weightKg, isImperial, maxDecimals = 1))
            })
        } else {
            put("latest_weight_up_to_target", JsonNull)
        }
        val bmi = latestWeighIn?.let { UnitConverter.computeBmi(it.weightKg, profile.heightCm) }
        putNullableDouble("latest_bmi_up_to_target", bmi?.let { round1(it) })
        val remaining = if (latestWeighIn != null && profile.desiredWeightKg != null) {
            UnitConverter.formatRemainingWeight(latestWeighIn.weightKg, profile.desiredWeightKg, isImperial)
        } else {
            null
        }
        putNullableString("remaining_to_goal_display", remaining)
    }

    private fun resolveScheduleAndTargets(
        dateIso: String,
        input: DailySummaryContextInput
    ): DayScheduleAndTargets? {
        val snapshot = input.snapshotsInWindow[dateIso]
        if (snapshot != null) return snapshot
        val date = parseDate(dateIso) ?: return null
        if (date == input.todayDate) {
            return DayScheduleAndTargets(
                dateIso = dateIso,
                mode = input.liveScheduleForToday.mode,
                startMinutesOfDay = input.liveScheduleForToday.startMinutesOfDay,
                endMinutesOfDay = input.liveScheduleForToday.endMinutesOfDay,
                targets = input.liveTargetsForToday
            )
        }
        return null
    }

    private fun buildScheduleJson(snapshot: DayScheduleAndTargets?): JsonObject = buildJsonObject {
        val mode = snapshot?.mode ?: OmadMode.OFF
        put("mode", mode.name)
        when (mode) {
            OmadMode.OFF -> {
                put("start_time", JsonNull)
                put("end_time", JsonNull)
            }
            OmadMode.SINGLE_MEAL_TIME -> {
                put("start_time", formatMinutes24(snapshot!!.startMinutesOfDay))
                put("end_time", JsonNull)
            }
            OmadMode.EATING_WINDOW -> {
                put("start_time", formatMinutes24(snapshot!!.startMinutesOfDay))
                val endMin = snapshot.endMinutesOfDay ?: ((snapshot.startMinutesOfDay + 120) % 1440)
                put("end_time", formatMinutes24(endMin))
            }
        }
    }

    private fun buildTargetsJson(targets: NutritionTargets?): JsonObject = buildJsonObject {
        putNullableInt("calories", targets?.calories)
        putNullableInt("protein_g", targets?.proteinGrams)
        putNullableInt("carbs_g", targets?.carbsGrams)
        putNullableInt("fat_g", targets?.fatGrams)
        putNullableInt("calories_burned", targets?.caloriesBurned)
    }

    private data class DayTotals(
        val calories: Double,
        val protein: Double,
        val carbs: Double,
        val fat: Double,
        val burned: Double
    ) {
        val net: Double get() = calories - burned
    }

    private fun computeMealListTotals(meals: List<MealWithItems>): DayTotals {
        var cal = 0.0
        var pro = 0.0
        var carb = 0.0
        var fat = 0.0
        for (m in meals) {
            for (item in m.items) {
                val factor = item.scaleFactor
                cal += item.baselineCalories * factor
                pro += item.baselineProteinGrams * factor
                carb += item.baselineCarbsGrams * factor
                fat += item.baselineFatGrams * factor
            }
        }
        return DayTotals(cal, pro, carb, fat, 0.0)
    }

    private fun computeDayTotals(meals: List<MealWithItems>, activities: List<ActivityEntity>): DayTotals {
        val mealTotals = computeMealListTotals(meals)
        val burned = activities.sumOf { it.caloriesBurned.coerceAtLeast(0.0) }
        return mealTotals.copy(burned = burned)
    }

    private fun buildDayTotalsJson(totals: DayTotals): JsonObject = buildJsonObject {
        put("calories_eaten", round1(totals.calories))
        put("protein_g", round1(totals.protein))
        put("carbs_g", round1(totals.carbs))
        put("fat_g", round1(totals.fat))
        put("calories_burned", round1(totals.burned))
        put("net_calories", round1(totals.net))
    }

    private fun buildTargetDeltasJson(totals: DayTotals, targets: NutritionTargets?): JsonObject = buildJsonObject {
        putNullableDouble("calories_diff", targets?.calories?.let { round1(totals.calories - it) })
        putNullableDouble("protein_g_diff", targets?.proteinGrams?.let { round1(totals.protein - it) })
        putNullableDouble("carbs_g_diff", targets?.carbsGrams?.let { round1(totals.carbs - it) })
        putNullableDouble("fat_g_diff", targets?.fatGrams?.let { round1(totals.fat - it) })
        putNullableDouble("calories_burned_diff", targets?.caloriesBurned?.let { round1(totals.burned - it) })
    }

    private fun buildMealsArray(meals: List<MealWithItems>, isImperial: Boolean): JsonArray = buildJsonArray {
        for (mealWithItems in meals) {
            val m = mealWithItems.meal
            val sortedItems = mealWithItems.items.sortedBy { it.sortOrder }
            val mealTotals = computeMealListTotals(listOf(mealWithItems))
            add(buildJsonObject {
                put("time", formatMinutes24(m.minutesOfDay))
                put("title", m.title)
                put("totals", buildJsonObject {
                    put("calories", round1(mealTotals.calories))
                    put("protein_g", round1(mealTotals.protein))
                    put("carbs_g", round1(mealTotals.carbs))
                    put("fat_g", round1(mealTotals.fat))
                })
                put("items", buildJsonArray {
                    for (item in sortedItems) {
                        val factor = item.scaleFactor
                        val friendlyAmt = item.baselineFriendlyAmount * factor
                        val (detAmt, detUnit) = UnitConverter.displayFoodDetailed(
                            canonicalAmount = item.baselineDetailedAmount * factor,
                            canonicalUnit = item.detailedUnit,
                            isImperial = isImperial
                        )
                        add(buildJsonObject {
                            put("name", item.name)
                            put(
                                "friendly_portion",
                                "${UnitConverter.formatDecimal(friendlyAmt, 2)} ${item.friendlyUnit}".trim()
                            )
                            put(
                                "detailed_portion",
                                "${UnitConverter.formatDecimal(detAmt, 1)} $detUnit".trim()
                            )
                            put("calories", round1(item.baselineCalories * factor))
                            put("protein_g", round1(item.baselineProteinGrams * factor))
                            put("carbs_g", round1(item.baselineCarbsGrams * factor))
                            put("fat_g", round1(item.baselineFatGrams * factor))
                        })
                    }
                })
            })
        }
    }

    private fun buildActivitiesArray(activities: List<ActivityEntity>): JsonArray = buildJsonArray {
        // Strictly omit activity.notes to protect payload size and privacy.
        for (a in activities) {
            add(buildJsonObject {
                put("time", formatMinutes24(a.minutesOfDay))
                put("title", a.title)
                put("calories_burned", round1(a.caloriesBurned))
            })
        }
    }

    private fun computeFastHoursBeforeFirstMeal(
        lastMealBeforeTarget: MealEntity?,
        targetDayMeals: List<MealWithItems>,
        targetDate: LocalDate
    ): Double? {
        if (lastMealBeforeTarget == null || targetDayMeals.isEmpty()) return null
        val prevDate = parseDate(lastMealBeforeTarget.dateIso) ?: return null
        val firstTodayMeal = targetDayMeals.minByOrNull { it.meal.minutesOfDay }?.meal ?: return null

        val prevDateTime = LocalDateTime.of(prevDate, minutesToTime(lastMealBeforeTarget.minutesOfDay))
        val firstTodayDateTime = LocalDateTime.of(targetDate, minutesToTime(firstTodayMeal.minutesOfDay))
        val minutes = Duration.between(prevDateTime, firstTodayDateTime).toMinutes()
        if (minutes <= 0L) return null
        return minutes / 60.0
    }

    private fun computeEatingWindowAdherence(
        snapshot: DayScheduleAndTargets?,
        targetDayMeals: List<MealWithItems>
    ): String? {
        if (snapshot == null || snapshot.mode == OmadMode.OFF || targetDayMeals.isEmpty()) return null
        val minutesList = targetDayMeals.map { it.meal.minutesOfDay.coerceIn(0, 1439) }.sorted()
        return when (snapshot.mode) {
            OmadMode.OFF -> null
            OmadMode.SINGLE_MEAL_TIME -> {
                val targetMin = snapshot.startMinutesOfDay.coerceIn(0, 1439)
                val first = minutesList.first()
                val diff = first - targetMin
                val mealsCount = minutesList.size
                val timingNote = when {
                    kotlin.math.abs(diff) <= 30 -> "within 30 min of scheduled OMAD time (${formatMinutes24(targetMin)})"
                    diff < 0 -> "${formatDurationHuman(kotlin.math.abs(diff))} earlier than scheduled OMAD time (${formatMinutes24(targetMin)})"
                    else -> "${formatDurationHuman(diff)} later than scheduled OMAD time (${formatMinutes24(targetMin)})"
                }
                if (mealsCount == 1) "1 meal logged, $timingNote" else "$mealsCount meals logged (first meal $timingNote)"
            }
            OmadMode.EATING_WINDOW -> {
                val startMin = snapshot.startMinutesOfDay.coerceIn(0, 1439)
                val endMin = (snapshot.endMinutesOfDay ?: ((startMin + 120) % 1440)).coerceIn(0, 1439)
                val windowLabel = "${formatMinutes24(startMin)}-${formatMinutes24(endMin)}"
                val insideCount = minutesList.count { m ->
                    if (endMin >= startMin) {
                        m in startMin..endMin
                    } else {
                        m >= startMin || m <= endMin
                    }
                }
                when (insideCount) {
                    minutesList.size -> "all ${minutesList.size} meal(s) logged inside eating window ($windowLabel)"
                    0 -> "0 of ${minutesList.size} meal(s) logged inside eating window ($windowLabel)"
                    else -> "$insideCount of ${minutesList.size} meal(s) logged inside eating window ($windowLabel)"
                }
            }
        }
    }

    private fun parseDate(iso: String): LocalDate? = runCatching { LocalDate.parse(iso) }.getOrNull()

    private fun minutesToTime(minutes: Int): LocalTime {
        val clamped = ((minutes % 1440) + 1440) % 1440
        return LocalTime.of(clamped / 60, clamped % 60)
    }

    private fun formatMinutes24(minutes: Int): String {
        val clamped = ((minutes % 1440) + 1440) % 1440
        return String.format(Locale.US, "%02d:%02d", clamped / 60, clamped % 60)
    }

    private fun formatDurationHuman(totalMinutes: Int): String {
        val absMinutes = kotlin.math.abs(totalMinutes)
        val hours = absMinutes / 60
        val mins = absMinutes % 60
        val hourLabel = if (hours == 1) "hour" else "hours"
        val minLabel = if (mins == 1) "minute" else "minutes"
        return when {
            hours == 0 -> "$mins $minLabel"
            mins == 0 -> "$hours $hourLabel"
            else -> "$hours $hourLabel $mins $minLabel"
        }
    }

    private fun round1(value: Double): Double {
        if (!value.isFinite()) return 0.0
        return BigDecimal.valueOf(value).setScale(1, RoundingMode.HALF_UP).toDouble()
    }

    private fun round2(value: Double): Double {
        if (!value.isFinite()) return 0.0
        return BigDecimal.valueOf(value).setScale(2, RoundingMode.HALF_UP).toDouble()
    }

    private fun kotlinx.serialization.json.JsonObjectBuilder.putNullableString(key: String, value: String?) {
        if (value == null) put(key, JsonNull) else put(key, value)
    }

    private fun kotlinx.serialization.json.JsonObjectBuilder.putNullableInt(key: String, value: Int?) {
        if (value == null) put(key, JsonNull) else put(key, value)
    }

    private fun kotlinx.serialization.json.JsonObjectBuilder.putNullableDouble(key: String, value: Double?) {
        if (value == null || !value.isFinite()) put(key, JsonNull) else put(key, value)
    }
}
