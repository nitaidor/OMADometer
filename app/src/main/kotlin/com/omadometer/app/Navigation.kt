package com.omadometer.app

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Today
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.ui.NavDisplay
import com.omadometer.app.data.preferences.AppSettings
import com.omadometer.app.ui.calendar.CalendarScreen
import com.omadometer.app.ui.calendar.CalendarViewModel
import com.omadometer.app.ui.calendar.DayTimelineScreen
import com.omadometer.app.ui.calendar.DayTimelineViewModel
import com.omadometer.app.ui.meal.CameraCaptureScreen
import com.omadometer.app.ui.meal.MealEditorScreen
import com.omadometer.app.ui.meal.MealEditorViewModel
import com.omadometer.app.ui.meal.TextBatchEntryScreen
import com.omadometer.app.ui.settings.SavedChartScreen
import com.omadometer.app.ui.settings.SettingsScreen
import com.omadometer.app.ui.settings.SettingsViewModel
import com.omadometer.app.ui.today.TodayScreen
import com.omadometer.app.ui.today.TodayViewModel
import com.omadometer.app.util.DateTimeFormatters
import java.util.UUID

@Composable
fun MainNavigation() {
    val app = LocalContext.current.applicationContext as OmadApplication
    val container = app.container
    val backStack = rememberNavBackStack(TodayRoute)
    val currentKey = backStack.lastOrNull()

    val isSubFlow = backStack.dropLast(1).any {
        it is MealEditorRoute || it is TextBatchEntryRoute || it is DayTimelineRoute
    }
    val showBottomBar = !isSubFlow && (
        currentKey is TodayRoute ||
            currentKey is CalendarRoute ||
            currentKey is SettingsRoute
        )

    fun navigateTopLevel(target: NavKey) {
        if (backStack.lastOrNull() == target && !isSubFlow) return
        while (backStack.size > 1) {
            backStack.removeLastOrNull()
        }
        if (target != TodayRoute) {
            backStack.add(target)
        }
    }

    Scaffold(
        bottomBar = {
            if (showBottomBar) {
                NavigationBar {
                    NavigationBarItem(
                        selected = currentKey is TodayRoute,
                        onClick = { navigateTopLevel(TodayRoute) },
                        icon = { Icon(Icons.Default.Today, contentDescription = "Today") },
                        label = { Text("Today") }
                    )
                    NavigationBarItem(
                        selected = currentKey is CalendarRoute,
                        onClick = { navigateTopLevel(CalendarRoute) },
                        icon = { Icon(Icons.Default.CalendarMonth, contentDescription = "Calendar") },
                        label = { Text("Calendar") }
                    )
                    NavigationBarItem(
                        selected = currentKey is SettingsRoute,
                        onClick = { navigateTopLevel(SettingsRoute) },
                        icon = { Icon(Icons.Default.Settings, contentDescription = "Settings") },
                        label = { Text("Settings") }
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
                    entry<TodayRoute> {
                        val vm: TodayViewModel = viewModel(
                            factory = TodayViewModel.Factory(
                                settingsRepository = container.settingsRepository,
                                mealRepository = container.mealRepository
                            )
                        )
                        TodayScreen(
                            viewModel = vm,
                            onTakePhotoClick = { dateIso ->
                                backStack.add(CameraCaptureRoute(targetDateIso = dateIso))
                            },
                            onPickGalleryResult = { dateIso, uri ->
                                backStack.add(
                                    MealEditorRoute(
                                        mode = EditorLaunchMode.PHOTO_SCAN,
                                        targetDateIso = dateIso,
                                        pendingPhotoUri = uri.toString()
                                    )
                                )
                            },
                            onLogWithoutPhotoClick = { dateIso ->
                                backStack.add(TextBatchEntryRoute(targetDateIso = dateIso))
                            },
                            onMealClick = { dateIso, mealId ->
                                backStack.add(
                                    MealEditorRoute(
                                        mode = EditorLaunchMode.EDIT_EXISTING,
                                        targetDateIso = dateIso,
                                        mealId = mealId
                                    )
                                )
                            },
                            onOpenDayTimeline = { dateIso ->
                                backStack.add(DayTimelineRoute(dateIso = dateIso))
                            },
                            onOpenSettings = {
                                navigateTopLevel(SettingsRoute)
                            }
                        )
                    }

                    entry<CalendarRoute> {
                        val vm: CalendarViewModel = viewModel(
                            factory = CalendarViewModel.Factory(
                                mealRepository = container.mealRepository,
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
                                settingsRepository = container.settingsRepository
                            )
                        )
                        DayTimelineScreen(
                            viewModel = vm,
                            onBack = { backStack.removeLastOrNull() },
                            onMealClick = { mealId ->
                                backStack.add(
                                    MealEditorRoute(
                                        mode = EditorLaunchMode.EDIT_EXISTING,
                                        targetDateIso = route.dateIso,
                                        mealId = mealId
                                    )
                                )
                            },
                            onTakePhotoClick = { dateIso ->
                                backStack.add(CameraCaptureRoute(targetDateIso = dateIso))
                            },
                            onPickGalleryResult = { dateIso, uri ->
                                backStack.add(
                                    MealEditorRoute(
                                        mode = EditorLaunchMode.PHOTO_SCAN,
                                        targetDateIso = dateIso,
                                        pendingPhotoUri = uri.toString()
                                    )
                                )
                            },
                            onLogWithoutPhotoClick = { dateIso ->
                                backStack.add(TextBatchEntryRoute(targetDateIso = dateIso))
                            },
                            onOpenSettings = {
                                backStack.add(SettingsRoute)
                            }
                        )
                    }

                    entry<CameraCaptureRoute> { route ->
                        CameraCaptureScreen(
                            onBack = { backStack.removeLastOrNull() },
                            onPhotoCaptured = { uri ->
                                backStack.removeLastOrNull()
                                backStack.add(
                                    MealEditorRoute(
                                        mode = EditorLaunchMode.PHOTO_SCAN,
                                        targetDateIso = route.targetDateIso,
                                        pendingPhotoUri = uri.toString()
                                    )
                                )
                            },
                            onPickGalleryResult = { uri ->
                                backStack.removeLastOrNull()
                                backStack.add(
                                    MealEditorRoute(
                                        mode = EditorLaunchMode.PHOTO_SCAN,
                                        targetDateIso = route.targetDateIso,
                                        pendingPhotoUri = uri.toString()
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
                            hasActiveApiKey = settings.apiKeys.isNotEmpty(),
                            onBack = { backStack.removeLastOrNull() },
                            onOpenSettings = { backStack.add(SettingsRoute) },
                            onAnalyzeFoods = { foodsText ->
                                backStack.removeLastOrNull()
                                backStack.add(
                                    MealEditorRoute(
                                        mode = EditorLaunchMode.TEXT_BATCH,
                                        targetDateIso = route.targetDateIso,
                                        initialFoodsText = foodsText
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
                        val vm: SettingsViewModel = viewModel(
                            factory = SettingsViewModel.Factory(
                                settingsRepository = container.settingsRepository,
                                mealRepository = container.mealRepository,
                                foodConversionRepository = container.foodConversionRepository,
                                foodAiClient = container.foodAiClient,
                                reminderScheduler = container.reminderScheduler
                            )
                        )
                        SettingsScreen(
                            viewModel = vm,
                            onOpenSavedChart = { backStack.add(SavedChartRoute) }
                        )
                    }

                    entry<SavedChartRoute> {
                        val vm: SettingsViewModel = viewModel(
                            factory = SettingsViewModel.Factory(
                                settingsRepository = container.settingsRepository,
                                mealRepository = container.mealRepository,
                                foodConversionRepository = container.foodConversionRepository,
                                foodAiClient = container.foodAiClient,
                                reminderScheduler = container.reminderScheduler
                            )
                        )
                        SavedChartScreen(
                            viewModel = vm,
                            onBack = { backStack.removeLastOrNull() }
                        )
                    }
                }
            )
        }
    }
}