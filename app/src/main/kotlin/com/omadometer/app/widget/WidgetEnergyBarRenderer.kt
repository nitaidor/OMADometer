package com.omadometer.app.widget

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import com.omadometer.app.domain.logic.DeficitStatus
import com.omadometer.app.domain.logic.EnergyBarSegments

internal object WidgetEnergyBarRenderer {
    private val COLOR_BLUE = Color.parseColor("#458CC8")
    private val COLOR_GREEN = Color.parseColor("#2E9E47")
    private val COLOR_ORANGE = Color.parseColor("#CF7A33")
    private val COLOR_RED = Color.parseColor("#D32F2F")
    private val COLOR_GRAY_LIGHT = Color.parseColor("#BFCBC8")
    private val COLOR_GRAY_DARK = Color.parseColor("#4B5754")
    private val COLOR_CARD_LIGHT = Color.parseColor("#EDF4F2")
    private val COLOR_CARD_DARK = Color.parseColor("#161E1D")

    fun statusColor(status: DeficitStatus): Int = when (status) {
        DeficitStatus.ON_TARGET_GREEN -> COLOR_GREEN
        DeficitStatus.PARTIAL_DEFICIT_ORANGE -> COLOR_ORANGE
        DeficitStatus.GAINING_RED -> COLOR_RED
    }

    fun render(
        segments: EnergyBarSegments?,
        widthPx: Int,
        heightPx: Int,
        isDark: Boolean,
        isRtl: Boolean
    ): Bitmap {
        val w = widthPx.coerceAtLeast(32)
        val h = heightPx.coerceAtLeast(6)
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val radius = h / 2f
        val clipPath = Path().apply {
            addRoundRect(RectF(0f, 0f, w.toFloat(), h.toFloat()), radius, radius, Path.Direction.CW)
        }
        canvas.clipPath(clipPath)

        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val grayColor = if (isDark) COLOR_GRAY_DARK else COLOR_GRAY_LIGHT

        if (segments == null) {
            paint.color = Color.argb(
                90,
                Color.red(grayColor),
                Color.green(grayColor),
                Color.blue(grayColor)
            )
            canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
            return bitmap
        }

        if (segments.isAllRed) {
            paint.color = COLOR_RED
            canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
            return bitmap
        }

        val ordered = buildList {
            if (segments.blueFraction > 0f) add(COLOR_BLUE to segments.blueFraction)
            if (segments.grayFraction > 0f) add(grayColor to segments.grayFraction)
            if (segments.orangeFraction > 0f) add(COLOR_ORANGE to segments.orangeFraction)
            if (segments.greenFraction > 0f) add(COLOR_GREEN to segments.greenFraction)
        }
        val totalFraction = ordered.sumOf { it.second.toDouble() }.toFloat().coerceAtLeast(0.0001f)

        if (!isRtl) {
            var x = 0f
            ordered.forEachIndexed { idx, (color, frac) ->
                val segW = if (idx == ordered.lastIndex) (w - x).coerceAtLeast(0f) else (w * (frac / totalFraction))
                paint.color = color
                canvas.drawRect(x, 0f, x + segW, h.toFloat(), paint)
                x += segW
            }
        } else {
            var rightX = w.toFloat()
            ordered.forEachIndexed { idx, (color, frac) ->
                val segW = if (idx == ordered.lastIndex) rightX.coerceAtLeast(0f) else (w * (frac / totalFraction))
                val leftX = (rightX - segW).coerceAtLeast(0f)
                paint.color = color
                canvas.drawRect(leftX, 0f, rightX, h.toFloat(), paint)
                rightX = leftX
            }
        }

        val eatenFraction = ((segments.blueFraction + segments.orangeFraction) / totalFraction).coerceIn(0f, 1f)
        if (eatenFraction > 0.001f && eatenFraction < 0.999f) {
            val lineW = (h * 0.25f).coerceAtLeast(2f)
            val cx = if (!isRtl) w * eatenFraction else w * (1f - eatenFraction)
            paint.color = if (isDark) COLOR_CARD_DARK else COLOR_CARD_LIGHT
            canvas.drawRect(cx - lineW / 2f, 0f, cx + lineW / 2f, h.toFloat(), paint)
        }

        return bitmap
    }
}
