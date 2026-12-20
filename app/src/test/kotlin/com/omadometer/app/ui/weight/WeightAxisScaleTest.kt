package com.omadometer.app.ui.weight

import org.junit.Assert.assertEquals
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
}
