package com.omadometer.app.domain.model

import com.omadometer.app.BuildConfig
import java.util.Locale
import kotlinx.serialization.Serializable

enum class AppLanguage(
    val code: String,
    val englishName: String,
    val nativeName: String,
    val isRtl: Boolean
) {
    SYSTEM("", "System Default", "System Default", false),
    EN("en", "English", "English", false),
    HE("he", "Hebrew", "עברית", true),
    AR("ar", "Arabic", "العربية", true),
    ES("es", "Spanish", "Español", false),
    PT_BR("pt-BR", "Portuguese (Brazil)", "Português (Brasil)", false),
    DE("de", "German", "Deutsch", false),
    FR("fr", "French", "Français", false),
    RU("ru", "Russian", "Русский", false),
    IT("it", "Italian", "Italiano", false),
    JA("ja", "Japanese", "日本語", false),
    KO("ko", "Korean", "한국어", false),
    ZH_CN("zh-CN", "Chinese (Simplified)", "简体中文", false);

    fun resolveEffective(systemLocale: Locale = Locale.getDefault()): AppLanguage {
        if (this != SYSTEM) return this
        val lang = systemLocale.language.lowercase(Locale.US)
        return when (lang) {
            "en" -> EN
            "he", "iw" -> HE
            "ar" -> AR
            "es" -> ES
            "pt" -> PT_BR
            "de" -> DE
            "fr" -> FR
            "ru" -> RU
            "it" -> IT
            "ja" -> JA
            "ko" -> KO
            "zh" -> ZH_CN
            else -> EN
        }
    }

    fun toJavaLocale(systemLocale: Locale = Locale.getDefault()): Locale {
        return when (val effective = resolveEffective(systemLocale)) {
            EN -> Locale.ENGLISH
            PT_BR -> Locale("pt", "BR")
            ZH_CN -> Locale("zh", "CN")
            HE -> Locale("iw")
            else -> Locale(effective.code)
        }
    }

    companion object {
        val selectableLanguages: List<AppLanguage> = entries.toList()

        fun fromCode(code: String?): AppLanguage {
            if (code.isNullOrBlank()) return SYSTEM
            val cleaned = code.trim().replace('_', '-')
            if (cleaned.equals("iw", ignoreCase = true)) return HE
            return entries.firstOrNull { it.code.equals(cleaned, ignoreCase = true) }
                ?: runCatching { valueOf(code.trim().uppercase(Locale.US)) }.getOrNull()
                ?: SYSTEM
        }
    }
}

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

enum class ActivityLevel(val wireName: String, val displayName: String) {
    SEDENTARY("SEDENTARY", "Sedentary"),
    LIGHTLY_ACTIVE("LIGHTLY_ACTIVE", "Lightly Active"),
    MODERATELY_ACTIVE("MODERATELY_ACTIVE", "Moderately Active"),
    VERY_ACTIVE("VERY_ACTIVE", "Very Active");

    companion object {
        fun fromWireName(raw: String?): ActivityLevel? {
            if (raw.isNullOrBlank()) return null
            val cleaned = raw.trim().uppercase(Locale.US)
            return entries.firstOrNull { it.wireName == cleaned || it.name == cleaned }
        }
    }
}

enum class AiAccessMode {
    BYOK,
    BUILT_IN
}

enum class AiProvider(val displayName: String, val keyHint: String) {
    GEMINI("Gemini", "AIza..."),
    CLAUDE("Claude", "sk-ant-..."),
    OPENAI("ChatGPT", "sk-..."),
    BUILT_IN("OMADometer AI", "");

    companion object {
        val byokProviders: List<AiProvider> = listOf(GEMINI, CLAUDE, OPENAI)
    }
}

data class BuiltInAiConfig(
    val username: String = "",
    val hasPassword: Boolean = false,
    val hasPlaySubscription: Boolean = false,
    val playSubscriptionPlanId: String? = null,
    val validationStatus: ApiKeyValidationStatus = ApiKeyValidationStatus.UNCHECKED,
    val validationMessage: String? = null,
    val dailyUsed: Int? = null,
    val dailyLimit: Int? = null
) {
    val isConfigured: Boolean
        get() = if (BuildConfig.IS_PLAY_DISTRIBUTION) {
            hasPlaySubscription
        } else {
            username.isNotBlank() && hasPassword
        }

    val isUsable: Boolean
        get() = isConfigured && validationStatus != ApiKeyValidationStatus.INVALID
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
    val caloriesBurned: Int? = null,
    val restingCalories: Int? = null,
    val dailyDeficitTarget: Int? = null,
    val activityProteinPct: Int? = null,
    val activityCarbsPct: Int? = null,
    val activityFatPct: Int? = null
) {
    val hasDynamicEnergyModel: Boolean
        get() = restingCalories != null && restingCalories > 0

    val isLegacyOnly: Boolean
        get() = !hasDynamicEnergyModel && calories != null
}

data class DashboardVisibilityConfig(
    val showCalories: Boolean = true,
    val showBaseline: Boolean = true,
    val showActivity: Boolean = true,
    val showDailyDeficit: Boolean = true,
    val showProtein: Boolean = true,
    val showCarbs: Boolean = true,
    val showFat: Boolean = true,
    val showWeightGoal: Boolean = true,
    val showFastingSchedule: Boolean = true,
    val showDailySummary: Boolean = true,
    val showTodayTab: Boolean = true,
    val showWeightTab: Boolean = true
)

data class UserProfileConfig(
    val heightCm: Double? = null,
    val birthDateIso: String? = null,
    val sex: BiologicalSex? = null,
    val desiredWeightKg: Double? = null,
    val activityLevel: ActivityLevel? = null,
    val automaticTargetsEnabled: Boolean = false,
    val autoTargetsNotes: String? = null
)

@Serializable
data class EatingWindow(
    val startMinutesOfDay: Int,
    val endMinutesOfDay: Int,
    val notifyBeforeStartEnabled: Boolean = false,
    val startLeadMinutes: List<Int> = listOf(15),
    val notifyBeforeCloseEnabled: Boolean = false,
    val closeLeadMinutes: List<Int> = listOf(15)
) {
    val isOvernight: Boolean
        get() = endMinutesOfDay < startMinutesOfDay

    val durationMinutes: Int
        get() = when {
            endMinutesOfDay > startMinutesOfDay -> endMinutesOfDay - startMinutesOfDay
            endMinutesOfDay < startMinutesOfDay -> (1440 - startMinutesOfDay) + endMinutesOfDay
            else -> 0
        }

    fun containsMinute(minute: Int): Boolean {
        val m = ((minute % 1440) + 1440) % 1440
        return if (!isOvernight) {
            m in startMinutesOfDay until endMinutesOfDay
        } else {
            m >= startMinutesOfDay || m < endMinutesOfDay
        }
    }

    fun containsInclusiveMinute(minute: Int): Boolean {
        val m = ((minute % 1440) + 1440) % 1440
        return if (!isOvernight) {
            m in startMinutesOfDay..endMinutesOfDay
        } else {
            m >= startMinutesOfDay || m <= endMinutesOfDay
        }
    }

    companion object {
        const val MAX_WINDOWS = 5

        fun toSameDayIntervals(w: EatingWindow): List<Pair<Int, Int>> {
            val s = w.startMinutesOfDay.coerceIn(0, 1439)
            val e = w.endMinutesOfDay.coerceIn(0, 1439)
            return when {
                e > s -> listOf(s to e)
                e < s -> listOf(s to 1440, 0 to e)
                else -> emptyList()
            }
        }

        fun windowsOverlap(a: EatingWindow, b: EatingWindow): Boolean {
            val intervalsA = toSameDayIntervals(a)
            val intervalsB = toSameDayIntervals(b)
            for ((s1, e1) in intervalsA) {
                for ((s2, e2) in intervalsB) {
                    if (s1 <= e2 && s2 <= e1) return true
                }
            }
            return false
        }

        fun suggestNextWindow(existing: List<EatingWindow>): EatingWindow? {
            if (existing.size >= MAX_WINDOWS) return null
            val preferredDurations = listOf(120, 60, 30, 15)
            val latestSameDayEnd = existing
                .filter { !it.isOvernight && it.endMinutesOfDay > it.startMinutesOfDay }
                .maxOfOrNull { it.endMinutesOfDay }

            for (duration in preferredDurations) {
                if (latestSameDayEnd != null) {
                    for (gap in listOf(120, 60, 30, 15)) {
                        val start = latestSameDayEnd + gap
                        val end = start + duration
                        if (end <= 1439) {
                            val candidate = EatingWindow(start, end)
                            if (existing.none { windowsOverlap(candidate, it) }) {
                                return candidate
                            }
                        }
                    }
                }
                val maxStart = 1439 - duration
                for (start in 360..maxStart step 15) {
                    val candidate = EatingWindow(start, start + duration)
                    if (existing.none { windowsOverlap(candidate, it) }) {
                        return candidate
                    }
                }
                for (start in 0 until minOf(360, maxStart + 1) step 15) {
                    val candidate = EatingWindow(start, start + duration)
                    if (existing.none { windowsOverlap(candidate, it) }) {
                        return candidate
                    }
                }
            }
            return null
        }

        fun minFastingGapBefore(
            window: EatingWindow,
            allWindows: List<EatingWindow>
        ): Int {
            var minGap = 1440
            for (other in allWindows) {
                val gap = if (
                    other === window ||
                    (other.startMinutesOfDay == window.startMinutesOfDay &&
                        other.endMinutesOfDay == window.endMinutesOfDay)
                ) {
                    (1440 - window.durationMinutes).coerceAtLeast(0)
                } else if (windowsOverlap(window, other)) {
                    continue
                } else {
                    ((window.startMinutesOfDay - other.endMinutesOfDay) % 1440 + 1440) % 1440
                }
                if (gap < minGap) {
                    minGap = gap
                }
            }
            return minGap
        }

        fun disabledStartLeads(
            window: EatingWindow,
            otherWindows: List<EatingWindow>,
            options: List<Int>
        ): Set<Int> {
            if (window.durationMinutes <= 0 || otherWindows.any { windowsOverlap(window, it) }) {
                return emptySet()
            }
            val minGap = minFastingGapBefore(window, otherWindows + window)
            return options.filter { lead -> lead > 0 && lead >= minGap }.toSet()
        }

        fun disabledCloseLeads(
            window: EatingWindow,
            options: List<Int>
        ): Set<Int> {
            if (window.durationMinutes <= 0) {
                return options.filter { it > 0 }.toSet()
            }
            return options.filter { lead -> lead > 0 && lead >= window.durationMinutes }.toSet()
        }

        fun sanitizeReminders(windows: List<EatingWindow>): List<EatingWindow> {
            val sorted = windows.sortedBy { it.startMinutesOfDay }
            return sorted.map { w ->
                val minGap = minFastingGapBefore(w, sorted)
                val validStartLeads = w.startLeadMinutes
                    .distinct()
                    .sorted()
                    .filter { lead -> lead >= 0 && (lead == 0 || lead < minGap) }
                val validCloseLeads = w.closeLeadMinutes
                    .distinct()
                    .sorted()
                    .filter { lead -> lead >= 0 && (lead == 0 || lead < w.durationMinutes) }
                w.copy(
                    startLeadMinutes = validStartLeads,
                    notifyBeforeStartEnabled = w.notifyBeforeStartEnabled && validStartLeads.isNotEmpty(),
                    closeLeadMinutes = validCloseLeads,
                    notifyBeforeCloseEnabled = w.notifyBeforeCloseEnabled && validCloseLeads.isNotEmpty()
                )
            }
        }
    }
}

data class OmadScheduleConfig(
    val mode: OmadMode = OmadMode.OFF,
    val startMinutesOfDay: Int = 17 * 60,
    val endMinutesOfDay: Int? = 19 * 60,
    val eatingWindows: List<EatingWindow> = emptyList(),
    val notifyBeforeMealEnabled: Boolean = false,
    val mealLeadMinutes: List<Int> = listOf(15),
    val notifyBeforeWindowStartEnabled: Boolean = false,
    val windowStartLeadMinutes: List<Int> = listOf(15),
    val notifyBeforeWindowCloseEnabled: Boolean = false,
    val windowCloseLeadMinutes: List<Int> = listOf(15),
    val notifyWeighInEnabled: Boolean = false,
    val weighInReminderMinutesOfDay: Int = 8 * 60,
    val notifyDailySummaryEnabled: Boolean = false,
    val dailySummaryReminderMinutesOfDay: Int = 21 * 60
) {
    fun resolvedEatingWindows(): List<EatingWindow> {
        val explicit = eatingWindows.filter { it.durationMinutes > 0 }
        if (explicit.isNotEmpty()) {
            return explicit.sortedBy { it.startMinutesOfDay }
        }
        val start = startMinutesOfDay.coerceIn(0, 1439)
        val end = (endMinutesOfDay ?: ((start + 120) % 1440)).coerceIn(0, 1439)
        return EatingWindow.sanitizeReminders(
            listOf(
                EatingWindow(
                    startMinutesOfDay = start,
                    endMinutesOfDay = end,
                    notifyBeforeStartEnabled = notifyBeforeWindowStartEnabled,
                    startLeadMinutes = windowStartLeadMinutes,
                    notifyBeforeCloseEnabled = notifyBeforeWindowCloseEnabled,
                    closeLeadMinutes = windowCloseLeadMinutes
                )
            )
        )
    }
}

data class DayScheduleAndTargets(
    val dateIso: String,
    val mode: OmadMode,
    val startMinutesOfDay: Int,
    val endMinutesOfDay: Int?,
    val targets: NutritionTargets,
    val eatingWindows: List<EatingWindow> = emptyList()
) {
    fun resolvedEatingWindows(): List<EatingWindow> {
        val explicit = eatingWindows.filter { it.durationMinutes > 0 }
        if (explicit.isNotEmpty()) {
            return explicit.sortedBy { it.startMinutesOfDay }
        }
        val start = startMinutesOfDay.coerceIn(0, 1439)
        val end = (endMinutesOfDay ?: ((start + 120) % 1440)).coerceIn(0, 1439)
        return listOf(EatingWindow(start, end))
    }
}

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

enum class TimePeriodMode {
    WEEK,
    MONTH,
    YEAR
}

enum class FirstDayOfWeekPreference {
    MATCH_SYSTEM,
    SUNDAY,
    MONDAY,
    SATURDAY;

    fun resolve(locale: Locale = Locale.getDefault()): java.time.DayOfWeek = when (this) {
        MATCH_SYSTEM -> resolveFromLocale(locale)
        SUNDAY -> java.time.DayOfWeek.SUNDAY
        MONDAY -> java.time.DayOfWeek.MONDAY
        SATURDAY -> java.time.DayOfWeek.SATURDAY
    }

    fun applyToLocale(baseLocale: Locale): Locale {
        if (this == MATCH_SYSTEM) return baseLocale
        return applyResolvedFirstDay(baseLocale, resolve(baseLocale))
    }

    companion object {
        fun parseUnicodeFirstDay(raw: String?): java.time.DayOfWeek? = when (raw?.trim()?.lowercase(Locale.US)) {
            "sun" -> java.time.DayOfWeek.SUNDAY
            "mon" -> java.time.DayOfWeek.MONDAY
            "tue" -> java.time.DayOfWeek.TUESDAY
            "wed" -> java.time.DayOfWeek.WEDNESDAY
            "thu" -> java.time.DayOfWeek.THURSDAY
            "fri" -> java.time.DayOfWeek.FRIDAY
            "sat" -> java.time.DayOfWeek.SATURDAY
            else -> null
        }

        fun fromCalendarDay(calendarDay: Int): java.time.DayOfWeek? = when (calendarDay) {
            java.util.Calendar.SUNDAY -> java.time.DayOfWeek.SUNDAY
            java.util.Calendar.MONDAY -> java.time.DayOfWeek.MONDAY
            java.util.Calendar.TUESDAY -> java.time.DayOfWeek.TUESDAY
            java.util.Calendar.WEDNESDAY -> java.time.DayOfWeek.WEDNESDAY
            java.util.Calendar.THURSDAY -> java.time.DayOfWeek.THURSDAY
            java.util.Calendar.FRIDAY -> java.time.DayOfWeek.FRIDAY
            java.util.Calendar.SATURDAY -> java.time.DayOfWeek.SATURDAY
            else -> null
        }

        fun resolveFromLocale(locale: Locale): java.time.DayOfWeek {
            parseUnicodeFirstDay(locale.getUnicodeLocaleType("fw"))?.let { return it }
            val country = locale.country.uppercase(Locale.US)
            val lang = locale.language.lowercase(Locale.US)
            if (country.isBlank() && (lang == "he" || lang == "iw")) {
                return java.time.DayOfWeek.SUNDAY
            }
            if (country == "IL") {
                return java.time.DayOfWeek.SUNDAY
            }
            return runCatching {
                fromCalendarDay(java.util.Calendar.getInstance(locale).firstDayOfWeek)
            }.getOrNull() ?: java.time.temporal.WeekFields.of(locale).firstDayOfWeek
        }

        fun applyResolvedFirstDay(baseLocale: Locale, dayOfWeek: java.time.DayOfWeek): Locale {
            val fw = when (dayOfWeek) {
                java.time.DayOfWeek.SUNDAY -> "sun"
                java.time.DayOfWeek.MONDAY -> "mon"
                java.time.DayOfWeek.TUESDAY -> "tue"
                java.time.DayOfWeek.WEDNESDAY -> "wed"
                java.time.DayOfWeek.THURSDAY -> "thu"
                java.time.DayOfWeek.FRIDAY -> "fri"
                java.time.DayOfWeek.SATURDAY -> "sat"
            }
            return runCatching {
                Locale.Builder()
                    .setLocale(baseLocale)
                    .setUnicodeLocaleKeyword("fw", fw)
                    .build()
            }.getOrDefault(baseLocale)
        }
    }
}

object TimePeriodRange {
    fun startOfWeek(
        date: java.time.LocalDate,
        firstDayOfWeek: java.time.DayOfWeek = java.time.DayOfWeek.SUNDAY
    ): java.time.LocalDate {
        val offset = ((date.dayOfWeek.value - firstDayOfWeek.value + 7) % 7).toLong()
        return date.minusDays(offset)
    }

    fun startOfSundayWeek(date: java.time.LocalDate): java.time.LocalDate =
        startOfWeek(date, java.time.DayOfWeek.SUNDAY)

    fun leadingEmptyDays(
        firstDayOfMonth: java.time.LocalDate,
        firstDayOfWeek: java.time.DayOfWeek = java.time.DayOfWeek.SUNDAY
    ): Int = (firstDayOfMonth.dayOfWeek.value - firstDayOfWeek.value + 7) % 7

    fun periodBounds(
        mode: TimePeriodMode,
        anchorDate: java.time.LocalDate,
        firstDayOfWeek: java.time.DayOfWeek = java.time.DayOfWeek.SUNDAY
    ): Pair<java.time.LocalDate, java.time.LocalDate> = when (mode) {
        TimePeriodMode.WEEK -> {
            val start = startOfWeek(anchorDate, firstDayOfWeek)
            start to start.plusDays(6)
        }
        TimePeriodMode.MONTH -> {
            val ym = java.time.YearMonth.from(anchorDate)
            ym.atDay(1) to ym.atEndOfMonth()
        }
        TimePeriodMode.YEAR -> {
            val year = anchorDate.year
            java.time.LocalDate.of(year, 1, 1) to java.time.LocalDate.of(year, 12, 31)
        }
    }

    fun shiftPeriod(
        mode: TimePeriodMode,
        anchorDate: java.time.LocalDate,
        delta: Long,
        firstDayOfWeek: java.time.DayOfWeek = java.time.DayOfWeek.SUNDAY
    ): java.time.LocalDate = when (mode) {
        TimePeriodMode.WEEK -> startOfWeek(anchorDate, firstDayOfWeek).plusWeeks(delta)
        TimePeriodMode.MONTH -> java.time.YearMonth.from(anchorDate).plusMonths(delta).atDay(1)
        TimePeriodMode.YEAR -> java.time.LocalDate.of(anchorDate.year, 1, 1).plusYears(delta)
    }

    fun isCurrentPeriod(
        mode: TimePeriodMode,
        anchorDate: java.time.LocalDate,
        today: java.time.LocalDate,
        firstDayOfWeek: java.time.DayOfWeek = java.time.DayOfWeek.SUNDAY
    ): Boolean = periodBounds(mode, anchorDate, firstDayOfWeek) == periodBounds(mode, today, firstDayOfWeek)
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

enum class BackupFrequency {
    OFF,
    DAILY,
    WEEKLY
}

data class BackupConfig(
    val frequency: BackupFrequency = BackupFrequency.OFF,
    val minutesOfDay: Int = 3 * 60,
    val dayOfWeek: java.time.DayOfWeek = java.time.DayOfWeek.SUNDAY,
    val folderUri: String? = null,
    val folderDisplayName: String? = null,
    val lastAutoBackupEpochMs: Long? = null,
    val lastManualBackupEpochMs: Long? = null,
    val lastBackupError: String? = null,
    val nextBackupTriggerEpochMs: Long? = null
)