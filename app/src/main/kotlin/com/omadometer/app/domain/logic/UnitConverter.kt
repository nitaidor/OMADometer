package com.omadometer.app.domain.logic

import android.content.Context
import android.icu.util.LocaleData
import android.icu.util.ULocale
import android.os.Build
import com.omadometer.app.R
import com.omadometer.app.domain.model.FoodBaseline
import com.omadometer.app.domain.model.MeasurementUnitPreference
import com.omadometer.app.util.AppLocaleHelper
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.LocalTime
import java.time.Period
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

object UnitConverter {

    const val LBS_PER_KG = 2.20462262185
    const val KG_PER_LB = 0.45359237
    const val CM_PER_INCH = 2.54
    const val GRAMS_PER_OZ = 28.349523125
    const val GRAMS_PER_LB = 453.59237
    const val ML_PER_FL_OZ = 29.5735295625

    fun isSystemImperial(formatLocale: Locale = AppLocaleHelper.systemLocale()): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            LocaleData.getMeasurementSystem(ULocale.forLocale(formatLocale)) ==
                LocaleData.MeasurementSystem.US
        } else {
            formatLocale.country.uppercase(Locale.US) in setOf("US", "LR", "MM")
        }
    }

    fun isImperial(
        preference: MeasurementUnitPreference,
        isSystemImperial: Boolean = isSystemImperial()
    ): Boolean = when (preference) {
        MeasurementUnitPreference.MATCH_SYSTEM -> isSystemImperial
        MeasurementUnitPreference.METRIC -> false
        MeasurementUnitPreference.IMPERIAL -> true
    }

    fun weightUnitLabel(isImperial: Boolean): String = if (isImperial) "lbs" else "kg"

    fun weightUnitLabel(context: Context, isImperial: Boolean): String =
        context.getString(if (isImperial) R.string.unit_lbs else R.string.unit_kg)

    fun kgToDisplayWeight(kg: Double, isImperial: Boolean): Double {
        return if (isImperial) kg * LBS_PER_KG else kg
    }

    fun displayWeightToKg(value: Double, isImperial: Boolean): Double {
        return if (isImperial) value * KG_PER_LB else value
    }

    fun formatWeightValue(kg: Double, isImperial: Boolean, maxDecimals: Int = 2): String {
        val displayed = kgToDisplayWeight(kg, isImperial)
        return formatDecimal(displayed, maxDecimals)
    }

    fun formatWeight(kg: Double, isImperial: Boolean, maxDecimals: Int = 2): String {
        return "${formatWeightValue(kg, isImperial, maxDecimals)} ${weightUnitLabel(isImperial)}"
    }

    fun formatWeight(
        context: Context,
        kg: Double,
        isImperial: Boolean,
        maxDecimals: Int = 2
    ): String {
        return "${formatWeightValue(kg, isImperial, maxDecimals)} ${weightUnitLabel(context, isImperial)}"
    }

    fun isGoalReached(currentKg: Double, desiredKg: Double): Boolean =
        (currentKg - desiredKg) < 0.05

    fun formatRemainingWeight(
        currentKg: Double,
        desiredKg: Double,
        isImperial: Boolean
    ): String {
        if (isGoalReached(currentKg, desiredKg)) return "Goal reached!"
        val absKg = currentKg - desiredKg

        return if (!isImperial) {
            if (absKg >= 1.0) {
                "${formatDecimal(absKg, 1)} kg to lose"
            } else {
                val grams = (absKg * 1000.0).roundToInt().coerceAtLeast(1)
                "$grams g to lose"
            }
        } else {
            val absLbs = absKg * LBS_PER_KG
            if (absLbs >= 1.0) {
                "${formatDecimal(absLbs, 1)} lbs to lose"
            } else {
                val oz = (absLbs * 16.0).roundToInt().coerceAtLeast(1)
                "$oz oz to lose"
            }
        }
    }

    fun formatRemainingWeight(
        context: Context,
        currentKg: Double,
        desiredKg: Double,
        isImperial: Boolean
    ): String {
        if (isGoalReached(currentKg, desiredKg)) return context.getString(R.string.weight_goal_reached)
        val absKg = currentKg - desiredKg

        return if (!isImperial) {
            if (absKg >= 1.0) {
                context.getString(R.string.weight_to_lose, formatDecimal(absKg, 1), context.getString(R.string.unit_kg))
            } else {
                val grams = (absKg * 1000.0).roundToInt().coerceAtLeast(1)
                context.getString(R.string.weight_to_lose, grams.toString(), context.getString(R.string.unit_g))
            }
        } else {
            val absLbs = absKg * LBS_PER_KG
            if (absLbs >= 1.0) {
                context.getString(R.string.weight_to_lose, formatDecimal(absLbs, 1), context.getString(R.string.unit_lbs))
            } else {
                val oz = (absLbs * 16.0).roundToInt().coerceAtLeast(1)
                context.getString(R.string.weight_to_lose, oz.toString(), context.getString(R.string.unit_oz))
            }
        }
    }

    /**
     * Formats a weight loss delta where positive [lossKg] means weight was lost
     * and negative [lossKg] means weight was gained.
     */
    fun formatWeightLossDelta(
        context: Context,
        lossKg: Double,
        isImperial: Boolean,
        perDay: Boolean = false
    ): String {
        val displayDelta = kgToDisplayWeight(lossKg, isImperial)
        val absVal = abs(displayDelta)
        val threshold = if (perDay) 0.001 else 0.005
        val unitLabel = weightUnitLabel(context, isImperial)
        val maxDecimals = if (perDay && absVal < 1.0) 3 else 2
        if (absVal < threshold) {
            val zeroText = "0 $unitLabel"
            return if (perDay) {
                context.getString(R.string.weight_delta_per_day, zeroText)
            } else {
                zeroText
            }
        }
        val numText = "${formatDecimal(absVal, maxDecimals)} $unitLabel"
        val base = if (displayDelta > 0.0) {
            context.getString(R.string.weight_delta_lost, numText)
        } else {
            context.getString(R.string.weight_delta_gained, numText)
        }
        return if (perDay) {
            context.getString(R.string.weight_delta_per_day, base)
        } else {
            base
        }
    }

    fun cmToFeetAndInches(cm: Double): Pair<Int, Int> {
        val totalInches = (cm / CM_PER_INCH).roundToInt().coerceAtLeast(0)
        val feet = totalInches / 12
        val inches = totalInches % 12
        return feet to inches
    }

    fun feetAndInchesToCm(feet: Int, inches: Int): Double {
        val totalInches = (feet.coerceAtLeast(0) * 12) + inches.coerceAtLeast(0)
        return totalInches * CM_PER_INCH
    }

    fun formatHeight(cm: Double, isImperial: Boolean): String {
        return if (!isImperial) {
            "${formatDecimal(cm, 1)} cm"
        } else {
            val (ft, inc) = cmToFeetAndInches(cm)
            "${ft}' ${inc}\""
        }
    }

    fun formatHeight(context: Context, cm: Double, isImperial: Boolean): String {
        return if (!isImperial) {
            "${formatDecimal(cm, 1)} ${context.getString(R.string.unit_cm)}"
        } else {
            val (ft, inc) = cmToFeetAndInches(cm)
            "${ft}' ${inc}\""
        }
    }

    fun computeAgeYears(birthDateIso: String?, today: LocalDate = LocalDate.now()): Int? {
        if (birthDateIso.isNullOrBlank()) return null
        val dob = runCatching { LocalDate.parse(birthDateIso) }.getOrNull() ?: return null
        if (dob.isAfter(today)) return null
        return Period.between(dob, today).years.takeIf { it >= 0 }
    }

    /**
     * Computes Body Mass Index from canonical metric storage (kg and cm).
     * Since weightKg and heightCm are always stored in canonical metric units
     * (converting from lbs and ft/in when Imperial is active), BMI is always
     * unit-consistent across Metric and Imperial settings.
     */
    fun computeBmi(weightKg: Double, heightCm: Double?): Double? {
        if (heightCm == null || !heightCm.isFinite() || heightCm <= 0.0) return null
        if (!weightKg.isFinite() || weightKg <= 0.0) return null
        val heightM = heightCm / 100.0
        val bmi = weightKg / (heightM * heightM)
        return bmi.takeIf { it.isFinite() && it > 0.0 }
    }

    fun formatBmi(weightKg: Double, heightCm: Double?): String? {
        val bmi = computeBmi(weightKg, heightCm) ?: return null
        return "BMI ${formatDecimal(bmi, 1)}"
    }

    fun formatBmi(context: Context, weightKg: Double, heightCm: Double?): String? {
        val bmi = computeBmi(weightKg, heightCm) ?: return null
        return context.getString(R.string.label_bmi_value, formatDecimal(bmi, 1))
    }

    fun currentMinutesOfDay(now: LocalTime = LocalTime.now()): Int =
        now.hour * 60 + now.minute

    fun isFutureLogDateTime(
        date: LocalDate,
        minutesOfDay: Int,
        today: LocalDate = LocalDate.now(),
        nowMinutes: Int = currentMinutesOfDay()
    ): Boolean {
        if (date.isAfter(today)) return true
        return date == today && minutesOfDay > nowMinutes
    }

    fun clampLogMinutes(
        date: LocalDate,
        minutesOfDay: Int,
        today: LocalDate = LocalDate.now(),
        nowMinutes: Int = currentMinutesOfDay()
    ): Int {
        val clamped = minutesOfDay.coerceIn(0, 1439)
        return if (date == today) clamped.coerceAtMost(nowMinutes) else clamped
    }

    /**
     * Converts any weight/volume unit string into canonical metric ('g', 'mg', or 'ml')
     * so AI slip-ups (e.g., returning "lb" or "oz") or user imperial edits never store
     * raw imperial values labeled as metric.
     */
    fun canonicalizeFoodDetailed(amount: Double, rawUnit: String): Pair<Double, String> {
        val cleaned = rawUnit.trim().lowercase(Locale.US).replace(Regex("\\s+"), " ")
        return when (cleaned) {
            "g", "gram", "grams", "gr" -> amount to "g"
            "kg", "kilogram", "kilograms" -> (amount * 1000.0) to "g"
            "mg", "milligram", "milligrams" -> amount to "mg"
            "oz", "ounce", "ounces" -> (amount * GRAMS_PER_OZ) to "g"
            "lb", "lbs", "pound", "pounds" -> (amount * GRAMS_PER_LB) to "g"
            "ml", "milliliter", "milliliters", "millilitre", "millilitres" -> amount to "ml"
            "l", "liter", "liters", "litre", "litres" -> (amount * 1000.0) to "ml"
            "fl oz", "floz", "fl. oz", "fl. oz.", "fluid ounce", "fluid ounces" ->
                (amount * ML_PER_FL_OZ) to "ml"
            else -> amount to rawUnit.trim().ifEmpty { "g" }
        }
    }

    /**
     * Converts a canonical food baseline detailed amount/unit to the active display system
     * (Metric: g/mg/ml, Imperial: oz/fl oz, keeping tiny mg or custom units intact).
     */
    fun displayFoodDetailed(
        canonicalAmount: Double,
        canonicalUnit: String,
        isImperial: Boolean
    ): Pair<Double, String> {
        val (normAmount, normUnit) = canonicalizeFoodDetailed(canonicalAmount, canonicalUnit)
        if (!isImperial) return normAmount to normUnit
        return when (normUnit) {
            "g" -> (normAmount / GRAMS_PER_OZ) to "oz"
            "ml" -> (normAmount / ML_PER_FL_OZ) to "fl oz"
            else -> normAmount to normUnit
        }
    }

    fun displayFoodDetailedUnit(canonicalUnit: String, isImperial: Boolean): String {
        val (_, normUnit) = canonicalizeFoodDetailed(1.0, canonicalUnit)
        if (!isImperial) return normUnit
        return when (normUnit) {
            "g" -> "oz"
            "ml" -> "fl oz"
            else -> normUnit
        }
    }

    fun canonicalizeFoodBaseline(baseline: FoodBaseline): FoodBaseline {
        val safe = baseline.sanitized()
        val (canonAmount, canonUnit) = canonicalizeFoodDetailed(safe.detailedAmount, safe.detailedUnit)
        return safe.copy(
            detailedAmount = if (canonAmount > 0.0 && canonAmount.isFinite()) canonAmount else safe.detailedAmount,
            detailedUnit = canonUnit
        )
    }

    fun formatDecimal(value: Double, maxDecimals: Int = 1): String {
        if (!value.isFinite()) return "0"
        val rounded = BigDecimal.valueOf(value)
            .setScale(maxDecimals, RoundingMode.HALF_UP)
            .stripTrailingZeros()
        val normalized = if (rounded.compareTo(BigDecimal.ZERO) == 0) BigDecimal.ZERO else rounded
        return normalized.toPlainString()
    }
}