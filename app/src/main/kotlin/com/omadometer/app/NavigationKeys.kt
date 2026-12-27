package com.omadometer.app

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

@Serializable
enum class EditorLaunchMode {
    PHOTO_SCAN,
    TEXT_BATCH,
    EDIT_EXISTING
}

@Serializable
data object HomeRoute : NavKey

@Serializable
data object TodayTimelineRoute : NavKey

@Serializable
data object WeightRoute : NavKey

@Serializable
data object WeightDetailsRoute : NavKey

@Serializable
data object BmiOverviewRoute : NavKey

@Serializable
data object CalendarRoute : NavKey

@Serializable
data object SettingsRoute : NavKey

@Serializable
data class DayTimelineRoute(val dateIso: String) : NavKey

@Serializable
data class CameraCaptureRoute(val targetDateIso: String) : NavKey

@Serializable
data class PhotoReviewRoute(
    val targetDateIso: String,
    val pendingPhotoUri: String
) : NavKey

@Serializable
data class TextBatchEntryRoute(val targetDateIso: String) : NavKey

@Serializable
data class MealDetailsRoute(
    val mealId: String,
    val targetDateIso: String
) : NavKey

@Serializable
data class MealEditorRoute(
    val mode: EditorLaunchMode,
    val targetDateIso: String,
    val mealId: String? = null,
    val pendingPhotoUri: String? = null,
    val photoNote: String? = null,
    val initialFoodsText: String? = null,
    val preSelectedSavedFoodNames: List<String> = emptyList()
) : NavKey

@Serializable
data class ActivityDetailsRoute(
    val activityId: String,
    val targetDateIso: String
) : NavKey

@Serializable
data class ActivityEditorRoute(
    val targetDateIso: String,
    val activityId: String? = null
) : NavKey

@Serializable
data object AiSettingsRoute : NavKey

@Serializable
data object UserSettingsRoute : NavKey

@Serializable
data object SchedulesSettingsRoute : NavKey

@Serializable
data object AppearanceSettingsRoute : NavKey

@Serializable
data object SavedChartRoute : NavKey

@Serializable
data object BackupSettingsRoute : NavKey

@Serializable
data object HelpRoute : NavKey

@Serializable
data class DailySummaryRoute(
    val dateIso: String,
    val autoGenerate: Boolean = false
) : NavKey