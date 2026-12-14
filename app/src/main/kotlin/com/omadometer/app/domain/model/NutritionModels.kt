package com.omadometer.app.domain.model

enum class PortionViewMode {
    FRIENDLY,
    DETAILED
}

enum class ThemePreference {
    MATCH_SYSTEM,
    LIGHT,
    DARK
}

enum class MeasurementUnitPreference {
    MATCH_SYSTEM,
    METRIC,
    IMPERIAL
}

enum class BiologicalSex(val displayName: String) {
    MALE("Male"),
    FEMALE("Female")
}

enum class AiAccessMode {
    BYOK,
    BUILT_IN
}

enum class AiProvider(val displayName: String, val keyHint: String) {
    GEMINI("Gemini", "AIza..."),
    CLAUDE("Claude", "sk-ant-..."),
    OPENAI("ChatGPT", "sk-..."),
    BUILT_IN("Built-in AI", "");

    companion object {
        val byokProviders: List<AiProvider> = listOf(GEMINI, CLAUDE, OPENAI)
    }
}

data class BuiltInAiConfig(
    val username: String = "",
    val hasPassword: Boolean = false,
    val validationStatus: ApiKeyValidationStatus = ApiKeyValidationStatus.UNCHECKED,
    val validationMessage: String? = null,
    val dailyUsed: Int? = null,
    val dailyLimit: Int? = null
) {
    val isConfigured: Boolean
        get() = username.isNotBlank() && hasPassword
}

data class NutritionTotals(
    val calories: Double = 0.0,
    val proteinGrams: Double = 0.0,
    val carbsGrams: Double = 0.0,
    val fatGrams: Double = 0.0
) {
    operator fun plus(other: NutritionTotals): NutritionTotals = NutritionTotals(
        calories = calories + other.calories,
        proteinGrams = proteinGrams + other.proteinGrams,
        carbsGrams = carbsGrams + other.carbsGrams,
        fatGrams = fatGrams + other.fatGrams
    )

    companion object {
        val ZERO = NutritionTotals()
    }
}

data class FoodBaseline(
    val friendlyAmount: Double,
    val friendlyUnit: String,
    val detailedAmount: Double,
    val detailedUnit: String,
    val calories: Double,
    val proteinGrams: Double,
    val carbsGrams: Double,
    val fatGrams: Double
) {
    fun sanitized(): FoodBaseline = copy(
        friendlyAmount = if (friendlyAmount > 0.0 && friendlyAmount.isFinite()) friendlyAmount else 1.0,
        friendlyUnit = friendlyUnit.trim().ifEmpty { "serving" },
        detailedAmount = if (detailedAmount > 0.0 && detailedAmount.isFinite()) detailedAmount else 100.0,
        detailedUnit = detailedUnit.trim().ifEmpty { "g" },
        calories = calories.coerceAtLeast(0.0).let { if (it.isFinite()) it else 0.0 },
        proteinGrams = proteinGrams.coerceAtLeast(0.0).let { if (it.isFinite()) it else 0.0 },
        carbsGrams = carbsGrams.coerceAtLeast(0.0).let { if (it.isFinite()) it else 0.0 },
        fatGrams = fatGrams.coerceAtLeast(0.0).let { if (it.isFinite()) it else 0.0 }
    )
}

sealed interface ItemLoadState {
    data object Ready : ItemLoadState
    data object Loading : ItemLoadState
    data class Error(val message: String) : ItemLoadState
}

data class EditableFoodItem(
    val id: String,
    val name: String,
    val baseline: FoodBaseline?,
    val scaleFactor: Double?,
    val rawInputText: String,
    val loadState: ItemLoadState,
    val fromSavedChart: Boolean = false,
    val isAiScannedItem: Boolean = false
)

enum class OmadMode {
    OFF,
    SINGLE_MEAL_TIME,
    EATING_WINDOW
}

enum class TimeFormatPreference {
    MATCH_SYSTEM,
    HOUR_24,
    HOUR_12
}

enum class DateFormatPreference {
    MATCH_SYSTEM,
    DD_MM_YYYY,
    MM_DD_YYYY
}

data class NutritionTargets(
    val calories: Int? = null,
    val proteinGrams: Int? = null,
    val carbsGrams: Int? = null,
    val fatGrams: Int? = null,
    val caloriesBurned: Int? = null
)

data class DashboardVisibilityConfig(
    val showCalories: Boolean = true,
    val showProtein: Boolean = true,
    val showCarbs: Boolean = true,
    val showFat: Boolean = true,
    val showCaloriesBurned: Boolean = true,
    val showWeightGoal: Boolean = true
)

data class UserProfileConfig(
    val heightCm: Double? = null,
    val birthDateIso: String? = null,
    val sex: BiologicalSex? = null,
    val desiredWeightKg: Double? = null,
    val automaticTargetsEnabled: Boolean = false
)

data class OmadScheduleConfig(
    val mode: OmadMode = OmadMode.OFF,
    val startMinutesOfDay: Int = 17 * 60,
    val endMinutesOfDay: Int? = 19 * 60,
    val notifyBeforeMealEnabled: Boolean = false,
    val mealLeadMinutes: List<Int> = listOf(15),
    val notifyBeforeWindowStartEnabled: Boolean = false,
    val windowStartLeadMinutes: List<Int> = listOf(15),
    val notifyBeforeWindowCloseEnabled: Boolean = false,
    val windowCloseLeadMinutes: List<Int> = listOf(15),
    val notifyWeighInEnabled: Boolean = false,
    val weighInReminderMinutesOfDay: Int = 8 * 60
)

data class DayScheduleAndTargets(
    val dateIso: String,
    val mode: OmadMode,
    val startMinutesOfDay: Int,
    val endMinutesOfDay: Int?,
    val targets: NutritionTargets
)

enum class OmadPhase {
    OFF,
    FASTING,
    EATING_WINDOW_OPEN,
    MEAL_TIME_APPROACHING,
    MEAL_TIME_NOW
}

data class OmadTimerStatus(
    val phase: OmadPhase,
    val headline: String,
    val countdownText: String,
    val scheduleSubtitle: String
)

enum class ApiKeyValidationStatus {
    UNCHECKED,
    CHECKING,
    VALID,
    INVALID,
    RATE_LIMITED,
    NETWORK_ERROR
}

data class SavedApiKeyUi(
    val id: String,
    val friendlyName: String,
    val maskedPreview: String,
    val isActive: Boolean,
    val createdAtEpochMs: Long,
    val provider: AiProvider = AiProvider.GEMINI,
    val validationStatus: ApiKeyValidationStatus = ApiKeyValidationStatus.UNCHECKED,
    val validationMessage: String? = null
)