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

    @Test
    fun computeBmi_andFormatBmi_consistentAcrossMetricAndImperial() {
        val weightKg = 80.0
        val heightCm = 180.0
        val bmiMetric = UnitConverter.computeBmi(weightKg, heightCm)!!
        assertEquals(24.691, bmiMetric, 0.01)
        assertEquals("BMI 24.7", UnitConverter.formatBmi(weightKg, heightCm))

        // Imperial inputs converted to canonical metric must produce the same BMI (703 * lbs / in^2)
        val lbs = 180.0
        val inches = 70
        val convertedKg = UnitConverter.displayWeightToKg(lbs, isImperial = true)
        val convertedCm = UnitConverter.feetAndInchesToCm(inches / 12, inches % 12)
        val expectedImperialBmi = 703.0 * lbs / (inches * inches)
        assertEquals(expectedImperialBmi, UnitConverter.computeBmi(convertedKg, convertedCm)!!, 0.05)

        assertEquals(null, UnitConverter.computeBmi(80.0, null))
        assertEquals(null, UnitConverter.computeBmi(80.0, 0.0))
        assertEquals(null, UnitConverter.formatBmi(80.0, null))
    }

    @Test
    fun futureLogValidation_blocksFutureDatesAndTimes() {
        val today = LocalDate.of(2026, 12, 10)
        val nowMinutes = 10 * 60 + 30

        assertTrue(UnitConverter.isFutureLogDateTime(today.plusDays(1), 0, today, nowMinutes))
        assertTrue(UnitConverter.isFutureLogDateTime(today, nowMinutes + 1, today, nowMinutes))
        assertFalse(UnitConverter.isFutureLogDateTime(today, nowMinutes, today, nowMinutes))
        assertFalse(UnitConverter.isFutureLogDateTime(today.minusDays(1), 23 * 60 + 59, today, nowMinutes))

        assertEquals(nowMinutes, UnitConverter.clampLogMinutes(today, nowMinutes + 60, today, nowMinutes))
        assertEquals(1200, UnitConverter.clampLogMinutes(today.minusDays(1), 1200, today, nowMinutes))
    }

    @Test
    fun omadTimerCalculator_formatDuration_hidesSecondsForWidgets() {
        val d1 = java.time.Duration.ofMinutes(6).plusSeconds(52)
        assertEquals("6m\u00A052s", OmadTimerCalculator.formatDuration(d1, includeSeconds = true))
        assertEquals("7m", OmadTimerCalculator.formatDuration(d1, includeSeconds = false))

        val dHours = java.time.Duration.ofHours(2).plusMinutes(1)
        assertEquals("2h\u00A01m", OmadTimerCalculator.formatDuration(dHours, includeSeconds = false))

        val d2 = java.time.Duration.ofSeconds(45)
        assertEquals("45s", OmadTimerCalculator.formatDuration(d2, includeSeconds = true))
        assertEquals("1m", OmadTimerCalculator.formatDuration(d2, includeSeconds = false))

        assertEquals("0m", OmadTimerCalculator.formatDuration(java.time.Duration.ZERO, includeSeconds = false))
        assertEquals("80.56 kg", UnitConverter.formatWeight(80.56, isImperial = false))
    }
}