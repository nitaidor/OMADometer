package com.omadometer.app.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.omadometer.app.data.local.MealEntity
import com.omadometer.app.data.local.MealItemEntity
import com.omadometer.app.data.local.OmadDatabase
import com.omadometer.app.data.repository.FoodConversionRepository
import com.omadometer.app.data.repository.MealRepository
import com.omadometer.app.data.repository.toBaseline
import com.omadometer.app.domain.model.FoodBaseline
import com.omadometer.app.domain.model.NutritionTargets
import com.omadometer.app.domain.model.OmadMode
import com.omadometer.app.domain.model.OmadScheduleConfig
import java.time.LocalDate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DailyDaySnapshotAndPastMealTest {

    private lateinit var db: OmadDatabase
    private lateinit var mealRepo: MealRepository
    private lateinit var chartRepo: FoodConversionRepository

    @Before
    fun setup() {
        db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            OmadDatabase::class.java
        ).allowMainThreadQueries().build()
        mealRepo = MealRepository(db)
        chartRepo = FoodConversionRepository(db.foodConversionDao())
    }

    @After
    fun teardown() {
        db.close()
    }

    @Test
    fun updatingScheduleAndTargets_preservesPastDateSnapshots() = runTest {
        val oldSchedule = OmadScheduleConfig(OmadMode.EATING_WINDOW, 17 * 60, 19 * 60)
        val oldTargets = NutritionTargets(calories = 2000, proteinGrams = 150)

        val day1 = LocalDate.of(2026, 11, 20)
        val day3 = LocalDate.of(2026, 11, 22)

        mealRepo.saveMeal(
            meal = MealEntity("m1", day1.toString(), 1000L, 18 * 60, "Dinner", null, "TEXT_BATCH"),
            items = listOf(
                MealItemEntity("i1", "m1", 0, "Rice", "spoons", 3.0, "g", 30.0, 39.0, 0.8, 8.4, 0.1, 1.0)
            ),
            fallbackSchedule = oldSchedule,
            fallbackTargets = oldTargets
        )

        val newSchedule = OmadScheduleConfig(OmadMode.SINGLE_MEAL_TIME, 20 * 60, null)
        val newTargets = NutritionTargets(calories = 1800, proteinGrams = 140)
        mealRepo.updateTodayAndFreezePastDays(day3, oldSchedule, oldTargets, newSchedule, newTargets)

        val snapDay1 = mealRepo.observeDaySnapshot(day1.toString()).first()!!
        val snapDay2 = mealRepo.observeDaySnapshot(day1.plusDays(1).toString()).first()!!
        val snapDay3 = mealRepo.observeDaySnapshot(day3.toString()).first()!!

        assertEquals(OmadMode.EATING_WINDOW, snapDay1.mode)
        assertEquals(2000, snapDay1.targets.calories)
        assertEquals(OmadMode.EATING_WINDOW, snapDay2.mode)
        assertEquals(OmadMode.SINGLE_MEAL_TIME, snapDay3.mode)
        assertEquals(1800, snapDay3.targets.calories)
    }

    @Test
    fun pastMeal_preservesItemRatio_whileNewChartEntryAppliesToAddedItem() = runTest {
        val dateIso = "2026-11-25"
        val oldRice = FoodBaseline(3.0, "spoons", 30.0, "g", 39.0, 0.8, 8.4, 0.1)
        chartRepo.overwriteFromInitialAi(listOf("Rice" to oldRice))

        mealRepo.saveMeal(
            meal = MealEntity("m_past", dateIso, 1000L, 18 * 60, "Meal", null, "TEXT_BATCH"),
            items = listOf(
                MealItemEntity("item_old", "m_past", 0, "Rice", "spoons", 3.0, "g", 30.0, 39.0, 0.8, 8.4, 0.1, 1.0)
            ),
            fallbackSchedule = OmadScheduleConfig(),
            fallbackTargets = NutritionTargets(calories = 2000)
        )

        // Later scan overwrites conversion chart for Rice
        val newRice = FoodBaseline(1.0, "cup", 158.0, "g", 205.0, 4.3, 44.5, 0.4)
        chartRepo.overwriteFromInitialAi(listOf("Rice" to newRice))

        val loaded = mealRepo.getMealWithItems("m_past")!!
        val existingItem = loaded.items.first()
        assertEquals("spoons", existingItem.friendlyUnit)
        assertEquals(39.0, existingItem.baselineCalories, 0.001)

        // Adding a new food to that past meal reads newest chart entry and updates daily totals
        val newestRice = chartRepo.findConversion("Rice")!!.toBaseline()
        val updatedItems = loaded.items + MealItemEntity(
            "item_new", "m_past", 1, "Rice",
            newestRice.friendlyUnit, newestRice.friendlyAmount,
            newestRice.detailedUnit, newestRice.detailedAmount,
            newestRice.calories, newestRice.proteinGrams, newestRice.carbsGrams, newestRice.fatGrams,
            1.0
        )
        mealRepo.saveMeal(loaded.meal, updatedItems, OmadScheduleConfig(), NutritionTargets(calories = 2000))

        val mealsForDay = mealRepo.observeMealsForDate(dateIso).first()
        val totals = MealRepository.computeTotals(mealsForDay)
        assertEquals(244.0, totals.calories, 0.001)
    }
}