package com.omadometer.app.ui.meal

import com.omadometer.app.domain.model.FoodBaseline
import com.omadometer.app.domain.model.PortionViewMode
import org.junit.Assert.assertEquals
import org.junit.Test

class MealEditorDefaultQuantityTest {

    private val breadBaseline = FoodBaseline(
        friendlyAmount = 1.0,
        friendlyUnit = "slice",
        detailedAmount = 30.0,
        detailedUnit = "g",
        calories = 80.0,
        proteinGrams = 3.0,
        carbsGrams = 15.0,
        fatGrams = 1.0
    )

    private val multiUnitBaseline = FoodBaseline(
        friendlyAmount = 2.0,
        friendlyUnit = "slices",
        detailedAmount = 60.0,
        detailedUnit = "g",
        calories = 160.0,
        proteinGrams = 6.0,
        carbsGrams = 30.0,
        fatGrams = 2.0
    )

    @Test
    fun defaultOneFriendlyUnit_friendlyModeReturnsOne() {
        val (factor, text) = MealEditorViewModel.defaultOneFriendlyUnit(
            baseline = breadBaseline,
            activeMode = PortionViewMode.FRIENDLY,
            isImperial = false
        )
        assertEquals(1.0, factor, 1e-6)
        assertEquals("1", text)
    }

    @Test
    fun defaultOneFriendlyUnit_multiUnitBaselineScalesToSingleFriendlyUnit() {
        val (factor, text) = MealEditorViewModel.defaultOneFriendlyUnit(
            baseline = multiUnitBaseline,
            activeMode = PortionViewMode.FRIENDLY,
            isImperial = false
        )
        assertEquals(0.5, factor, 1e-6)
        assertEquals("1", text)
    }

    @Test
    fun defaultOneFriendlyUnit_detailedModeMetricShowsGramsForOneFriendlyUnit() {
        val (factor, text) = MealEditorViewModel.defaultOneFriendlyUnit(
            baseline = multiUnitBaseline,
            activeMode = PortionViewMode.DETAILED,
            isImperial = false
        )
        assertEquals(0.5, factor, 1e-6)
        assertEquals("30", text)
    }

    @Test
    fun defaultOneFriendlyUnit_detailedModeImperialConvertsToOunces() {
        val (factor, text) = MealEditorViewModel.defaultOneFriendlyUnit(
            baseline = breadBaseline,
            activeMode = PortionViewMode.DETAILED,
            isImperial = true
        )
        assertEquals(1.0, factor, 1e-6)
        assertEquals("1.06", text)
    }
}
