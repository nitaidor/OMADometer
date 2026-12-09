package com.omadometer.app.domain.logic

import com.omadometer.app.domain.model.FoodBaseline
import com.omadometer.app.domain.model.PortionViewMode
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UnitConverterTest {

    @Test
    fun canonicalizeFoodDetailed_preventsImperialSavedAsMetric() {
        val (fourLbGrams, lbUnit) = UnitConverter.canonicalizeFoodDetailed(4.0, "lb")
        assertEquals("g", lbUnit)
        assertEquals(4.0 * 453.59237, fourLbGrams, 0.01)

        val (sixOzGrams, ozUnit) = UnitConverter.canonicalizeFoodDetailed(6.0, "oz")
        assertEquals("g", ozUnit)
        assertEquals(6.0 * 28.349523125, sixOzGrams, 0.01)

        val (flOzMl, flUnit) = UnitConverter.canonicalizeFoodDetailed(8.0, "fl oz")
        assertEquals("ml", flUnit)
        assertEquals(8.0 * 29.5735295625, flOzMl, 0.01)

        val (mgAmt, mgUnit) = UnitConverter.canonicalizeFoodDetailed(200.0, "mg")
        assertEquals("mg", mgUnit)
        assertEquals(200.0, mgAmt, 0.001)
    }

    @Test
    fun portionRatioEngine_imperialRoundTrip_hasNoDrift() {
        val steakBaseline = FoodBaseline(
            friendlyAmount = 1.0,
            friendlyUnit = "fillet",
            detailedAmount = 200.0,
            detailedUnit = "g",
            calories = 420.0,
            proteinGrams = 46.0,
            carbsGrams = 0.0,
            fatGrams = 24.0
        )

        val factorFrom6Oz = PortionRatioEngine.scaleFactorFromInput(
            inputAmount = 6.0,
            mode = PortionViewMode.DETAILED,
            baseline = steakBaseline,
            isImperial = true
        )!!
        val metricGrams = PortionRatioEngine.displayAmount(
            scaleFactor = factorFrom6Oz,
            mode = PortionViewMode.DETAILED,
            baseline = steakBaseline,
            isImperial = false
        )!!
        assertEquals(6.0 * 28.349523125, metricGrams, 0.001)

        val backToOz = PortionRatioEngine.displayAmount(
            scaleFactor = factorFrom6Oz,
            mode = PortionViewMode.DETAILED,
            baseline = steakBaseline,
            isImperial = true
        )!!
        assertEquals(6.0, backToOz, 0.0001)
    }

    @Test
    fun remainingWeight_andHeight_formatCorrectlyInMetricAndImperial() {
        assertEquals("4.2 kg to lose", UnitConverter.formatRemainingWeight(74.2, 70.0, isImperial = false))
        assertEquals("650 g to lose", UnitConverter.formatRemainingWeight(70.65, 70.0, isImperial = false))
        assertEquals("Goal reached!", UnitConverter.formatRemainingWeight(70.02, 70.0, isImperial = false))
        assertEquals("2.5 kg to gain", UnitConverter.formatRemainingWeight(67.5, 70.0, isImperial = false))

        assertEquals("10 lbs to lose", UnitConverter.formatRemainingWeight(70.0 + 10.0 * UnitConverter.KG_PER_LB, 70.0, isImperial = true))
        assertEquals("8 oz to lose", UnitConverter.formatRemainingWeight(70.0 + 0.5 * UnitConverter.KG_PER_LB, 70.0, isImperial = true))

        val (ft, inc) = UnitConverter.cmToFeetAndInches(175.0)
        assertEquals(5, ft)
        assertEquals(9, inc)
        assertEquals("5' 9\"", UnitConverter.formatHeight(175.0, isImperial = true))
        assertEquals("175 cm", UnitConverter.formatHeight(175.0, isImperial = false))

        assertEquals(30, UnitConverter.computeAgeYears("1996-01-01", LocalDate.of(2026, 6, 1)))
        assertFalse(UnitConverter.isSystemImperial(java.util.Locale.UK))
        assertTrue(UnitConverter.isSystemImperial(java.util.Locale.US))
    }
}