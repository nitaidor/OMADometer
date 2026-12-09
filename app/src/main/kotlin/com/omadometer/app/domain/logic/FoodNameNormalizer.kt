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
    private val apostropheRegex = Regex("['\u2019]")
    private val nonWordCharsRegex = Regex("[^\\p{L}\\p{N}\\s]")
    private val leadingNumberUnitRegex =
        Regex("^(\\d+/\\d+|\\d+(?:[.,]\\d+)?)(\\s*)(?:([a-zA-Z]+\\.?)\\b)?\\s*(.*)$")

    private val wordNumbers = mapOf(
        "half" to 0.5,
        "quarter" to 0.25,
        "a" to 1.0,
        "an" to 1.0,
        "one" to 1.0,
        "two" to 2.0,
        "three" to 3.0,
        "four" to 4.0,
        "five" to 5.0,
        "six" to 6.0,
        "seven" to 7.0,
        "eight" to 8.0,
        "nine" to 9.0,
        "ten" to 10.0,
        "eleven" to 11.0,
        "twelve" to 12.0,
        "twenty" to 20.0,
        "thirty" to 30.0,
        "forty" to 40.0,
        "fifty" to 50.0
    )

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
        "oz" to UnitConverter.GRAMS_PER_OZ,
        "ounce" to UnitConverter.GRAMS_PER_OZ,
        "ounces" to UnitConverter.GRAMS_PER_OZ,
        "lb" to UnitConverter.GRAMS_PER_LB,
        "lbs" to UnitConverter.GRAMS_PER_LB,
        "pound" to UnitConverter.GRAMS_PER_LB,
        "pounds" to UnitConverter.GRAMS_PER_LB,
        "floz" to UnitConverter.ML_PER_FL_OZ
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
        return raw.replace(apostropheRegex, "")
            .replace(nonWordCharsRegex, " ")
            .trim()
            .replace(whitespaceRegex, " ")
            .lowercase()
    }

    fun parseAddFoodInput(raw: String): ParsedAddFoodInput {
        val collapsed = raw.trim().replace(whitespaceRegex, " ")
        if (collapsed.isEmpty()) {
            return ParsedAddFoodInput(raw, "", null, null)
        }

        // 1. Try parsing numeric digits or fraction at start (e.g. "3 boiled eggs", "1/2 avocado", "150g steak", "6 oz steak", "8 fl oz milk")
        val match = leadingNumberUnitRegex.matchEntire(collapsed)
        if (match != null) {
            val numberRaw = match.groupValues[1]
            val spaceAfterNumber = match.groupValues[2]
            val rawFirstWord = match.groupValues[3]
            val rawRest = match.groupValues[4].trim()

            val parsedAmount = parseNumberOrFraction(numberRaw)
                ?.takeIf { it.isFinite() && it > 0.0 }

            if (parsedAmount != null && rawFirstWord.isNotEmpty()) {
                val (unitWord, adjustedRest) = mergeFluidOunceIfNeeded(rawFirstWord, rawRest)
                val firstLower = unitWord.lowercase().trimEnd('.')
                val metricMultiplier = detailedUnits[firstLower]
                val strippedRest = adjustedRest.removePrefix("of ").removePrefix("OF ").trim()

                if (spaceAfterNumber.isNotEmpty() || metricMultiplier != null) {
                    return resolveUnitAndFood(
                        collapsed = collapsed,
                        parsedAmount = parsedAmount,
                        firstLower = firstLower,
                        metricMultiplier = metricMultiplier,
                        strippedRest = strippedRest,
                        firstWord = unitWord,
                        rest = adjustedRest
                    )
                }
            }
        }

        // 2. Try parsing written English number word at start (e.g. "four boiled eggs", "half an avocado", "two slices pizza")
        val tokens = collapsed.split(' ')
        val firstTokenLower = tokens.first().lowercase()
        val wordAmount = wordNumbers[firstTokenLower]

        if (wordAmount != null && tokens.size > 1) {
            val remainingTokens = tokens.drop(1)
            var candidateWord = remainingTokens.first()
            var candidateRest = remainingTokens.drop(1).joinToString(" ")

            if ((candidateWord.equals("a", ignoreCase = true) ||
                    candidateWord.equals("an", ignoreCase = true) ||
                    candidateWord.equals("of", ignoreCase = true)) &&
                candidateRest.isNotEmpty()
            ) {
                val restTokens = candidateRest.split(' ')
                candidateWord = restTokens.first()
                candidateRest = restTokens.drop(1).joinToString(" ")
            }

            val (mergedWord, adjustedRest) = mergeFluidOunceIfNeeded(candidateWord, candidateRest)
            val candidateLower = mergedWord.lowercase().trimEnd('.')
            val metricMultiplier = detailedUnits[candidateLower]
            val strippedRest = adjustedRest.removePrefix("of ").removePrefix("OF ").trim()

            return resolveUnitAndFood(
                collapsed = collapsed,
                parsedAmount = wordAmount,
                firstLower = candidateLower,
                metricMultiplier = metricMultiplier,
                strippedRest = strippedRest,
                firstWord = mergedWord,
                rest = adjustedRest
            )
        }

        // 3. Fallback: No quantity detected
        return ParsedAddFoodInput(
            originalInput = collapsed,
            foodQuery = collapsed,
            explicitAmount = null,
            explicitUnitKind = null
        )
    }

    private fun mergeFluidOunceIfNeeded(firstWord: String, rest: String): Pair<String, String> {
        val cleanedFirst = firstWord.trimEnd('.').lowercase()
        if ((cleanedFirst == "fl" || cleanedFirst == "fluid") && rest.isNotEmpty()) {
            val restTokens = rest.split(' ', limit = 2)
            val secondLower = restTokens.first().trimEnd('.').lowercase()
            if (secondLower == "oz" || secondLower == "ounce" || secondLower == "ounces") {
                val remainder = restTokens.getOrElse(1) { "" }.trim()
                return "floz" to remainder
            }
        }
        return firstWord to rest
    }

    private fun resolveUnitAndFood(
        collapsed: String,
        parsedAmount: Double,
        firstLower: String,
        metricMultiplier: Double?,
        strippedRest: String,
        firstWord: String,
        rest: String
    ): ParsedAddFoodInput {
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