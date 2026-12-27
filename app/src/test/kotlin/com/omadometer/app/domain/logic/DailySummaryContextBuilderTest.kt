package com.omadometer.app.domain.logic

import com.omadometer.app.data.local.ActivityEntity
import com.omadometer.app.data.local.MealEntity
import com.omadometer.app.data.local.MealItemEntity
import com.omadometer.app.data.local.MealWithItems
import com.omadometer.app.data.local.WeighInEntity
import com.omadometer.app.domain.model.ActivityLevel
import com.omadometer.app.domain.model.AppLanguage
import com.omadometer.app.domain.model.BiologicalSex
import com.omadometer.app.domain.model.DayScheduleAndTargets
import com.omadometer.app.domain.model.EatingWindow
import com.omadometer.app.domain.model.NutritionTargets
import com.omadometer.app.domain.model.OmadMode
import com.omadometer.app.domain.model.OmadScheduleConfig
import com.omadometer.app.domain.model.UserProfileConfig
import java.time.LocalDate
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.double
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DailySummaryContextBuilderTest {

    private fun meal(
        id: String,
        dateIso: String,
        minutes: Int,
        title: String,
        calories: Double,
        protein: Double,
        carbs: Double,
        fat: Double
    ) = MealWithItems(
        meal = MealEntity(
            id = id,
            dateIso = dateIso,
            timestampEpochMs = 1_000L,
            minutesOfDay = minutes,
            title = title,
            thumbnailPath = null,
            sourceType = "TEXT_BATCH"
        ),
        items = listOf(
            MealItemEntity(
                id = "${id}_i1",
                mealId = id,
                sortOrder = 0,
                name = "Grilled Beef",
                friendlyUnit = "serving",
                baselineFriendlyAmount = 1.0,
                detailedUnit = "g",
                baselineDetailedAmount = 200.0,
                baselineCalories = calories,
                baselineProteinGrams = protein,
                baselineCarbsGrams = carbs,
                baselineFatGrams = fat,
                scaleFactor = 1.0
            )
        )
    )

    @Test
    fun buildContextJson_slicesStrictlyToTargetDateAndOmitsDobAndActivityNotes() {
        val targetDate = LocalDate.of(2026, 12, 10)
        val weighIns = (1..35).map { day ->
            val d = targetDate.minusDays((35 - day).toLong())
            WeighInEntity(
                id = "w$day",
                dateIso = d.toString(),
                timestampEpochMs = day.toLong(),
                minutesOfDay = 8 * 60,
                weightKg = 90.0 - day * 0.1
            )
        } + WeighInEntity(
            id = "w_future",
            dateIso = "2026-12-11",
            timestampEpochMs = 999L,
            minutesOfDay = 8 * 60,
            weightKg = 70.0
        )

        val jsonStr = DailySummaryContextBuilder.buildContextJson(
            DailySummaryContextInput(
                targetDate = targetDate,
                todayDate = LocalDate.of(2026, 12, 15),
                mealsInWindow = listOf(
                    meal("m_prev", "2026-12-09", 18 * 60, "Yesterday Dinner", 1200.0, 100.0, 80.0, 50.0),
                    meal("m_today", "2026-12-10", 17 * 60, "Today OMAD", 1600.0, 140.0, 100.0, 60.0),
                    meal("m_future", "2026-12-11", 17 * 60, "FUTURE_MEAL_SECRET", 9999.0, 9.0, 9.0, 9.0)
                ),
                lastMealBeforeTargetDate = MealEntity(
                    id = "m_prev",
                    dateIso = "2026-12-09",
                    timestampEpochMs = 1_000L,
                    minutesOfDay = 18 * 60,
                    title = "Yesterday Dinner",
                    thumbnailPath = null,
                    sourceType = "TEXT_BATCH"
                ),
                activitiesInWindow = listOf(
                    ActivityEntity(
                        id = "a1",
                        dateIso = "2026-12-10",
                        timestampEpochMs = 2_000L,
                        minutesOfDay = 10 * 60,
                        title = "Morning Run",
                        caloriesBurned = 350.0,
                        notes = "SECRET_LONG_ACTIVITY_NOTE"
                    ),
                    ActivityEntity(
                        id = "a_future",
                        dateIso = "2026-12-12",
                        timestampEpochMs = 3_000L,
                        minutesOfDay = 10 * 60,
                        title = "FUTURE_RUN_SECRET",
                        caloriesBurned = 999.0,
                        notes = "FUTURE_NOTE"
                    )
                ),
                recentWeighInsUpToTarget = weighIns,
                snapshotsInWindow = mapOf(
                    "2026-12-09" to DayScheduleAndTargets(
                        dateIso = "2026-12-09",
                        mode = OmadMode.SINGLE_MEAL_TIME,
                        startMinutesOfDay = 17 * 60,
                        endMinutesOfDay = null,
                        targets = NutritionTargets(
                            calories = 1800,
                            proteinGrams = 140,
                            carbsGrams = 160,
                            fatGrams = 55,
                            caloriesBurned = 300
                        )
                    ),
                    "2026-12-10" to DayScheduleAndTargets(
                        dateIso = "2026-12-10",
                        mode = OmadMode.EATING_WINDOW,
                        startMinutesOfDay = 16 * 60,
                        endMinutesOfDay = 19 * 60,
                        targets = NutritionTargets(
                            restingCalories = 2100,
                            dailyDeficitTarget = 500,
                            proteinGrams = 150,
                            carbsGrams = 150,
                            fatGrams = 60
                        )
                    )
                ),
                liveScheduleForToday = OmadScheduleConfig(mode = OmadMode.OFF),
                liveTargetsForToday = NutritionTargets(restingCalories = 5000, dailyDeficitTarget = 0),
                userProfile = UserProfileConfig(
                    heightCm = 180.0,
                    birthDateIso = "1996-05-01",
                    sex = BiologicalSex.MALE,
                    desiredWeightKg = 80.0,
                    activityLevel = ActivityLevel.LIGHTLY_ACTIVE
                ),
                isImperial = false,
                targetLanguage = AppLanguage.EN
            )
        )

        // Privacy & strict date-slicing assertions
        assertFalse("birthDateIso must never be sent", jsonStr.contains("1996-05-01"))
        assertFalse("birth_date key must never be sent", jsonStr.contains("birth_date"))
        assertFalse("activity notes must never be sent", jsonStr.contains("SECRET_LONG_ACTIVITY_NOTE"))
        assertFalse("activity notes key must never be sent", jsonStr.contains("\"notes\""))
        assertFalse("future meal must be excluded", jsonStr.contains("FUTURE_MEAL_SECRET"))
        assertFalse("future activity must be excluded", jsonStr.contains("FUTURE_RUN_SECRET"))
        assertFalse("future weigh-in must be excluded", jsonStr.contains("2026-12-11"))
        assertFalse("live today targets must not leak into past date", jsonStr.contains("5000"))

        val root = Json.parseToJsonElement(jsonStr).jsonObject
        assertEquals("2026-12-10", root["target_date"]!!.jsonPrimitive.content)
        assertEquals(30, root["profile"]!!.jsonObject["age_years"]!!.jsonPrimitive.int)
        assertEquals("LIGHTLY_ACTIVE", root["profile"]!!.jsonObject["activity_level"]!!.jsonPrimitive.content)
        assertFalse("net_calories must not be emitted", jsonStr.contains("net_calories"))

        val targetSummary = root["target_day_summary"]!!.jsonObject
        assertEquals(23.0, targetSummary["fast_hours_before_first_meal"]!!.jsonPrimitive.double, 0.01)
        assertEquals("dynamic_energy_balance", targetSummary["targets"]!!.jsonObject["model"]!!.jsonPrimitive.content)
        assertEquals(1950.0, targetSummary["targets"]!!.jsonObject["calorie_budget_kcal"]!!.jsonPrimitive.double, 0.01)
        // With 350 kcal activity & default 0% protein split (rest-day C=150g->600 kcal, F=60g->540 kcal => 53% C / 47% F):
        // Protein stays 150g, Carbs = round(150 + 350*0.53/4) = 196g, Fat = round(60 + 350*0.47/9) = 78g
        assertEquals(150, targetSummary["targets"]!!.jsonObject["protein_g"]!!.jsonPrimitive.int)
        assertEquals(196, targetSummary["targets"]!!.jsonObject["carbs_g"]!!.jsonPrimitive.int)
        assertEquals(78, targetSummary["targets"]!!.jsonObject["fat_g"]!!.jsonPrimitive.int)
        assertEquals(150, targetSummary["targets"]!!.jsonObject["rest_day_protein_g"]!!.jsonPrimitive.int)
        assertEquals(150, targetSummary["targets"]!!.jsonObject["rest_day_carbs_g"]!!.jsonPrimitive.int)
        assertEquals(60, targetSummary["targets"]!!.jsonObject["rest_day_fat_g"]!!.jsonPrimitive.int)
        assertEquals(1600.0, targetSummary["totals"]!!.jsonObject["calories_eaten"]!!.jsonPrimitive.double, 0.01)
        assertEquals(350.0, targetSummary["totals"]!!.jsonObject["activity_burned_kcal"]!!.jsonPrimitive.double, 0.01)
        assertEquals(2450.0, targetSummary["totals"]!!.jsonObject["total_daily_burn_kcal"]!!.jsonPrimitive.double, 0.01)
        assertEquals(1950.0, targetSummary["totals"]!!.jsonObject["calorie_budget_kcal"]!!.jsonPrimitive.double, 0.01)
        assertEquals(850.0, targetSummary["totals"]!!.jsonObject["actual_deficit_kcal"]!!.jsonPrimitive.double, 0.01)
        assertEquals(-350.0, targetSummary["target_deltas"]!!.jsonObject["calories_vs_budget_diff"]!!.jsonPrimitive.double, 0.01)
        assertEquals(350.0, targetSummary["target_deltas"]!!.jsonObject["deficit_vs_target_diff"]!!.jsonPrimitive.double, 0.01)
        assertEquals(-10.0, targetSummary["target_deltas"]!!.jsonObject["protein_g_diff"]!!.jsonPrimitive.double, 0.01)
        assertEquals(-96.0, targetSummary["target_deltas"]!!.jsonObject["carbs_g_diff"]!!.jsonPrimitive.double, 0.01)
        assertEquals(-18.0, targetSummary["target_deltas"]!!.jsonObject["fat_g_diff"]!!.jsonPrimitive.double, 0.01)
        assertTrue(targetSummary["eating_window_adherence"]!!.jsonPrimitive.content.contains("inside eating window"))

        // Mixed 7-day window: older day preserves legacy_static without fabricating deficit or scaling macros
        val days = root["seven_day_context"]!!.jsonObject["days"]!!.jsonArray
        val legacyDay = days.first { it.jsonObject["date"]!!.jsonPrimitive.content == "2026-12-09" }.jsonObject
        assertEquals("legacy_static", legacyDay["targets"]!!.jsonObject["model"]!!.jsonPrimitive.content)
        assertEquals(140, legacyDay["targets"]!!.jsonObject["protein_g"]!!.jsonPrimitive.int)
        assertEquals(160, legacyDay["targets"]!!.jsonObject["carbs_g"]!!.jsonPrimitive.int)
        assertEquals(55, legacyDay["targets"]!!.jsonObject["fat_g"]!!.jsonPrimitive.int)
        assertFalse(legacyDay["totals"]!!.jsonObject.containsKey("actual_deficit_kcal"))

        val weighInHistory = root["weigh_in_history_up_to_target"]!!.jsonArray
        assertEquals(30, weighInHistory.size)
        assertEquals("2026-12-10", weighInHistory.last().jsonObject["date"]!!.jsonPrimitive.content)
        assertEquals("08:00", weighInHistory.last().jsonObject["time"]!!.jsonPrimitive.content)

        val sevenDay = root["seven_day_context"]!!.jsonObject
        assertEquals(2, sevenDay["logged_meal_days_count"]!!.jsonPrimitive.int)
        assertEquals(1400.0, sevenDay["avg_daily_calories_eaten_on_logged_days"]!!.jsonPrimitive.double, 0.01)
        assertEquals(850.0, sevenDay["avg_daily_actual_deficit_on_dynamic_days"]!!.jsonPrimitive.double, 0.01)
    }

    @Test
    fun eatingWindowAdherence_formatsOmadTimeDeltaInHoursAndMinutes() {
        val targetDate = LocalDate.of(2026, 12, 20)

        fun adherenceFor(mealMinutes: Int, omadMinutes: Int): String {
            val jsonStr = DailySummaryContextBuilder.buildContextJson(
                DailySummaryContextInput(
                    targetDate = targetDate,
                    todayDate = targetDate,
                    mealsInWindow = listOf(
                        meal("m1", targetDate.toString(), mealMinutes, "Meal", 1200.0, 100.0, 80.0, 50.0)
                    ),
                    lastMealBeforeTargetDate = null,
                    activitiesInWindow = emptyList(),
                    recentWeighInsUpToTarget = emptyList(),
                    snapshotsInWindow = emptyMap(),
                    liveScheduleForToday = OmadScheduleConfig(
                        mode = OmadMode.SINGLE_MEAL_TIME,
                        startMinutesOfDay = omadMinutes
                    ),
                    liveTargetsForToday = NutritionTargets(),
                    userProfile = UserProfileConfig(),
                    isImperial = false,
                    targetLanguage = AppLanguage.EN
                )
            )
            return Json.parseToJsonElement(jsonStr).jsonObject["target_day_summary"]!!
                .jsonObject["eating_window_adherence"]!!.jsonPrimitive.content
        }

        val morning = adherenceFor(mealMinutes = 8 * 60 + 58, omadMinutes = 17 * 60)
        assertTrue(morning.contains("8 hours 2 minutes earlier than scheduled OMAD time (17:00)"))
        assertFalse(morning.contains("482 min"))

        val exactHour = adherenceFor(mealMinutes = 18 * 60, omadMinutes = 17 * 60)
        assertTrue(exactHour.contains("1 hour later than scheduled OMAD time (17:00)"))

        val subHour = adherenceFor(mealMinutes = 17 * 60 + 45, omadMinutes = 17 * 60)
        assertTrue(subHour.contains("45 minutes later than scheduled OMAD time (17:00)"))
    }

    @Test
    fun eatingWindowAdherence_multiWindowChecksAllWindowsAndEmitsArray() {
        val targetDate = LocalDate.of(2026, 12, 27)
        val jsonStr = DailySummaryContextBuilder.buildContextJson(
            DailySummaryContextInput(
                targetDate = targetDate,
                todayDate = targetDate,
                mealsInWindow = listOf(
                    meal("m1", targetDate.toString(), 9 * 60, "Breakfast", 600.0, 40.0, 50.0, 20.0),
                    meal("m2", targetDate.toString(), 18 * 60 + 30, "Dinner", 900.0, 70.0, 70.0, 30.0),
                    meal("m3", targetDate.toString(), 14 * 60, "Snack", 200.0, 5.0, 30.0, 5.0)
                ),
                lastMealBeforeTargetDate = null,
                activitiesInWindow = emptyList(),
                recentWeighInsUpToTarget = emptyList(),
                snapshotsInWindow = emptyMap(),
                liveScheduleForToday = OmadScheduleConfig(
                    mode = OmadMode.EATING_WINDOW,
                    eatingWindows = listOf(
                        EatingWindow(8 * 60, 10 * 60),
                        EatingWindow(18 * 60, 20 * 60)
                    )
                ),
                liveTargetsForToday = NutritionTargets(),
                userProfile = UserProfileConfig(),
                isImperial = false,
                targetLanguage = AppLanguage.EN
            )
        )

        val root = Json.parseToJsonElement(jsonStr).jsonObject
        val targetSummary = root["target_day_summary"]!!.jsonObject
        val adherence = targetSummary["eating_window_adherence"]!!.jsonPrimitive.content
        assertEquals("2 of 3 meal(s) logged inside eating windows (08:00-10:00, 18:00-20:00)", adherence)

        val scheduleJson = targetSummary["schedule"]!!.jsonObject
        assertTrue(scheduleJson.toString().contains("\"eating_windows\""))
        assertTrue(scheduleJson.toString().contains("08:00"))
        assertTrue(scheduleJson.toString().contains("20:00"))
    }

    @Test
    fun priorDailySummaries_includesOnlyPriorSixDaysAndExcludesTargetAndFuture() {
        val targetDate = LocalDate.of(2026, 12, 10)
        val jsonStr = DailySummaryContextBuilder.buildContextJson(
            DailySummaryContextInput(
                targetDate = targetDate,
                todayDate = LocalDate.of(2026, 12, 12),
                mealsInWindow = listOf(
                    meal("m1", "2026-12-10", 18 * 60, "Dinner", 1500.0, 130.0, 120.0, 50.0)
                ),
                lastMealBeforeTargetDate = null,
                activitiesInWindow = emptyList(),
                recentWeighInsUpToTarget = emptyList(),
                snapshotsInWindow = emptyMap(),
                liveScheduleForToday = OmadScheduleConfig(mode = OmadMode.OFF),
                liveTargetsForToday = NutritionTargets(),
                userProfile = UserProfileConfig(autoTargetsNotes = "Low carb, high protein"),
                isImperial = false,
                targetLanguage = AppLanguage.EN,
                priorSummariesInWindow = listOf(
                    PriorDailySummaryContext(
                        dateIso = "2026-12-03",
                        headline = "TOO_OLD_SUMMARY",
                        overview = "Outside 6-day prior window."
                    ),
                    PriorDailySummaryContext(
                        dateIso = "2026-12-09",
                        headline = "Great Deficit Day",
                        overview = "Solid protein and deficit adherence.",
                        actionableTips = listOf("Add leafy greens", "Keep water high"),
                        followUps = listOf("Traveling for work this week" to "Focus on grilled protein options.")
                    ),
                    PriorDailySummaryContext(
                        dateIso = "2026-12-10",
                        headline = "TARGET_DAY_OLD_SUMMARY_MUST_NOT_LEAK",
                        overview = "Old summary being regenerated."
                    ),
                    PriorDailySummaryContext(
                        dateIso = "2026-12-11",
                        headline = "FUTURE_SUMMARY_MUST_NOT_LEAK",
                        overview = "Future summary."
                    )
                )
            )
        )

        assertFalse(jsonStr.contains("TOO_OLD_SUMMARY"))
        assertFalse(jsonStr.contains("TARGET_DAY_OLD_SUMMARY_MUST_NOT_LEAK"))
        assertFalse(jsonStr.contains("FUTURE_SUMMARY_MUST_NOT_LEAK"))

        val root = Json.parseToJsonElement(jsonStr).jsonObject
        assertEquals("Low carb, high protein", root["profile"]!!.jsonObject["diet_notes"]!!.jsonPrimitive.content)
        val priors = root["prior_daily_summaries"]!!.jsonArray
        assertEquals(1, priors.size)
        val prior = priors[0].jsonObject
        assertEquals("2026-12-09", prior["date"]!!.jsonPrimitive.content)
        assertEquals("Great Deficit Day", prior["headline"]!!.jsonPrimitive.content)
        assertEquals("Solid protein and deficit adherence.", prior["overview"]!!.jsonPrimitive.content)
        assertEquals(2, prior["actionable_tips"]!!.jsonArray.size)
        assertEquals(
            "Traveling for work this week",
            prior["follow_ups"]!!.jsonArray[0].jsonObject["question"]!!.jsonPrimitive.content
        )
    }
}
