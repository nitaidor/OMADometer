package com.omadometer.app.ui.calendar

import androidx.compose.ui.unit.dp
import com.omadometer.app.data.local.ActivityEntity
import com.omadometer.app.data.local.MealEntity
import com.omadometer.app.data.local.MealWithItems
import com.omadometer.app.domain.model.DayScheduleAndTargets
import com.omadometer.app.domain.model.NutritionTargets
import com.omadometer.app.domain.model.OmadMode
import org.junit.Assert.assertEquals
import org.junit.Test

class TimelineZeroDurationLayoutTest {

    private fun meal(id: String, minutes: Int, ts: Long = 100L): MealWithItems = MealWithItems(
        meal = MealEntity(
            id = id,
            dateIso = "2026-12-20",
            timestampEpochMs = ts,
            minutesOfDay = minutes,
            title = "Long Title $id",
            thumbnailPath = null,
            sourceType = "TEXT_BATCH"
        ),
        items = emptyList()
    )

    private fun activity(id: String, minutes: Int, ts: Long = 200L): ActivityEntity = ActivityEntity(
        id = id,
        dateIso = "2026-12-20",
        timestampEpochMs = ts,
        minutesOfDay = minutes,
        title = "Long Activity $id",
        caloriesBurned = 250.0,
        notes = null
    )

    @Test
    fun defaultHeights_matchOriginalZeroDurationFormula() {
        val m1 = meal("1", minutes = 1020)
        val a1 = activity("1", minutes = 1080)
        val layout = computeZeroDurationTimelineLayout(
            meals = listOf(m1),
            activities = listOf(a1),
            schedule = null
        )

        assertEquals(MINUTE_HEIGHT * 1440 + SLOT_HEIGHT * 2, layout.totalHeight)
        assertEquals(MINUTE_HEIGHT * 1020, layout.hourTops[17])
        assertEquals(MINUTE_HEIGHT * 1080 + SLOT_HEIGHT, layout.hourTops[18])
    }

    @Test
    fun tallCard_shiftsSubsequentHoursTotalAndWindowBandByExactDelta() {
        val m1 = meal("tall", minutes = 1050) // 17:30 inside 17:00-19:00 window
        val schedule = DayScheduleAndTargets(
            dateIso = "2026-12-20",
            mode = OmadMode.EATING_WINDOW,
            startMinutesOfDay = 17 * 60,
            endMinutesOfDay = 19 * 60,
            targets = NutritionTargets()
        )
        val base = computeZeroDurationTimelineLayout(listOf(m1), emptyList(), schedule)
        val grown = computeZeroDurationTimelineLayout(
            meals = listOf(m1),
            activities = emptyList(),
            schedule = schedule,
            measuredCardHeights = mapOf("meal_tall" to 110.dp)
        )

        val delta = 110.dp - CARD_HEIGHT // 36.dp
        assertEquals(base.hourTops[17], grown.hourTops[17])
        assertEquals(base.hourTops[18] + delta, grown.hourTops[18])
        assertEquals(base.totalHeight + delta, grown.totalHeight)

        val baseWindowHeight = base.minuteToY(19 * 60) - base.minuteToY(17 * 60)
        val grownWindowHeight = grown.minuteToY(19 * 60) - grown.minuteToY(17 * 60)
        assertEquals(baseWindowHeight + delta, grownWindowHeight)
    }

    @Test
    fun sameMinuteEntries_stackWithoutOverlapUsingMeasuredHeight() {
        val m1 = meal("a", minutes = 720, ts = 100L)
        val a1 = activity("b", minutes = 720, ts = 200L)
        val layout = computeZeroDurationTimelineLayout(
            meals = listOf(m1),
            activities = listOf(a1),
            schedule = null,
            measuredCardHeights = mapOf("meal_a" to 108.dp)
        )

        val firstTop = layout.positionedEntries[0].second
        val secondTop = layout.positionedEntries[1].second
        assertEquals(firstTop + 108.dp + CARD_VERTICAL_MARGIN * 2, secondTop)
    }
}
