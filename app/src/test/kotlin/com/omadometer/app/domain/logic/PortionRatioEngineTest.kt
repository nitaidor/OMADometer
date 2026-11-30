package com.omadometer.app.domain.logic

import com.omadometer.app.domain.model.EditableFoodItem
import com.omadometer.app.domain.model.FoodBaseline
import com.omadometer.app.domain.model.ItemLoadState
import com.omadometer.app.domain.model.PortionViewMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PortionRatioEngineTest {

    private val riceBaseline = FoodBaseline(
        friendlyAmount = 3.0,
        friendlyUnit = "spoons",
        detailedAmount = 30.0,
        detailedUnit = "g",
        calories = 39.0,
        proteinGrams = 0.8,
        carbsGrams = 8.4,
        fatGrams = 0.1
    )

    @Test
    fun ratioToggle_roundTripsWithoutDrift() {
        val factorFrom4Spoons = PortionRatioEngine.scaleFactorFromInput(
            inputAmount = 4.0,
            mode = PortionViewMode.FRIENDLY,
            baseline = riceBaseline
        )!!
        val detailed = PortionRatioEngine.displayAmount(factorFrom4Spoons, PortionViewMode.DETAILED, riceBaseline)!!
        assertEquals(40.0, detailed, 0.0001)

        val factorAfterDetailed = PortionRatioEngine.scaleFactorFromInput(
            inputAmount = detailed,
            mode = PortionViewMode.DETAILED,
            baseline = riceBaseline
        )!!
        val friendlyBack = PortionRatioEngine.displayAmount(factorAfterDetailed, PortionViewMode.FRIENDLY, riceBaseline)!!
        assertEquals(4.0, friendlyBack, 0.0001)

        val totals = PortionRatioEngine.scaledNutrition(factorAfterDetailed, riceBaseline)
        assertEquals(52.0, totals.calories, 0.0001)
    }

    @Test
    fun blankAndNegativeInputs_returnNullAndZeroNutrition() {
        assertNull(PortionRatioEngine.scaleFactorFromInput(null, PortionViewMode.FRIENDLY, riceBaseline))
        assertNull(PortionRatioEngine.scaleFactorFromInput(-1.0, PortionViewMode.DETAILED, riceBaseline))

        val totals = PortionRatioEngine.scaledNutrition(null, riceBaseline)
        assertEquals(0.0, totals.calories, 0.0)
        assertEquals(0.0, totals.proteinGrams, 0.0)
    }

    @Test
    fun zeroDivisorBaseline_isSanitizedSafely() {
        val zeroBaseline = FoodBaseline(
            friendlyAmount = 0.0,
            friendlyUnit = "",
            detailedAmount = 0.0,
            detailedUnit = "",
            calories = -5.0,
            proteinGrams = 1.0,
            carbsGrams = 2.0,
            fatGrams = 3.0
        )
        val factor = PortionRatioEngine.scaleFactorFromInput(2.0, PortionViewMode.FRIENDLY, zeroBaseline)
        assertEquals(2.0, factor!!, 0.0001)
        val totals = PortionRatioEngine.scaledNutrition(factor, zeroBaseline)
        assertEquals(0.0, totals.calories, 0.0)
    }

    @Test
    fun sumMealTotals_ignoresPendingItems() {
        val ready = EditableFoodItem(
            id = "1",
            name = "Rice",
            baseline = riceBaseline,
            scaleFactor = 1.0,
            rawInputText = "3",
            loadState = ItemLoadState.Ready
        )
        val pending = EditableFoodItem(
            id = "2",
            name = "Eggs",
            baseline = null,
            scaleFactor = null,
            rawInputText = "",
            loadState = ItemLoadState.Loading
        )
        val totals = PortionRatioEngine.sumMealTotals(listOf(ready, pending))
        assertEquals(39.0, totals.calories, 0.0001)
    }
}