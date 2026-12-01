package com.omadometer.app.domain.logic

import com.omadometer.app.domain.model.PortionViewMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FoodNameNormalizerTest {

    @Test
    fun normalize_stripsPunctuationAndExtraWhitespace() {
        assertEquals("boiled egg", FoodNameNormalizer.normalize("*boiled egg*"))
        assertEquals("boiled egg", FoodNameNormalizer.normalize("  (Boiled   Egg)! "))
        assertTrue(FoodNameNormalizer.candidateKeys("*boiled eggs*").contains("boiled egg"))
    }

    @Test
    fun parseAddFoodInput_handlesExplicitNumbersUnitsAndBlankItems() {
        val eggs = FoodNameNormalizer.parseAddFoodInput("3 boiled eggs")
        assertEquals("boiled eggs", eggs.foodQuery)
        assertEquals(3.0, eggs.explicitAmount!!, 0.001)
        assertEquals(PortionViewMode.FRIENDLY, eggs.explicitUnitKind)

        val wordEggs = FoodNameNormalizer.parseAddFoodInput("four boiled eggs")
        assertEquals("boiled eggs", wordEggs.foodQuery)
        assertEquals(4.0, wordEggs.explicitAmount!!, 0.001)
        assertEquals(PortionViewMode.FRIENDLY, wordEggs.explicitUnitKind)

        val halfAvocadoWord = FoodNameNormalizer.parseAddFoodInput("half an avocado")
        assertEquals("avocado", halfAvocadoWord.foodQuery)
        assertEquals(0.5, halfAvocadoWord.explicitAmount!!, 0.001)
        assertEquals(PortionViewMode.FRIENDLY, halfAvocadoWord.explicitUnitKind)

        val steak = FoodNameNormalizer.parseAddFoodInput("150g steak")
        assertEquals("steak", steak.foodQuery)
        assertEquals(150.0, steak.explicitAmount!!, 0.001)
        assertEquals(PortionViewMode.DETAILED, steak.explicitUnitKind)

        val rice = FoodNameNormalizer.parseAddFoodInput("two spoons of cooked rice")
        assertEquals("cooked rice", rice.foodQuery)
        assertEquals(2.0, rice.explicitAmount!!, 0.001)
        assertEquals(PortionViewMode.FRIENDLY, rice.explicitUnitKind)

        val halfAvocadoFraction = FoodNameNormalizer.parseAddFoodInput("1/2 avocado")
        assertEquals("avocado", halfAvocadoFraction.foodQuery)
        assertEquals(0.5, halfAvocadoFraction.explicitAmount!!, 0.001)
        assertEquals(PortionViewMode.FRIENDLY, halfAvocadoFraction.explicitUnitKind)

        val blank = FoodNameNormalizer.parseAddFoodInput("boiled eggs")
        assertEquals("boiled eggs", blank.foodQuery)
        assertNull(blank.explicitAmount)
        assertNull(blank.explicitUnitKind)
    }
}