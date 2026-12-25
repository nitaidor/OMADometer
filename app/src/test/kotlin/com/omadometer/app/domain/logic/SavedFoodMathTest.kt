package com.omadometer.app.domain.logic

import com.omadometer.app.data.local.SavedFoodConversionEntity
import org.junit.Assert.assertEquals
import org.junit.Test

class SavedFoodMathTest {

    @Test
    fun legacyOneUnitMetricEntity_convertsToPer100AndRoundTripsCleanly() {
        // Legacy saved food: 1 slice = 30 g = 80 kcal, 3g P, 15g C, 1g F
        val legacyBread = SavedFoodConversionEntity(
            normalizedName = "whole wheat bread",
            displayName = "Whole Wheat Bread",
            friendlyUnit = "slice",
            baselineFriendlyAmount = 1.0,
            detailedUnit = "g",
            baselineDetailedAmount = 30.0,
            baselineCalories = 80.0,
            baselineProteinGrams = 3.0,
            baselineCarbsGrams = 15.0,
            baselineFatGrams = 1.0,
            updatedAtEpochMs = 1000L
        )

        val per100 = SavedFoodMath.toPerBasis(legacyBread, isImperial = false)
        assertEquals(100.0, per100.basisAmount, 0.0001)
        assertEquals("g", per100.displayUnit)
        assertEquals(30.0, per100.amountPerFriendlyUnit, 0.0001)
        assertEquals(266.6667, per100.caloriesPerBasis, 0.01)
        assertEquals(10.0, per100.proteinPerBasis, 0.01)
        assertEquals(50.0, per100.carbsPerBasis, 0.01)
        assertEquals(3.3333, per100.fatPerBasis, 0.01)

        val roundTripped = SavedFoodMath.fromPerBasisToBaseline(
            friendlyUnit = "slice",
            amountPerFriendlyUnit = per100.amountPerFriendlyUnit,
            displayUnit = per100.displayUnit,
            caloriesPerBasis = per100.caloriesPerBasis,
            proteinPerBasis = per100.proteinPerBasis,
            carbsPerBasis = per100.carbsPerBasis,
            fatPerBasis = per100.fatPerBasis
        )
        assertEquals(1.0, roundTripped.friendlyAmount, 0.0001)
        assertEquals(30.0, roundTripped.detailedAmount, 0.001)
        assertEquals("g", roundTripped.detailedUnit)
        assertEquals(80.0, roundTripped.calories, 0.01)
        assertEquals(3.0, roundTripped.proteinGrams, 0.01)
        assertEquals(15.0, roundTripped.carbsGrams, 0.01)
        assertEquals(1.0, roundTripped.fatGrams, 0.01)
    }

    @Test
    fun imperialDisplay_usesPer1OzAndPer1FlOzAndRoundTripsToCanonicalMetric() {
        // 1 cup milk = 240 ml = 120 kcal, 8g P, 12g C, 4.8g F
        val milk = SavedFoodConversionEntity(
            normalizedName = "milk",
            displayName = "Milk",
            friendlyUnit = "cup",
            baselineFriendlyAmount = 1.0,
            detailedUnit = "ml",
            baselineDetailedAmount = 240.0,
            baselineCalories = 120.0,
            baselineProteinGrams = 8.0,
            baselineCarbsGrams = 12.0,
            baselineFatGrams = 4.8,
            updatedAtEpochMs = 1000L
        )

        val perFlOz = SavedFoodMath.toPerBasis(milk, isImperial = true)
        assertEquals(1.0, perFlOz.basisAmount, 0.0001)
        assertEquals("fl oz", perFlOz.displayUnit)
        val expectedFlOz = 240.0 / UnitConverter.ML_PER_FL_OZ
        assertEquals(expectedFlOz, perFlOz.amountPerFriendlyUnit, 0.001)
        assertEquals(120.0 / expectedFlOz, perFlOz.caloriesPerBasis, 0.01)

        val roundTripped = SavedFoodMath.fromPerBasisToBaseline(
            friendlyUnit = "cup",
            amountPerFriendlyUnit = perFlOz.amountPerFriendlyUnit,
            displayUnit = perFlOz.displayUnit,
            caloriesPerBasis = perFlOz.caloriesPerBasis,
            proteinPerBasis = perFlOz.proteinPerBasis,
            carbsPerBasis = perFlOz.carbsPerBasis,
            fatPerBasis = perFlOz.fatPerBasis
        )
        assertEquals("ml", roundTripped.detailedUnit)
        assertEquals(240.0, roundTripped.detailedAmount, 0.05)
        assertEquals(120.0, roundTripped.calories, 0.05)
        assertEquals(8.0, roundTripped.proteinGrams, 0.05)
    }

    @Test
    fun linkedCaloriesAndMacros_calculatesAtwaterAndScalesProportionally() {
        // 20g P (80) + 30g C (120) + 10g F (90) = 290 kcal
        assertEquals(290.0, SavedFoodMath.computeLinkedCalories(20.0, 30.0, 10.0), 0.0001)

        // Doubling calories to 580 doubles all macros proportionally
        val (p, c, f) = SavedFoodMath.scaleMacrosForCalories(580.0, 20.0, 30.0, 10.0)
        assertEquals(40.0, p, 0.001)
        assertEquals(60.0, c, 0.001)
        assertEquals(20.0, f, 0.001)

        // If all macros are zero, scaling calories does not invent random ratios
        val (zP, zC, zF) = SavedFoodMath.scaleMacrosForCalories(250.0, 0.0, 0.0, 0.0)
        assertEquals(0.0, zP, 0.0001)
        assertEquals(0.0, zC, 0.0001)
        assertEquals(0.0, zF, 0.0001)
    }
}
