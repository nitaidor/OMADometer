package com.omadometer.app.domain.logic

import com.omadometer.app.domain.model.PortionViewMode

data class ParsedAddFoodInput(
    val originalInput: String,
    val foodQuery: String,
    val explicitAmount: Double?,
    val explicitUnitKind: PortionViewMode?,
    val metricMultiplierToBase: Double = 1.0
)

object FoodNameNormalizer {

    private val whitespaceRegex = Regex("\\s+")
    private val leadingNumberUnitRegex =
        Regex("^(\\d+/\\d+|\\d+(?:[.,]\\d+)?)(\\s*)(?:([a-zA-Z]+)\\b)?\\s*(.*)$")

    private val detailedUnits = mapOf(
        "g" to 1.0,
        "gram" to 1.0,
        "grams" to 1.0,
        "gr" to 1.0,
        "kg" to 1000.0,
        "kilogram" to 1000.0,
        "kilograms" to 1000.0,
        "mg" to 1.0,
        "milligram" to 1.0,
        "milligrams" to 1.0,
        "ml" to 1.0,
        "milliliter" to 1.0,
        "milliliters" to 1.0,
        "millilitre" to 1.0,
        "millilitres" to 1.0,
        "l" to 1000.0,
        "liter" to 1000.0,
        "liters" to 1000.0,
        "litre" to 1000.0,
        "litres" to 1000.0,
        "oz" to 1.0,
        "lb" to 1.0,
        "lbs" to 1.0
    )

    private val friendlyContainerUnits = setOf(
        "spoon", "spoons",
        "tbsp", "tablespoon", "tablespoons",
        "tsp", "teaspoon", "teaspoons",
        "cup", "cups",
        "slice", "slices",
        "piece", "pieces",
        "bowl", "bowls",
        "can", "cans",
        "serving", "servings",
        "fillet", "fillets",
        "scoop", "scoops",
        "handful", "handfuls",
        "glass", "glasses"
    )

    fun normalize(raw: String): String {
        return raw.trim()
            .replace(whitespaceRegex, " ")
            .lowercase()
    }

    fun parseAddFoodInput(raw: String): ParsedAddFoodInput {
        val collapsed = raw.trim().replace(whitespaceRegex, " ")
        if (collapsed.isEmpty()) {
            return ParsedAddFoodInput(raw, "", null, null)
        }

        val match = leadingNumberUnitRegex.matchEntire(collapsed)
            ?: return ParsedAddFoodInput(
                originalInput = collapsed,
                foodQuery = collapsed,
                explicitAmount = null,
                explicitUnitKind = null
            )

        val numberRaw = match.groupValues[1]
        val spaceAfterNumber = match.groupValues[2]
        val firstWord = match.groupValues[3]
        val rest = match.groupValues[4].trim()

        val parsedAmount = parseNumberOrFraction(numberRaw)
            ?.takeIf { it.isFinite() && it > 0.0 }
            ?: return ParsedAddFoodInput(
                originalInput = collapsed,
                foodQuery = collapsed,
                explicitAmount = null,
                explicitUnitKind = null
            )

        if (firstWord.isEmpty()) {
            // e.g. "7-up" or "100% chocolate" -> treat as plain food name
            return ParsedAddFoodInput(
                originalInput = collapsed,
                foodQuery = collapsed,
                explicitAmount = null,
                explicitUnitKind = null
            )
        }

        val firstLower = firstWord.lowercase()
        val metricMultiplier = detailedUnits[firstLower]
        val strippedRest = rest.removePrefix("of ").removePrefix("OF ").trim()

        // If no space between digits and letters (like "7up"), only treat as quantity if it's a known metric unit (like "150g steak")
        if (spaceAfterNumber.isEmpty() && metricMultiplier == null) {
            return ParsedAddFoodInput(
                originalInput = collapsed,
                foodQuery = collapsed,
                explicitAmount = null,
                explicitUnitKind = null
            )
        }

        return when {
            metricMultiplier != null && strippedRest.isNotEmpty() -> ParsedAddFoodInput(
                originalInput = collapsed,
                foodQuery = strippedRest,
                explicitAmount = parsedAmount * metricMultiplier,
                explicitUnitKind = PortionViewMode.DETAILED,
                metricMultiplierToBase = metricMultiplier
            )
            firstLower in friendlyContainerUnits && strippedRest.isNotEmpty() -> ParsedAddFoodInput(
                originalInput = collapsed,
                foodQuery = strippedRest,
                explicitAmount = parsedAmount,
                explicitUnitKind = PortionViewMode.FRIENDLY
            )
            else -> {
                val combinedFood = if (rest.isNotEmpty()) "$firstWord $rest" else firstWord
                ParsedAddFoodInput(
                    originalInput = collapsed,
                    foodQuery = combinedFood,
                    explicitAmount = parsedAmount,
                    explicitUnitKind = PortionViewMode.FRIENDLY
                )
            }
        }
    }

    private fun parseNumberOrFraction(token: String): Double? {
        if ('/' in token) {
            val parts = token.split('/')
            if (parts.size == 2) {
                val num = parts[0].toDoubleOrNull() ?: return null
                val den = parts[1].toDoubleOrNull() ?: return null
                return if (den > 0.0) num / den else null
            }
            return null
        }
        return token.replace(',', '.').toDoubleOrNull()
    }

    /**
     * Returns candidate normalized keys ordered by specificity (exact match first,
     * followed by basic singular/plural forms so e.g. "boiled egg" matches "boiled eggs").
     */
    fun candidateKeys(raw: String): List<String> {
        val exact = normalize(raw)
        if (exact.isEmpty()) return emptyList()

        val candidates = linkedSetOf(exact)
        val tokens = exact.split(' ')
        val last = tokens.last()
        val prefix = if (tokens.size > 1) tokens.dropLast(1).joinToString(" ") + " " else ""

        if (last.length > 3) {
            when {
                last.endsWith("ies") -> {
                    candidates += prefix + last.dropLast(3) + "y"
                }
                last.endsWith("es") -> {
                    candidates += prefix + last.dropLast(2)
                    candidates += prefix + last.dropLast(1)
                }
                last.endsWith("s") && !last.endsWith("ss") -> {
                    candidates += prefix + last.dropLast(1)
                }
            }
        }
        if (last.length >= 2 && !last.endsWith("s")) {
            if (last.endsWith("y") && last.length > 2 && last[last.length - 2] !in listOf('a', 'e', 'i', 'o', 'u')) {
                candidates += prefix + last.dropLast(1) + "ies"
            } else {
                candidates += prefix + last + "s"
                candidates += prefix + last + "es"
            }
        }
        return candidates.toList()
    }
}