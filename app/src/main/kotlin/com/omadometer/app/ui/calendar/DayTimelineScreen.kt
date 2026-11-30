package com.omadometer.app.ui.calendar

import android.net.Uri
import android.text.format.DateFormat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.omadometer.app.data.local.MealWithItems
import com.omadometer.app.data.repository.MealRepository
import com.omadometer.app.domain.logic.PortionRatioEngine
import com.omadometer.app.domain.model.DayScheduleAndTargets
import com.omadometer.app.domain.model.NutritionTargets
import com.omadometer.app.domain.model.OmadMode
import com.omadometer.app.domain.model.TimeFormatPreference
import com.omadometer.app.ui.components.DailyNutritionSummaryCard
import com.omadometer.app.ui.components.LogMealSourceSheet
import com.omadometer.app.ui.theme.WindowBandBorder
import com.omadometer.app.ui.theme.WindowBandLight
import com.omadometer.app.util.DateTimeFormatters
import java.io.File
import java.time.LocalDate
import java.time.LocalTime
import kotlin.math.roundToInt

private val BASE_HOUR_HEIGHT: Dp = 56.dp
private val CARD_HEIGHT: Dp = 74.dp
private val CARD_GAP: Dp = 6.dp
private val HOUR_TOP_BOTTOM_PAD: Dp = 6.dp
private const val TOTAL_TIMELINE_HOURS = 24

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DayTimelineScreen(
    viewModel: DayTimelineViewModel,
    onBack: () -> Unit,
    onMealClick: (mealId: String) -> Unit,
    onTakePhotoClick: (dateIso: String) -> Unit,
    onPickGalleryResult: (dateIso: String, uri: Uri) -> Unit,
    onLogWithoutPhotoClick: (dateIso: String) -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val isSystem24Hour = DateFormat.is24HourFormat(context)
    var showLogSourceSheet by remember { mutableStateOf(false) }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            onPickGalleryResult(state.dateIso, uri)
        }
    }

    if (showLogSourceSheet) {
        LogMealSourceSheet(
            onDismiss = { showLogSourceSheet = false },
            onCameraClick = { onTakePhotoClick(state.dateIso) },
            onGalleryClick = {
                photoPickerLauncher.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                )
            },
            onTextClick = { onLogWithoutPhotoClick(state.dateIso) }
        )
    }

    val dateLabel = DateTimeFormatters.formatDate(state.date, state.settings.dateFormat)
    val schedule = state.dayScheduleAndTargets
    val scrollState = rememberScrollState()
    val density = LocalDensity.current

    val timelineLayout = remember(state.meals) {
        computeDynamicTimelineLayout(state.meals)
    }

    // Auto-scroll: current hour if today; last meal or end of day if not today
    val isToday = state.date == LocalDate.now()
    var hasAutoScrolled by remember(state.dateIso) { mutableStateOf(false) }

    LaunchedEffect(state.dateIso, state.meals.size, timelineLayout.totalHeight) {
        if (hasAutoScrolled || timelineLayout.totalHeight <= 0.dp) return@LaunchedEffect
        val targetMinute = if (isToday) {
            val nowTime = LocalTime.now()
            nowTime.hour * 60 + nowTime.minute
        } else {
            val lastMeal = state.meals.maxOfOrNull { it.meal.minutesOfDay }
            lastMeal ?: 1439
        }
        val anchorY = timelineLayout.minuteToY((targetMinute - 60).coerceAtLeast(0))
        val targetPx = with(density) { anchorY.toPx() }.roundToInt()
        scrollState.scrollTo(targetPx)
        hasAutoScrolled = true
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text(dateLabel) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back"
                        )
                    }
                }
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { showLogSourceSheet = true },
                icon = { Icon(Icons.Default.Add, contentDescription = null) },
                text = { Text("Log Meal") }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(scrollState)
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            DailyNutritionSummaryCard(
                consumed = state.consumedTotals,
                targets = schedule?.targets ?: NutritionTargets(),
                visibility = state.settings.dashboardVisibility,
                onMissingTargetClick = onOpenSettings
            )

            ScheduleSnapshotBanner(
                schedule = schedule,
                timeFormat = state.settings.timeFormat,
                isSystem24Hour = isSystem24Hour
            )

            if (state.meals.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "No meals logged on this day. Tap + Log Meal to add one.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }

            Vertical24HourTimeline(
                layout = timelineLayout,
                schedule = schedule,
                timeFormat = state.settings.timeFormat,
                isSystem24Hour = isSystem24Hour,
                onMealClick = onMealClick
            )

            Spacer(modifier = Modifier.height(72.dp))
        }
    }
}

private data class TimelineLayoutData(
    val hourTops: List<Dp>,
    val hourHeights: List<Dp>,
    val totalHeight: Dp,
    val positionedMeals: List<Pair<MealWithItems, Dp>>
) {
    fun minuteToY(minute: Int): Dp {
        val clamped = minute.coerceIn(0, 1440)
        if (clamped == 1440) return totalHeight
        val h = clamped / 60
        val frac = (clamped % 60) / 60f
        return hourTops[h] + hourHeights[h] * frac
    }
}

private fun computeDynamicTimelineLayout(meals: List<MealWithItems>): TimelineLayoutData {
    val mealsByHour = meals
        .sortedWith(compareBy<MealWithItems> { it.meal.minutesOfDay }.thenBy { it.meal.timestampEpochMs })
        .groupBy { (it.meal.minutesOfDay / 60).coerceIn(0, TOTAL_TIMELINE_HOURS - 1) }

    val hourHeights = MutableList(TOTAL_TIMELINE_HOURS) { BASE_HOUR_HEIGHT }
    for (h in 0 until TOTAL_TIMELINE_HOURS) {
        val count = mealsByHour[h]?.size ?: 0
        if (count > 0) {
            val cardsStackHeight = CARD_HEIGHT * count + CARD_GAP * (count - 1) + HOUR_TOP_BOTTOM_PAD * 2
            val minWithSingle = if (count == 1) cardsStackHeight + 8.dp else cardsStackHeight
            hourHeights[h] = maxOf(BASE_HOUR_HEIGHT, minWithSingle)
        }
    }

    val hourTops = MutableList(TOTAL_TIMELINE_HOURS) { 0.dp }
    var runningTop = 0.dp
    for (h in 0 until TOTAL_TIMELINE_HOURS) {
        hourTops[h] = runningTop
        runningTop += hourHeights[h]
    }
    val totalHeight = runningTop

    val positionedMeals = mutableListOf<Pair<MealWithItems, Dp>>()
    for (h in 0 until TOTAL_TIMELINE_HOURS) {
        val hourMeals = mealsByHour[h].orEmpty()
        if (hourMeals.isEmpty()) continue
        val hTop = hourTops[h]
        val hHeight = hourHeights[h]
        if (hourMeals.size == 1) {
            val m = hourMeals.first()
            val minuteFrac = (m.meal.minutesOfDay % 60) / 60f
            val availableSlack = (hHeight - CARD_HEIGHT - HOUR_TOP_BOTTOM_PAD * 2).coerceAtLeast(0.dp)
            val top = hTop + HOUR_TOP_BOTTOM_PAD + availableSlack * minuteFrac
            positionedMeals += m to top
        } else {
            var cursorTop = hTop + HOUR_TOP_BOTTOM_PAD
            for (m in hourMeals) {
                positionedMeals += m to cursorTop
                cursorTop += CARD_HEIGHT + CARD_GAP
            }
        }
    }

    return TimelineLayoutData(
        hourTops = hourTops,
        hourHeights = hourHeights,
        totalHeight = totalHeight,
        positionedMeals = positionedMeals
    )
}

@Composable
private fun ScheduleSnapshotBanner(
    schedule: DayScheduleAndTargets?,
    timeFormat: TimeFormatPreference,
    isSystem24Hour: Boolean
) {
    val label = when (schedule?.mode) {
        null, OmadMode.OFF -> "Fasting schedule: Off"
        OmadMode.SINGLE_MEAL_TIME -> {
            val t = DateTimeFormatters.formatTime(
                schedule.startMinutesOfDay,
                timeFormat,
                isSystem24Hour
            )
            "OMAD Meal Time: $t"
        }
        OmadMode.EATING_WINDOW -> {
            val start = DateTimeFormatters.formatTime(
                schedule.startMinutesOfDay,
                timeFormat,
                isSystem24Hour
            )
            val endMin = schedule.endMinutesOfDay ?: ((schedule.startMinutesOfDay + 120) % 1440)
            val end = DateTimeFormatters.formatTime(endMin, timeFormat, isSystem24Hour)
            "Eating Window: $start \u2013 $end"
        }
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("day_schedule_banner")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Schedule,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
                tint = MaterialTheme.colorScheme.onSecondaryContainer
            )
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSecondaryContainer
            )
        }
    }
}

@Composable
private fun Vertical24HourTimeline(
    layout: TimelineLayoutData,
    schedule: DayScheduleAndTargets?,
    timeFormat: TimeFormatPreference,
    isSystem24Hour: Boolean,
    onMealClick: (String) -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(layout.totalHeight + 16.dp)
            .testTag("timeline_24h")
    ) {
        for (hour in 0 until TOTAL_TIMELINE_HOURS) {
            val yOffset = layout.hourTops[hour]
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .offset(y = yOffset),
                verticalAlignment = Alignment.Top
            ) {
                Text(
                    text = DateTimeFormatters.formatHourLabel(hour, timeFormat, isSystem24Hour),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.width(56.dp)
                )
                HorizontalDivider(
                    modifier = Modifier
                        .weight(1f)
                        .padding(top = 6.dp),
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
                )
            }
        }
        HorizontalDivider(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 56.dp)
                .offset(y = layout.totalHeight),
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
        )

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(layout.totalHeight)
                .padding(start = 60.dp)
        ) {
            when (schedule?.mode) {
                OmadMode.EATING_WINDOW -> {
                    val startMin = schedule.startMinutesOfDay.coerceIn(0, 1439)
                    val endMin = (schedule.endMinutesOfDay ?: ((startMin + 120) % 1440)).coerceIn(0, 1439)
                    val segments = if (endMin > startMin) {
                        listOf(startMin to endMin)
                    } else if (endMin < startMin) {
                        listOf(startMin to 1440, 0 to endMin)
                    } else {
                        emptyList()
                    }
                    segments.forEach { (segStart, segEnd) ->
                        val topDp = layout.minuteToY(segStart)
                        val bottomDp = layout.minuteToY(segEnd)
                        val heightDp = (bottomDp - topDp).coerceAtLeast(8.dp)
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .offset(y = topDp)
                                .height(heightDp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(WindowBandLight)
                                .border(
                                    BorderStroke(1.dp, WindowBandBorder.copy(alpha = 0.6f)),
                                    RoundedCornerShape(10.dp)
                                )
                                .testTag("timeline_window_band")
                        ) {
                            Text(
                                text = "Eating Window",
                                style = MaterialTheme.typography.labelSmall,
                                color = WindowBandBorder,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                }

                OmadMode.SINGLE_MEAL_TIME -> {
                    val lineTop = layout.minuteToY(schedule.startMinutesOfDay.coerceIn(0, 1439))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .offset(y = lineTop)
                            .testTag("timeline_omad_marker"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        HorizontalDivider(
                            modifier = Modifier.weight(1f),
                            thickness = 2.dp,
                            color = WindowBandBorder
                        )
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.primaryContainer
                        ) {
                            Text(
                                text = "OMAD",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }

                null, OmadMode.OFF -> Unit
            }

            layout.positionedMeals.forEach { (mealWithItems, topDp) ->
                TimelineMealCard(
                    mealWithItems = mealWithItems,
                    timeFormat = timeFormat,
                    isSystem24Hour = isSystem24Hour,
                    onClick = { onMealClick(mealWithItems.meal.id) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .offset(y = topDp)
                        .height(CARD_HEIGHT)
                )
            }
        }
    }
}

@Composable
private fun TimelineMealCard(
    mealWithItems: MealWithItems,
    timeFormat: TimeFormatPreference,
    isSystem24Hour: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val totals = MealRepository.computeTotals(listOf(mealWithItems))
    val timeLabel = DateTimeFormatters.formatTime(
        minutesOfDay = mealWithItems.meal.minutesOfDay,
        preference = timeFormat,
        isSystem24Hour = isSystem24Hour
    )
    val thumbFile = mealWithItems.meal.thumbnailPath?.let { File(it) }?.takeIf { it.exists() }

    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .testTag("timeline_meal_${mealWithItems.meal.id}"),
        shape = RoundedCornerShape(14.dp),
        tonalElevation = 3.dp,
        shadowElevation = 1.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (thumbFile != null) {
                AsyncImage(
                    model = thumbFile,
                    contentDescription = mealWithItems.meal.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(52.dp)
                        .clip(RoundedCornerShape(10.dp))
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(52.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Restaurant,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = mealWithItems.meal.title.ifBlank { "Meal" },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = timeLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Medium
                    )
                }

                Text(
                    text = "${PortionRatioEngine.formatCalories(totals.calories)} kcal \u00B7 " +
                        "P ${PortionRatioEngine.formatMacro(totals.proteinGrams)}g \u00B7 " +
                        "C ${PortionRatioEngine.formatMacro(totals.carbsGrams)}g \u00B7 " +
                        "F ${PortionRatioEngine.formatMacro(totals.fatGrams)}g",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}