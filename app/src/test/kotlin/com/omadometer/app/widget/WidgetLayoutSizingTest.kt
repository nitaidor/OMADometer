package com.omadometer.app.widget

import org.junit.Assert.assertEquals
import org.junit.Test

class WidgetLayoutSizingTest {

    @Test
    fun computeVerticalScaleToFit_returnsOneWhenContentFitsOrEmpty() {
        assertEquals(1f, WidgetLayoutSizing.computeVerticalScaleToFit(emptyList(), 50f), 0.0001f)
        assertEquals(1f, WidgetLayoutSizing.computeVerticalScaleToFit(listOf(10f, 15f), 0f), 0.0001f)
        assertEquals(1f, WidgetLayoutSizing.computeVerticalScaleToFit(listOf(12f, 18f, 12f), 42f), 0.0001f)
        assertEquals(1f, WidgetLayoutSizing.computeVerticalScaleToFit(listOf(10f, 10f), 30f), 0.0001f)
    }

    @Test
    fun computeVerticalScaleToFit_scalesDownAndClampsToMinScale() {
        assertEquals(
            0.5f,
            WidgetLayoutSizing.computeVerticalScaleToFit(listOf(20f, 20f, 20f), 30f),
            0.0001f
        )
        assertEquals(
            0.45f,
            WidgetLayoutSizing.computeVerticalScaleToFit(listOf(40f, 40f, 40f), 20f, minScale = 0.45f),
            0.0001f
        )
    }
}
