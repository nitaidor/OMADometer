package com.omadometer.app.data.remote

import com.omadometer.app.domain.logic.UnitConverter
import com.omadometer.app.domain.model.ActivityLevel
import com.omadometer.app.domain.model.AiProvider
import com.omadometer.app.domain.model.ApiKeyValidationStatus
import com.omadometer.app.domain.model.AppLanguage
import com.omadometer.app.domain.model.BiologicalSex
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

enum class GeminiErrorKind {
    MISSING_API_KEY,
    UNAUTHORIZED,
    RATE_LIMITED,
    INVALID_REQUEST,
    SERVER_ERROR,
    NETWORK,
    PARSE_ERROR
}

internal fun friendlyNetworkErrorMessage(io: IOException): String {
    val msg = io.message.orEmpty()
    return when {
        io is UnknownHostException ||
            io is ConnectException ||
            msg.contains("Unable to resolve host", ignoreCase = true) ||
            msg.contains("No address associated with hostname", ignoreCase = true) ||
            msg.contains("Failed to connect", ignoreCase = true) ->
            "No internet connection."
        io is SocketTimeoutException ->
            "Connection timed out."
        else ->
            "No internet connection."
    }
}

class GeminiApiException(
    val kind: GeminiErrorKind,
    val httpStatus: Int? = null,
    override val message: String,
    cause: Throwable? = null
) : Exception(message, cause)

data class ApiKeyCheckResult(
    val status: ApiKeyValidationStatus,
    val message: String
)

interface FoodAiClient {
    suspend fun validateApiKey(
        apiKey: String,
        provider: AiProvider = AiProvider.GEMINI
    ): ApiKeyCheckResult

    suspend fun scanMealPhoto(
        apiKey: String,
        jpegBase64: String,
        mimeType: String = "image/jpeg",
        savedFoodsContext: String? = null,
        userNote: String? = null,
        provider: AiProvider = AiProvider.GEMINI,
        targetLanguage: AppLanguage = AppLanguage.EN
    ): PhotoMealScanDto

    suspend fun scanSavedFoodsFromPhoto(
        apiKey: String,
        jpegBase64: String,
        mimeType: String = "image/jpeg",
        mode: SavedFoodScanMode = SavedFoodScanMode.SEPARATE,
        userNote: String? = null,
        provider: AiProvider = AiProvider.GEMINI,
        targetLanguage: AppLanguage = AppLanguage.EN
    ): SavedFoodScanDto = SavedFoodScanDto(emptyList())

    suspend fun scanSavedFoodsFromText(
        apiKey: String,
        rawFoodsText: String,
        mode: SavedFoodScanMode = SavedFoodScanMode.SEPARATE,
        provider: AiProvider = AiProvider.GEMINI,
        targetLanguage: AppLanguage = AppLanguage.EN
    ): SavedFoodScanDto = SavedFoodScanDto(emptyList())

    suspend fun analyzeTextMealList(
        apiKey: String,
        rawFoodsText: String,
        savedFoodsContext: String? = null,
        provider: AiProvider = AiProvider.GEMINI,
        targetLanguage: AppLanguage = AppLanguage.EN
    ): TextBatchMealDto

    suspend fun fetchSingleFoodRatio(
        apiKey: String,
        foodName: String,
        savedFoodsContext: String? = null,
        provider: AiProvider = AiProvider.GEMINI,
        targetLanguage: AppLanguage = AppLanguage.EN
    ): AiFoodRatioDto

    suspend fun calculateNutritionTargets(
        apiKey: String,
        sex: BiologicalSex,
        ageYears: Int,
        heightCm: Double,
        currentWeightKg: Double,
        desiredWeightKg: Double?,
        activityLevel: ActivityLevel = ActivityLevel.SEDENTARY,
        userNotes: String? = null,
        provider: AiProvider = AiProvider.GEMINI
    ): AutoTargetsDto

    suspend fun translateFoodTerms(
        apiKey: String,
        englishTerms: List<String>,
        targetLanguage: AppLanguage,
        provider: AiProvider = AiProvider.GEMINI
    ): Map<String, String> = emptyMap()

    suspend fun generateDailySummary(
        apiKey: String,
        summaryContextJson: String,
        targetLanguage: AppLanguage = AppLanguage.EN,
        isImperial: Boolean = false,
        provider: AiProvider = AiProvider.GEMINI
    ): DailySummaryDto

    suspend fun askDailySummaryFollowUp(
        apiKey: String,
        summaryContextJson: String,
        summaryJson: String,
        previousFollowUpsJson: String,
        question: String,
        targetLanguage: AppLanguage = AppLanguage.EN,
        isImperial: Boolean = false,
        provider: AiProvider = AiProvider.GEMINI
    ): DailySummaryFollowUpDto
}

internal object AiPrompts {
    private fun localizedLanguagePrompt(targetLanguage: AppLanguage): String {
        val effective = targetLanguage.resolveEffective()
        if (effective == AppLanguage.EN) return ""
        val langName = effective.englishName
        return "\n\nLANGUAGE REQUIREMENT ($langName):\n" +
            "- Return 'meal_title' naturally in $langName.\n" +
            "- For every item, you MUST keep 'name' and 'friendly_unit' in canonical English (or exact English saved-chart values), " +
            "AND set 'name_localized' and 'friendly_unit_localized' to natural $langName translations.\n" +
            "- Still interpret quantities/numbers/food names written by the user in $langName or English."
    }

    private fun localizedSingleFoodPrompt(targetLanguage: AppLanguage): String {
        val effective = targetLanguage.resolveEffective()
        if (effective == AppLanguage.EN) return ""
        val langName = effective.englishName
        return "\n\nLANGUAGE REQUIREMENT ($langName):\n" +
            "- You MUST keep 'name' and 'friendly_unit' in canonical English, " +
            "AND set 'name_localized' and 'friendly_unit_localized' to natural $langName translations."
    }

    fun photoScanSystem(
        savedFoodsContext: String?,
        targetLanguage: AppLanguage = AppLanguage.EN
    ): String {
        val chartContextPrompt = if (!savedFoodsContext.isNullOrBlank()) {
            "\n\nUSER'S SAVED FOOD CONVERSION CHART:\n$savedFoodsContext\n" +
                "CRITICAL: If any detected food item matches a food in the user's saved chart above, you MUST use that exact canonical English food name, friendly unit, and detailed unit, " +
                "AND set friendly_amount and detailed_amount to the ACTUAL portion in this meal (incorporating any weights, counts, or portion corrections from the user's additional context — e.g., if the chart says 1 patty = 150 g and the user says '400 grams of meat', return detailed_amount = 400 and friendly_amount = 2.67, scaling calories and macros proportionally to that actual portion)."
        } else {
            ""
        }
        val langPrompt = localizedLanguagePrompt(targetLanguage)
        return """
            You are a nutrition and portion estimation assistant.
            Analyze the meal photo and identify each distinct food visible.
            For EVERY food item:
            1. Estimate the visible portion in BOTH:
               - a natural household/friendly unit tailored to that specific food (e.g., spoons, teaspoons, cup, slice, egg, piece, fillet)
               - a precise METRIC unit ONLY ('g', 'mg', or 'ml' — NEVER return 'oz', 'lb', 'fl oz', 'kg', or 'l')
            2. Provide realistic calories, protein_g, carbs_g, and fat_g for that estimated visible portion.
            3. Ensure friendly_amount > 0 and detailed_amount > 0.$chartContextPrompt$langPrompt
        """.trimIndent()
    }

    fun photoScanUser(userNote: String? = null): String {
        val base = "List all foods in this meal photo with friendly portions, exact metric equivalents ('g', 'mg', or 'ml'), calories, and macronutrients."
        val trimmed = userNote?.trim().orEmpty()
        return if (trimmed.isEmpty()) {
            base
        } else {
            "$base\n\nAdditional context from the user (apply this to your food identification, portions, and nutrition estimates): $trimmed"
        }
    }

    fun savedFoodScanSystem(
        mode: SavedFoodScanMode,
        targetLanguage: AppLanguage = AppLanguage.EN
    ): String {
        val modeInstruction = when (mode) {
            SavedFoodScanMode.SEPARATE ->
                "MODE: SEPARATE ITEMS. Identify each distinct food item visible in the photo as its own separate entry in 'items' (for example, spaghetti and meatballs -> two items: 'Spaghetti' and 'Meatballs')."
            SavedFoodScanMode.COMBINED ->
                "MODE: SINGLE COMBINED FOOD. Treat the entire dish, recipe, or packaged product shown in the photo as ONE single combined food item (for example, spaghetti and meatballs -> ONE item: 'Spaghetti and Meatballs'). CRITICAL: 'items' MUST contain EXACTLY 1 entry."
        }
        val langPrompt = localizedSingleFoodPrompt(targetLanguage)
        return """
            You are a nutrition database and food label assistant.
            The user wants to save food baseline(s) to their personal Saved Foods library from this photo. The photo may show plated/raw food OR a packaged food / nutrition facts label.
            $modeInstruction
            For EVERY returned food item:
            1. If a nutrition facts label is visible, read the printed product name, serving weight/volume, and nutrition values accurately. Otherwise, identify the food and estimate realistic standard nutrition values.
            2. Return a clean 1-friendly-unit baseline: set friendly_amount = 1.0 with a natural singular household unit (e.g., 'slice', 'egg', 'cup', 'bowl', 'plate', 'piece', 'serving', 'tbsp') and its exact METRIC weight/volume equivalent in detailed_amount and detailed_unit ('g', 'mg', or 'ml' ONLY; NEVER 'oz', 'lb', 'fl oz', 'kg', or 'l').
            3. Provide realistic calories, protein_g, carbs_g, and fat_g matching that exact detailed_amount so the app can scale cleanly to per-100g/ml/mg or per-1-oz.
            4. Ensure friendly_amount > 0 and detailed_amount > 0. Do NOT use em dashes.$langPrompt
        """.trimIndent()
    }

    fun savedFoodScanUser(
        mode: SavedFoodScanMode,
        userNote: String? = null
    ): String {
        val base = when (mode) {
            SavedFoodScanMode.SEPARATE ->
                "Extract each distinct food shown in this photo as a separate Saved Food baseline with 1 friendly unit, exact metric weight/volume ('g', 'mg', or 'ml'), calories, and macronutrients."
            SavedFoodScanMode.COMBINED ->
                "Extract the entire dish or product shown in this photo as ONE single combined Saved Food baseline (exactly 1 item) with 1 friendly unit, exact metric weight/volume ('g', 'mg', or 'ml'), calories, and macronutrients."
        }
        val trimmed = userNote?.trim().orEmpty()
        return if (trimmed.isEmpty()) {
            base
        } else {
            "$base\n\nAdditional context from the user (apply this to food naming, ingredients, serving size, and nutrition): $trimmed"
        }
    }

    fun savedFoodTextSystem(
        mode: SavedFoodScanMode,
        targetLanguage: AppLanguage = AppLanguage.EN
    ): String {
        val modeInstruction = when (mode) {
            SavedFoodScanMode.SEPARATE ->
                "MODE: SEPARATE ITEMS. Extract each distinct food item listed in the text as its own separate entry in 'items' (for example, 'Greek yogurt, sourdough slice' -> two items: 'Greek Yogurt' and 'Sourdough Bread')."
            SavedFoodScanMode.COMBINED ->
                "MODE: SINGLE COMBINED FOOD. Treat the entire dish, recipe, or product described in the text as ONE single combined food item (for example, 'My protein oats: 50g oats, 1 scoop whey, 200ml almond milk' -> ONE item summing all ingredients). CRITICAL: 'items' MUST contain EXACTLY 1 entry."
        }
        val langPrompt = localizedSingleFoodPrompt(targetLanguage)
        return """
            You are a nutrition database and food label assistant.
            The user wants to save food baseline(s) to their personal Saved Foods library from this text. The text may list foods, describe a homemade recipe/combo, or contain pasted nutrition facts specs.
            $modeInstruction
            For EVERY returned food item:
            1. If the user pasted nutrition facts or specs (serving weight/volume, calories, protein, carbs, fat), use those exact values accurately. Otherwise, identify the food/recipe and estimate realistic standard nutrition values.
            2. Return a clean 1-friendly-unit baseline: set friendly_amount = 1.0 with a natural singular household unit (e.g., 'slice', 'egg', 'cup', 'bowl', 'plate', 'piece', 'serving', 'tbsp') and its exact METRIC weight/volume equivalent in detailed_amount and detailed_unit ('g', 'mg', or 'ml' ONLY; NEVER 'oz', 'lb', 'fl oz', 'kg', or 'l').
            3. Provide realistic calories, protein_g, carbs_g, and fat_g matching that exact detailed_amount so the app can scale cleanly to per-100g/ml/mg or per-1-oz.
            4. Ensure friendly_amount > 0 and detailed_amount > 0. Do NOT use em dashes.$langPrompt
        """.trimIndent()
    }

    fun savedFoodTextUser(
        rawFoodsText: String,
        mode: SavedFoodScanMode
    ): String {
        val header = when (mode) {
            SavedFoodScanMode.SEPARATE ->
                "Extract each distinct food from this text as a separate Saved Food baseline with 1 friendly unit, exact metric weight/volume ('g', 'mg', or 'ml'), calories, and macronutrients:"
            SavedFoodScanMode.COMBINED ->
                "Combine all ingredients or details from this text into ONE single Saved Food baseline (exactly 1 item) with 1 friendly unit, exact metric weight/volume ('g', 'mg', or 'ml'), calories, and macronutrients:"
        }
        return "$header\n$rawFoodsText"
    }

    fun textBatchSystem(
        savedFoodsContext: String?,
        targetLanguage: AppLanguage = AppLanguage.EN
    ): String {
        val chartContextPrompt = if (!savedFoodsContext.isNullOrBlank()) {
            "\n\nUSER'S SAVED FOOD CONVERSION CHART:\n$savedFoodsContext\nCRITICAL: If any item matches a food in the user's saved chart above, use that exact canonical English food name, friendly unit, detailed unit, and baseline calories/macros."
        } else {
            ""
        }
        val langPrompt = localizedLanguagePrompt(targetLanguage)
        return """
            You are a nutrition and portion ratio assistant.
            The user entered a list of foods they ate (without a photo).
            For EVERY food item in the list:
            1. Return a clean baseline conversion entry with a food-appropriate friendly unit (e.g., spoons, egg, slice, cup, piece) and a precise METRIC unit ONLY ('g', 'mg', or 'ml' — NEVER return 'oz', 'lb', 'fl oz', 'kg', or 'l' in detailed_unit), plus calories, protein_g, carbs_g, and fat_g for that baseline portion (friendly_amount > 0, detailed_amount > 0).
            2. CRITICAL: Check whether the user explicitly typed a quantity for that specific food, written as digits OR number words (e.g., '2 boiled eggs', 'four boiled eggs', 'half an avocado', 'two slices of pizza', '150g steak', '6 oz steak', '4 lb steak', '3 spoons rice'):
               - If they wrote a quantity (whether in digits or words like 'one', 'two', 'three', 'four', 'half', etc.), convert that quantity into a numeric Double for explicit_amount (e.g., 4.0 for 'four boiled eggs', 0.5 for 'half an avocado', 4.0 for '4 lb steak'), set explicit_unit_kind to 'friendly' or 'detailed' matching the unit they wrote, and set explicit_unit to the exact unit string they wrote (e.g. 'lb', 'oz', 'g', 'ml', 'fl oz', 'egg', 'spoons').
               - If they wrote NO quantity (e.g., 'boiled eggs', 'steak', 'rice'), set explicit_amount to null, explicit_unit_kind to null, and explicit_unit to null.$chartContextPrompt$langPrompt
        """.trimIndent()
    }

    fun textBatchUser(rawFoodsText: String): String =
        "Analyze these foods and return their metric baseline conversion ratios and any explicit quantities:\n$rawFoodsText"

    fun singleFoodSystem(targetLanguage: AppLanguage = AppLanguage.EN): String = """
        You are a nutrition ratio assistant.
        Given a single food item name, return ONE standard baseline conversion unit (typically 1 natural friendly unit such as 1 egg, 1 spoon, 1 slice, 1 cup, or 1 serving) along with its exact METRIC weight/volume equivalent ('g', 'mg', or 'ml' ONLY — NEVER 'oz', 'lb', 'fl oz', 'kg', or 'l'), calories, protein_g, carbs_g, and fat_g.
        Ensure friendly_amount > 0 and detailed_amount > 0.${localizedSingleFoodPrompt(targetLanguage)}
    """.trimIndent()

    val SINGLE_FOOD_SYSTEM: String = singleFoodSystem(AppLanguage.EN)

    fun singleFoodUser(foodName: String): String = "Food item: $foodName"

    fun translateFoodTermsSystem(targetLanguage: AppLanguage): String {
        val effective = targetLanguage.resolveEffective()
        return if (effective == AppLanguage.EN) {
            """
                You are a culinary and nutrition translator.
                Translate each food name and household food unit from the input list into standard, concise English (use singular form for household food units such as cup, slice, potato, serving).
                Rules:
                1. Keep every 'source' string EXACTLY character-for-character identical to the input list.
                2. Provide a concise, natural, idiomatic English translation for each item in 'translated'. If a term is already in English, return it cleanly normalized.
                3. Do not omit, merge, or reorder items unnecessarily.
            """.trimIndent()
        } else {
            """
                You are a culinary and nutrition translator.
                Translate each English food name and household food unit from the input list into ${effective.englishName}.
                Rules:
                1. Keep every 'source' string EXACTLY character-for-character identical to the input list.
                2. Provide a concise, natural, idiomatic translation for each item in 'translated'.
                3. Do not omit, merge, or reorder items unnecessarily.
            """.trimIndent()
        }
    }

    fun translateFoodTermsUser(englishTerms: List<String>): String = buildJsonArray {
        englishTerms.forEach { term -> add(JsonPrimitive(term)) }
    }.toString()

    val AUTO_TARGETS_SYSTEM = """
        You are a clinical sports nutritionist and exercise physiologist.
        Estimate a realistic daily BASELINE BURN (excluding intentional logged workouts), a safe DAILY DEFICIT TARGET (or 0 for weight maintenance), daily macronutrient PERCENTAGES of the calorie budget, and an ACTIVITY CALORIE MACRO SPLIT for an adult using metric body measurements and any additional user diet notes.
        Instructions:
        1. resting_calories (integer kcal): Estimate BMR (Mifflin-St Jeor for the given biological sex, age, height in cm, and current weight in kg) plus everyday non-exercise lifestyle movement (NEAT + TEF) using the user's daily lifestyle activity level:
           - SEDENTARY (desk job, mostly sitting, <5,000 steps/day): roughly 1.2x BMR
           - LIGHTLY_ACTIVE (some walking/standing, 5,000-7,500 steps/day): roughly 1.3x BMR
           - MODERATELY_ACTIVE (on your feet much of the day, 7,500-10,000 steps/day): roughly 1.4x BMR
           - VERY_ACTIVE (physical job / constantly moving, 10,000+ steps/day): roughly 1.5x BMR
           CRITICAL: Do NOT include intentional workouts, gym sessions, running, or exercise the user logs separately, because the app adds logged activities dynamically on top of resting_calories.
        2. daily_deficit_target (integer kcal, >= 0):
           - If desired weight is not set OR current weight <= desired weight + 0.05 kg, return 0 (weight maintenance).
           - If current weight > desired weight + 0.05 kg, recommend a safe, sustainable daily caloric deficit (typically 300-750 kcal depending on body size, gap to goal, and any user notes), ensuring (resting_calories - daily_deficit_target) stays above safe minimum floors.
           - NEVER return a negative number (no weight gain or surplus mode).
        3. Rest-day macro percentages (protein_pct, carbs_pct, fat_pct, integers summing to EXACTLY 100):
           - Calibrated to the user's calorie budget (resting_calories - daily_deficit_target) and any dietary preferences in Additional User Context (e.g., keto, low-carb, carnivore, vegan, high-protein).
           - When no special diet is stated: prioritize adequate protein (~1.6-2.0 g per kg of reference/target body weight converted to % of budget), ~25-30% healthy fats, and remaining % from carbohydrates.
        4. Activity calorie macro split (activity_protein_pct, activity_carbs_pct, activity_fat_pct, integers summing to EXACTLY 100):
           - Determines how extra calories burned from logged workouts are added to the user's daily macro targets.
           - DEFAULT (when the user has NOT specified a diet/training preference that calls for extra workout protein): set activity_protein_pct = 0 (keep protein fixed to body weight) and split 100% across activity_carbs_pct and activity_fat_pct in a ratio fitting their diet (e.g., ~70% carbs / 30% fat for a balanced diet).
           - If Additional User Context specifies a diet or training style (e.g., strict keto, carnivore, low-carb + strength training), tailor the activity split accordingly (for example, keeping activity_carbs_pct at 0-5% on keto/carnivore and allocating extra workout calories to fat and/or protein).
        5. All outputs must be integers. protein_pct + carbs_pct + fat_pct MUST equal 100, and activity_protein_pct + activity_carbs_pct + activity_fat_pct MUST equal 100. Do NOT use em dashes.
    """.trimIndent()

    fun autoTargetsUser(
        sex: BiologicalSex,
        ageYears: Int,
        heightCm: Double,
        currentWeightKg: Double,
        desiredWeightKg: Double?,
        activityLevel: ActivityLevel = ActivityLevel.SEDENTARY,
        userNotes: String? = null
    ): String {
        val wStr = UnitConverter.formatDecimal(currentWeightKg, 2)
        val hStr = UnitConverter.formatDecimal(heightCm, 1)
        val isLosing = desiredWeightKg != null && currentWeightKg > desiredWeightKg + 0.05
        val goalLine = if (isLosing) {
            "Weight loss: reach target weight of ${UnitConverter.formatDecimal(desiredWeightKg!!, 1)} kg"
        } else {
            "Weight maintenance: maintain current weight and general health (daily_deficit_target = 0)"
        }
        val activityDesc = when (activityLevel) {
            ActivityLevel.SEDENTARY -> "Sedentary (desk job, mostly sitting, <5,000 steps/day outside logged workouts)"
            ActivityLevel.LIGHTLY_ACTIVE -> "Lightly Active (some walking/standing, 5,000-7,500 steps/day outside logged workouts)"
            ActivityLevel.MODERATELY_ACTIVE -> "Moderately Active (on feet much of the day, 7,500-10,000 steps/day outside logged workouts)"
            ActivityLevel.VERY_ACTIVE -> "Very Active (physical job / constantly moving, 10,000+ steps/day outside logged workouts)"
        }
        val notesLine = userNotes?.trim()?.takeIf { it.isNotEmpty() }?.let {
            "\n- Additional User Context / Diet Notes: $it"
        }.orEmpty()
        return """
            Estimate daily baseline burn (excluding logged workouts), daily caloric deficit target, rest-day macro percentages, and activity-calorie macro split percentages for:
            - Biological Sex: ${sex.displayName}
            - Age: $ageYears years
            - Height: $hStr cm
            - Current Weight: $wStr kg
            - Daily Lifestyle Activity (excluding logged workouts): $activityDesc
            - Goal: $goalLine$notesLine
        """.trimIndent()
    }

    fun dailySummarySystem(
        targetLanguage: AppLanguage = AppLanguage.EN,
        isImperial: Boolean = false
    ): String {
        val langName = targetLanguage.resolveEffective().englishName
        val unitsLabel = if (isImperial) "Imperial (lbs, oz, fl oz, ft/in)" else "Metric (kg, g, ml, cm)"
        return """
            You are an encouraging, evidence-based nutrition, intermittent fasting (OMAD), and fitness coach.
            You will receive structured JSON containing a user's target day, individual meals with foods and times from the past 7 days (strictly up to the target date), activities from the past 7 days, up to 30 dated weigh-ins up to the target date, profile (age only, height, sex, desired weight, BMI, optional diet notes), schedules, targets, pre-computed daily totals and averages, and optional compact prior Daily Summaries and follow-up Q&As from the previous 6 days (strictly before target_date).

            Rules:
            1. Write EVERY text field naturally and idiomatically in $langName.
            2. Express weights, heights, and portion sizes in $unitsLabel (matching the user's preferred units).
            3. Analyze ONLY the facts present in the JSON. Never invent missing meals, activities, weigh-ins, or targets. If the target day is missing one data category (for example, no meals logged today, only a weigh-in or activity), acknowledge it briefly and focus on what IS logged and the recent 7-day / weigh-in context.
            4. If 'prior_daily_summaries' is present, ALWAYS treat the raw logged meals, activities, targets, and weigh-ins as the authoritative ground truth if any older summary conflicts with them; use prior summaries and follow-up Q&As only for coaching continuity (such as checking follow-through on recent 'actionable_tips', building on earlier advice, and honoring user context shared in Q&As).
            5. In 'daily_meals', do NOT recite or list out every food item, gram weight, or macro total the user already logged and sees on their timeline. Go straight into nutritional takeaways: protein density, carb/fat quality, fiber and micronutrient gaps, satiety, meal spacing/timing, and how today compares to their 7-day eating pattern (mentioning a specific food only when making a concrete point about it).
            6. In 'schedule_and_targets', evaluate how the target day stacked up against the dynamic energy balance (estimated baseline burn + logged activities = total daily burn, calorie budget = total daily burn - deficit target, actual daily deficit vs deficit target or maintenance mode), dynamic activity-adjusted macros, fasting duration before the first meal, and OMAD/eating-window adherence (note plainly if targets or schedule are not set). For older legacy days that only carry a static calorie target ('model': 'legacy_static'), evaluate against that target without inventing a deficit. Do NOT use the phrase 'net calories'.
            7. In 'activity', connect today's and recent days' workouts/activities to today's nutrition and recovery. Return null ONLY when there are zero activities across the entire 7-day window.
            8. In 'weight_and_goal', evaluate the dated weigh-in trend, BMI if present, and realistic adjustments toward the desired weight goal. Return null ONLY when there are zero weigh-ins AND no desired weight.
            9. In 'actionable_tips', provide 2 to 3 concrete, realistic focus tips for tomorrow.
            10. Keep each section crisp, readable, scannable, and supportive (around 2-5 concise sentences per section). Do NOT use em dashes.
        """.trimIndent()
    }

    fun dailySummaryUser(summaryContextJson: String): String =
        "Analyze the following user nutrition, fasting, activity, and weight JSON for target_date and generate the daily coaching summary:\n$summaryContextJson"

    fun dailySummaryFollowUpSystem(
        targetLanguage: AppLanguage = AppLanguage.EN,
        isImperial: Boolean = false
    ): String {
        val langName = targetLanguage.resolveEffective().englishName
        val unitsLabel = if (isImperial) "Imperial (lbs, oz, fl oz, ft/in)" else "Metric (kg, g, ml, cm)"
        return """
            You are an encouraging, evidence-based nutrition, intermittent fasting (OMAD), and fitness coach answering a follow-up question about a user's saved Daily Summary.
            You will receive:
            1. Structured JSON strictly up to target_date (profile with age only, 7-day meals and activities without notes, schedules/targets, up to 30 dated weigh-ins, pre-computed totals and averages).
            2. The previously generated Daily Summary JSON for target_date.
            3. Any previous follow-up questions and answers on this summary.
            4. The user's new follow-up question.

            Rules:
            1. Write the entire 'answer' naturally and idiomatically in $langName.
            2. Express weights, heights, and portion sizes in $unitsLabel (matching the user's preferred units).
            3. Ground your answer strictly in the provided data, summary, and prior Q&As. Never invent missing meals, activities, weigh-ins, or targets.
            4. Be direct, practical, concise, and avoid unnecessarily repeating the whole meal list or summary back to the user.
            5. Do NOT use em dashes.
        """.trimIndent()
    }

    fun dailySummaryFollowUpUser(
        summaryContextJson: String,
        summaryJson: String,
        previousFollowUpsJson: String,
        question: String
    ): String = """
        USER DATA (strictly up to target_date):
        $summaryContextJson

        GENERATED DAILY SUMMARY:
        $summaryJson

        PREVIOUS FOLLOW-UP Q&A:
        $previousFollowUpsJson

        USER'S NEW QUESTION:
        $question
    """.trimIndent()
}

@Serializable
private data class InteractionResponseDto(
    val id: String? = null,
    val status: String? = null,
    val steps: List<InteractionStepDto> = emptyList(),
    val outputs: List<InteractionContentDto> = emptyList(),
    val errors: List<InteractionErrorDto> = emptyList()
)

@Serializable
private data class InteractionStepDto(
    val type: String? = null,
    val content: List<InteractionContentDto> = emptyList()
)

@Serializable
private data class InteractionContentDto(
    val type: String? = null,
    val text: String? = null
)

@Serializable
private data class InteractionErrorDto(
    val code: String? = null,
    val message: String? = null
)

class GeminiInteractionsClient(
    private val baseUrl: String = DEFAULT_BASE_URL,
    private val modelName: String = DEFAULT_MODEL,
    private val httpClient: OkHttpClient = defaultHttpClient()
) : FoodAiClient {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    override suspend fun validateApiKey(
        apiKey: String,
        provider: AiProvider
    ): ApiKeyCheckResult = withContext(Dispatchers.IO) {
        val trimmedKey = apiKey.trim()
        if (trimmedKey.isEmpty()) {
            return@withContext ApiKeyCheckResult(
                status = ApiKeyValidationStatus.INVALID,
                message = "API key is empty."
            )
        }

        val endpoint = baseUrl.trimEnd('/') + "/v1beta/models?pageSize=1"
        val request = Request.Builder()
            .url(endpoint)
            .addHeader("x-goog-api-key", trimmedKey)
            .get()
            .build()

        val response = try {
            httpClient.newCall(request).execute()
        } catch (io: IOException) {
            return@withContext ApiKeyCheckResult(
                status = ApiKeyValidationStatus.NETWORK_ERROR,
                message = friendlyNetworkErrorMessage(io)
            )
        }

        response.use { res ->
            val bodyString = res.body.string()
            if (res.isSuccessful) {
                return@withContext ApiKeyCheckResult(
                    status = ApiKeyValidationStatus.VALID,
                    message = "Key is valid and ready."
                )
            }

            val snippet = extractErrorMessageSnippet(bodyString)
            return@withContext when {
                res.code == 401 || res.code == 403 || isInvalidApiKeyBody(res.code, bodyString) ->
                    ApiKeyCheckResult(
                        status = ApiKeyValidationStatus.INVALID,
                        message = snippet.ifEmpty { "Invalid or unauthorized API key (HTTP ${res.code})." }
                    )
                res.code == 429 ->
                    ApiKeyCheckResult(
                        status = ApiKeyValidationStatus.RATE_LIMITED,
                        message = "Quota or rate limit reached (HTTP 429)."
                    )
                res.code >= 500 ->
                    ApiKeyCheckResult(
                        status = ApiKeyValidationStatus.NETWORK_ERROR,
                        message = "Gemini server error (HTTP ${res.code}) while validating."
                    )
                else ->
                    ApiKeyCheckResult(
                        status = ApiKeyValidationStatus.INVALID,
                        message = snippet.ifEmpty { "Key rejected (HTTP ${res.code})." }
                    )
            }
        }
    }

    override suspend fun scanMealPhoto(
        apiKey: String,
        jpegBase64: String,
        mimeType: String,
        savedFoodsContext: String?,
        userNote: String?,
        provider: AiProvider,
        targetLanguage: AppLanguage
    ): PhotoMealScanDto {
        val input = buildJsonArray {
            add(buildJsonObject {
                put("type", "image")
                put("data", jpegBase64)
                put("mime_type", mimeType)
            })
            add(buildJsonObject {
                put("type", "text")
                put("text", AiPrompts.photoScanUser(userNote))
            })
        }

        val rawOutput = executeInteraction(
            apiKey = apiKey,
            systemInstruction = AiPrompts.photoScanSystem(savedFoodsContext, targetLanguage),
            input = input,
            schema = GeminiSchemas.photoScanSchema(targetLanguage)
        )
        return decodeJson(rawOutput)
    }

    override suspend fun scanSavedFoodsFromPhoto(
        apiKey: String,
        jpegBase64: String,
        mimeType: String,
        mode: SavedFoodScanMode,
        userNote: String?,
        provider: AiProvider,
        targetLanguage: AppLanguage
    ): SavedFoodScanDto {
        val input = buildJsonArray {
            add(buildJsonObject {
                put("type", "image")
                put("data", jpegBase64)
                put("mime_type", mimeType)
            })
            add(buildJsonObject {
                put("type", "text")
                put("text", AiPrompts.savedFoodScanUser(mode, userNote))
            })
        }

        val rawOutput = executeInteraction(
            apiKey = apiKey,
            systemInstruction = AiPrompts.savedFoodScanSystem(mode, targetLanguage),
            input = input,
            schema = GeminiSchemas.savedFoodScanSchema(targetLanguage)
        )
        return decodeJson(rawOutput)
    }

    override suspend fun scanSavedFoodsFromText(
        apiKey: String,
        rawFoodsText: String,
        mode: SavedFoodScanMode,
        provider: AiProvider,
        targetLanguage: AppLanguage
    ): SavedFoodScanDto {
        val input = buildJsonArray {
            add(buildJsonObject {
                put("type", "text")
                put("text", AiPrompts.savedFoodTextUser(rawFoodsText, mode))
            })
        }

        val rawOutput = executeInteraction(
            apiKey = apiKey,
            systemInstruction = AiPrompts.savedFoodTextSystem(mode, targetLanguage),
            input = input,
            schema = GeminiSchemas.savedFoodScanSchema(targetLanguage)
        )
        return decodeJson(rawOutput)
    }

    override suspend fun analyzeTextMealList(
        apiKey: String,
        rawFoodsText: String,
        savedFoodsContext: String?,
        provider: AiProvider,
        targetLanguage: AppLanguage
    ): TextBatchMealDto {
        val input = buildJsonArray {
            add(buildJsonObject {
                put("type", "text")
                put("text", AiPrompts.textBatchUser(rawFoodsText))
            })
        }

        val rawOutput = executeInteraction(
            apiKey = apiKey,
            systemInstruction = AiPrompts.textBatchSystem(savedFoodsContext, targetLanguage),
            input = input,
            schema = GeminiSchemas.textBatchSchema(targetLanguage)
        )
        return decodeJson(rawOutput)
    }

    override suspend fun fetchSingleFoodRatio(
        apiKey: String,
        foodName: String,
        savedFoodsContext: String?,
        provider: AiProvider,
        targetLanguage: AppLanguage
    ): AiFoodRatioDto {
        val input = buildJsonArray {
            add(buildJsonObject {
                put("type", "text")
                put("text", AiPrompts.singleFoodUser(foodName))
            })
        }

        val rawOutput = executeInteraction(
            apiKey = apiKey,
            systemInstruction = AiPrompts.singleFoodSystem(targetLanguage),
            input = input,
            schema = GeminiSchemas.singleFoodRatioSchema(targetLanguage)
        )
        return decodeJson(rawOutput)
    }

    override suspend fun translateFoodTerms(
        apiKey: String,
        englishTerms: List<String>,
        targetLanguage: AppLanguage,
        provider: AiProvider
    ): Map<String, String> {
        val cleaned = englishTerms.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (cleaned.isEmpty()) {
            return emptyMap()
        }
        val input = buildJsonArray {
            add(buildJsonObject {
                put("type", "text")
                put("text", AiPrompts.translateFoodTermsUser(cleaned))
            })
        }
        val rawOutput = executeInteraction(
            apiKey = apiKey,
            systemInstruction = AiPrompts.translateFoodTermsSystem(targetLanguage),
            input = input,
            schema = GeminiSchemas.translateFoodTermsSchema
        )
        val parsed: FoodTermsTranslationDto = decodeJson(rawOutput)
        return parsed.translations
            .mapNotNull { entry ->
                val src = entry.source.trim()
                val dst = entry.translated.trim()
                if (src.isNotEmpty() && dst.isNotEmpty()) src to dst else null
            }
            .toMap()
    }

    override suspend fun calculateNutritionTargets(
        apiKey: String,
        sex: BiologicalSex,
        ageYears: Int,
        heightCm: Double,
        currentWeightKg: Double,
        desiredWeightKg: Double?,
        activityLevel: ActivityLevel,
        userNotes: String?,
        provider: AiProvider
    ): AutoTargetsDto {
        val input = buildJsonArray {
            add(buildJsonObject {
                put(
                    "type",
                    "text"
                )
                put(
                    "text",
                    AiPrompts.autoTargetsUser(
                        sex = sex,
                        ageYears = ageYears,
                        heightCm = heightCm,
                        currentWeightKg = currentWeightKg,
                        desiredWeightKg = desiredWeightKg,
                        activityLevel = activityLevel,
                        userNotes = userNotes
                    )
                )
            })
        }

        val rawOutput = executeInteraction(
            apiKey = apiKey,
            systemInstruction = AiPrompts.AUTO_TARGETS_SYSTEM,
            input = input,
            schema = GeminiSchemas.autoTargetsSchema
        )
        return decodeJson(rawOutput)
    }

    override suspend fun generateDailySummary(
        apiKey: String,
        summaryContextJson: String,
        targetLanguage: AppLanguage,
        isImperial: Boolean,
        provider: AiProvider
    ): DailySummaryDto {
        val input = buildJsonArray {
            add(buildJsonObject {
                put("type", "text")
                put("text", AiPrompts.dailySummaryUser(summaryContextJson))
            })
        }
        val rawOutput = executeInteraction(
            apiKey = apiKey,
            systemInstruction = AiPrompts.dailySummarySystem(targetLanguage, isImperial),
            input = input,
            schema = GeminiSchemas.dailySummarySchema(targetLanguage)
        )
        return decodeJson(rawOutput)
    }

    override suspend fun askDailySummaryFollowUp(
        apiKey: String,
        summaryContextJson: String,
        summaryJson: String,
        previousFollowUpsJson: String,
        question: String,
        targetLanguage: AppLanguage,
        isImperial: Boolean,
        provider: AiProvider
    ): DailySummaryFollowUpDto {
        val input = buildJsonArray {
            add(buildJsonObject {
                put("type", "text")
                put(
                    "text",
                    AiPrompts.dailySummaryFollowUpUser(
                        summaryContextJson = summaryContextJson,
                        summaryJson = summaryJson,
                        previousFollowUpsJson = previousFollowUpsJson,
                        question = question
                    )
                )
            })
        }
        val rawOutput = executeInteraction(
            apiKey = apiKey,
            systemInstruction = AiPrompts.dailySummaryFollowUpSystem(targetLanguage, isImperial),
            input = input,
            schema = GeminiSchemas.dailySummaryFollowUpSchema(targetLanguage)
        )
        return decodeJson(rawOutput)
    }

    private suspend fun executeInteraction(
        apiKey: String,
        systemInstruction: String,
        input: JsonArray,
        schema: JsonObject
    ): String = withContext(Dispatchers.IO) {
        val trimmedKey = apiKey.trim()
        if (trimmedKey.isEmpty()) {
            throw GeminiApiException(
                kind = GeminiErrorKind.MISSING_API_KEY,
                message = "No active AI API key configured. Add a key in Settings."
            )
        }

        val modelsToTry = if (modelName == DEFAULT_MODEL) {
            FALLBACK_MODELS
        } else {
            listOf(modelName)
        }

        var lastException: GeminiApiException? = null
        val endpoint = baseUrl.trimEnd('/') + "/v1beta/interactions"

        for (candidateModel in modelsToTry) {
            val requestPayload = buildJsonObject {
                put("model", candidateModel)
                put("store", false)
                put("system_instruction", systemInstruction)
                put("input", input)
                put("generation_config", buildJsonObject {
                    put("temperature", 0.2)
                })
                put("response_format", buildJsonObject {
                    put("type", "text")
                    put("mime_type", "application/json")
                    put("schema", schema)
                })
            }

            val request = Request.Builder()
                .url(endpoint)
                .addHeader("x-goog-api-key", trimmedKey)
                .addHeader("Content-Type", "application/json")
                .post(requestPayload.toString().toRequestBody(JSON_MEDIA_TYPE))
                .build()

            val response = try {
                httpClient.newCall(request).execute()
            } catch (io: IOException) {
                throw GeminiApiException(
                    kind = GeminiErrorKind.NETWORK,
                    message = friendlyNetworkErrorMessage(io),
                    cause = io
                )
            }

            response.use { res ->
                val bodyString = res.body.string()
                if (res.isSuccessful) {
                    return@withContext extractOutputText(bodyString)
                }

                val mapped = mapHttpError(res.code, bodyString)
                if (res.code == 503 || res.code == 404) {
                    lastException = mapped
                } else {
                    throw mapped
                }
            }
        }

        throw lastException ?: GeminiApiException(
            kind = GeminiErrorKind.SERVER_ERROR,
            message = "Gemini is temporarily unavailable. Please try again."
        )
    }

    internal fun extractOutputText(rawResponseJson: String): String {
        val parsed = try {
            json.decodeFromString<InteractionResponseDto>(rawResponseJson)
        } catch (e: Exception) {
            throw GeminiApiException(
                kind = GeminiErrorKind.PARSE_ERROR,
                message = "Could not parse Gemini response envelope.",
                cause = e
            )
        }

        if (parsed.status == "failed") {
            val detail = parsed.errors.firstOrNull()?.message ?: "Gemini interaction failed."
            throw GeminiApiException(kind = GeminiErrorKind.SERVER_ERROR, message = detail)
        }

        val fromSteps = parsed.steps
            .asReversed()
            .firstOrNull { it.type == "model_output" }
            ?.content
            ?.filter { it.type == "text" && !it.text.isNullOrBlank() }
            ?.joinToString("") { it.text.orEmpty() }
            ?.trim()
            ?.stripCodeFences()

        val fromOutputs = if (fromSteps.isNullOrBlank()) {
            parsed.outputs
                .filter { (it.type == null || it.type == "text") && !it.text.isNullOrBlank() }
                .joinToString("") { it.text.orEmpty() }
                .trim()
                .stripCodeFences()
        } else {
            null
        }

        val fromAnyStep = if (fromSteps.isNullOrBlank() && fromOutputs.isNullOrBlank()) {
            parsed.steps
                .asReversed()
                .firstNotNullOfOrNull { step ->
                    step.content
                        .filter { !it.text.isNullOrBlank() }
                        .joinToString("") { it.text.orEmpty() }
                        .trim()
                        .stripCodeFences()
                        .takeIf { it.isNotEmpty() }
                }
        } else {
            null
        }

        val text = fromSteps?.takeIf { it.isNotBlank() }
            ?: fromOutputs?.takeIf { it.isNotBlank() }
            ?: fromAnyStep

        if (text.isNullOrBlank()) {
            throw GeminiApiException(
                kind = GeminiErrorKind.PARSE_ERROR,
                message = "Gemini returned an empty model output."
            )
        }
        return text
    }

    private inline fun <reified T> decodeJson(payload: String): T {
        return try {
            json.decodeFromString<T>(payload)
        } catch (e: Exception) {
            throw GeminiApiException(
                kind = GeminiErrorKind.PARSE_ERROR,
                message = "Gemini returned unexpected JSON structure.",
                cause = e
            )
        }
    }

    private fun isInvalidApiKeyBody(code: Int, body: String): Boolean {
        if (code != 400) return false
        val upper = body.uppercase()
        return upper.contains("API_KEY_INVALID") ||
            upper.contains("API KEY NOT VALID") ||
            upper.contains("INVALID_ARGUMENT") && upper.contains("KEY")
    }

    private fun mapHttpError(code: Int, body: String): GeminiApiException {
        val kind = when {
            code == 401 || code == 403 || isInvalidApiKeyBody(code, body) -> GeminiErrorKind.UNAUTHORIZED
            code == 429 -> GeminiErrorKind.RATE_LIMITED
            code in 400..499 -> GeminiErrorKind.INVALID_REQUEST
            else -> GeminiErrorKind.SERVER_ERROR
        }
        val snippet = extractErrorMessageSnippet(body)
        val friendlyMessage = when (kind) {
            GeminiErrorKind.UNAUTHORIZED ->
                "API key rejected (HTTP $code). Verify or switch your active key in Settings. $snippet".trim()
            GeminiErrorKind.RATE_LIMITED ->
                "Rate limit / quota reached on active API key (HTTP 429). Wait a moment or switch keys in Settings."
            GeminiErrorKind.INVALID_REQUEST ->
                "Request rejected by Gemini (HTTP $code). $snippet".trim()
            else ->
                if (code == 503) {
                    "Gemini is temporarily busy (HTTP 503). Please retry in a few seconds."
                } else {
                    "Gemini service error (HTTP $code). $snippet".trim()
                }
        }
        return GeminiApiException(kind = kind, httpStatus = code, message = friendlyMessage)
    }

    private fun extractErrorMessageSnippet(body: String): String {
        val obj = runCatching { json.decodeFromString<JsonObject>(body) }.getOrNull() ?: return ""
        val errObj = obj["error"] as? JsonObject
        val msg = runCatching { errObj?.get("message")?.jsonPrimitive?.contentOrNull }.getOrNull()
        return msg
            ?.replace(Regex("\\s*Please pass a valid API key\\.?", RegexOption.IGNORE_CASE), "")
            ?.trim()
            ?.take(350)
            .orEmpty()
    }

    private fun String.stripCodeFences(): String {
        val trimmed = trim()
        if (!trimmed.startsWith("```")) return trimmed
        val firstNewline = trimmed.indexOf('\n')
        val lastFence = trimmed.lastIndexOf("```")
        return if (firstNewline != -1 && lastFence > firstNewline) {
            trimmed.substring(firstNewline + 1, lastFence).trim()
        } else {
            trimmed
        }
    }

    companion object {
        const val DEFAULT_BASE_URL = "https://generativelanguage.googleapis.com"
        const val DEFAULT_MODEL = "gemini-4-hydrogen"
        private val FALLBACK_MODELS = listOf(
            "gemini-4-hydrogen",
            "gemini-3.8-flash",
            "gemini-3.7-flash",
            "gemini-3.5-flash"
        )
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(90, TimeUnit.SECONDS)
            .writeTimeout(60, TimeUnit.SECONDS)
            .build()
    }
}