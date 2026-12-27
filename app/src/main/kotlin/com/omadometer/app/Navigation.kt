package com.omadometer.app

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.MonitorWeight
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.ui.NavDisplay
import com.omadometer.app.data.local.WeighInEntity
import com.omadometer.app.data.preferences.AppSettings
import kotlinx.coroutines.launch
import com.omadometer.app.ui.activity.ActivityDetailsScreen
import com.omadometer.app.ui.activity.ActivityDetailsViewModel
import com.omadometer.app.ui.activity.ActivityEditorScreen
import com.omadometer.app.ui.activity.ActivityEditorViewModel
import com.omadometer.app.ui.calendar.CalendarScreen
import com.omadometer.app.ui.calendar.CalendarViewModel
import com.omadometer.app.ui.calendar.DayTimelineScreen
import com.omadometer.app.ui.calendar.DayTimelineViewModel
import com.omadometer.app.ui.components.LocalFirstDayOfWeek
import com.omadometer.app.ui.meal.CameraCaptureScreen
import com.omadometer.app.ui.meal.MealDetailsScreen
import com.omadometer.app.ui.meal.MealDetailsViewModel
import com.omadometer.app.ui.meal.MealEditorScreen
import com.omadometer.app.ui.meal.MealEditorViewModel
import com.omadometer.app.ui.meal.PhotoReviewScreen
import com.omadometer.app.ui.meal.TextBatchEntryScreen
import com.omadometer.app.ui.settings.AiSettingsScreen
import com.omadometer.app.ui.settings.AppearanceSettingsScreen
import com.omadometer.app.ui.settings.BackupSettingsScreen
import com.omadometer.app.ui.settings.SchedulesSettingsScreen
import com.omadometer.app.ui.settings.HelpScreen
import com.omadometer.app.ui.settings.SavedChartScreen
import com.omadometer.app.ui.settings.SettingsScreen
import com.omadometer.app.ui.settings.SettingsViewModel
import com.omadometer.app.ui.settings.UpdateStatusDialog
import com.omadometer.app.ui.settings.UserSettingsScreen
import com.omadometer.app.ui.summary.DailySummaryScreen
import com.omadometer.app.ui.summary.DailySummaryViewModel
import com.omadometer.app.ui.today.TodayScreen
import com.omadometer.app.ui.today.TodayViewModel
import com.omadometer.app.ui.weight.BmiOverviewScreen
import com.omadometer.app.ui.weight.WeightLossScreen
import com.omadometer.app.ui.weight.WeightLossViewModel
import com.omadometer.app.util.DateTimeFormatters
import java.time.LocalDate
import java.util.UUID

@Composable
fun MainNavigation(
    onApplyStagedRestore: (stagingDirPath: String, fileName: String?) -> Unit = { _, _ -> }
) {
    val context = LocalContext.current
    val app = context.applicationContext as OmadApplication
    val container = app.container
    val backStack = rememberNavBackStack(HomeRoute)
    val appSettings by container.settingsRepository.settingsFlow.collectAsStateWithLifecycle(
        initialValue = AppSettings()
    )
    val showTodayTab = appSettings.dashboardVisibility.showTodayTab
    val showWeightTab = appSettings.dashboardVisibility.showWeightTab

    var weightTabVisitId by remember { mutableIntStateOf(0) }
    var calendarTabVisitId by remember { mutableIntStateOf(0) }

    val updateDialogState by container.updateManager.dialogState.collectAsStateWithLifecycle()

    val isSubFlow = backStack.dropLast(1).any {
        it is MealEditorRoute ||
            it is MealDetailsRoute ||
            it is ActivityEditorRoute ||
            it is ActivityDetailsRoute ||
            it is TextBatchEntryRoute ||
            it is DayTimelineRoute ||
            it is DailySummaryRoute ||
            it is WeightDetailsRoute ||
            it is BmiOverviewRoute ||
            it is CameraCaptureRoute ||
            it is PhotoReviewRoute
    }

    fun navigateTopLevel(target: NavKey) {
        if (backStack.lastOrNull() == target && !isSubFlow) return
        while (backStack.size > 1) {
            backStack.removeLastOrNull()
        }
        if (target == WeightRoute) weightTabVisitId++
        if (target == CalendarRoute) calendarTabVisitId++
        if (target != HomeRoute) {
            backStack.add(target)
        }
    }

    LaunchedEffect(showTodayTab, showWeightTab) {
        val top = backStack.lastOrNull()
        if ((top is TodayTimelineRoute && !showTodayTab) ||
            (top is WeightRoute && !showWeightTab)
        ) {
            navigateTopLevel(HomeRoute)
        }
    }

    if (container.updateManager.isSupported) {
        UpdateStatusDialog(
            state = updateDialogState,
            onDismiss = container.updateManager::dismissDialog,
            onRetryCheck = container.updateManager::checkForUpdatesManual,
            onStartUpdate = container.updateManager::startDownloadAndInstall,
            onOpenInstallSettings = {
                container.updateManager.openInstallUnknownAppsSettings(context)
            },
            onResumeFromInstallSettings = container.updateManager::onResumeFromPermissionSettings
        )
    }

    CompositionLocalProvider(LocalFirstDayOfWeek provides appSettings.firstDayOfWeek) {
    NavDisplay(
        backStack = backStack,
        onBack = { backStack.removeLastOrNull() },
        entryProvider = entryProvider {
            entry<HomeRoute> {
                TopLevelTabScaffold(
                    selectedRoute = HomeRoute,
                    showTodayTab = showTodayTab,
                    showWeightTab = showWeightTab,
                    onSelect = ::navigateTopLevel
                ) {
                    val vm: TodayViewModel = viewModel(
                        factory = TodayViewModel.Factory(
                            settingsRepository = container.settingsRepository,
                            mealRepository = container.mealRepository,
                            activityRepository = container.activityRepository,
                            weighInRepository = container.weighInRepository,
                            automaticTargetsManager = container.automaticTargetsManager,
                            dailySummaryRepository = container.dailySummaryRepository
                        )
                    )
                    TodayScreen(
                        viewModel = vm,
                        onTakePhotoClick = { dateIso ->
                            backStack.add(CameraCaptureRoute(targetDateIso = dateIso))
                        },
                        onPickGalleryResult = { dateIso, uri ->
                            backStack.add(
                                PhotoReviewRoute(
                                    targetDateIso = dateIso,
                                    pendingPhotoUri = uri.toString()
                                )
                            )
                        },
                        onLogWithoutPhotoClick = { dateIso ->
                            backStack.add(TextBatchEntryRoute(targetDateIso = dateIso))
                        },
                        onLogActivityClick = { dateIso ->
                            backStack.add(ActivityEditorRoute(targetDateIso = dateIso))
                        },
                        onMealClick = { dateIso, mealId ->
                            backStack.add(
                                MealDetailsRoute(
                                    mealId = mealId,
                                    targetDateIso = dateIso
                                )
                            )
                        },
                        onActivityClick = { dateIso, activityId ->
                            backStack.add(
                                ActivityDetailsRoute(
                                    activityId = activityId,
                                    targetDateIso = dateIso
                                )
                            )
                        },
                        onOpenWeightTab = {
                            if (showWeightTab) {
                                navigateTopLevel(WeightRoute)
                            } else {
                                weightTabVisitId++
                                backStack.add(WeightDetailsRoute)
                            }
                        },
                        onOpenSettings = {
                            backStack.add(UserSettingsRoute)
                        },
                        onOpenAiSettings = {
                            backStack.add(AiSettingsRoute)
                        },
                        onOpenSchedulesSettings = {
                            backStack.add(SchedulesSettingsRoute)
                        },
                        onOpenDailySummary = { dateIso, autoGenerate ->
                            backStack.add(DailySummaryRoute(dateIso = dateIso, autoGenerate = autoGenerate))
                        }
                    )
                }
            }

            entry<TodayTimelineRoute> {
                TopLevelTabScaffold(
                    selectedRoute = TodayTimelineRoute,
                    showTodayTab = showTodayTab,
                    showWeightTab = showWeightTab,
                    onSelect = ::navigateTopLevel
                ) {
                    val todayIso = LocalDate.now().toString()
                    val instanceKey = rememberSaveable { UUID.randomUUID().toString() }
                    val vm: DayTimelineViewModel = viewModel(
                        key = "day_timeline_${todayIso}_$instanceKey",
                        factory = DayTimelineViewModel.Factory(
                            dateIso = todayIso,
                            mealRepository = container.mealRepository,
                            activityRepository = container.activityRepository,
                            weighInRepository = container.weighInRepository,
                            settingsRepository = container.settingsRepository,
                            automaticTargetsManager = container.automaticTargetsManager,
                            dailySummaryRepository = container.dailySummaryRepository
                        )
                    )
                    DayTimelineScreen(
                        viewModel = vm,
                        onBack = null,
                        showTopSummary = false,
                        onMealClick = { mealId ->
                            backStack.add(
                                MealDetailsRoute(
                                    mealId = mealId,
                                    targetDateIso = todayIso
                                )
                            )
                        },
                        onActivityClick = { activityId ->
                            backStack.add(
                                ActivityDetailsRoute(
                                    activityId = activityId,
                                    targetDateIso = todayIso
                                )
                            )
                        },
                        onTakePhotoClick = { dateIso ->
                            backStack.add(CameraCaptureRoute(targetDateIso = dateIso))
                        },
                        onPickGalleryResult = { dateIso, uri ->
                            backStack.add(
                                PhotoReviewRoute(
                                    targetDateIso = dateIso,
                                    pendingPhotoUri = uri.toString()
                                )
                            )
                        },
                        onLogWithoutPhotoClick = { dateIso ->
                            backStack.add(TextBatchEntryRoute(targetDateIso = dateIso))
                        },
                        onLogActivityClick = { dateIso ->
                            backStack.add(ActivityEditorRoute(targetDateIso = dateIso))
                        },
                        onOpenSettings = {
                            backStack.add(UserSettingsRoute)
                        },
                        onOpenDailySummary = { dateIso, autoGenerate ->
                            backStack.add(DailySummaryRoute(dateIso = dateIso, autoGenerate = autoGenerate))
                        }
                    )
                }
            }

            entry<WeightRoute> {
                TopLevelTabScaffold(
                    selectedRoute = WeightRoute,
                    showTodayTab = showTodayTab,
                    showWeightTab = showWeightTab,
                    onSelect = ::navigateTopLevel
                ) {
                    val vm: WeightLossViewModel = viewModel(
                        factory = WeightLossViewModel.Factory(
                            weighInRepository = container.weighInRepository,
                            settingsRepository = container.settingsRepository,
                            automaticTargetsManager = container.automaticTargetsManager
                        )
                    )
                    LaunchedEffect(weightTabVisitId) {
                        if (weightTabVisitId > 0) vm.jumpToCurrentPeriod()
                    }
                    WeightLossScreen(
                        viewModel = vm,
                        onOpenBmiOverview = {
                            backStack.add(BmiOverviewRoute)
                        }
                    )
                }
            }

            entry<WeightDetailsRoute> {
                SubRouteScaffold {
                    val vm: WeightLossViewModel = viewModel(
                        factory = WeightLossViewModel.Factory(
                            weighInRepository = container.weighInRepository,
                            settingsRepository = container.settingsRepository,
                            automaticTargetsManager = container.automaticTargetsManager
                        )
                    )
                    LaunchedEffect(weightTabVisitId) {
                        if (weightTabVisitId > 0) vm.jumpToCurrentPeriod()
                    }
                    WeightLossScreen(
                        viewModel = vm,
                        onBack = { backStack.removeLastOrNull() },
                        onOpenBmiOverview = {
                            backStack.add(BmiOverviewRoute)
                        }
                    )
                }
            }

            entry<BmiOverviewRoute> {
                SubRouteScaffold {
                    val scope = rememberCoroutineScope()
                    val latestWeighIn by container.weighInRepository
                        .observeLatestWeighInOverall()
                        .collectAsStateWithLifecycle(initialValue = null)
                    var bmiStatusMessage by remember { mutableStateOf<String?>(null) }
                    var bmiStatusMessageId by remember { mutableLongStateOf(0L) }
                    BmiOverviewScreen(
                        weightKg = latestWeighIn?.weightKg,
                        heightCm = appSettings.userProfile.heightCm,
                        settings = appSettings,
                        statusMessage = bmiStatusMessage,
                        statusMessageId = bmiStatusMessageId,
                        onDismissStatusMessage = { bmiStatusMessage = null },
                        onBack = { backStack.removeLastOrNull() },
                        onSaveWeighIn = { weightKg, date, minutesOfDay, updatedProfile ->
                            scope.launch {
                                val entity = WeighInEntity(
                                    id = UUID.randomUUID().toString(),
                                    dateIso = date.toString(),
                                    timestampEpochMs = System.currentTimeMillis(),
                                    minutesOfDay = ((minutesOfDay % 1440) + 1440) % 1440,
                                    weightKg = weightKg
                                )
                                container.weighInRepository.saveWeighIn(entity)
                                container.settingsRepository.updateUserProfile(updatedProfile)
                                val ctx = container.settingsRepository.currentLocalizedContext()
                                val msg = when (val res = container.automaticTargetsManager.recalculateIfEnabled()) {
                                    com.omadometer.app.data.repository.AutoTargetsResult.Disabled ->
                                        ctx.getString(R.string.weighin_saved)
                                    is com.omadometer.app.data.repository.AutoTargetsResult.MissingProfile ->
                                        ctx.getString(
                                            R.string.weighin_saved_missing_profile,
                                            res.missingFields.joinToString(", ")
                                        )
                                    is com.omadometer.app.data.repository.AutoTargetsResult.Updated ->
                                        ctx.getString(R.string.weighin_saved_targets_updated)
                                    is com.omadometer.app.data.repository.AutoTargetsResult.Failed ->
                                        ctx.getString(R.string.weighin_saved_with_note, res.message)
                                }
                                bmiStatusMessageId += 1L
                                bmiStatusMessage = msg
                            }
                        }
                    )
                }
            }

            entry<CalendarRoute> {
                TopLevelTabScaffold(
                    selectedRoute = CalendarRoute,
                    showTodayTab = showTodayTab,
                    showWeightTab = showWeightTab,
                    onSelect = ::navigateTopLevel
                ) {
                    val vm: CalendarViewModel = viewModel(
                        factory = CalendarViewModel.Factory(
                            mealRepository = container.mealRepository,
                            activityRepository = container.activityRepository,
                            settingsRepository = container.settingsRepository
                        )
                    )
                    LaunchedEffect(calendarTabVisitId) {
                        if (calendarTabVisitId > 0) vm.jumpToCurrentPeriod()
                    }
                    CalendarScreen(
                        viewModel = vm,
                        onDateClick = { dateIso ->
                            backStack.add(DayTimelineRoute(dateIso = dateIso))
                        }
                    )
                }
            }

            entry<DayTimelineRoute> { route ->
                SubRouteScaffold {
                    val instanceKey = rememberSaveable { UUID.randomUUID().toString() }
                    val vm: DayTimelineViewModel = viewModel(
                        key = "day_timeline_${route.dateIso}_$instanceKey",
                        factory = DayTimelineViewModel.Factory(
                            dateIso = route.dateIso,
                            mealRepository = container.mealRepository,
                            activityRepository = container.activityRepository,
                            weighInRepository = container.weighInRepository,
                            settingsRepository = container.settingsRepository,
                            automaticTargetsManager = container.automaticTargetsManager,
                            dailySummaryRepository = container.dailySummaryRepository
                        )
                    )
                    DayTimelineScreen(
                        viewModel = vm,
                        onBack = { backStack.removeLastOrNull() },
                        onMealClick = { mealId ->
                            backStack.add(
                                MealDetailsRoute(
                                    mealId = mealId,
                                    targetDateIso = route.dateIso
                                )
                            )
                        },
                        onActivityClick = { activityId ->
                            backStack.add(
                                ActivityDetailsRoute(
                                    activityId = activityId,
                                    targetDateIso = route.dateIso
                                )
                            )
                        },
                        onTakePhotoClick = { dateIso ->
                            backStack.add(CameraCaptureRoute(targetDateIso = dateIso))
                        },
                        onPickGalleryResult = { dateIso, uri ->
                            backStack.add(
                                PhotoReviewRoute(
                                    targetDateIso = dateIso,
                                    pendingPhotoUri = uri.toString()
                                )
                            )
                        },
                        onLogWithoutPhotoClick = { dateIso ->
                            backStack.add(TextBatchEntryRoute(targetDateIso = dateIso))
                        },
                        onLogActivityClick = { dateIso ->
                            backStack.add(ActivityEditorRoute(targetDateIso = dateIso))
                        },
                        onOpenSettings = {
                            backStack.add(UserSettingsRoute)
                        },
                        onOpenDailySummary = { dateIso, autoGenerate ->
                            backStack.add(DailySummaryRoute(dateIso = dateIso, autoGenerate = autoGenerate))
                        }
                    )
                }
            }

            entry<DailySummaryRoute> { route ->
                SubRouteScaffold {
                    val instanceKey = rememberSaveable { UUID.randomUUID().toString() }
                    val vm: DailySummaryViewModel = viewModel(
                        key = "daily_summary_${route.dateIso}_$instanceKey",
                        factory = DailySummaryViewModel.Factory(
                            dateIso = route.dateIso,
                            dailySummaryRepository = container.dailySummaryRepository,
                            settingsRepository = container.settingsRepository,
                            mealRepository = container.mealRepository,
                            activityRepository = container.activityRepository,
                            weighInRepository = container.weighInRepository
                        )
                    )
                    DailySummaryScreen(
                        viewModel = vm,
                        autoGenerate = route.autoGenerate,
                        onBack = { backStack.removeLastOrNull() },
                        onOpenAiSettings = { backStack.add(AiSettingsRoute) }
                    )
                }
            }

            entry<MealDetailsRoute> { route ->
                SubRouteScaffold {
                    val vm: MealDetailsViewModel = viewModel(
                        key = "meal_details_${route.mealId}",
                        factory = MealDetailsViewModel.Factory(
                            mealId = route.mealId,
                            mealRepository = container.mealRepository,
                            settingsRepository = container.settingsRepository
                        )
                    )
                    MealDetailsScreen(
                        viewModel = vm,
                        onBack = { backStack.removeLastOrNull() },
                        onEditMeal = { mealId, dateIso ->
                            backStack.add(
                                MealEditorRoute(
                                    mode = EditorLaunchMode.EDIT_EXISTING,
                                    targetDateIso = dateIso,
                                    mealId = mealId
                                )
                            )
                        }
                    )
                }
            }

            entry<ActivityDetailsRoute> { route ->
                SubRouteScaffold {
                    val vm: ActivityDetailsViewModel = viewModel(
                        key = "activity_details_${route.activityId}",
                        factory = ActivityDetailsViewModel.Factory(
                            activityId = route.activityId,
                            activityRepository = container.activityRepository,
                            settingsRepository = container.settingsRepository
                        )
                    )
                    ActivityDetailsScreen(
                        viewModel = vm,
                        onBack = { backStack.removeLastOrNull() },
                        onEditActivity = { activityId, dateIso ->
                            backStack.add(
                                ActivityEditorRoute(
                                    targetDateIso = dateIso,
                                    activityId = activityId
                                )
                            )
                        }
                    )
                }
            }

            entry<ActivityEditorRoute> { route ->
                SubRouteScaffold {
                    val instanceKey = rememberSaveable { UUID.randomUUID().toString() }
                    val vm: ActivityEditorViewModel = viewModel(
                        key = "activity_editor_$instanceKey",
                        factory = ActivityEditorViewModel.Factory(
                            targetDateIso = route.targetDateIso,
                            activityId = route.activityId,
                            activityRepository = container.activityRepository,
                            settingsRepository = container.settingsRepository
                        )
                    )
                    ActivityEditorScreen(
                        viewModel = vm,
                        onBack = { backStack.removeLastOrNull() }
                    )
                }
            }

            entry<CameraCaptureRoute> { route ->
                SubRouteScaffold {
                    CameraCaptureScreen(
                        onBack = { backStack.removeLastOrNull() },
                        onPhotoCaptured = { uri ->
                            backStack.removeLastOrNull()
                            backStack.add(
                                PhotoReviewRoute(
                                    targetDateIso = route.targetDateIso,
                                    pendingPhotoUri = uri.toString()
                                )
                            )
                        },
                        onPickGalleryResult = { uri ->
                            backStack.removeLastOrNull()
                            backStack.add(
                                PhotoReviewRoute(
                                    targetDateIso = route.targetDateIso,
                                    pendingPhotoUri = uri.toString()
                                )
                            )
                        }
                    )
                }
            }

            entry<PhotoReviewRoute> { route ->
                SubRouteScaffold {
                    PhotoReviewScreen(
                        photoUri = route.pendingPhotoUri,
                        onBack = { backStack.removeLastOrNull() },
                        onAnalyzeClick = { note ->
                            backStack.removeLastOrNull()
                            backStack.add(
                                MealEditorRoute(
                                    mode = EditorLaunchMode.PHOTO_SCAN,
                                    targetDateIso = route.targetDateIso,
                                    pendingPhotoUri = route.pendingPhotoUri,
                                    photoNote = note.trim().ifEmpty { null }
                                )
                            )
                        }
                    )
                }
            }

            entry<TextBatchEntryRoute> { route ->
                SubRouteScaffold {
                    val textEntryContext = LocalContext.current
                    val settings by container.settingsRepository.settingsFlow
                        .collectAsStateWithLifecycle(initialValue = AppSettings())
                    val formattedDate = DateTimeFormatters.formatDate(
                        route.targetDateIso,
                        settings.dateFormat,
                        textEntryContext
                    )
                    TextBatchEntryScreen(
                        targetDateLabel = formattedDate,
                        hasActiveApiKey = settings.hasActiveAiCredential,
                        onBack = { backStack.removeLastOrNull() },
                        onOpenSettings = { backStack.add(AiSettingsRoute) },
                        onProceed = { newFoodsText, preSelectedSavedNames ->
                            backStack.removeLastOrNull()
                            backStack.add(
                                MealEditorRoute(
                                    mode = EditorLaunchMode.TEXT_BATCH,
                                    targetDateIso = route.targetDateIso,
                                    initialFoodsText = newFoodsText.ifBlank { null },
                                    preSelectedSavedFoodNames = preSelectedSavedNames
                                )
                            )
                        }
                    )
                }
            }

            entry<MealEditorRoute> { route ->
                SubRouteScaffold {
                    val instanceKey = rememberSaveable { UUID.randomUUID().toString() }
                    val vm: MealEditorViewModel = viewModel(
                        key = "meal_editor_$instanceKey",
                        factory = MealEditorViewModel.Factory(
                            route = route,
                            mealRepository = container.mealRepository,
                            foodConversionRepository = container.foodConversionRepository,
                            foodTranslationRepository = container.foodTranslationRepository,
                            settingsRepository = container.settingsRepository,
                            foodAiClient = container.foodAiClient,
                            imageStorageHelper = container.imageStorageHelper
                        )
                    )
                    MealEditorScreen(
                        viewModel = vm,
                        onBack = { backStack.removeLastOrNull() },
                        onOpenSettings = { backStack.add(AiSettingsRoute) }
                    )
                }
            }

            entry<SettingsRoute> {
                val startedInSubFlow = rememberSaveable { isSubFlow }
                val vm: SettingsViewModel = viewModel(
                    factory = SettingsViewModel.Factory(
                        settingsRepository = container.settingsRepository,
                        mealRepository = container.mealRepository,
                        foodConversionRepository = container.foodConversionRepository,
                        foodTranslationRepository = container.foodTranslationRepository,
                        weighInRepository = container.weighInRepository,
                        foodAiClient = container.foodAiClient,
                        automaticTargetsManager = container.automaticTargetsManager,
                        reminderScheduler = container.reminderScheduler
                    )
                )
                val renderSettings: @Composable () -> Unit = {
                    SettingsScreen(
                        viewModel = vm,
                        onOpenAiSettings = { backStack.add(AiSettingsRoute) },
                        onOpenUserSettings = { backStack.add(UserSettingsRoute) },
                        onOpenSchedulesSettings = { backStack.add(SchedulesSettingsRoute) },
                        onOpenAppearanceSettings = { backStack.add(AppearanceSettingsRoute) },
                        onOpenSavedChart = { backStack.add(SavedChartRoute) },
                        onOpenBackupSettings = { backStack.add(BackupSettingsRoute) },
                        onOpenHelp = { backStack.add(HelpRoute) },
                        onBack = if (startedInSubFlow) {
                            {
                                if (backStack.lastOrNull() is SettingsRoute) {
                                    backStack.removeLastOrNull()
                                }
                            }
                        } else {
                            null
                        }
                    )
                }
                if (startedInSubFlow) {
                    SubRouteScaffold { renderSettings() }
                } else {
                    TopLevelTabScaffold(
                        selectedRoute = SettingsRoute,
                        showTodayTab = showTodayTab,
                        showWeightTab = showWeightTab,
                        onSelect = ::navigateTopLevel
                    ) { renderSettings() }
                }
            }

            entry<AiSettingsRoute> {
                SubRouteScaffold {
                    val vm: SettingsViewModel = viewModel(
                        factory = SettingsViewModel.Factory(
                            settingsRepository = container.settingsRepository,
                            mealRepository = container.mealRepository,
                            foodConversionRepository = container.foodConversionRepository,
                            foodTranslationRepository = container.foodTranslationRepository,
                            weighInRepository = container.weighInRepository,
                            foodAiClient = container.foodAiClient,
                            automaticTargetsManager = container.automaticTargetsManager,
                            reminderScheduler = container.reminderScheduler
                        )
                    )
                    AiSettingsScreen(
                        viewModel = vm,
                        onBack = { backStack.removeLastOrNull() }
                    )
                }
            }

            entry<UserSettingsRoute> {
                SubRouteScaffold {
                    val vm: SettingsViewModel = viewModel(
                        factory = SettingsViewModel.Factory(
                            settingsRepository = container.settingsRepository,
                            mealRepository = container.mealRepository,
                            foodConversionRepository = container.foodConversionRepository,
                            foodTranslationRepository = container.foodTranslationRepository,
                            weighInRepository = container.weighInRepository,
                            foodAiClient = container.foodAiClient,
                            automaticTargetsManager = container.automaticTargetsManager,
                            reminderScheduler = container.reminderScheduler
                        )
                    )
                    UserSettingsScreen(
                        viewModel = vm,
                        onBack = { backStack.removeLastOrNull() }
                    )
                }
            }

            entry<SchedulesSettingsRoute> {
                SubRouteScaffold {
                    val vm: SettingsViewModel = viewModel(
                        factory = SettingsViewModel.Factory(
                            settingsRepository = container.settingsRepository,
                            mealRepository = container.mealRepository,
                            foodConversionRepository = container.foodConversionRepository,
                            foodTranslationRepository = container.foodTranslationRepository,
                            weighInRepository = container.weighInRepository,
                            foodAiClient = container.foodAiClient,
                            automaticTargetsManager = container.automaticTargetsManager,
                            reminderScheduler = container.reminderScheduler
                        )
                    )
                    SchedulesSettingsScreen(
                        viewModel = vm,
                        onBack = { backStack.removeLastOrNull() }
                    )
                }
            }

            entry<AppearanceSettingsRoute> {
                SubRouteScaffold {
                    val vm: SettingsViewModel = viewModel(
                        factory = SettingsViewModel.Factory(
                            settingsRepository = container.settingsRepository,
                            mealRepository = container.mealRepository,
                            foodConversionRepository = container.foodConversionRepository,
                            foodTranslationRepository = container.foodTranslationRepository,
                            weighInRepository = container.weighInRepository,
                            foodAiClient = container.foodAiClient,
                            automaticTargetsManager = container.automaticTargetsManager,
                            reminderScheduler = container.reminderScheduler
                        )
                    )
                    AppearanceSettingsScreen(
                        viewModel = vm,
                        onBack = { backStack.removeLastOrNull() }
                    )
                }
            }

            entry<SavedChartRoute> {
                SubRouteScaffold {
                    val vm: SettingsViewModel = viewModel(
                        factory = SettingsViewModel.Factory(
                            settingsRepository = container.settingsRepository,
                            mealRepository = container.mealRepository,
                            foodConversionRepository = container.foodConversionRepository,
                            foodTranslationRepository = container.foodTranslationRepository,
                            weighInRepository = container.weighInRepository,
                            foodAiClient = container.foodAiClient,
                            automaticTargetsManager = container.automaticTargetsManager,
                            reminderScheduler = container.reminderScheduler
                        )
                    )
                    SavedChartScreen(
                        viewModel = vm,
                        onBack = { backStack.removeLastOrNull() },
                        onOpenAiSettings = { backStack.add(AiSettingsRoute) }
                    )
                }
            }

            entry<HelpRoute> {
                SubRouteScaffold {
                    HelpScreen(
                        onBack = { backStack.removeLastOrNull() }
                    )
                }
            }

            entry<BackupSettingsRoute> {
                SubRouteScaffold {
                    BackupSettingsScreen(
                        onBack = { backStack.removeLastOrNull() },
                        onApplyStagedRestore = onApplyStagedRestore
                    )
                }
            }
        }
    )
    }
}

@Composable
private fun TopLevelTabScaffold(
    selectedRoute: NavKey,
    showTodayTab: Boolean,
    showWeightTab: Boolean,
    onSelect: (NavKey) -> Unit,
    content: @Composable () -> Unit
) {
    Scaffold(
        bottomBar = {
            OmadBottomBar(
                selectedRoute = selectedRoute,
                showTodayTab = showTodayTab,
                showWeightTab = showWeightTab,
                onSelect = onSelect
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding)
        ) {
            content()
        }
    }
}

@Composable
private fun SubRouteScaffold(
    content: @Composable () -> Unit
) {
    Scaffold { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding)
        ) {
            content()
        }
    }
}

@Composable
private fun OmadBottomBar(
    selectedRoute: NavKey,
    showTodayTab: Boolean,
    showWeightTab: Boolean,
    onSelect: (NavKey) -> Unit
) {
    val homeLabel = stringResource(R.string.nav_home)
    val todayLabel = stringResource(R.string.nav_today)
    val weightLabel = stringResource(R.string.nav_weight)
    val calendarLabel = stringResource(R.string.nav_calendar)
    val settingsLabel = stringResource(R.string.nav_settings)
    NavigationBar {
        NavigationBarItem(
            selected = selectedRoute is HomeRoute,
            onClick = { onSelect(HomeRoute) },
            icon = { Icon(Icons.Default.Home, contentDescription = homeLabel) },
            label = { Text(homeLabel, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) }
        )
        if (showTodayTab) {
            NavigationBarItem(
                selected = selectedRoute is TodayTimelineRoute,
                onClick = { onSelect(TodayTimelineRoute) },
                icon = { Icon(Icons.Default.Schedule, contentDescription = todayLabel) },
                label = { Text(todayLabel, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) }
            )
        }
        if (showWeightTab) {
            NavigationBarItem(
                selected = selectedRoute is WeightRoute,
                onClick = { onSelect(WeightRoute) },
                icon = { Icon(Icons.Default.MonitorWeight, contentDescription = weightLabel) },
                label = { Text(weightLabel, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) }
            )
        }
        NavigationBarItem(
            selected = selectedRoute is CalendarRoute,
            onClick = { onSelect(CalendarRoute) },
            icon = { Icon(Icons.Default.CalendarMonth, contentDescription = calendarLabel) },
            label = { Text(calendarLabel, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) }
        )
        NavigationBarItem(
            selected = selectedRoute is SettingsRoute,
            onClick = { onSelect(SettingsRoute) },
            icon = { Icon(Icons.Default.Settings, contentDescription = settingsLabel) },
            label = { Text(settingsLabel, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) }
        )
    }
}
