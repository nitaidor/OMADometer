package com.omadometer.app.domain.logic

import com.omadometer.app.data.local.SavedFoodConversionEntity
import com.omadometer.app.domain.model.FoodBaseline

data class SavedFoodPerBasisValues(
    val amountPerFriendlyUnit: Double,
    val basisAmount: Double,
    val displayUnit: String,
    val caloriesPerBasis: Double,
    val proteinPerBasis: Double,
    val carbsPerBasis: Double,
    val fatPerBasis: Double
)

object SavedFoodMath {

    /**
     * Metric units ("g", "ml", "mg") display nutrition per 100 units (matching nutrition labels).
     * Imperial weight/volume units ("oz", "fl oz") display nutrition per 1 unit.
     */
    fun basisAmountForDisplayUnit(displayUnit: String): Double {
        return when (displayUnit.trim().lowercase()) {
            "oz", "fl oz" -> 1.0
            else -> 100.0
        }
    }

    fun toPerBasis(
        entity: SavedFoodConversionEntity,
        isImperial: Boolean
    ): SavedFoodPerBasisValues {
        val factor = if (entity.baselineFriendlyAmount > 0.0 && entity.baselineFriendlyAmount.isFinite()) {
            entity.baselineFriendlyAmount
        } else {
            1.0
        }
        return computePerBasis(
            detailedPerFriendlyUnit = entity.baselineDetailedAmount / factor,
            canonicalDetailedUnit = entity.detailedUnit,
            caloriesPerFriendlyUnit = entity.baselineCalories / factor,
            proteinPerFriendlyUnit = entity.baselineProteinGrams / factor,
            carbsPerFriendlyUnit = entity.baselineCarbsGrams / factor,
            fatPerFriendlyUnit = entity.baselineFatGrams / factor,
            isImperial = isImperial
        )
    }

    fun toPerBasis(
        baseline: FoodBaseline,
        isImperial: Boolean
    ): SavedFoodPerBasisValues {
        val safe = UnitConverter.canonicalizeFoodBaseline(baseline)
        val factor = if (safe.friendlyAmount > 0.0) safe.friendlyAmount else 1.0
        return computePerBasis(
            detailedPerFriendlyUnit = safe.detailedAmount / factor,
            canonicalDetailedUnit = safe.detailedUnit,
            caloriesPerFriendlyUnit = safe.calories / factor,
            proteinPerFriendlyUnit = safe.proteinGrams / factor,
            carbsPerFriendlyUnit = safe.carbsGrams / factor,
            fatPerFriendlyUnit = safe.fatGrams / factor,
            isImperial = isImperial
        )
    }

    private fun computePerBasis(
        detailedPerFriendlyUnit: Double,
        canonicalDetailedUnit: String,
        caloriesPerFriendlyUnit: Double,
        proteinPerFriendlyUnit: Double,
        carbsPerFriendlyUnit: Double,
        fatPerFriendlyUnit: Double,
        isImperial: Boolean
    ): SavedFoodPerBasisValues {
        val (dispAmtPerUnit, dispUnit) = UnitConverter.displayFoodDetailed(
            canonicalAmount = detailedPerFriendlyUnit,
            canonicalUnit = canonicalDetailedUnit,
            isImperial = isImperial
        )
        val basisAmount = basisAmountForDisplayUnit(dispUnit)
        val scale = if (dispAmtPerUnit > 0.0 && dispAmtPerUnit.isFinite()) {
            basisAmount / dispAmtPerUnit
        } else {
            1.0
        }
        return SavedFoodPerBasisValues(
            amountPerFriendlyUnit = dispAmtPerUnit,
            basisAmount = basisAmount,
            displayUnit = dispUnit,
            caloriesPerBasis = (caloriesPerFriendlyUnit * scale).coerceAtLeast(0.0),
            proteinPerBasis = (proteinPerFriendlyUnit * scale).coerceAtLeast(0.0),
            carbsPerBasis = (carbsPerFriendlyUnit * scale).coerceAtLeast(0.0),
            fatPerBasis = (fatPerFriendlyUnit * scale).coerceAtLeast(0.0)
        )
    }

    /**
     * Converts per-basis nutrition (e.g., per 100 g or per 1 oz) plus the exact
     * amount per 1 friendly unit back into a canonical metric 1-friendly-unit FoodBaseline.
     */
    fun fromPerBasisToBaseline(
        friendlyUnit: String,
        amountPerFriendlyUnit: Double,
        displayUnit: String,
        caloriesPerBasis: Double,
        proteinPerBasis: Double,
        carbsPerBasis: Double,
        fatPerBasis: Double
    ): FoodBaseline {
        val basisAmount = basisAmountForDisplayUnit(displayUnit)
        val safeAmt = if (amountPerFriendlyUnit > 0.0 && amountPerFriendlyUnit.isFinite()) {
            amountPerFriendlyUnit
        } else {
            basisAmount
        }
        val ratio = safeAmt / basisAmount
        return UnitConverter.canonicalizeFoodBaseline(
            FoodBaseline(
                friendlyAmount = 1.0,
                friendlyUnit = friendlyUnit,
                detailedAmount = safeAmt,
                detailedUnit = displayUnit,
                calories = (caloriesPerBasis * ratio).coerceAtLeast(0.0),
                proteinGrams = (proteinPerBasis * ratio).coerceAtLeast(0.0),
                carbsGrams = (carbsPerBasis * ratio).coerceAtLeast(0.0),
                fatGrams = (fatPerBasis * ratio).coerceAtLeast(0.0)
            )
        )
    }

    /**
     * Atwater calorie formula: 4 kcal/g protein, 4 kcal/g carbs, 9 kcal/g fat.
     */
    fun computeLinkedCalories(
        proteinGrams: Double,
        carbsGrams: Double,
        fatGrams: Double
    ): Double {
        val p = proteinGrams.takeIf { it.isFinite() }?.coerceAtLeast(0.0) ?: 0.0
        val c = carbsGrams.takeIf { it.isFinite() }?.coerceAtLeast(0.0) ?: 0.0
        val f = fatGrams.takeIf { it.isFinite() }?.coerceAtLeast(0.0) ?: 0.0
        return (p * 4.0) + (c * 4.0) + (f * 9.0)
    }

    /**
     * Proportionally scales existing macros to match a newly entered calorie total.
     * If all macros are currently zero, returns them unchanged rather than inventing ratios.
     */
    fun scaleMacrosForCalories(
        newCalories: Double,
        currentProtein: Double,
        currentCarbs: Double,
        currentFat: Double
    ): Triple<Double, Double, Double> {
        val safeNewCal = newCalories.takeIf { it.isFinite() }?.coerceAtLeast(0.0) ?: 0.0
        val p = currentProtein.takeIf { it.isFinite() }?.coerceAtLeast(0.0) ?: 0.0
        val c = currentCarbs.takeIf { it.isFinite() }?.coerceAtLeast(0.0) ?: 0.0
        val f = currentFat.takeIf { it.isFinite() }?.coerceAtLeast(0.0) ?: 0.0
        val currentKcal = computeLinkedCalories(p, c, f)
        if (currentKcal <= 0.0001) {
            return Triple(p, c, f)
        }
        val ratio = safeNewCal / currentKcal
        return Triple(p * ratio, c * ratio, f * ratio)
    }
}
