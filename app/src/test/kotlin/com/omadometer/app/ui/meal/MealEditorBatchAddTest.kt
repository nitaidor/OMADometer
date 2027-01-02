package com.omadometer.app.ui.meal

import com.omadometer.app.data.remote.TextBatchFoodDto
import com.omadometer.app.domain.model.EditableFoodItem
import com.omadometer.app.domain.model.FoodBaseline
import com.omadometer.app.domain.model.ItemLoadState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class MealEditorBatchAddTest {

    private val steakBaseline = FoodBaseline(
        friendlyAmount = 1.0,
        friendlyUnit = "steak",
        detailedAmount = 200.0,
        detailedUnit = "g",
        calories = 500.0,
        proteinGrams = 50.0,
        carbsGrams = 0.0,
        fatGrams = 32.0
    )

    private fun dtoWithExplicit(
        amount: Double?,
        unitKind: String? = null,
        unit: String? = null
    ) = TextBatchFoodDto(
        name = "Steak",
        friendlyAmount = 1.0,
        friendlyUnit = "steak",
        detailedAmount = 200.0,
        detailedUnit = "g",
        calories = 500.0,
        proteinG = 50.0,
        carbsG = 0.0,
        fatG = 32.0,
        explicitAmount = amount,
        explicitUnitKind = unitKind,
        explicitUnit = unit
    )

    @Test
    fun resolveTextBatchScaleFactor_explicitFriendlyAmount() {
        val factor = MealEditorViewModel.resolveTextBatchScaleFactor(
            dto = dtoWithExplicit(amount = 2.0, unitKind = "friendly"),
            rawBaseline = steakBaseline
        )
        assertNotNull(factor)
        assertEquals(2.0, factor!!, 1e-6)
    }

    @Test
    fun resolveTextBatchScaleFactor_explicitDetailedMetricAmount() {
        val factor = MealEditorViewModel.resolveTextBatchScaleFactor(
            dto = dtoWithExplicit(amount = 150.0, unitKind = "detailed", unit = "g"),
            rawBaseline = steakBaseline
        )
        assertNotNull(factor)
        assertEquals(0.75, factor!!, 1e-6)
    }

    @Test
    fun resolveTextBatchScaleFactor_explicitDetailedImperialAmount() {
        // 1 oz = 28.349523125 g; 4 oz = 113.3980925 g; / 200 g = 0.5669904625
        val factor = MealEditorViewModel.resolveTextBatchScaleFactor(
            dto = dtoWithExplicit(amount = 4.0, unitKind = "detailed", unit = "oz"),
            rawBaseline = steakBaseline
        )
        assertNotNull(factor)
        assertEquals((4.0 * 28.349523125) / 200.0, factor!!, 1e-5)
    }

    @Test
    fun resolveTextBatchScaleFactor_missingExplicitAmountReturnsNull() {
        val factor = MealEditorViewModel.resolveTextBatchScaleFactor(
            dto = dtoWithExplicit(amount = null),
            rawBaseline = steakBaseline
        )
        assertNull(factor)
    }

    @Test
    fun replacePendingRowWithItems_expandsInPlaceAndPreservesNeighbors() {
        val existingBefore = EditableFoodItem("a", "Rice", steakBaseline, 1.0, "1", ItemLoadState.Ready)
        val pending = EditableFoodItem("pending", "Avocado, Toast", null, null, "", ItemLoadState.Loading)
        val existingAfter = EditableFoodItem("b", "Egg", steakBaseline, 1.0, "1", ItemLoadState.Ready)
        val expanded1 = EditableFoodItem("x1", "Avocado", steakBaseline, 1.0, "1", ItemLoadState.Ready)
        val expanded2 = EditableFoodItem("x2", "Toast", steakBaseline, 1.0, "1", ItemLoadState.Ready)

        val result = MealEditorViewModel.replacePendingRowWithItems(
            currentItems = listOf(existingBefore, pending, existingAfter),
            pendingRowId = "pending",
            replacementItems = listOf(expanded1, expanded2)
        )

        assertNotNull(result)
        assertEquals(listOf("a", "x1", "x2", "b"), result!!.map { it.id })
    }

    @Test
    fun replacePendingRowWithItems_returnsNullWhenPendingRowWasRemoved() {
        val existing = EditableFoodItem("a", "Rice", steakBaseline, 1.0, "1", ItemLoadState.Ready)
        val expanded = EditableFoodItem("x1", "Avocado", steakBaseline, 1.0, "1", ItemLoadState.Ready)

        val result = MealEditorViewModel.replacePendingRowWithItems(
            currentItems = listOf(existing),
            pendingRowId = "deleted-pending",
            replacementItems = listOf(expanded)
        )

        assertNull(result)
    }
}
