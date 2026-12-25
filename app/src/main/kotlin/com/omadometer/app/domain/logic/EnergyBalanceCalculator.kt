package com.omadometer.app.domain.logic

import android.content.Context
import com.omadometer.app.R
import com.omadometer.app.domain.model.NutritionTargets
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

data class DynamicMacroTargets(
    val proteinGrams: Int?,
    val carbsGrams: Int?,
    val fatGrams: Int?
)

data class ManualMacroGramsValidation(
    val macroCalories: Int,
    val budgetCalories: Int,
    val diffCalories: Int,
    val percentOfBudget: Int,
    val isValid: Boolean
)

enum class DeficitStatus {
    ON_TARGET_GREEN,
    PARTIAL_DEFICIT_ORANGE,
    GAINING_RED
}

data class EnergyBarSegments(
    val blueFraction: Float,
    val grayFraction: Float,
    val orangeFraction: Float,
    val greenFraction: Float,
    val isAllRed: Boolean
)

data class EnergyBalanceResult(
    val restingCalories: Int,
    val activityCalories: Double,
    val dailyDeficitTarget: Int?,
    val eatenCalories: Double,
    val totalDailyBurn: Double,
    val calorieBudget: Double,
    val caloriesLeft: Double,
    val actualDeficit: Double,
    val isMaintenanceMode: Boolean,
    val deficitStatus: DeficitStatus,
    val barSegments: EnergyBarSegments
)

object EnergyBalanceCalculator {

    fun compute(
        targets: NutritionTargets,
        eatenCalories: Double,
        activityCalories: Double
    ): EnergyBalanceResult? {
        val resting = targets.restingCalories?.takeIf { it > 0 } ?: return null
        return compute(
            restingCalories = resting,
            dailyDeficitTarget = targets.dailyDeficitTarget,
            eatenCalories = eatenCalories,
            activityCalories = activityCalories
        )
    }

    fun compute(
        restingCalories: Int,
        dailyDeficitTarget: Int?,
        eatenCalories: Double,
        activityCalories: Double
    ): EnergyBalanceResult {
        val safeResting = restingCalories.coerceAtLeast(1)
        val safeActivity = activityCalories.coerceAtLeast(0.0).let { if (it.isFinite()) it else 0.0 }
        val safeEaten = eatenCalories.coerceAtLeast(0.0).let { if (it.isFinite()) it else 0.0 }
        val sanitizedDeficitTarget = dailyDeficitTarget?.coerceAtLeast(0)
        val effectiveDeficitTarget = sanitizedDeficitTarget ?: 0

        val totalDailyBurn = safeResting + safeActivity
        val calorieBudget = (totalDailyBurn - effectiveDeficitTarget).coerceAtLeast(0.0)
        val caloriesLeft = calorieBudget - safeEaten
        val actualDeficit = totalDailyBurn - safeEaten
        val isMaintenanceMode = sanitizedDeficitTarget == 0

        val actualDeficitRounded = actualDeficit.roundToInt()
        val deficitStatus = when {
            actualDeficitRounded < 0 -> DeficitStatus.GAINING_RED
            sanitizedDeficitTarget != null && actualDeficitRounded < sanitizedDeficitTarget ->
                DeficitStatus.PARTIAL_DEFICIT_ORANGE
            else -> DeficitStatus.ON_TARGET_GREEN
        }

        val totalR = totalDailyBurn.roundToInt().toDouble().coerceAtLeast(1.0)
        val budgetR = (totalR - effectiveDeficitTarget).coerceIn(0.0, totalR)
        val eatenR = safeEaten.roundToInt().toDouble()

        val barSegments = when {
            eatenR > totalR -> EnergyBarSegments(
                blueFraction = 0f,
                grayFraction = 0f,
                orangeFraction = 0f,
                greenFraction = 0f,
                isAllRed = true
            )
            eatenR <= budgetR -> {
                val blue = (eatenR / totalR).toFloat().coerceIn(0f, 1f)
                val gray = ((budgetR - eatenR) / totalR).toFloat().coerceIn(0f, 1f)
                val green = ((totalR - budgetR) / totalR).toFloat().coerceIn(0f, 1f)
                EnergyBarSegments(
                    blueFraction = blue,
                    grayFraction = gray,
                    orangeFraction = 0f,
                    greenFraction = green,
                    isAllRed = false
                )
            }
            else -> {
                val blue = (budgetR / totalR).toFloat().coerceIn(0f, 1f)
                val orange = ((eatenR - budgetR) / totalR).toFloat().coerceIn(0f, 1f)
                val green = ((totalR - eatenR) / totalR).toFloat().coerceIn(0f, 1f)
                EnergyBarSegments(
                    blueFraction = blue,
                    grayFraction = 0f,
                    orangeFraction = orange,
                    greenFraction = green,
                    isAllRed = false
                )
            }
        }

        return EnergyBalanceResult(
            restingCalories = safeResting,
            activityCalories = safeActivity,
            dailyDeficitTarget = sanitizedDeficitTarget,
            eatenCalories = safeEaten,
            totalDailyBurn = totalDailyBurn,
            calorieBudget = calorieBudget,
            caloriesLeft = caloriesLeft,
            actualDeficit = actualDeficit,
            isMaintenanceMode = isMaintenanceMode,
            deficitStatus = deficitStatus,
            barSegments = barSegments
        )
    }

    fun formatActualDeficit(actualDeficit: Double): String {
        val rounded = actualDeficit.roundToInt()
        return when {
            rounded > 0 -> "Lost $rounded kcal"
            rounded < 0 -> "Gained ${abs(rounded)} kcal"
            else -> "Maintained"
        }
    }

    fun formatActualDeficit(context: Context, actualDeficit: Double): String {
        val rounded = actualDeficit.roundToInt()
        return when {
            rounded > 0 -> context.getString(R.string.metric_deficit_lost, rounded.toString())
            rounded < 0 -> context.getString(R.string.metric_deficit_gained, abs(rounded).toString())
            else -> context.getString(R.string.metric_deficit_maintained)
        }
    }

    fun statusFromAverageDeficit(averageDeficit: Double): DeficitStatus {
        val rounded = averageDeficit.roundToInt()
        return when {
            rounded > 0 -> DeficitStatus.ON_TARGET_GREEN
            rounded < 0 -> DeficitStatus.GAINING_RED
            else -> DeficitStatus.ON_TARGET_GREEN
        }
    }

    /**
     * Normalizes three non-negative integer percentages so they sum to exactly 100.
     */
    fun normalizeThreePercentages(
        p: Int,
        c: Int,
        f: Int,
        fallback: Triple<Int, Int, Int> = Triple(0, 70, 30)
    ): Triple<Int, Int, Int> {
        val sp = p.coerceAtLeast(0)
        val sc = c.coerceAtLeast(0)
        val sf = f.coerceAtLeast(0)
        val sum = sp + sc + sf
        if (sum <= 0) return fallback
        if (sum == 100) return Triple(sp, sc, sf)
        var np = ((sp.toDouble() / sum) * 100.0).roundToInt()
        var nc = ((sc.toDouble() / sum) * 100.0).roundToInt()
        var nf = ((sf.toDouble() / sum) * 100.0).roundToInt()
        val delta = 100 - (np + nc + nf)
        when {
            np >= nc && np >= nf -> np = (np + delta).coerceAtLeast(0)
            nc >= np && nc >= nf -> nc = (nc + delta).coerceAtLeast(0)
            else -> nf = (nf + delta).coerceAtLeast(0)
        }
        return Triple(np, nc, nf)
    }

    fun gramsFromPercentages(
        budgetKcal: Double,
        proteinPct: Int,
        carbsPct: Int,
        fatPct: Int
    ): Triple<Int, Int, Int> {
        val safeBudget = budgetKcal.takeIf { it.isFinite() }?.coerceAtLeast(0.0) ?: 0.0
        val (np, nc, nf) = normalizeThreePercentages(proteinPct, carbsPct, fatPct, Triple(30, 40, 30))
        val pG = ((safeBudget * np / 100.0) / 4.0).roundToInt().coerceAtLeast(0)
        val cG = ((safeBudget * nc / 100.0) / 4.0).roundToInt().coerceAtLeast(0)
        val fG = ((safeBudget * nf / 100.0) / 9.0).roundToInt().coerceAtLeast(0)
        return Triple(pG, cG, fG)
    }

    fun restDayMacroPercentages(
        proteinGrams: Int?,
        carbsGrams: Int?,
        fatGrams: Int?
    ): Triple<Int, Int, Int>? {
        val pKcal = (proteinGrams ?: 0).coerceAtLeast(0) * 4
        val cKcal = (carbsGrams ?: 0).coerceAtLeast(0) * 4
        val fKcal = (fatGrams ?: 0).coerceAtLeast(0) * 9
        if (pKcal + cKcal + fKcal <= 0) return null
        return normalizeThreePercentages(pKcal, cKcal, fKcal, Triple(30, 40, 30))
    }

    /**
     * Smart default for activity-calorie macro distribution:
     * keeps Protein fixed (0%) and splits logged activity calories across Carbs & Fat
     * according to their rest-day calorie ratio (4C : 9F).
     */
    fun defaultActivityMacroSplit(
        proteinGrams: Int?,
        carbsGrams: Int?,
        fatGrams: Int?
    ): Triple<Int, Int, Int> {
        val cKcal = (carbsGrams ?: 0).coerceAtLeast(0) * 4.0
        val fKcal = (fatGrams ?: 0).coerceAtLeast(0) * 9.0
        val cfTotal = cKcal + fKcal
        if (cfTotal > 0.0) {
            val cPct = ((cKcal / cfTotal) * 100.0).roundToInt().coerceIn(0, 100)
            val fPct = 100 - cPct
            return Triple(0, cPct, fPct)
        }
        if ((proteinGrams ?: 0) > 0) {
            return Triple(100, 0, 0)
        }
        return Triple(0, 70, 30)
    }

    fun resolveEffectiveActivitySplit(targets: NutritionTargets): Triple<Int, Int, Int> {
        val ap = targets.activityProteinPct
        val ac = targets.activityCarbsPct
        val af = targets.activityFatPct
        if (ap != null && ac != null && af != null && (ap + ac + af) > 0) {
            return normalizeThreePercentages(ap, ac, af)
        }
        return defaultActivityMacroSplit(targets.proteinGrams, targets.carbsGrams, targets.fatGrams)
    }

    /**
     * Computes the effective macro targets for a day after adding logged activity calories.
     * Preserves legacy static days and zero-activity days unchanged.
     */
    fun computeDynamicMacroTargets(
        targets: NutritionTargets,
        activityCalories: Double
    ): DynamicMacroTargets {
        val safeActivity = activityCalories.takeIf { it.isFinite() }?.coerceAtLeast(0.0) ?: 0.0
        if (!targets.hasDynamicEnergyModel || safeActivity <= 0.0) {
            return DynamicMacroTargets(
                proteinGrams = targets.proteinGrams,
                carbsGrams = targets.carbsGrams,
                fatGrams = targets.fatGrams
            )
        }
        val (actP, actC, actF) = resolveEffectiveActivitySplit(targets)
        val dynP = targets.proteinGrams?.let { base ->
            (base + (safeActivity * actP / 100.0) / 4.0).roundToInt().coerceAtLeast(0)
        }
        val dynC = targets.carbsGrams?.let { base ->
            (base + (safeActivity * actC / 100.0) / 4.0).roundToInt().coerceAtLeast(0)
        }
        val dynF = targets.fatGrams?.let { base ->
            (base + (safeActivity * actF / 100.0) / 9.0).roundToInt().coerceAtLeast(0)
        }
        return DynamicMacroTargets(
            proteinGrams = dynP,
            carbsGrams = dynC,
            fatGrams = dynF
        )
    }

    fun validateManualMacroGrams(
        restDayBudgetKcal: Int,
        proteinGrams: Int,
        carbsGrams: Int,
        fatGrams: Int
    ): ManualMacroGramsValidation {
        val safeBudget = restDayBudgetKcal.coerceAtLeast(1)
        val macroKcal = (proteinGrams.coerceAtLeast(0) * 4) +
            (carbsGrams.coerceAtLeast(0) * 4) +
            (fatGrams.coerceAtLeast(0) * 9)
        val diff = macroKcal - safeBudget
        val pct = ((macroKcal.toDouble() / safeBudget.toDouble()) * 100.0).roundToInt()
        val toleranceKcal = max(10.0, safeBudget * 0.01)
        return ManualMacroGramsValidation(
            macroCalories = macroKcal,
            budgetCalories = safeBudget,
            diffCalories = diff,
            percentOfBudget = pct,
            isValid = abs(diff.toDouble()) <= toleranceKcal
        )
    }
}
