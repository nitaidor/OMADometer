package com.omadometer.app.ui.meal

import com.omadometer.app.data.remote.AiFoodRatioDto
import com.omadometer.app.domain.logic.PortionRatioEngine
import com.omadometer.app.domain.model.FoodBaseline
import com.omadometer.app.domain.model.PortionViewMode
import org.junit.Assert.assertEquals
import org.junit.Test

class PhotoScanScalingTest {

    @Test
    fun resolvePhotoItemScaleFactor_scalesCachedChartFoodToAiDetailedWeight() {
        val savedPatty = FoodBaseline(
            friendlyAmount = 1.0,
            friendlyUnit = "patty",
            detailedAmount = 150.0,
            detailedUnit = "g",
            calories = 380.0,
            proteinGrams = 38.0,
            carbsGrams = 0.0,
            fatGrams = 25.0
        )
        val aiDto = AiFoodRatioDto(
            name = "Grilled Beef Patty",
            friendlyAmount = 2.67,
            friendlyUnit = "patty",
            detailedAmount = 400.0,
            detailedUnit = "g",
            calories = 1013.0,
            proteinG = 101.3,
            carbsG = 0.0,
            fatG = 66.7
        )

        val scaleFactor = MealEditorViewModel.resolvePhotoItemScaleFactor(aiDto, savedPatty)
        assertEquals(400.0 / 150.0, scaleFactor, 0.0001)

        val friendlyDisplay = PortionRatioEngine.displayAmount(
            scaleFactor = scaleFactor,
            mode = PortionViewMode.FRIENDLY,
            baseline = savedPatty,
            isImperial = false
        )
        assertEquals("2.67", PortionRatioEngine.formatQuantity(friendlyDisplay))

        val totals = PortionRatioEngine.scaledNutrition(scaleFactor, savedPatty)
        assertEquals(1013.33, totals.calories, 0.1)
        assertEquals(101.33, totals.proteinGrams, 0.1)
        assertEquals(66.67, totals.fatGrams, 0.1)
    }

    @Test
    fun resolvePhotoItemScaleFactor_returnsOneForUnlistedFood() {
        val aiDto = AiFoodRatioDto(
            name = "Seasoned Fries",
            friendlyAmount = 1.0,
            friendlyUnit = "serving",
            detailedAmount = 150.0,
            detailedUnit = "g",
            calories = 420.0,
            proteinG = 5.0,
            carbsG = 55.0,
            fatG = 20.0
        )

        val scaleFactor = MealEditorViewModel.resolvePhotoItemScaleFactor(aiDto, cachedBaseline = null)
        assertEquals(1.0, scaleFactor, 0.0001)
    }

    @Test
    fun resolvePhotoItemScaleFactor_scalesVisualMultiCountEggsAgainstSavedChart() {
        val savedEgg = FoodBaseline(
            friendlyAmount = 1.0,
            friendlyUnit = "egg",
            detailedAmount = 50.0,
            detailedUnit = "g",
            calories = 78.0,
            proteinGrams = 6.0,
            carbsGrams = 0.6,
            fatGrams = 5.3
        )
        val aiDto = AiFoodRatioDto(
            name = "Boiled Egg",
            friendlyAmount = 3.0,
            friendlyUnit = "egg",
            detailedAmount = 150.0,
            detailedUnit = "g",
            calories = 234.0,
            proteinG = 18.0,
            carbsG = 1.8,
            fatG = 15.9
        )

        val scaleFactor = MealEditorViewModel.resolvePhotoItemScaleFactor(aiDto, savedEgg)
        assertEquals(3.0, scaleFactor, 0.0001)
    }
}
