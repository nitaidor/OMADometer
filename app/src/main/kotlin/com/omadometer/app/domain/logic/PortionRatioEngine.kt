package com.omadometer.app.domain.logic

import com.omadometer.app.domain.model.EditableFoodItem
import com.omadometer.app.domain.model.FoodBaseline
import com.omadometer.app.domain.model.NutritionTotals
import com.omadometer.app.domain.model.PortionViewMode
import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.abs

object PortionRatioEngine {

    fun scaleFactorFromInput(
        inputAmount: Double?,
        mode: PortionViewMode,
        baseline: FoodBaseline,
        isImperial: Boolean = false
    ): Double? {
        if (inputAmount == null || !inputAmount.isFinite() || inputAmount < 0.0) return null
        val safeBaseline = UnitConverter.canonicalizeFoodBaseline(baseline)
        val divisor = when (mode) {
            PortionViewMode.FRIENDLY -> safeBaseline.friendlyAmount
            PortionViewMode.DETAILED -> UnitConverter.displayFoodDetailed(
                canonicalAmount = safeBaseline.detailedAmount,
                canonicalUnit = safeBaseline.detailedUnit,
                isImperial = isImperial
            ).first
        }
        return if (divisor > 0.0) inputAmount / divisor else null
    }

    fun displayAmount(
        scaleFactor: Double?,
        mode: PortionViewMode,
        baseline: FoodBaseline,
        isImperial: Boolean = false
    ): Double? {
        val factor = scaleFactor ?: return null
        if (!factor.isFinite() || factor < 0.0) return null
        val safeBaseline = UnitConverter.canonicalizeFoodBaseline(baseline)
        return when (mode) {
            PortionViewMode.FRIENDLY -> safeBaseline.friendlyAmount * factor
            PortionViewMode.DETAILED -> UnitConverter.displayFoodDetailed(
                canonicalAmount = safeBaseline.detailedAmount,
                canonicalUnit = safeBaseline.detailedUnit,
                isImperial = isImperial
            ).first * factor
        }
    }

    fun displayUnit(
        mode: PortionViewMode,
        baseline: FoodBaseline,
        isImperial: Boolean = false
    ): String {
        val safeBaseline = UnitConverter.canonicalizeFoodBaseline(baseline)
        return when (mode) {
            PortionViewMode.FRIENDLY -> safeBaseline.friendlyUnit
            PortionViewMode.DETAILED -> UnitConverter.displayFoodDetailedUnit(
                canonicalUnit = safeBaseline.detailedUnit,
                isImperial = isImperial
            )
        }
    }

    fun scaledNutrition(
        scaleFactor: Double?,
        baseline: FoodBaseline
    ): NutritionTotals {
        val factor = scaleFactor?.takeIf { it.isFinite() && it >= 0.0 } ?: return NutritionTotals.ZERO
        val safeBaseline = baseline.sanitized()
        return NutritionTotals(
            calories = safeBaseline.calories * factor,
            proteinGrams = safeBaseline.proteinGrams * factor,
            carbsGrams = safeBaseline.carbsGrams * factor,
            fatGrams = safeBaseline.fatGrams * factor
        )
    }

    fun sumMealTotals(items: List<EditableFoodItem>): NutritionTotals {
        return items.fold(NutritionTotals.ZERO) { acc, item ->
            val baseline = item.baseline ?: return@fold acc
            acc + scaledNutrition(item.scaleFactor, baseline)
        }
    }

    fun formatQuantity(value: Double?): String {
        if (value == null || !value.isFinite()) return ""
        val rounded = BigDecimal.valueOf(value)
            .setScale(2, RoundingMode.HALF_UP)
            .stripTrailingZeros()
        val normalized = if (rounded.compareTo(BigDecimal.ZERO) == 0) BigDecimal.ZERO else rounded
        return normalized.toPlainString()
    }

    fun formatPreciseNumber(value: Double, maxDecimals: Int = 2): String {
        if (!value.isFinite() || value <= 0.0) return "0"
        return BigDecimal.valueOf(value)
            .setScale(maxDecimals, RoundingMode.HALF_UP)
            .stripTrailingZeros()
            .toPlainString()
    }

    fun formatMacro(value: Double): String {
        if (!value.isFinite() || value <= 0.0) return "0"
        val rounded = BigDecimal.valueOf(value)
            .setScale(1, RoundingMode.HALF_UP)
            .stripTrailingZeros()
        return if (abs(rounded.toDouble()) < 0.05) "0" else rounded.toPlainString()
    }

    fun formatCalories(value: Double): String {
        if (!value.isFinite() || value <= 0.0) return "0"
        val rounded = BigDecimal.valueOf(value).setScale(1, RoundingMode.HALF_UP).stripTrailingZeros()
        return if (value >= 10.0 || rounded.scale() <= 0) {
            BigDecimal.valueOf(value).setScale(0, RoundingMode.HALF_UP).toPlainString()
        } else {
            rounded.toPlainString()
        }
    }
}