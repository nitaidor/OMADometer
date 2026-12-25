package com.omadometer.app.data.remote

import com.omadometer.app.domain.logic.UnitConverter
import com.omadometer.app.domain.model.ActivityLevel
import com.omadometer.app.domain.model.AppLanguage
import com.omadometer.app.domain.model.FoodBaseline
import com.omadometer.app.domain.model.NutritionTargets
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

@Serializable
data class AiFoodRatioDto(
    val name: String,
    @SerialName("friendly_amount") val friendlyAmount: Double,
    @SerialName("friendly_unit") val friendlyUnit: String,
    @SerialName("detailed_amount") val detailedAmount: Double,
    @SerialName("detailed_unit") val detailedUnit: String,
    val calories: Double,
    @SerialName("protein_g") val proteinG: Double,
    @SerialName("carbs_g") val carbsG: Double,
    @SerialName("fat_g") val fatG: Double,
    @SerialName("name_localized") val nameLocalized: String? = null,
    @SerialName("friendly_unit_localized") val friendlyUnitLocalized: String? = null
) {
    fun toBaseline(): FoodBaseline = UnitConverter.canonicalizeFoodBaseline(
        FoodBaseline(
            friendlyAmount = friendlyAmount,
            friendlyUnit = friendlyUnit,
            detailedAmount = detailedAmount,
            detailedUnit = detailedUnit,
            calories = calories,
            proteinGrams = proteinG,
            carbsGrams = carbsG,
            fatGrams = fatG
        )
    )
}

@Serializable
data class PhotoMealScanDto(
    @SerialName("meal_title") val mealTitle: String,
    val items: List<AiFoodRatioDto>
)

enum class SavedFoodScanMode(val wireValue: String) {
    SEPARATE("separate"),
    COMBINED("combined")
}

@Serializable
data class SavedFoodScanDto(
    val items: List<AiFoodRatioDto> = emptyList()
)

@Serializable
data class TextBatchFoodDto(
    val name: String,
    @SerialName("friendly_amount") val friendlyAmount: Double,
    @SerialName("friendly_unit") val friendlyUnit: String,
    @SerialName("detailed_amount") val detailedAmount: Double,
    @SerialName("detailed_unit") val detailedUnit: String,
    val calories: Double,
    @SerialName("protein_g") val proteinG: Double,
    @SerialName("carbs_g") val carbsG: Double,
    @SerialName("fat_g") val fatG: Double,
    @SerialName("explicit_amount") val explicitAmount: Double? = null,
    @SerialName("explicit_unit_kind") val explicitUnitKind: String? = null,
    @SerialName("explicit_unit") val explicitUnit: String? = null,
    @SerialName("name_localized") val nameLocalized: String? = null,
    @SerialName("friendly_unit_localized") val friendlyUnitLocalized: String? = null
) {
    fun toBaseline(): FoodBaseline = UnitConverter.canonicalizeFoodBaseline(
        FoodBaseline(
            friendlyAmount = friendlyAmount,
            friendlyUnit = friendlyUnit,
            detailedAmount = detailedAmount,
            detailedUnit = detailedUnit,
            calories = calories,
            proteinGrams = proteinG,
            carbsGrams = carbsG,
            fatGrams = fatG
        )
    )
}

@Serializable
data class TextBatchMealDto(
    @SerialName("meal_title") val mealTitle: String,
    val items: List<TextBatchFoodDto>
)

@Serializable
data class AutoTargetsDto(
    @SerialName("resting_calories") val restingCalories: Int? = null,
    @SerialName("daily_deficit_target") val dailyDeficitTarget: Int? = null,
    @SerialName("protein_g") val proteinG: Int = 0,
    @SerialName("carbs_g") val carbsG: Int = 0,
    @SerialName("fat_g") val fatG: Int = 0,
    @SerialName("protein_pct") val proteinPct: Int? = null,
    @SerialName("carbs_pct") val carbsPct: Int? = null,
    @SerialName("fat_pct") val fatPct: Int? = null,
    @SerialName("activity_protein_pct") val activityProteinPct: Int? = null,
    @SerialName("activity_carbs_pct") val activityCarbsPct: Int? = null,
    @SerialName("activity_fat_pct") val activityFatPct: Int? = null,
    val calories: Int? = null,
    @SerialName("calories_burned") val caloriesBurned: Int? = null
) {
    fun toNutritionTargets(): NutritionTargets {
        val resting = (restingCalories ?: calories)?.coerceAtLeast(1)
        val deficit = (dailyDeficitTarget ?: 0).coerceAtLeast(0)
        val baseBudget = resting?.let { (it - deficit).coerceAtLeast(1) } ?: calories?.coerceAtLeast(1)

        val (resolvedP, resolvedC, resolvedF) = if (
            baseBudget != null &&
            proteinPct != null &&
            carbsPct != null &&
            fatPct != null &&
            (proteinPct + carbsPct + fatPct) > 0
        ) {
            com.omadometer.app.domain.logic.EnergyBalanceCalculator.gramsFromPercentages(
                budgetKcal = baseBudget.toDouble(),
                proteinPct = proteinPct,
                carbsPct = carbsPct,
                fatPct = fatPct
            )
        } else {
            Triple(proteinG.coerceAtLeast(0), carbsG.coerceAtLeast(0), fatG.coerceAtLeast(0))
        }

        val normalizedAct = if (
            activityProteinPct != null &&
            activityCarbsPct != null &&
            activityFatPct != null &&
            (activityProteinPct + activityCarbsPct + activityFatPct) > 0
        ) {
            com.omadometer.app.domain.logic.EnergyBalanceCalculator.normalizeThreePercentages(
                activityProteinPct,
                activityCarbsPct,
                activityFatPct
            )
        } else {
            null
        }

        return NutritionTargets(
            calories = baseBudget,
            proteinGrams = resolvedP,
            carbsGrams = resolvedC,
            fatGrams = resolvedF,
            caloriesBurned = null,
            restingCalories = resting,
            dailyDeficitTarget = deficit,
            activityProteinPct = normalizedAct?.first,
            activityCarbsPct = normalizedAct?.second,
            activityFatPct = normalizedAct?.third
        )
    }
}

@Serializable
data class TranslatedTermDto(
    val source: String,
    val translated: String
)

@Serializable
data class FoodTermsTranslationDto(
    val translations: List<TranslatedTermDto> = emptyList()
)

@Serializable
data class DailySummaryDto(
    val headline: String,
    val overview: String,
    @SerialName("daily_meals") val dailyMeals: String,
    @SerialName("schedule_and_targets") val scheduleAndTargets: String,
    val activity: String? = null,
    @SerialName("weight_and_goal") val weightAndGoal: String? = null,
    @SerialName("actionable_tips") val actionableTips: List<String> = emptyList()
)

@Serializable
data class DailySummaryFollowUpDto(
    val answer: String
)

object GeminiSchemas {

    private fun positiveNumberProp(description: String): JsonObject = buildJsonObject {
        put("type", "number")
        put("minimum", 0.001)
        put("description", description)
    }

    private fun nonNegativeNumberProp(description: String): JsonObject = buildJsonObject {
        put("type", "number")
        put("minimum", 0.0)
        put("description", description)
    }

    private fun positiveIntProp(description: String): JsonObject = buildJsonObject {
        put("type", "integer")
        put("minimum", 1)
        put("description", description)
    }

    private fun stringProp(description: String): JsonObject = buildJsonObject {
        put("type", "string")
        put("description", description)
    }

    private fun baseFoodProperties(targetLanguage: AppLanguage = AppLanguage.EN): MutableMap<String, JsonElement> {
        val props = linkedMapOf<String, JsonElement>(
            "name" to stringProp("Concise, recognizable canonical English food name, e.g. 'Cooked White Rice' or 'Boiled Egg'."),
            "friendly_amount" to positiveNumberProp("Quantity in the food-appropriate friendly unit (must be > 0)."),
            "friendly_unit" to stringProp("Natural household/friendly unit in canonical English, e.g. 'spoons', 'teaspoons', 'egg', 'slices', 'cup', 'piece'."),
            "detailed_amount" to positiveNumberProp("Equivalent quantity in metric ('g', 'mg', or 'ml' ONLY, must be > 0)."),
            "detailed_unit" to buildJsonObject {
                put("type", "string")
                put("enum", JsonArray(listOf(JsonPrimitive("g"), JsonPrimitive("mg"), JsonPrimitive("ml"))))
                put("description", "Metric unit ONLY: 'g', 'mg', or 'ml'. NEVER return imperial units like 'oz', 'lb', or 'fl oz'.")
            },
            "calories" to nonNegativeNumberProp("Total kilocalories for that exact portion."),
            "protein_g" to nonNegativeNumberProp("Protein in grams for that exact portion."),
            "carbs_g" to nonNegativeNumberProp("Total carbohydrates in grams for that exact portion."),
            "fat_g" to nonNegativeNumberProp("Total fat in grams for that exact portion.")
        )
        if (targetLanguage != AppLanguage.EN) {
            val langName = targetLanguage.englishName
            props["name_localized"] = stringProp("Natural, idiomatic translation of 'name' in $langName.")
            props["friendly_unit_localized"] = stringProp("Natural, idiomatic translation of 'friendly_unit' in $langName.")
        }
        return props
    }

    private fun baseRequiredFields(targetLanguage: AppLanguage = AppLanguage.EN): List<String> {
        val base = mutableListOf(
            "name",
            "friendly_amount",
            "friendly_unit",
            "detailed_amount",
            "detailed_unit",
            "calories",
            "protein_g",
            "carbs_g",
            "fat_g"
        )
        if (targetLanguage != AppLanguage.EN) {
            base += "name_localized"
            base += "friendly_unit_localized"
        }
        return base
    }

    fun photoScanSchema(targetLanguage: AppLanguage = AppLanguage.EN): JsonObject {
        val titleDesc = if (targetLanguage == AppLanguage.EN) {
            "Short descriptive title for the meal, e.g. 'Steak, Rice & Eggs'."
        } else {
            "Short descriptive title for the meal written in ${targetLanguage.englishName}."
        }
        return buildJsonObject {
            put("type", "object")
            put("additionalProperties", false)
            put("properties", buildJsonObject {
                put("meal_title", stringProp(titleDesc))
                put("items", buildJsonObject {
                    put("type", "array")
                    put("minItems", 1)
                    put("items", buildJsonObject {
                        put("type", "object")
                        put("additionalProperties", false)
                        put("properties", JsonObject(baseFoodProperties(targetLanguage)))
                        put("required", JsonArray(baseRequiredFields(targetLanguage).map { JsonPrimitive(it) }))
                    })
                })
            })
            put("required", JsonArray(listOf(JsonPrimitive("meal_title"), JsonPrimitive("items"))))
        }
    }

    val photoScanSchema: JsonObject = photoScanSchema(AppLanguage.EN)

    fun savedFoodScanSchema(targetLanguage: AppLanguage = AppLanguage.EN): JsonObject {
        return buildJsonObject {
            put("type", "object")
            put("additionalProperties", false)
            put("properties", buildJsonObject {
                put("items", buildJsonObject {
                    put("type", "array")
                    put("minItems", 1)
                    put("items", buildJsonObject {
                        put("type", "object")
                        put("additionalProperties", false)
                        put("properties", JsonObject(baseFoodProperties(targetLanguage)))
                        put("required", JsonArray(baseRequiredFields(targetLanguage).map { JsonPrimitive(it) }))
                    })
                })
            })
            put("required", JsonArray(listOf(JsonPrimitive("items"))))
        }
    }

    val savedFoodScanSchema: JsonObject = savedFoodScanSchema(AppLanguage.EN)

    fun textBatchSchema(targetLanguage: AppLanguage = AppLanguage.EN): JsonObject {
        val titleDesc = if (targetLanguage == AppLanguage.EN) {
            "Short descriptive title summarizing the foods entered."
        } else {
            "Short descriptive title summarizing the foods entered, written in ${targetLanguage.englishName}."
        }
        return buildJsonObject {
            put("type", "object")
            put("additionalProperties", false)
            put("properties", buildJsonObject {
                put("meal_title", stringProp(titleDesc))
                put("items", buildJsonObject {
                    put("type", "array")
                    put("minItems", 1)
                    put("items", buildJsonObject {
                        put("type", "object")
                        put("additionalProperties", false)
                        val props = baseFoodProperties(targetLanguage).apply {
                            put("explicit_amount", buildJsonObject {
                                put("type", JsonArray(listOf(JsonPrimitive("number"), JsonPrimitive("null"))))
                                put("description", "Numeric quantity ONLY if the user explicitly specified a number for this food (e.g. 2 for '2 boiled eggs', 4 for '4 lb steak'); otherwise null.")
                            })
                            put("explicit_unit_kind", buildJsonObject {
                                put("type", JsonArray(listOf(JsonPrimitive("string"), JsonPrimitive("null"))))
                                put("enum", JsonArray(listOf(JsonPrimitive("friendly"), JsonPrimitive("detailed"), JsonNull)))
                                put("description", "'friendly' or 'detailed' ONLY if the user explicitly gave an amount, matching the unit they wrote; otherwise null.")
                            })
                            put("explicit_unit", buildJsonObject {
                                put("type", JsonArray(listOf(JsonPrimitive("string"), JsonPrimitive("null"))))
                                put("description", "Exact unit string the user wrote for explicit_amount (e.g., 'g', 'oz', 'lb', 'ml', 'fl oz', 'egg', 'spoons'), or null if no explicit amount.")
                            })
                        }
                        put("properties", JsonObject(props))
                        put(
                            "required",
                            JsonArray((baseRequiredFields(targetLanguage) + listOf("explicit_amount", "explicit_unit_kind", "explicit_unit")).map {
                                JsonPrimitive(it)
                            })
                        )
                    })
                })
            })
            put("required", JsonArray(listOf(JsonPrimitive("meal_title"), JsonPrimitive("items"))))
        }
    }

    val textBatchSchema: JsonObject = textBatchSchema(AppLanguage.EN)

    fun singleFoodRatioSchema(targetLanguage: AppLanguage = AppLanguage.EN): JsonObject = buildJsonObject {
        put("type", "object")
        put("additionalProperties", false)
        put("properties", JsonObject(baseFoodProperties(targetLanguage)))
        put("required", JsonArray(baseRequiredFields(targetLanguage).map { JsonPrimitive(it) }))
    }

    val singleFoodRatioSchema: JsonObject = singleFoodRatioSchema(AppLanguage.EN)

    val translateFoodTermsSchema: JsonObject = buildJsonObject {
        put("type", "object")
        put("additionalProperties", false)
        put("properties", buildJsonObject {
            put("translations", buildJsonObject {
                put("type", "array")
                put("items", buildJsonObject {
                    put("type", "object")
                    put("additionalProperties", false)
                    put("properties", buildJsonObject {
                        put("source", stringProp("Exact original English string provided in the input list."))
                        put("translated", stringProp("Natural culinary translation in the requested target language."))
                    })
                    put("required", JsonArray(listOf(JsonPrimitive("source"), JsonPrimitive("translated"))))
                })
            })
        })
        put("required", JsonArray(listOf(JsonPrimitive("translations"))))
    }

    val autoTargetsSchema: JsonObject = buildJsonObject {
        put("type", "object")
        put("additionalProperties", false)
        put("properties", buildJsonObject {
            put("resting_calories", positiveIntProp("Estimated daily baseline burn in kcal (BMR plus everyday non-exercise lifestyle movement NEAT/TEF, strictly excluding intentional logged workouts)."))
            put("daily_deficit_target", buildJsonObject {
                put("type", "integer")
                put("minimum", 0)
                put("description", "Daily caloric deficit target in kcal (0 for weight maintenance when at/below desired weight or when no desired weight is set; never negative).")
            })
            put("protein_pct", buildJsonObject {
                put("type", "integer")
                put("minimum", 0)
                put("maximum", 100)
                put("description", "Rest-day protein percentage of daily calorie budget (protein_pct + carbs_pct + fat_pct MUST equal 100).")
            })
            put("carbs_pct", buildJsonObject {
                put("type", "integer")
                put("minimum", 0)
                put("maximum", 100)
                put("description", "Rest-day carbohydrate percentage of daily calorie budget (protein_pct + carbs_pct + fat_pct MUST equal 100).")
            })
            put("fat_pct", buildJsonObject {
                put("type", "integer")
                put("minimum", 0)
                put("maximum", 100)
                put("description", "Rest-day fat percentage of daily calorie budget (protein_pct + carbs_pct + fat_pct MUST equal 100).")
            })
            put("activity_protein_pct", buildJsonObject {
                put("type", "integer")
                put("minimum", 0)
                put("maximum", 100)
                put("description", "Percentage of logged activity calories allocated to protein (activity_protein_pct + activity_carbs_pct + activity_fat_pct MUST equal 100; default 0 unless user notes indicate otherwise).")
            })
            put("activity_carbs_pct", buildJsonObject {
                put("type", "integer")
                put("minimum", 0)
                put("maximum", 100)
                put("description", "Percentage of logged activity calories allocated to carbs (activity_protein_pct + activity_carbs_pct + activity_fat_pct MUST equal 100).")
            })
            put("activity_fat_pct", buildJsonObject {
                put("type", "integer")
                put("minimum", 0)
                put("maximum", 100)
                put("description", "Percentage of logged activity calories allocated to fat (activity_protein_pct + activity_carbs_pct + activity_fat_pct MUST equal 100).")
            })
        })
        put(
            "required",
            JsonArray(
                listOf(
                    "resting_calories",
                    "daily_deficit_target",
                    "protein_pct",
                    "carbs_pct",
                    "fat_pct",
                    "activity_protein_pct",
                    "activity_carbs_pct",
                    "activity_fat_pct"
                ).map { JsonPrimitive(it) }
            )
        )
    }

    fun dailySummarySchema(targetLanguage: AppLanguage = AppLanguage.EN): JsonObject {
        val langName = targetLanguage.resolveEffective().englishName
        return buildJsonObject {
            put("type", "object")
            put("additionalProperties", false)
            put("properties", buildJsonObject {
                put("headline", stringProp("Short, punchy 4-8 word headline summarizing the day, written in $langName."))
                put("overview", stringProp("Concise 1-2 sentence overall takeaway for the target day in $langName."))
                put("daily_meals", stringProp("Nutritional takeaways for the target day in $langName (protein density, carb/fat quality, fiber/micronutrient gaps, satiety, meal spacing, and 7-day pattern). Do NOT list back every food item, gram weight, or macro total the user already logged."))
                put("schedule_and_targets", stringProp("Analysis of how the target day stacked up against the dynamic calorie budget (baseline burn + logged activities - deficit target), actual daily deficit vs target (or maintenance), macros, fasting duration, and OMAD/eating-window adherence, written in $langName."))
                put("activity", buildJsonObject {
                    put("type", JsonArray(listOf(JsonPrimitive("string"), JsonPrimitive("null"))))
                    put("description", "Analysis of today's and recent days' activities and how nutrition supports recovery/performance, written in $langName. Return null ONLY if there are zero activities in the entire 7-day window.")
                })
                put("weight_and_goal", buildJsonObject {
                    put("type", JsonArray(listOf(JsonPrimitive("string"), JsonPrimitive("null"))))
                    put("description", "Analysis of the weight trend (using the dated weigh-in history), BMI if available, and realistic adjustments toward the desired weight goal, written in $langName. Return null ONLY if there are zero weigh-ins AND no desired weight.")
                })
                put("actionable_tips", buildJsonObject {
                    put("type", "array")
                    put("items", stringProp("One concrete, practical focus tip for tomorrow in $langName."))
                    put("description", "2 to 3 specific, practical, actionable bullet points for tomorrow in $langName.")
                })
            })
            put(
                "required",
                JsonArray(
                    listOf(
                        "headline",
                        "overview",
                        "daily_meals",
                        "schedule_and_targets",
                        "activity",
                        "weight_and_goal",
                        "actionable_tips"
                    ).map { JsonPrimitive(it) }
                )
            )
        }
    }

    fun dailySummaryFollowUpSchema(targetLanguage: AppLanguage = AppLanguage.EN): JsonObject {
        val langName = targetLanguage.resolveEffective().englishName
        return buildJsonObject {
            put("type", "object")
            put("additionalProperties", false)
            put("properties", buildJsonObject {
                put("answer", stringProp("Clear, direct, practical, supportive answer to the user's follow-up question, grounded strictly in the provided data and summary, written in $langName."))
            })
            put("required", JsonArray(listOf(JsonPrimitive("answer"))))
        }
    }

    /**
     * Strips JSON Schema keywords unsupported by strict OpenAI structured output mode
     * (such as 'minimum' and 'minItems') recursively while keeping all properties intact.
     */
    fun stripConstraintsForOpenAi(element: JsonElement): JsonElement = when (element) {
        is JsonObject -> buildJsonObject {
            for ((key, value) in element) {
                if (key == "minimum" || key == "minItems" || key == "maximum" || key == "maxItems") continue
                put(key, stripConstraintsForOpenAi(value))
            }
        }
        is JsonArray -> buildJsonArray {
            for (item in element) {
                add(stripConstraintsForOpenAi(item))
            }
        }
        else -> element
    }
}