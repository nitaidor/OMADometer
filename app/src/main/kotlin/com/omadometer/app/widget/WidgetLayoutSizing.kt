package com.omadometer.app.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.res.Configuration
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Bundle
import android.util.DisplayMetrics
import android.util.TypedValue

internal data class WidgetBoundsDp(
    val widthDp: Int,
    val heightDp: Int
)

internal object WidgetLayoutSizing {

    fun resolveBoundsDp(
        context: Context,
        options: Bundle,
        defaultWidthDp: Int,
        defaultHeightDp: Int
    ): WidgetBoundsDp {
        val isLandscape = context.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val minWidth = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0)
        val maxWidth = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, 0)
        val minHeight = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0)
        val maxHeight = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 0)

        val widthDp = if (isLandscape) {
            maxWidth.takeIf { it > 0 } ?: minWidth.takeIf { it > 0 } ?: defaultWidthDp
        } else {
            minWidth.takeIf { it > 0 } ?: maxWidth.takeIf { it > 0 } ?: defaultWidthDp
        }

        val heightDp = if (isLandscape) {
            minHeight.takeIf { it > 0 } ?: maxHeight.takeIf { it > 0 } ?: defaultHeightDp
        } else {
            maxHeight.takeIf { it > 0 } ?: minHeight.takeIf { it > 0 } ?: defaultHeightDp
        }

        return WidgetBoundsDp(widthDp = widthDp, heightDp = heightDp)
    }

    fun fitRowFontSizeSp(
        leftText: String,
        rightText: String,
        maxSp: Float,
        minSp: Float,
        isBold: Boolean,
        dm: DisplayMetrics,
        availWidthPx: Float,
        gapPx: Float
    ): Float {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = if (isBold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        }
        var sp = maxSp
        while (sp > minSp) {
            paint.textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sp, dm)
            if (paint.measureText(leftText) + paint.measureText(rightText) + gapPx <= availWidthPx) {
                return sp
            }
            sp -= 0.5f
        }
        return minSp
    }

    fun fitSingleLineSp(
        text: String,
        maxSp: Float,
        minSp: Float,
        isBold: Boolean,
        dm: DisplayMetrics,
        availWidthPx: Float
    ): Float {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = if (isBold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        }
        var sp = maxSp
        while (sp > minSp) {
            paint.textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sp, dm)
            if (paint.measureText(text) <= availWidthPx) {
                return sp
            }
            sp -= 0.5f
        }
        return minSp
    }

    fun fitAsymmetricRowLeftSp(
        leftText: String,
        rightText: String,
        leftMaxSp: Float,
        rightSp: Float,
        leftMinSp: Float,
        leftBold: Boolean,
        rightBold: Boolean,
        dm: DisplayMetrics,
        availWidthPx: Float,
        gapPx: Float,
        rightExtraPx: Float = 0f
    ): Float {
        val rightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = if (rightBold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, rightSp, dm)
        }
        val rightMeasuredPx = rightPaint.measureText(rightText) + rightExtraPx

        val leftPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = if (leftBold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        }
        var sp = leftMaxSp
        while (sp > leftMinSp) {
            leftPaint.textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sp, dm)
            if (leftPaint.measureText(leftText) + rightMeasuredPx + gapPx <= availWidthPx) {
                return sp
            }
            sp -= 0.5f
        }
        return leftMinSp
    }
}
