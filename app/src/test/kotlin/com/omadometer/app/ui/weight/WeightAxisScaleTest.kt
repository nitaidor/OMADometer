package com.omadometer.app.ui.weight

import com.omadometer.app.data.local.WeighInEntity
import com.omadometer.app.domain.logic.BmiCategory
import com.omadometer.app.domain.model.FirstDayOfWeekPreference
import com.omadometer.app.domain.model.TimePeriodMode
import com.omadometer.app.domain.model.TimePeriodRange
import java.time.DayOfWeek
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WeightAxisScaleTest {

    @Test
    fun metric_addsOne5KgStepPaddingOnBothEnds() {
        val scale1 = computeWeightAxisScale(rawMin = 70.0, rawMax = 89.67, isImperial = false)
        assertEquals(65.0, scale1.minVal, 1e-6)
        assertEquals(95.0, scale1.maxVal, 1e-6)
        assertEquals(listOf(95.0, 90.0, 85.0, 80.0, 75.0, 70.0, 65.0), scale1.ticksDescending)

        val scale2 = computeWeightAxisScale(rawMin = 72.0, rawMax = 86.5, isImperial = false)
        assertEquals(65.0, scale2.minVal, 1e-6)
        assertEquals(95.0, scale2.maxVal, 1e-6)
        assertEquals(listOf(95.0, 90.0, 85.0, 80.0, 75.0, 70.0, 65.0), scale2.ticksDescending)

        val scale3 = computeWeightAxisScale(rawMin = 70.0, rawMax = 90.0, isImperial = false)
        assertEquals(65.0, scale3.minVal, 1e-6)
        assertEquals(95.0, scale3.maxVal, 1e-6)
        assertEquals(listOf(95.0, 90.0, 85.0, 80.0, 75.0, 70.0, 65.0), scale3.ticksDescending)
    }

    @Test
    fun metric_largeGapStepsUpTo10Kg() {
        val scale = computeWeightAxisScale(rawMin = 70.0, rawMax = 115.0, isImperial = false)
        assertEquals(60.0, scale.minVal, 1e-6)
        assertEquals(130.0, scale.maxVal, 1e-6)
        assertEquals(listOf(130.0, 120.0, 110.0, 100.0, 90.0, 80.0, 70.0, 60.0), scale.ticksDescending)
    }

    @Test
    fun metric_singleExactMultipleExpandsByOneStepEachSide() {
        val scale = computeWeightAxisScale(rawMin = 70.0, rawMax = 70.0, isImperial = false)
        assertEquals(65.0, scale.minVal, 1e-6)
        assertEquals(75.0, scale.maxVal, 1e-6)
        assertEquals(listOf(75.0, 70.0, 65.0), scale.ticksDescending)
    }

    @Test
    fun imperial_addsOne10LbStepPaddingOnBothEnds() {
        val scale = computeWeightAxisScale(rawMin = 154.0, rawMax = 198.0, isImperial = true)
        assertEquals(140.0, scale.minVal, 1e-6)
        assertEquals(210.0, scale.maxVal, 1e-6)
        assertEquals(listOf(210.0, 200.0, 190.0, 180.0, 170.0, 160.0, 150.0, 140.0), scale.ticksDescending)
    }

    @Test
    fun dayFractionToX_flipsOnlyInRtl() {
        assertEquals(20f, dayFractionToX(dayFraction = 0.2f, w = 100f, zoom = 1f, pan = 0f, rtl = false), 1e-4f)
        assertEquals(80f, dayFractionToX(dayFraction = 0.2f, w = 100f, zoom = 1f, pan = 0f, rtl = true), 1e-4f)
        // Zoomed 2x, pan 50px: linearPos = 0.5 * 200 - 50 = 50 -> same center in both directions
        assertEquals(50f, dayFractionToX(dayFraction = 0.5f, w = 100f, zoom = 2f, pan = 50f, rtl = false), 1e-4f)
        assertEquals(50f, dayFractionToX(dayFraction = 0.5f, w = 100f, zoom = 2f, pan = 50f, rtl = true), 1e-4f)
    }

    @Test
    fun computeVisibleAxisValues_ignoresEdgeWeightsWhenPeriodHasPoints() {
        val values = computeVisibleAxisValues(
            pointDisplayWeights = listOf(80.0, 79.2),
            edgeDisplayWeights = listOf(95.0, 62.0),
            desiredDisplayWeight = 75.0
        )
        assertEquals(listOf(80.0, 79.2, 75.0), values)
    }

    @Test
    fun computeVisibleAxisValues_fallsBackToEdgesWhenPeriodEmpty() {
        val values = computeVisibleAxisValues(
            pointDisplayWeights = emptyList(),
            edgeDisplayWeights = listOf(84.0, 82.0),
            desiredDisplayWeight = 75.0
        )
        assertEquals(listOf(84.0, 82.0, 75.0), values)
    }

    @Test
    fun computePeriodWeightLossStats_handlesZeroAndOneWeighIn() {
        val earliest = WeighInEntity(id = "w0", dateIso = "2026-11-01", timestampEpochMs = 1L, minutesOfDay = 480, weightKg = 90.0)
        val emptyStats = computePeriodWeightLossStats(emptyList(), earliest)
        assertNull(emptyStats.periodLossKg)
        assertNull(emptyStats.avgDailyLossKg)
        assertNull(emptyStats.sinceStartLossKg)

        val singleInPeriod = WeighInEntity(id = "w1", dateIso = "2026-12-05", timestampEpochMs = 2L, minutesOfDay = 480, weightKg = 85.0)
        val oneStats = computePeriodWeightLossStats(listOf(singleInPeriod), earliest)
        assertNull(oneStats.periodLossKg)
        assertNull(oneStats.avgDailyLossKg)
        assertEquals(5.0, oneStats.sinceStartLossKg!!, 1e-6)

        // When the single weigh-in in period IS the earliest overall, sinceStart is null
        val onlyEverStats = computePeriodWeightLossStats(listOf(earliest), earliest)
        assertNull(onlyEverStats.sinceStartLossKg)
    }

    @Test
    fun computePeriodWeightLossStats_computesPeriodLossAvgPerDayAndSinceStart() {
        val earliest = WeighInEntity(id = "w0", dateIso = "2026-10-01", timestampEpochMs = 1L, minutesOfDay = 480, weightKg = 95.0)
        val first = WeighInEntity(id = "w1", dateIso = "2026-12-01", timestampEpochMs = 2L, minutesOfDay = 480, weightKg = 86.0)
        val last = WeighInEntity(id = "w2", dateIso = "2026-12-05", timestampEpochMs = 3L, minutesOfDay = 480, weightKg = 84.0)

        val stats = computePeriodWeightLossStats(listOf(first, last), earliest)
        assertEquals(2.0, stats.periodLossKg!!, 1e-6)
        assertEquals(0.5, stats.avgDailyLossKg!!, 1e-6)
        assertEquals(11.0, stats.sinceStartLossKg!!, 1e-6)
    }

    @Test
    fun computePeriodWeightLossStats_sameDayWeighInsHaveNullAvgPerDay() {
        val w1 = WeighInEntity(id = "w1", dateIso = "2026-12-05", timestampEpochMs = 1L, minutesOfDay = 480, weightKg = 86.0)
        val w2 = WeighInEntity(id = "w2", dateIso = "2026-12-05", timestampEpochMs = 2L, minutesOfDay = 960, weightKg = 85.4)

        val stats = computePeriodWeightLossStats(listOf(w1, w2), w1)
        assertEquals(0.6, stats.periodLossKg!!, 1e-6)
        assertNull(stats.avgDailyLossKg)
        assertEquals(0.6, stats.sinceStartLossKg!!, 1e-6)
    }

    @Test
    fun computeMonthXAxisTicks_scalesWithZoom() {
        assertEquals(listOf(1, 5, 10, 15, 20, 25, 30), computeMonthXAxisTicks(daysInMonth = 31, zoomScale = 1f))
        assertEquals(listOf(1, 5, 10, 15, 20, 25, 30), computeMonthXAxisTicks(daysInMonth = 30, zoomScale = 1f))
        assertEquals(listOf(1, 5, 10, 15, 20, 25, 28), computeMonthXAxisTicks(daysInMonth = 28, zoomScale = 1f))
        assertEquals((1..31 step 2).toList(), computeMonthXAxisTicks(daysInMonth = 31, zoomScale = 1.5f))
        assertEquals((1..31).toList(), computeMonthXAxisTicks(daysInMonth = 31, zoomScale = 2.5f))
        assertEquals((1..31).toList(), computeMonthXAxisTicks(daysInMonth = 31, zoomScale = 4f))
    }

    @Test
    fun bmiCategoryFromBmi_handlesBoundariesAndRounding() {
        assertEquals(BmiCategory.UNDERWEIGHT, BmiCategory.fromBmi(18.4))
        assertEquals(BmiCategory.HEALTHY, BmiCategory.fromBmi(18.5))
        assertEquals(BmiCategory.HEALTHY, BmiCategory.fromBmi(24.9))
        assertEquals(BmiCategory.OVERWEIGHT, BmiCategory.fromBmi(24.96))
        assertEquals(BmiCategory.OVERWEIGHT, BmiCategory.fromBmi(25.0))
        assertEquals(BmiCategory.OVERWEIGHT, BmiCategory.fromBmi(29.9))
        assertEquals(BmiCategory.OBESITY_1, BmiCategory.fromBmi(30.0))
        assertEquals(BmiCategory.OBESITY_1, BmiCategory.fromBmi(34.9))
        assertEquals(BmiCategory.OBESITY_2, BmiCategory.fromBmi(35.0))
        assertEquals(BmiCategory.OBESITY_2, BmiCategory.fromBmi(39.9))
        assertEquals(BmiCategory.OBESITY_3, BmiCategory.fromBmi(40.0))
        assertEquals(BmiCategory.OBESITY_3, BmiCategory.fromBmi(52.3))
    }

    @Test
    fun timePeriodRange_respectsFirstDayOfWeek() {
        // Wednesday 2026-12-23
        val wed = LocalDate.of(2026, 12, 23)
        assertEquals(
            LocalDate.of(2026, 12, 20) to LocalDate.of(2026, 12, 26),
            TimePeriodRange.periodBounds(TimePeriodMode.WEEK, wed, DayOfWeek.SUNDAY)
        )
        assertEquals(
            LocalDate.of(2026, 12, 21) to LocalDate.of(2026, 12, 27),
            TimePeriodRange.periodBounds(TimePeriodMode.WEEK, wed, DayOfWeek.MONDAY)
        )
        assertEquals(
            LocalDate.of(2026, 12, 19) to LocalDate.of(2026, 12, 25),
            TimePeriodRange.periodBounds(TimePeriodMode.WEEK, wed, DayOfWeek.SATURDAY)
        )

        // 2026-12-01 is a Tuesday
        val dec1 = LocalDate.of(2026, 12, 1)
        assertEquals(2, TimePeriodRange.leadingEmptyDays(dec1, DayOfWeek.SUNDAY))
        assertEquals(1, TimePeriodRange.leadingEmptyDays(dec1, DayOfWeek.MONDAY))
        assertEquals(3, TimePeriodRange.leadingEmptyDays(dec1, DayOfWeek.SATURDAY))

        assertEquals(DayOfWeek.SUNDAY, FirstDayOfWeekPreference.SUNDAY.resolve())
        assertEquals(DayOfWeek.MONDAY, FirstDayOfWeekPreference.MONDAY.resolve())
        assertEquals(DayOfWeek.SATURDAY, FirstDayOfWeekPreference.SATURDAY.resolve())
    }
}
