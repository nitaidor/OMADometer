package com.omadometer.app.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.res.Configuration
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.util.DisplayMetrics
import android.util.SizeF
import android.util.TypedValue
import android.widget.RemoteViews
import kotlin.math.roundToInt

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

    fun buildResponsiveRemoteViews(
        context: Context,
        options: Bundle,
        defaultWidthDp: Int,
        defaultHeightDp: Int,
        buildForBounds: (WidgetBoundsDp) -> RemoteViews
    ): RemoteViews {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val sizes = extractOptionSizes(options)
            if (sizes.isNotEmpty()) {
                val mapping = LinkedHashMap<SizeF, RemoteViews>(sizes.size)
                for (size in sizes) {
                    val w = size.width.roundToInt().coerceAtLeast(1)
                    val h = size.height.roundToInt().coerceAtLeast(1)
                    mapping[size] = buildForBounds(WidgetBoundsDp(widthDp = w, heightDp = h))
                }
                return RemoteViews(mapping)
            }
        }
        val fallbackBounds = resolveBoundsDp(context, options, defaultWidthDp, defaultHeightDp)
        return buildForBounds(fallbackBounds)
    }

    private fun extractOptionSizes(options: Bundle): List<SizeF> {
        val raw = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            options.getParcelableArrayList(AppWidgetManager.OPTION_APPWIDGET_SIZES, SizeF::class.java)
        } else {
            @Suppress("DEPRECATION")
            options.getParcelableArrayList<SizeF>(AppWidgetManager.OPTION_APPWIDGET_SIZES)
        }
        return raw.orEmpty().filter { it.width > 10f && it.height > 10f }
    }

    fun fitRowFontSizeDp(
        leftText: String,
        rightText: String,
        maxDp: Float,
        minDp: Float,
        isBold: Boolean,
        dm: DisplayMetrics,
        availWidthPx: Float,
        gapPx: Float,
        leftBold: Boolean = isBold,
        rightBold: Boolean = isBold
    ): Float {
        val leftPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = if (leftBold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        }
        val rightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = if (rightBold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        }
        var dp = maxDp
        while (dp > minDp) {
            val px = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, dp, dm)
            leftPaint.textSize = px
            rightPaint.textSize = px
            val totalWidth = (leftPaint.measureText(leftText) + rightPaint.measureText(rightText)) * 1.08f + gapPx
            if (totalWidth <= availWidthPx) {
                return dp
            }
            dp -= 0.5f
        }
        return minDp
    }

    fun fitSingleLineDp(
        text: String,
        maxDp: Float,
        minDp: Float,
        isBold: Boolean,
        dm: DisplayMetrics,
        availWidthPx: Float
    ): Float {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = if (isBold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        }
        var dp = maxDp
        while (dp > minDp) {
            paint.textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, dp, dm)
            if (paint.measureText(text) * 1.08f <= availWidthPx) {
                return dp
            }
            dp -= 0.5f
        }
        return minDp
    }

    fun fitAsymmetricRowLeftDp(
        leftText: String,
        rightText: String,
        leftMaxDp: Float,
        rightDp: Float,
        leftMinDp: Float,
        leftBold: Boolean,
        rightBold: Boolean,
        dm: DisplayMetrics,
        availWidthPx: Float,
        gapPx: Float,
        rightExtraPx: Float = 0f
    ): Float {
        val rightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = if (rightBold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, rightDp, dm)
        }
        val rightMeasuredPx = rightPaint.measureText(rightText) * 1.08f + rightExtraPx

        val leftPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = if (leftBold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        }
        var dp = leftMaxDp
        while (dp > leftMinDp) {
            leftPaint.textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, dp, dm)
            if (leftPaint.measureText(leftText) * 1.08f + rightMeasuredPx + gapPx <= availWidthPx) {
                return dp
            }
            dp -= 0.5f
        }
        return leftMinDp
    }

    fun fitPairedRowDp(
        leftText: String,
        rightText: String,
        leftMaxDp: Float,
        leftPreferredMinDp: Float,
        leftMinDp: Float,
        rightMaxDp: Float,
        rightMinDp: Float,
        leftBold: Boolean,
        rightBold: Boolean,
        dm: DisplayMetrics,
        availWidthPx: Float,
        gapPx: Float,
        rightExtraPx: Float = 0f
    ): Pair<Float, Float> {
        val leftPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = if (leftBold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        }
        val rightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = if (rightBold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        }

        fun fits(lDp: Float, rDp: Float): Boolean {
            leftPaint.textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, lDp, dm)
            rightPaint.textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, rDp, dm)
            return (leftPaint.measureText(leftText) + rightPaint.measureText(rightText)) * 1.08f + rightExtraPx + gapPx <= availWidthPx
        }

        var lDp = leftMaxDp
        val rMax = rightMaxDp.coerceAtLeast(rightMinDp)
        while (lDp >= leftPreferredMinDp) {
            if (fits(lDp, rMax)) return lDp to rMax
            lDp -= 0.5f
        }

        val lockedLeft = leftPreferredMinDp.coerceAtLeast(leftMinDp)
        var rDp = rMax - 0.5f
        while (rDp >= rightMinDp) {
            if (fits(lockedLeft, rDp)) return lockedLeft to rDp
            rDp -= 0.5f
        }

        lDp = lockedLeft - 0.5f
        while (lDp >= leftMinDp) {
            if (fits(lDp, rightMinDp)) return lDp to rightMinDp
            lDp -= 0.5f
        }

        return leftMinDp to rightMinDp
    }

    fun measureLineHeightDp(
        sizeDp: Float,
        isBold: Boolean,
        dm: DisplayMetrics
    ): Float {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = if (isBold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, sizeDp, dm)
        }
        val fm = paint.fontMetrics
        val rawDp = if (dm.density > 0f) (fm.descent - fm.ascent) / dm.density else 0f
        return maxOf(rawDp, sizeDp * 1.18f) * 1.18f
    }

    fun computeVerticalScaleToFit(
        lineHeightsDp: List<Float>,
        availHeightDp: Float,
        minScale: Float = 0.45f
    ): Float {
        val totalDp = lineHeightsDp.sum()
        if (totalDp <= 0f || availHeightDp <= 0f || totalDp <= availHeightDp) return 1f
        return (availHeightDp / totalDp).coerceIn(minScale, 1f)
    }

    fun capSizeToFitHeightDp(
        sizeDp: Float,
        minDp: Float,
        isBold: Boolean,
        maxLineHeightDp: Float,
        dm: DisplayMetrics
    ): Float {
        val measured = measureLineHeightDp(sizeDp, isBold, dm)
        if (measured <= maxLineHeightDp || maxLineHeightDp <= 0f) return sizeDp
        return (sizeDp * (maxLineHeightDp / measured)).coerceAtLeast(minDp)
    }
}
