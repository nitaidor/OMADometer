package com.omadometer.app.domain.logic

import com.omadometer.app.domain.model.NutritionTargets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EnergyBalanceCalculatorTest {

    @Test
    fun allFiveBarStates_computeExpectedSegmentsAndColors() {
        // 1. Under budget: baseline 2000 + activity 400 = 2400 total, deficit 500 -> budget 1900
        val under = EnergyBalanceCalculator.compute(
            restingCalories = 2000,
            dailyDeficitTarget = 500,
            eatenCalories = 1000.0,
            activityCalories = 400.0
        )
        assertEquals(2400.0, under.totalDailyBurn, 0.01)
        assertEquals(1900.0, under.calorieBudget, 0.01)
        assertEquals(900.0, under.caloriesLeft, 0.01)
        assertEquals(1400.0, under.actualDeficit, 0.01)
        assertEquals(DeficitStatus.ON_TARGET_GREEN, under.deficitStatus)
        assertFalse(under.barSegments.isAllRed)
        assertEquals(1000f / 2400f, under.barSegments.blueFraction, 0.001f)
        assertEquals(900f / 2400f, under.barSegments.grayFraction, 0.001f)
        assertEquals(0f, under.barSegments.orangeFraction, 0.001f)
        assertEquals(500f / 2400f, under.barSegments.greenFraction, 0.001f)
        assertEquals("Lost 1400 kcal", EnergyBalanceCalculator.formatActualDeficit(under.actualDeficit))

        // 2. Exact budget
        val exact = EnergyBalanceCalculator.compute(2000, 500, 1900.0, 400.0)
        assertEquals(DeficitStatus.ON_TARGET_GREEN, exact.deficitStatus)
        assertEquals(1900f / 2400f, exact.barSegments.blueFraction, 0.001f)
        assertEquals(0f, exact.barSegments.grayFraction, 0.001f)
        assertEquals(0f, exact.barSegments.orangeFraction, 0.001f)
        assertEquals(500f / 2400f, exact.barSegments.greenFraction, 0.001f)

        // 3. Over budget, still in deficit
        val partial = EnergyBalanceCalculator.compute(2000, 500, 2100.0, 400.0)
        assertEquals(DeficitStatus.PARTIAL_DEFICIT_ORANGE, partial.deficitStatus)
        assertEquals(1900f / 2400f, partial.barSegments.blueFraction, 0.001f)
        assertEquals(200f / 2400f, partial.barSegments.orangeFraction, 0.001f)
        assertEquals(300f / 2400f, partial.barSegments.greenFraction, 0.001f)
        assertEquals("Lost 300 kcal", EnergyBalanceCalculator.formatActualDeficit(partial.actualDeficit))

        // 4. Exact break-even (Maintained)
        val breakEven = EnergyBalanceCalculator.compute(2000, 500, 2400.0, 400.0)
        assertEquals(DeficitStatus.PARTIAL_DEFICIT_ORANGE, breakEven.deficitStatus)
        assertEquals(1900f / 2400f, breakEven.barSegments.blueFraction, 0.001f)
        assertEquals(500f / 2400f, breakEven.barSegments.orangeFraction, 0.001f)
        assertEquals(0f, breakEven.barSegments.greenFraction, 0.001f)
        assertEquals("Maintained", EnergyBalanceCalculator.formatActualDeficit(breakEven.actualDeficit))

        // 5. Over total burn -> full bar Red
        val over = EnergyBalanceCalculator.compute(2000, 500, 2650.0, 400.0)
        assertEquals(DeficitStatus.GAINING_RED, over.deficitStatus)
        assertTrue(over.barSegments.isAllRed)
        assertEquals("Gained 250 kcal", EnergyBalanceCalculator.formatActualDeficit(over.actualDeficit))
    }

    @Test
    fun maintenanceMode_hasNoGreenOrOrangeZones_andMaintainedIsGreen() {
        val under = EnergyBalanceCalculator.compute(2000, 0, 1500.0, 200.0)
        assertTrue(under.isMaintenanceMode)
        assertEquals(DeficitStatus.ON_TARGET_GREEN, under.deficitStatus)
        assertEquals(0f, under.barSegments.greenFraction, 0.001f)
        assertEquals(0f, under.barSegments.orangeFraction, 0.001f)
        assertEquals(1500f / 2200f, under.barSegments.blueFraction, 0.001f)
        assertEquals(700f / 2200f, under.barSegments.grayFraction, 0.001f)

        val exact = EnergyBalanceCalculator.compute(2000, 0, 2200.0, 200.0)
        assertEquals(DeficitStatus.ON_TARGET_GREEN, exact.deficitStatus)
        assertFalse(exact.barSegments.isAllRed)
        assertEquals("Maintained", EnergyBalanceCalculator.formatActualDeficit(exact.actualDeficit))

        val over = EnergyBalanceCalculator.compute(2000, 0, 2201.0, 200.0)
        assertEquals(DeficitStatus.GAINING_RED, over.deficitStatus)
        assertTrue(over.barSegments.isAllRed)
    }

    @Test
    fun deficitExceedingTotalBurn_clampsBudgetToZeroSafely() {
        val result = EnergyBalanceCalculator.compute(1500, 2000, 0.0, 0.0)
        assertEquals(0.0, result.calorieBudget, 0.01)
        assertEquals(0f, result.barSegments.blueFraction, 0.001f)
        assertEquals(0f, result.barSegments.grayFraction, 0.001f)
        assertEquals(1f, result.barSegments.greenFraction, 0.001f)
    }

    @Test
    fun computeDynamicMacroTargets_defaultSplitKeepsProteinFixedAndScalesCarbsFat() {
        val targets = NutritionTargets(
            restingCalories = 2300,
            dailyDeficitTarget = 500,
            proteinGrams = 150,
            carbsGrams = 180,
            fatGrams = 53
        )
        // Rest day (0 activity) -> unchanged
        val rest = EnergyBalanceCalculator.computeDynamicMacroTargets(targets, 0.0)
        assertEquals(150, rest.proteinGrams)
        assertEquals(180, rest.carbsGrams)
        assertEquals(53, rest.fatGrams)

        // Default split: C=180*4=720 kcal, F=53*9=477 kcal -> 60% C / 40% F, 0% P
        val split = EnergyBalanceCalculator.defaultActivityMacroSplit(150, 180, 53)
        assertEquals(Triple(0, 60, 40), split)

        // With 400 kcal activity -> Protein stays 150g, Carbs +240/4=+60g (240g), Fat +160/9=+18g (71g)
        val active = EnergyBalanceCalculator.computeDynamicMacroTargets(targets, 400.0)
        assertEquals(150, active.proteinGrams)
        assertEquals(240, active.carbsGrams)
        assertEquals(71, active.fatGrams)
    }

    @Test
    fun computeDynamicMacroTargets_customKetoSplitAndLegacyStaticDay() {
        val keto = NutritionTargets(
            restingCalories = 2200,
            dailyDeficitTarget = 400,
            proteinGrams = 140,
            carbsGrams = 25,
            fatGrams = 127,
            activityProteinPct = 20,
            activityCarbsPct = 0,
            activityFatPct = 80
        )
        // 500 kcal workout: +100 kcal P (+25g -> 165), +0 C (25), +400 kcal F (+44g -> 171)
        val ketoActive = EnergyBalanceCalculator.computeDynamicMacroTargets(keto, 500.0)
        assertEquals(165, ketoActive.proteinGrams)
        assertEquals(25, ketoActive.carbsGrams)
        assertEquals(171, ketoActive.fatGrams)

        // Legacy static day (no restingCalories) must NEVER scale macros
        val legacy = NutritionTargets(
            calories = 1800,
            proteinGrams = 140,
            carbsGrams = 160,
            fatGrams = 55,
            caloriesBurned = 300
        )
        val legacyActive = EnergyBalanceCalculator.computeDynamicMacroTargets(legacy, 500.0)
        assertEquals(140, legacyActive.proteinGrams)
        assertEquals(160, legacyActive.carbsGrams)
        assertEquals(55, legacyActive.fatGrams)
    }

    @Test
    fun gramsFromPercentages_andValidateManualMacroGrams_behaveWithinOnePercentTolerance() {
        val (p, c, f) = EnergyBalanceCalculator.gramsFromPercentages(1850.0, 30, 40, 30)
        assertEquals(139, p)
        assertEquals(185, c)
        assertEquals(62, f)

        // 139*4 + 185*4 + 62*9 = 556 + 740 + 558 = 1854 vs 1850 (diff +4 kcal -> within ±1% = ±18.5 kcal)
        val ok = EnergyBalanceCalculator.validateManualMacroGrams(1850, p, c, f)
        assertTrue(ok.isValid)
        assertEquals(1854, ok.macroCalories)
        assertEquals(100, ok.percentOfBudget)

        // Way under budget -> invalid
        val under = EnergyBalanceCalculator.validateManualMacroGrams(1850, 100, 150, 50)
        assertFalse(under.isValid)
        assertEquals(1450, under.macroCalories)
        assertEquals(-400, under.diffCalories)
    }
}
