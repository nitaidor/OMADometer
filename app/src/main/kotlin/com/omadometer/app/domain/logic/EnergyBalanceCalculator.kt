package com.omadometer.app.domain.logic

import android.content.Context
import com.omadometer.app.R
import com.omadometer.app.domain.model.NutritionTargets
import kotlin.math.abs
import kotlin.math.roundToInt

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
}
