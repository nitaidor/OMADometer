package com.omadometer.app.domain.logic

import androidx.annotation.StringRes
import androidx.compose.ui.graphics.Color
import com.omadometer.app.R
import kotlin.math.roundToInt

enum class BmiCategory(
    @StringRes val labelRes: Int,
    @StringRes val rangeRes: Int,
    val color: Color,
    val tierIndex: Int
) {
    UNDERWEIGHT(
        labelRes = R.string.bmi_category_underweight,
        rangeRes = R.string.bmi_range_underweight,
        color = Color(0xFF458CC8),
        tierIndex = 0
    ),
    HEALTHY(
        labelRes = R.string.bmi_category_healthy,
        rangeRes = R.string.bmi_range_healthy,
        color = Color(0xFF2E9E47),
        tierIndex = 1
    ),
    OVERWEIGHT(
        labelRes = R.string.bmi_category_overweight,
        rangeRes = R.string.bmi_range_overweight,
        color = Color(0xFFD9A81E),
        tierIndex = 2
    ),
    OBESITY_1(
        labelRes = R.string.bmi_category_obesity_1,
        rangeRes = R.string.bmi_range_obesity_1,
        color = Color(0xFFDF7E26),
        tierIndex = 3
    ),
    OBESITY_2(
        labelRes = R.string.bmi_category_obesity_2,
        rangeRes = R.string.bmi_range_obesity_2,
        color = Color(0xFFE04F26),
        tierIndex = 4
    ),
    OBESITY_3(
        labelRes = R.string.bmi_category_obesity_3,
        rangeRes = R.string.bmi_range_obesity_3,
        color = Color(0xFFC62828),
        tierIndex = 5
    );

    companion object {
        /**
         * Classifies a BMI value using the same 1-decimal rounding shown in the UI
         * so a displayed BMI like 25.0 or 30.0 always matches its highlighted category.
         */
        fun fromBmi(bmi: Double): BmiCategory {
            val rounded = (bmi * 10.0).roundToInt() / 10.0
            return when {
                rounded < 18.5 -> UNDERWEIGHT
                rounded < 25.0 -> HEALTHY
                rounded < 30.0 -> OVERWEIGHT
                rounded < 35.0 -> OBESITY_1
                rounded < 40.0 -> OBESITY_2
                else -> OBESITY_3
            }
        }
    }
}
