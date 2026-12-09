package com.omadometer.app.data.remote

import com.omadometer.app.domain.logic.UnitConverter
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
    @SerialName("fat_g") val fatG: Double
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
    @SerialName("explicit_unit") val explicitUnit: String? = null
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
    val calories: Int,
    @SerialName("protein_g") val proteinG: Int,
    @SerialName("carbs_g") val carbsG: Int,
    @SerialName("fat_g") val fatG: Int,
    @SerialName("calories_burned") val caloriesBurned: Int
) {
    fun toNutritionTargets(): NutritionTargets = NutritionTargets(
        calories = calories.coerceAtLeast(1),
        proteinGrams = proteinG.coerceAtLeast(1),
        carbsGrams = carbsG.coerceAtLeast(0),
        fatGrams = fatG.coerceAtLeast(1),
        caloriesBurned = caloriesBurned.coerceAtLeast(1)
    )
}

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

    private fun baseFoodProperties(): MutableMap<String, JsonElement> = linkedMapOf(
        "name" to stringProp("Concise, recognizable food name, e.g. 'Cooked White Rice' or 'Boiled Egg'."),
        "friendly_amount" to positiveNumberProp("Quantity in the food-appropriate friendly unit (must be > 0)."),
        "friendly_unit" to stringProp("Human-friendly household unit best suited to this food, e.g. 'spoons', 'teaspoons', 'egg', 'slices', 'cup', 'piece'."),
        "detailed_amount" to positiveNumberProp("Equivalent quantity in metric ('g', 'mg', or 'ml' ONLY, must be > 0)."),
        "detailed_unit" to stringProp("Metric unit ONLY: 'g', 'mg', or 'ml'. NEVER return imperial units like 'oz', 'lb', or 'fl oz'."),
        "calories" to nonNegativeNumberProp("Total kilocalories for that exact portion."),
        "protein_g" to nonNegativeNumberProp("Protein in grams for that exact portion."),
        "carbs_g" to nonNegativeNumberProp("Total carbohydrates in grams for that exact portion."),
        "fat_g" to nonNegativeNumberProp("Total fat in grams for that exact portion.")
    )

    private val baseRequiredFields: List<String> = listOf(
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

    val photoScanSchema: JsonObject = buildJsonObject {
        put("type", "object")
        put("additionalProperties", false)
        put("properties", buildJsonObject {
            put("meal_title", stringProp("Short descriptive title for the meal, e.g. 'Steak, Rice & Eggs'."))
            put("items", buildJsonObject {
                put("type", "array")
                put("minItems", 1)
                put("items", buildJsonObject {
                    put("type", "object")
                    put("additionalProperties", false)
                    put("properties", JsonObject(baseFoodProperties()))
                    put("required", JsonArray(baseRequiredFields.map { JsonPrimitive(it) }))
                })
            })
        })
        put("required", JsonArray(listOf(JsonPrimitive("meal_title"), JsonPrimitive("items"))))
    }

    val textBatchSchema: JsonObject = buildJsonObject {
        put("type", "object")
        put("additionalProperties", false)
        put("properties", buildJsonObject {
            put("meal_title", stringProp("Short descriptive title summarizing the foods entered."))
            put("items", buildJsonObject {
                put("type", "array")
                put("minItems", 1)
                put("items", buildJsonObject {
                    put("type", "object")
                    put("additionalProperties", false)
                    val props = baseFoodProperties().apply {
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
                        JsonArray((baseRequiredFields + listOf("explicit_amount", "explicit_unit_kind", "explicit_unit")).map {
                            JsonPrimitive(it)
                        })
                    )
                })
            })
        })
        put("required", JsonArray(listOf(JsonPrimitive("meal_title"), JsonPrimitive("items"))))
    }

    val singleFoodRatioSchema: JsonObject = buildJsonObject {
        put("type", "object")
        put("additionalProperties", false)
        put("properties", JsonObject(baseFoodProperties()))
        put("required", JsonArray(baseRequiredFields.map { JsonPrimitive(it) }))
    }

    val autoTargetsSchema: JsonObject = buildJsonObject {
        put("type", "object")
        put("additionalProperties", false)
        put("properties", buildJsonObject {
            put("calories", positiveIntProp("Recommended daily food intake calories (kcal)."))
            put("protein_g", positiveIntProp("Recommended daily protein intake in grams."))
            put("carbs_g", positiveIntProp("Recommended daily carbohydrate intake in grams."))
            put("fat_g", positiveIntProp("Recommended daily fat intake in grams."))
            put("calories_burned", positiveIntProp("Recommended daily active exercise calories to burn (kcal, NOT total TDEE/BMR)."))
        })
        put(
            "required",
            JsonArray(
                listOf("calories", "protein_g", "carbs_g", "fat_g", "calories_burned")
                    .map { JsonPrimitive(it) }
            )
        )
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