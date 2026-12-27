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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.DirectionsRun
import androidx.compose.material.icons.filled.MonitorWeight
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.omadometer.app.R
import com.omadometer.app.data.local.ActivityEntity
import com.omadometer.app.data.local.DailySummaryEntity
import com.omadometer.app.data.local.MealWithItems
import com.omadometer.app.data.local.WeighInEntity
import com.omadometer.app.data.repository.MealRepository
import com.omadometer.app.domain.logic.PortionRatioEngine
import com.omadometer.app.domain.logic.UnitConverter
import com.omadometer.app.domain.model.AiAccessMode
import com.omadometer.app.domain.model.DayScheduleAndTargets
import com.omadometer.app.domain.model.EatingWindow
import com.omadometer.app.domain.model.NutritionTargets
import com.omadometer.app.domain.model.OmadMode
import com.omadometer.app.domain.model.TimeFormatPreference
import com.omadometer.app.ui.components.BurnAccent
import com.omadometer.app.ui.components.DailyNutritionSummaryCard
import com.omadometer.app.ui.components.LogMealSourceSheet
import com.omadometer.app.ui.components.WeighInDialog
import com.omadometer.app.ui.summary.DailySummaryConfirmDialog
import com.omadometer.app.ui.summary.DailySummaryEmptyDayDialog
import com.omadometer.app.ui.theme.WindowBandBorder
import com.omadometer.app.ui.theme.WindowBandLight
import com.omadometer.app.util.AppLocaleHelper
import com.omadometer.app.util.DateTimeFormatters
import java.io.File
import java.time.LocalDate
import java.time.LocalTime
import kotlin.math.abs
import kotlin.math.roundToInt

internal val MINUTE_HEIGHT: Dp = 1.dp
internal val CARD_HEIGHT: Dp = 74.dp
internal val CARD_VERTICAL_MARGIN: Dp = 4.dp
internal val SLOT_HEIGHT: Dp = CARD_HEIGHT + CARD_VERTICAL_MARGIN * 2
internal val OMAD_SLOT_HEIGHT: Dp = 24.dp
private val TIMELINE_TOP_PAD: Dp = 10.dp
private const val TOTAL_TIMELINE_HOURS = 24

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DayTimelineScreen(
    viewModel: DayTimelineViewModel,
    onBack: (() -> Unit)? = null,
    onMealClick: (mealId: String) -> Unit,
    onActivityClick: (activityId: String) -> Unit,
    onTakePhotoClick: (dateIso: String) -> Unit,
    onPickGalleryResult: (dateIso: String, uri: Uri) -> Unit,
    onLogWithoutPhotoClick: (dateIso: String) -> Unit,
    onLogActivityClick: (dateIso: String) -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
    showTopSummary: Boolean = true,
    onOpenDailySummary: (dateIso: String, autoGenerate: Boolean) -> Unit = { _, _ -> }
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val isSystem24Hour = DateFormat.is24HourFormat(context)
    val is24HourDisplay = DateTimeFormatters.is24Hour(state.settings.timeFormat, isSystem24Hour)
    val isImperial = UnitConverter.isImperial(state.settings.measurementUnit)
    val snackbarHostState = remember { SnackbarHostState() }

    var showLogSourceSheet by remember { mutableStateOf(false) }
    var showWeighInDialog by remember { mutableStateOf(false) }
    var showSummaryEmptyDialog by remember { mutableStateOf(false) }
    var showSummaryConfirmDialog by remember { mutableStateOf(false) }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            onPickGalleryResult(state.dateIso, uri)
        }
    }

    LaunchedEffect(state.statusMessage) {
        val msg = state.statusMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.dismissStatusMessage()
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
            onTextClick = { onLogWithoutPhotoClick(state.dateIso) },
            onActivityClick = { onLogActivityClick(state.dateIso) }
        )
    }

    if (showWeighInDialog) {
        val existing = state.latestWeighInForDay
        WeighInDialog(
            initialWeighIn = existing,
            initialDate = state.date,
            existingProfile = state.settings.userProfile,
            isImperial = isImperial,
            timeFormat = state.settings.timeFormat,
            dateFormat = state.settings.dateFormat,
            isSystem24Hour = isSystem24Hour,
            onDismiss = { showWeighInDialog = false },
            onDelete = if (existing != null) {
                { id ->
                    showWeighInDialog = false
                    viewModel.deleteWeighIn(id)
                }
            } else {
                null
            },
            onSave = { weightKg, date, minutes, updatedProfile ->
                showWeighInDialog = false
                viewModel.saveWeighIn(existing?.id, weightKg, date, minutes, updatedProfile)
            }
        )
    }

    val dateLabel = DateTimeFormatters.formatDate(state.date, state.settings.dateFormat, context)
    val hasAnyEntriesForDay = state.meals.isNotEmpty() ||
        state.activities.isNotEmpty() ||
        state.latestWeighInForDay != null

    if (showSummaryEmptyDialog) {
        DailySummaryEmptyDayDialog(
            dateLabel = dateLabel,
            onDismiss = { showSummaryEmptyDialog = false }
        )
    }

    if (showSummaryConfirmDialog) {
        DailySummaryConfirmDialog(
            dateLabel = dateLabel,
            isRegenerate = false,
            isBuiltInMode = state.settings.aiAccessMode == AiAccessMode.BUILT_IN,
            onDismiss = { showSummaryConfirmDialog = false },
            onConfirm = {
                showSummaryConfirmDialog = false
                onOpenDailySummary(state.dateIso, true)
            }
        )
    }

    val schedule = state.dayScheduleAndTargets
    val scrollState = rememberScrollState()
    val density = LocalDensity.current

    val measuredCardHeights = remember(state.dateIso) { mutableStateMapOf<String, Dp>() }
    val measuredHeightsSnapshot = measuredCardHeights.toMap()

    val timelineLayout = remember(state.meals, state.activities, schedule, measuredHeightsSnapshot) {
        computeZeroDurationTimelineLayout(
            meals = state.meals,
            activities = state.activities,
            schedule = schedule,
            measuredCardHeights = measuredHeightsSnapshot
        )
    }

    val onCardHeightMeasured: (String, Dp) -> Unit = { key, heightDp ->
        val clamped = heightDp.coerceAtLeast(CARD_HEIGHT)
        val prev = measuredCardHeights[key]
        if (prev == null || abs((prev - clamped).value) > 0.5f) {
            measuredCardHeights[key] = clamped
        }
    }

    val today = LocalDate.now()
    val isToday = state.date == today
    val isFutureDate = state.date.isAfter(today)
    val canConfigureTargets = !state.date.isBefore(today)
    var hasAutoScrolled by remember(state.dateIso) { mutableStateOf(false) }

    LaunchedEffect(state.dateIso, state.isDataLoaded, timelineLayout.totalHeight, showTopSummary) {
        if (showTopSummary || hasAutoScrolled || timelineLayout.totalHeight <= 0.dp) return@LaunchedEffect
        if (!isToday && !state.isDataLoaded) return@LaunchedEffect

        val targetY = if (isToday) {
            val nowTime = LocalTime.now()
            (timelineLayout.minuteToY(nowTime.hour * 60 + nowTime.minute) - 100.dp)
                .coerceAtLeast(0.dp)
        } else {
            val lastEntryTop = timelineLayout.positionedEntries.lastOrNull()?.second
            if (lastEntryTop != null) {
                (lastEntryTop - 80.dp).coerceAtLeast(0.dp)
            } else {
                (timelineLayout.minuteToY(1440) - 240.dp).coerceAtLeast(0.dp)
            }
        }
        val targetPx = with(density) { targetY.toPx() }.roundToInt()
        scrollState.scrollTo(targetPx)
        hasAutoScrolled = true
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            if (onBack != null) {
                TopAppBar(
                    title = { Text(dateLabel) },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(R.string.action_back)
                            )
                        }
                    }
                )
            }
        },
        floatingActionButton = {
            if (!isFutureDate) {
                ExtendedFloatingActionButton(
                    onClick = { showLogSourceSheet = true },
                    icon = { Icon(Icons.Default.Add, contentDescription = null) },
                    text = { Text(stringResource(R.string.timeline_log_fab)) }
                )
            }
        }
    ) { innerPadding ->
        val vis = state.settings.dashboardVisibility
        val showNutritionCard = vis.showCalories || vis.showBaseline || vis.showActivity || vis.showDailyDeficit ||
            vis.showProtein || vis.showCarbs || vis.showFat
        val showWeightBanner = vis.showWeightGoal
        val showScheduleBanner = vis.showFastingSchedule
        val showSummaryBanner = !isFutureDate && vis.showDailySummary
        val hasAnySummaryBanner = showNutritionCard || showWeightBanner || showScheduleBanner || showSummaryBanner
        val effectiveTargets = schedule?.targets ?: NutritionTargets()
        val hasLoggedMealsOrActivities = state.meals.isNotEmpty() || state.activities.isNotEmpty()
        val isLegacyDay = state.date.isBefore(today) && hasLoggedMealsOrActivities && effectiveTargets.isLegacyOnly

        if (showTopSummary) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .verticalScroll(scrollState)
            ) {
                if (onBack == null) {
                    Text(
                        text = stringResource(R.string.nav_today),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 6.dp)
                    )
                }
                if (hasAnySummaryBanner) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        if (showNutritionCard) {
                            DailyNutritionSummaryCard(
                                consumed = state.consumedTotals,
                                caloriesBurned = state.caloriesBurned,
                                targets = effectiveTargets,
                                visibility = vis,
                                isLegacyDay = isLegacyDay,
                                onMissingTargetClick = if (canConfigureTargets) onOpenSettings else null
                            )
                        }

                        if (showWeightBanner) {
                            DayWeightBanner(
                                weighIn = state.latestWeighInForDay,
                                heightCm = state.settings.userProfile.heightCm,
                                isImperial = isImperial,
                                timeFormat = state.settings.timeFormat,
                                isSystem24Hour = isSystem24Hour,
                                canEdit = !isFutureDate,
                                onClick = { showWeighInDialog = true }
                            )
                        }

                        if (showScheduleBanner) {
                            ScheduleSnapshotBanner(
                                schedule = schedule,
                                timeFormat = state.settings.timeFormat,
                                isSystem24Hour = isSystem24Hour
                            )
                        }

                        if (showSummaryBanner) {
                            DaySummaryBanner(
                                summary = state.dailySummary,
                                onClick = {
                                    when {
                                        state.dailySummary != null -> onOpenDailySummary(state.dateIso, false)
                                        !hasAnyEntriesForDay -> showSummaryEmptyDialog = true
                                        else -> showSummaryConfirmDialog = true
                                    }
                                }
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                ) {
                    Column {
                        Vertical24HourTimeline(
                            layout = timelineLayout,
                            schedule = schedule,
                            timeFormat = state.settings.timeFormat,
                            isSystem24Hour = isSystem24Hour,
                            is24HourDisplay = is24HourDisplay,
                            onMealClick = onMealClick,
                            onActivityClick = onActivityClick,
                            onCardHeightMeasured = onCardHeightMeasured
                        )
                        Spacer(modifier = Modifier.height(72.dp))
                    }
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (onBack == null) {
                    Text(
                        text = stringResource(R.string.nav_today),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 6.dp)
                    )
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

                // SCROLLABLE 24-HOUR TIMELINE
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .verticalScroll(scrollState)
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                ) {
                    Column {
                        Vertical24HourTimeline(
                            layout = timelineLayout,
                            schedule = schedule,
                            timeFormat = state.settings.timeFormat,
                            isSystem24Hour = isSystem24Hour,
                            is24HourDisplay = is24HourDisplay,
                            onMealClick = onMealClick,
                            onActivityClick = onActivityClick,
                            onCardHeightMeasured = onCardHeightMeasured
                        )
                        Spacer(modifier = Modifier.height(72.dp))
                    }
                }
            }
        }
    }
}

internal sealed interface TimelineEntry {
    val entryKey: String
    val minutesOfDay: Int
    val timestampEpochMs: Long

    data class Meal(val data: MealWithItems) : TimelineEntry {
        override val entryKey: String get() = "meal_${data.meal.id}"
        override val minutesOfDay: Int get() = data.meal.minutesOfDay.coerceIn(0, 1439)
        override val timestampEpochMs: Long get() = data.meal.timestampEpochMs
    }

    data class Activity(val data: ActivityEntity) : TimelineEntry {
        override val entryKey: String get() = "activity_${data.id}"
        override val minutesOfDay: Int get() = data.minutesOfDay.coerceIn(0, 1439)
        override val timestampEpochMs: Long get() = data.timestampEpochMs
    }
}

internal data class TimelineLayoutData(
    val sortedEntries: List<TimelineEntry>,
    val slotHeights: List<Dp>,
    val omadMarkerMinute: Int?,
    val omadMarkerTopDp: Dp?,
    val hourTops: List<Dp>,
    val totalHeight: Dp,
    val positionedEntries: List<Pair<TimelineEntry, Dp>>
) {
    fun minuteToY(minute: Int): Dp {
        val clamped = minute.coerceIn(0, 1440)
        var slotsBefore = 0.dp
        for (i in sortedEntries.indices) {
            if (sortedEntries[i].minutesOfDay < clamped) {
                slotsBefore += slotHeights[i]
            }
        }
        val omadBefore = if (omadMarkerMinute != null && omadMarkerMinute < clamped) {
            OMAD_SLOT_HEIGHT
        } else {
            0.dp
        }
        return (MINUTE_HEIGHT * clamped) + slotsBefore + omadBefore
    }
}

internal fun computeZeroDurationTimelineLayout(
    meals: List<MealWithItems>,
    activities: List<ActivityEntity>,
    schedule: DayScheduleAndTargets?,
    measuredCardHeights: Map<String, Dp> = emptyMap()
): TimelineLayoutData {
    val sortedEntries = (meals.map { TimelineEntry.Meal(it) } +
        activities.map { TimelineEntry.Activity(it) })
        .sortedWith(compareBy<TimelineEntry> { it.minutesOfDay }.thenBy { it.timestampEpochMs })

    val slotHeights = sortedEntries.map { entry ->
        val cardHeight = (measuredCardHeights[entry.entryKey] ?: CARD_HEIGHT).coerceAtLeast(CARD_HEIGHT)
        cardHeight + CARD_VERTICAL_MARGIN * 2
    }

    val omadMarkerMinute = if (schedule?.mode == OmadMode.SINGLE_MEAL_TIME) {
        schedule.startMinutesOfDay.coerceIn(0, 1439)
    } else {
        null
    }

    val omadMarkerTopDp = omadMarkerMinute?.let { m ->
        var slotsBefore = 0.dp
        for (i in sortedEntries.indices) {
            if (sortedEntries[i].minutesOfDay < m) {
                slotsBefore += slotHeights[i]
            }
        }
        (MINUTE_HEIGHT * m) + slotsBefore
    }

    var cumulativeSlots = 0.dp
    val positionedEntries = sortedEntries.mapIndexed { index, entry ->
        val minute = entry.minutesOfDay
        val omadBefore = if (omadMarkerMinute != null && omadMarkerMinute <= minute) {
            OMAD_SLOT_HEIGHT
        } else {
            0.dp
        }
        val topDp = (MINUTE_HEIGHT * minute) + cumulativeSlots + omadBefore + CARD_VERTICAL_MARGIN
        cumulativeSlots += slotHeights[index]
        entry to topDp
    }

    val hourTops = (0 until TOTAL_TIMELINE_HOURS).map { h ->
        val hourStart = h * 60
        var slotsBefore = 0.dp
        for (i in sortedEntries.indices) {
            if (sortedEntries[i].minutesOfDay < hourStart) {
                slotsBefore += slotHeights[i]
            }
        }
        val omadBefore = if (omadMarkerMinute != null && omadMarkerMinute < hourStart) {
            OMAD_SLOT_HEIGHT
        } else {
            0.dp
        }
        (MINUTE_HEIGHT * hourStart) + slotsBefore + omadBefore
    }

    val totalHeight = (MINUTE_HEIGHT * 1440) +
        cumulativeSlots +
        (if (omadMarkerMinute != null) OMAD_SLOT_HEIGHT else 0.dp)

    return TimelineLayoutData(
        sortedEntries = sortedEntries,
        slotHeights = slotHeights,
        omadMarkerMinute = omadMarkerMinute,
        omadMarkerTopDp = omadMarkerTopDp,
        hourTops = hourTops,
        totalHeight = totalHeight,
        positionedEntries = positionedEntries
    )
}

@Composable
private fun DaySummaryBanner(
    summary: DailySummaryEntity?,
    onClick: () -> Unit
) {
    val bgColor = if (summary != null) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
    } else {
        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
    }
    val tint = if (summary != null) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.primary
    }
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = bgColor,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = Icons.Default.AutoAwesome,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = tint
                )
                Text(
                    text = summary?.headline ?: stringResource(R.string.daily_summary_banner_generate),
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium,
                    color = if (summary != null) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = if (summary != null) {
                        stringResource(R.string.daily_summary_view_action)
                    } else {
                        stringResource(R.string.daily_summary_action_generate)
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = tint,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = tint
                )
            }
        }
    }
}

@Composable
private fun DayWeightBanner(
    weighIn: WeighInEntity?,
    heightCm: Double?,
    isImperial: Boolean,
    timeFormat: TimeFormatPreference,
    isSystem24Hour: Boolean,
    canEdit: Boolean,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .then(if (canEdit) Modifier.clickable(onClick = onClick) else Modifier)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = Icons.Default.MonitorWeight,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = if (weighIn != null) {
                        val weightLabel = UnitConverter.formatWeight(context, weighIn.weightKg, isImperial)
                        val bmiLabel = UnitConverter.formatBmi(context, weighIn.weightKg, heightCm)
                        val tLabel = DateTimeFormatters.formatTime(
                            weighIn.minutesOfDay,
                            timeFormat,
                            isSystem24Hour,
                            context
                        )
                        if (bmiLabel != null) {
                            stringResource(R.string.timeline_weight_bmi_time, weightLabel, bmiLabel, tLabel)
                        } else {
                            stringResource(R.string.timeline_weight_time, weightLabel, tLabel)
                        }
                    } else if (canEdit) {
                        stringResource(R.string.timeline_weight_none)
                    } else {
                        stringResource(R.string.timeline_weight_future)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (canEdit) {
                Text(
                    text = if (weighIn != null) stringResource(R.string.action_edit) else stringResource(R.string.timeline_add_weigh_in),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun ScheduleSnapshotBanner(
    schedule: DayScheduleAndTargets?,
    timeFormat: TimeFormatPreference,
    isSystem24Hour: Boolean
) {
    val context = LocalContext.current
    val label = when (schedule?.mode) {
        null, OmadMode.OFF -> stringResource(R.string.timeline_fasting_off)
        OmadMode.SINGLE_MEAL_TIME -> {
            val t = DateTimeFormatters.formatTime(
                schedule.startMinutesOfDay,
                timeFormat,
                isSystem24Hour,
                context
            )
            stringResource(R.string.timeline_omad_meal_at, t)
        }
        OmadMode.EATING_WINDOW -> {
            val windows = schedule.resolvedEatingWindows()
            if (windows.size == 1) {
                val first = windows.first()
                val start = DateTimeFormatters.formatTime(
                    first.startMinutesOfDay,
                    timeFormat,
                    isSystem24Hour,
                    context
                )
                val end = DateTimeFormatters.formatTime(
                    first.endMinutesOfDay,
                    timeFormat,
                    isSystem24Hour,
                    context
                )
                stringResource(R.string.timeline_eating_window_at, start, end)
            } else {
                val formattedRanges = windows.joinToString(", ") { w ->
                    val start = DateTimeFormatters.formatTime(
                        w.startMinutesOfDay,
                        timeFormat,
                        isSystem24Hour,
                        context
                    )
                    val end = DateTimeFormatters.formatTime(
                        w.endMinutesOfDay,
                        timeFormat,
                        isSystem24Hour,
                        context
                    )
                    "\u2066$start \u2013 $end\u2069"
                }
                stringResource(R.string.timeline_eating_windows_at, formattedRanges)
            }
        }
    }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("day_schedule_banner")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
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
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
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
    is24HourDisplay: Boolean,
    onMealClick: (String) -> Unit,
    onActivityClick: (String) -> Unit,
    onCardHeightMeasured: (entryKey: String, heightDp: Dp) -> Unit
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val hourLabelWidth = if (is24HourDisplay) 52.dp else 64.dp
    val eventStartPadding = hourLabelWidth + 6.dp

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(layout.totalHeight + TIMELINE_TOP_PAD + 16.dp)
            .testTag("timeline_24h")
    ) {
        for (hour in 0 until TOTAL_TIMELINE_HOURS) {
            val exactLineY = layout.hourTops[hour] + TIMELINE_TOP_PAD
            Text(
                text = DateTimeFormatters.formatHourLabel(
                    hour,
                    timeFormat,
                    isSystem24Hour,
                    AppLocaleHelper.localeOf(context)
                ),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier
                    .width(hourLabelWidth)
                    .offset(y = exactLineY - 8.dp)
            )
            HorizontalDivider(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = hourLabelWidth)
                    .offset(y = exactLineY),
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
            )
        }
        HorizontalDivider(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = hourLabelWidth)
                .offset(y = layout.totalHeight + TIMELINE_TOP_PAD),
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
        )

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = eventStartPadding, top = TIMELINE_TOP_PAD)
                .height(layout.totalHeight)
        ) {
            when (schedule?.mode) {
                OmadMode.EATING_WINDOW -> {
                    val windows = schedule.resolvedEatingWindows()
                    val labeledSegments = windows.flatMapIndexed { index, w ->
                        val bandLabel = if (windows.size == 1) {
                            stringResource(R.string.timeline_band_eating_window)
                        } else {
                            stringResource(R.string.settings_window_numbered, index + 1)
                        }
                        EatingWindow.toSameDayIntervals(w).map { (s, e) -> Triple(s, e, bandLabel) }
                    }
                    labeledSegments.forEach { (segStart, segEnd, bandLabel) ->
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
                                text = bandLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = WindowBandBorder,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                }

                OmadMode.SINGLE_MEAL_TIME -> {
                    val lineTop = layout.omadMarkerTopDp
                    if (lineTop != null) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .offset(y = lineTop)
                                .height(OMAD_SLOT_HEIGHT)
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
                                    text = stringResource(R.string.timeline_band_omad),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                }

                null, OmadMode.OFF -> Unit
            }

            layout.positionedEntries.forEach { (entry, topDp) ->
                when (entry) {
                    is TimelineEntry.Meal -> {
                        TimelineMealCard(
                            mealWithItems = entry.data,
                            timeFormat = timeFormat,
                            isSystem24Hour = isSystem24Hour,
                            onClick = { onMealClick(entry.data.meal.id) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .offset(y = topDp)
                                .heightIn(min = CARD_HEIGHT)
                                .onSizeChanged { sz ->
                                    onCardHeightMeasured(entry.entryKey, with(density) { sz.height.toDp() })
                                }
                        )
                    }
                    is TimelineEntry.Activity -> {
                        TimelineActivityCard(
                            activity = entry.data,
                            timeFormat = timeFormat,
                            isSystem24Hour = isSystem24Hour,
                            onClick = { onActivityClick(entry.data.id) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .offset(y = topDp)
                                .heightIn(min = CARD_HEIGHT)
                                .onSizeChanged { sz ->
                                    onCardHeightMeasured(entry.entryKey, with(density) { sz.height.toDp() })
                                }
                        )
                    }
                }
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
    val context = LocalContext.current
    val totals = MealRepository.computeTotals(listOf(mealWithItems))
    val timeLabel = DateTimeFormatters.formatTime(
        minutesOfDay = mealWithItems.meal.minutesOfDay,
        preference = timeFormat,
        isSystem24Hour = isSystem24Hour,
        context = context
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
                .fillMaxWidth()
                .heightIn(min = CARD_HEIGHT)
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
                    verticalAlignment = Alignment.Top
                ) {
                    Text(
                        text = mealWithItems.meal.title.ifBlank { stringResource(R.string.default_meal_title) },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = timeLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        softWrap = false
                    )
                }

                Text(
                    text = stringResource(
                        R.string.kcal_macros_line,
                        PortionRatioEngine.formatCalories(totals.calories),
                        PortionRatioEngine.formatMacro(totals.proteinGrams),
                        PortionRatioEngine.formatMacro(totals.carbsGrams),
                        PortionRatioEngine.formatMacro(totals.fatGrams)
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun TimelineActivityCard(
    activity: ActivityEntity,
    timeFormat: TimeFormatPreference,
    isSystem24Hour: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val timeLabel = DateTimeFormatters.formatTime(
        minutesOfDay = activity.minutesOfDay,
        preference = timeFormat,
        isSystem24Hour = isSystem24Hour,
        context = context
    )

    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .testTag("timeline_activity_${activity.id}"),
        shape = RoundedCornerShape(14.dp),
        tonalElevation = 2.dp,
        shadowElevation = 1.dp,
        border = BorderStroke(1.dp, BurnAccent.copy(alpha = 0.55f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = CARD_HEIGHT)
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(BurnAccent.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.DirectionsRun,
                    contentDescription = null,
                    tint = BurnAccent
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top
                ) {
                    Text(
                        text = activity.title.ifBlank { stringResource(R.string.default_activity_title) },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = timeLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = BurnAccent,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        softWrap = false
                    )
                }

                Text(
                    text = stringResource(
                        R.string.metric_calories_burned_short,
                        PortionRatioEngine.formatCalories(activity.caloriesBurned)
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = BurnAccent,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}