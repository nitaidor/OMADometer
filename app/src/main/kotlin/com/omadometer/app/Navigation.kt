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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.ui.NavDisplay
import com.omadometer.app.data.preferences.AppSettings
import com.omadometer.app.ui.activity.ActivityDetailsScreen
import com.omadometer.app.ui.activity.ActivityDetailsViewModel
import com.omadometer.app.ui.activity.ActivityEditorScreen
import com.omadometer.app.ui.activity.ActivityEditorViewModel
import com.omadometer.app.ui.calendar.CalendarScreen
import com.omadometer.app.ui.calendar.CalendarViewModel
import com.omadometer.app.ui.calendar.DayTimelineScreen
import com.omadometer.app.ui.calendar.DayTimelineViewModel
import com.omadometer.app.ui.meal.CameraCaptureScreen
import com.omadometer.app.ui.meal.MealDetailsScreen
import com.omadometer.app.ui.meal.MealDetailsViewModel
import com.omadometer.app.ui.meal.MealEditorScreen
import com.omadometer.app.ui.meal.MealEditorViewModel
import com.omadometer.app.ui.meal.PhotoReviewScreen
import com.omadometer.app.ui.meal.TextBatchEntryScreen
import com.omadometer.app.ui.settings.HelpScreen
import com.omadometer.app.ui.settings.SavedChartScreen
import com.omadometer.app.ui.settings.SettingsScreen
import com.omadometer.app.ui.settings.SettingsViewModel
import com.omadometer.app.ui.settings.UpdateStatusDialog
import com.omadometer.app.ui.today.TodayScreen
import com.omadometer.app.ui.today.TodayViewModel
import com.omadometer.app.ui.weight.WeightLossScreen
import com.omadometer.app.ui.weight.WeightLossViewModel
import com.omadometer.app.util.DateTimeFormatters
import java.time.LocalDate
import java.util.UUID

@Composable
fun MainNavigation() {
    val context = LocalContext.current
    val app = context.applicationContext as OmadApplication
    val container = app.container
    val backStack = rememberNavBackStack(HomeRoute)
    val currentKey = backStack.lastOrNull()

    val updateDialogState by container.updateManager.dialogState.collectAsStateWithLifecycle()

    val isSubFlow = backStack.dropLast(1).any {
        it is MealEditorRoute ||
            it is MealDetailsRoute ||
            it is ActivityEditorRoute ||
            it is ActivityDetailsRoute ||
            it is TextBatchEntryRoute ||
            it is DayTimelineRoute ||
            it is CameraCaptureRoute ||
            it is PhotoReviewRoute
    }
    val showBottomBar = !isSubFlow && (
        currentKey is HomeRoute ||
            currentKey is TodayTimelineRoute ||
            currentKey is WeightRoute ||
            currentKey is CalendarRoute ||
            currentKey is SettingsRoute
        )

    fun navigateTopLevel(target: NavKey) {
        if (backStack.lastOrNull() == target && !isSubFlow) return
        while (backStack.size > 1) {
            backStack.removeLastOrNull()
        }
        if (target != HomeRoute) {
            backStack.add(target)
        }
    }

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

    Scaffold(
        bottomBar = {
            if (showBottomBar) {
                NavigationBar {
                    NavigationBarItem(
                        selected = currentKey is HomeRoute,
                        onClick = { navigateTopLevel(HomeRoute) },
                        icon = { Icon(Icons.Default.Home, contentDescription = "Home") },
                        label = { Text("Home", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) }
                    )
                    NavigationBarItem(
                        selected = currentKey is TodayTimelineRoute,
                        onClick = { navigateTopLevel(TodayTimelineRoute) },
                        icon = { Icon(Icons.Default.Schedule, contentDescription = "Today") },
                        label = { Text("Today", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) }
                    )
                    NavigationBarItem(
                        selected = currentKey is WeightRoute,
                        onClick = { navigateTopLevel(WeightRoute) },
                        icon = { Icon(Icons.Default.MonitorWeight, contentDescription = "Weight") },
                        label = { Text("Weight", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) }
                    )
                    NavigationBarItem(
                        selected = currentKey is CalendarRoute,
                        onClick = { navigateTopLevel(CalendarRoute) },
                        icon = { Icon(Icons.Default.CalendarMonth, contentDescription = "Calendar") },
                        label = { Text("Calendar", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) }
                    )
                    NavigationBarItem(
                        selected = currentKey is SettingsRoute,
                        onClick = { navigateTopLevel(SettingsRoute) },
                        icon = { Icon(Icons.Default.Settings, contentDescription = "Settings") },
                        label = { Text("Settings", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) }
                    )
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding)
        ) {
            NavDisplay(
                backStack = backStack,
                onBack = { backStack.removeLastOrNull() },
                entryProvider = entryProvider {
                    entry<HomeRoute> {
                        val vm: TodayViewModel = viewModel(
                            factory = TodayViewModel.Factory(
                                settingsRepository = container.settingsRepository,
                                mealRepository = container.mealRepository,
                                activityRepository = container.activityRepository,
                                weighInRepository = container.weighInRepository,
                                automaticTargetsManager = container.automaticTargetsManager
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
                                navigateTopLevel(WeightRoute)
                            },
                            onOpenSettings = {
                                navigateTopLevel(SettingsRoute)
                            }
                        )
                    }

                    entry<TodayTimelineRoute> {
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
                                automaticTargetsManager = container.automaticTargetsManager
                            )
                        )
                        DayTimelineScreen(
                            viewModel = vm,
                            onBack = { navigateTopLevel(HomeRoute) },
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
                                navigateTopLevel(SettingsRoute)
                            }
                        )
                    }

                    entry<WeightRoute> {
                        val vm: WeightLossViewModel = viewModel(
                            factory = WeightLossViewModel.Factory(
                                mealRepository = container.mealRepository,
                                activityRepository = container.activityRepository,
                                weighInRepository = container.weighInRepository,
                                settingsRepository = container.settingsRepository,
                                automaticTargetsManager = container.automaticTargetsManager
                            )
                        )
                        WeightLossScreen(
                            viewModel = vm,
                            onOpenSettings = {
                                navigateTopLevel(SettingsRoute)
                            }
                        )
                    }

                    entry<CalendarRoute> {
                        val vm: CalendarViewModel = viewModel(
                            factory = CalendarViewModel.Factory(
                                mealRepository = container.mealRepository,
                                activityRepository = container.activityRepository,
                                settingsRepository = container.settingsRepository
                            )
                        )
                        CalendarScreen(
                            viewModel = vm,
                            onDateClick = { dateIso ->
                                backStack.add(DayTimelineRoute(dateIso = dateIso))
                            }
                        )
                    }

                    entry<DayTimelineRoute> { route ->
                        val instanceKey = rememberSaveable { UUID.randomUUID().toString() }
                        val vm: DayTimelineViewModel = viewModel(
                            key = "day_timeline_${route.dateIso}_$instanceKey",
                            factory = DayTimelineViewModel.Factory(
                                dateIso = route.dateIso,
                                mealRepository = container.mealRepository,
                                activityRepository = container.activityRepository,
                                weighInRepository = container.weighInRepository,
                                settingsRepository = container.settingsRepository,
                                automaticTargetsManager = container.automaticTargetsManager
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
                                backStack.add(SettingsRoute)
                            }
                        )
                    }

                    entry<MealDetailsRoute> { route ->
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

                    entry<ActivityDetailsRoute> { route ->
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

                    entry<ActivityEditorRoute> { route ->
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

                    entry<CameraCaptureRoute> { route ->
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

                    entry<PhotoReviewRoute> { route ->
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

                    entry<TextBatchEntryRoute> { route ->
                        val settings by container.settingsRepository.settingsFlow
                            .collectAsStateWithLifecycle(initialValue = AppSettings())
                        val formattedDate = DateTimeFormatters.formatDate(
                            route.targetDateIso,
                            settings.dateFormat
                        )
                        TextBatchEntryScreen(
                            targetDateLabel = formattedDate,
                            hasActiveApiKey = settings.hasActiveAiCredential,
                            onBack = { backStack.removeLastOrNull() },
                            onOpenSettings = { backStack.add(SettingsRoute) },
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

                    entry<MealEditorRoute> { route ->
                        val instanceKey = rememberSaveable { UUID.randomUUID().toString() }
                        val vm: MealEditorViewModel = viewModel(
                            key = "meal_editor_$instanceKey",
                            factory = MealEditorViewModel.Factory(
                                route = route,
                                mealRepository = container.mealRepository,
                                foodConversionRepository = container.foodConversionRepository,
                                settingsRepository = container.settingsRepository,
                                foodAiClient = container.foodAiClient,
                                imageStorageHelper = container.imageStorageHelper
                            )
                        )
                        MealEditorScreen(
                            viewModel = vm,
                            onBack = { backStack.removeLastOrNull() },
                            onOpenSettings = { backStack.add(SettingsRoute) }
                        )
                    }

                    entry<SettingsRoute> {
                        val startedInSubFlow = rememberSaveable { isSubFlow }
                        val vm: SettingsViewModel = viewModel(
                            factory = SettingsViewModel.Factory(
                                settingsRepository = container.settingsRepository,
                                mealRepository = container.mealRepository,
                                foodConversionRepository = container.foodConversionRepository,
                                weighInRepository = container.weighInRepository,
                                foodAiClient = container.foodAiClient,
                                automaticTargetsManager = container.automaticTargetsManager,
                                reminderScheduler = container.reminderScheduler
                            )
                        )
                        SettingsScreen(
                            viewModel = vm,
                            onOpenSavedChart = { backStack.add(SavedChartRoute) },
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

                    entry<SavedChartRoute> {
                        val vm: SettingsViewModel = viewModel(
                            factory = SettingsViewModel.Factory(
                                settingsRepository = container.settingsRepository,
                                mealRepository = container.mealRepository,
                                foodConversionRepository = container.foodConversionRepository,
                                weighInRepository = container.weighInRepository,
                                foodAiClient = container.foodAiClient,
                                automaticTargetsManager = container.automaticTargetsManager,
                                reminderScheduler = container.reminderScheduler
                            )
                        )
                        SavedChartScreen(
                            viewModel = vm,
                            onBack = { backStack.removeLastOrNull() }
                        )
                    }

                    entry<HelpRoute> {
                        HelpScreen(
                            onBack = { backStack.removeLastOrNull() }
                        )
                    }
                }
            )
        }
    }
}