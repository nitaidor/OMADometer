package com.omadometer.app.domain.logic

import com.omadometer.app.domain.model.PortionViewMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FoodNameNormalizerTest {

    @Test
    fun parseAddFoodInput_handlesExplicitNumbersUnitsAndBlankItems() {
        val eggs = FoodNameNormalizer.parseAddFoodInput("3 boiled eggs")
        assertEquals("boiled eggs", eggs.foodQuery)
        assertEquals(3.0, eggs.explicitAmount!!, 0.001)
        assertEquals(PortionViewMode.FRIENDLY, eggs.explicitUnitKind)

        val steak = FoodNameNormalizer.parseAddFoodInput("150g steak")
        assertEquals("steak", steak.foodQuery)
        assertEquals(150.0, steak.explicitAmount!!, 0.001)
        assertEquals(PortionViewMode.DETAILED, steak.explicitUnitKind)

        val rice = FoodNameNormalizer.parseAddFoodInput("2.5 spoons of cooked rice")
        assertEquals("cooked rice", rice.foodQuery)
        assertEquals(2.5, rice.explicitAmount!!, 0.001)
        assertEquals(PortionViewMode.FRIENDLY, rice.explicitUnitKind)

        val halfAvocado = FoodNameNormalizer.parseAddFoodInput("1/2 avocado")
        assertEquals("avocado", halfAvocado.foodQuery)
        assertEquals(0.5, halfAvocado.explicitAmount!!, 0.001)
        assertEquals(PortionViewMode.FRIENDLY, halfAvocado.explicitUnitKind)

        val blank = FoodNameNormalizer.parseAddFoodInput("boiled eggs")
        assertEquals("boiled eggs", blank.foodQuery)
        assertNull(blank.explicitAmount)
        assertNull(blank.explicitUnitKind)
    }
}