package com.omadometer.app.ui.weight

import org.junit.Assert.assertEquals
import org.junit.Test

class WeightAxisScaleTest {

    @Test
    fun metric_snapsTo5KgSteps() {
        val scale = computeWeightAxisScale(rawMin = 70.0, rawMax = 89.67, isImperial = false)
        assertEquals(70.0, scale.minVal, 1e-6)
        assertEquals(90.0, scale.maxVal, 1e-6)
        assertEquals(listOf(90.0, 85.0, 80.0, 75.0, 70.0), scale.ticksDescending)
    }

    @Test
    fun metric_30KgSpanStaysAt5KgSteps() {
        val scale = computeWeightAxisScale(rawMin = 70.0, rawMax = 100.0, isImperial = false)
        assertEquals(70.0, scale.minVal, 1e-6)
        assertEquals(100.0, scale.maxVal, 1e-6)
        assertEquals(listOf(100.0, 95.0, 90.0, 85.0, 80.0, 75.0, 70.0), scale.ticksDescending)
    }

    @Test
    fun metric_largeGapStepsUpTo10Kg() {
        val scale = computeWeightAxisScale(rawMin = 70.0, rawMax = 115.0, isImperial = false)
        assertEquals(70.0, scale.minVal, 1e-6)
        assertEquals(120.0, scale.maxVal, 1e-6)
        assertEquals(listOf(120.0, 110.0, 100.0, 90.0, 80.0, 70.0), scale.ticksDescending)
    }

    @Test
    fun metric_singleExactMultipleExpandsByOneStepEachSide() {
        val scale = computeWeightAxisScale(rawMin = 70.0, rawMax = 70.0, isImperial = false)
        assertEquals(65.0, scale.minVal, 1e-6)
        assertEquals(75.0, scale.maxVal, 1e-6)
        assertEquals(listOf(75.0, 70.0, 65.0), scale.ticksDescending)
    }

    @Test
    fun imperial_snapsTo10LbsSteps() {
        val scale = computeWeightAxisScale(rawMin = 154.0, rawMax = 198.0, isImperial = true)
        assertEquals(150.0, scale.minVal, 1e-6)
        assertEquals(200.0, scale.maxVal, 1e-6)
        assertEquals(listOf(200.0, 190.0, 180.0, 170.0, 160.0, 150.0), scale.ticksDescending)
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
