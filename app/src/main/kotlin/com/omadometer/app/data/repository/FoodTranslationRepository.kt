package com.omadometer.app.data.repository

import com.omadometer.app.data.local.SavedFoodConversionEntity
import com.omadometer.app.data.local.TextTranslationDao
import com.omadometer.app.data.local.TextTranslationEntity
import com.omadometer.app.data.remote.FoodAiClient
import com.omadometer.app.domain.logic.FoodNameNormalizer
import com.omadometer.app.domain.model.AiProvider
import com.omadometer.app.domain.model.AppLanguage
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import java.text.Collator
import java.util.Locale

data class MissingTranslationSummary(
    val missingTerms: List<String>,
    val affectedSavedFoodCount: Int,
    val batchCount: Int
)

class FoodTranslationRepository(
    private val dao: TextTranslationDao,
    private val foodAiClient: FoodAiClient,
    private val clockMs: () -> Long = { System.currentTimeMillis() }
) {
    fun observeTranslationsMap(language: AppLanguage): Flow<Map<String, String>> {
        val effective = language.resolveEffective()
        if (effective == AppLanguage.EN) return flowOf(emptyMap())
        return dao.observeForLanguage(effective.code).map { list ->
            list.associate { it.sourceText to it.translatedText }
        }
    }

    suspend fun getTranslationsMap(language: AppLanguage): Map<String, String> {
        val effective = language.resolveEffective()
        if (effective == AppLanguage.EN) return emptyMap()
        return dao.getForLanguage(effective.code)
            .associate { it.sourceText to it.translatedText }
    }

    suspend fun saveTranslations(language: AppLanguage, pairs: Map<String, String>) {
        val effective = language.resolveEffective()
        if (effective == AppLanguage.EN || pairs.isEmpty()) return
        val now = clockMs()
        val entities = pairs.entries.mapNotNull { (src, dst) ->
            val key = canonicalKey(src)
            val value = canonicalKey(dst)
            if (key.isEmpty() || value.isEmpty()) null
            else TextTranslationEntity(
                sourceText = key,
                langCode = effective.code,
                translatedText = value,
                updatedAtEpochMs = now
            )
        }
        if (entities.isNotEmpty()) {
            dao.upsertAll(entities)
        }
    }

    suspend fun analyzeMissingSavedFoods(
        savedFoods: List<SavedFoodConversionEntity>,
        targetLanguage: AppLanguage
    ): MissingTranslationSummary {
        val effective = targetLanguage.resolveEffective()
        if (effective == AppLanguage.EN || savedFoods.isEmpty()) {
            return MissingTranslationSummary(
                missingTerms = emptyList(),
                affectedSavedFoodCount = 0,
                batchCount = 0
            )
        }
        val existing = getTranslationsMap(effective)
        val missingTerms = LinkedHashSet<String>()
        var affectedCount = 0
        for (item in savedFoods) {
            val nameKey = canonicalKey(item.displayName)
            val unitKey = canonicalKey(item.friendlyUnit)
            var itemNeedsTranslation = false
            if (nameKey.isNotEmpty() && !existing.containsKey(nameKey)) {
                missingTerms += nameKey
                itemNeedsTranslation = true
            }
            if (unitKey.isNotEmpty() && !existing.containsKey(unitKey)) {
                missingTerms += unitKey
                itemNeedsTranslation = true
            }
            if (itemNeedsTranslation) {
                affectedCount++
            }
        }
        val termList = missingTerms.toList()
        val batchCount = if (termList.isEmpty()) 0 else (termList.size + BATCH_SIZE - 1) / BATCH_SIZE
        return MissingTranslationSummary(
            missingTerms = termList,
            affectedSavedFoodCount = affectedCount,
            batchCount = batchCount
        )
    }

    suspend fun translateMissingSavedFoods(
        apiKey: String,
        provider: AiProvider,
        missingTerms: List<String>,
        targetLanguage: AppLanguage,
        onBatchProgress: (completedBatches: Int, totalBatches: Int) -> Unit = { _, _ -> }
    ) {
        val effective = targetLanguage.resolveEffective()
        if (effective == AppLanguage.EN || missingTerms.isEmpty()) return
        val chunks = missingTerms.chunked(BATCH_SIZE)
        onBatchProgress(0, chunks.size)
        for ((index, chunk) in chunks.withIndex()) {
            currentCoroutineContext().ensureActive()
            val translated = foodAiClient.translateFoodTerms(
                apiKey = apiKey,
                englishTerms = chunk,
                targetLanguage = effective,
                provider = provider
            )
            currentCoroutineContext().ensureActive()
            if (translated.isNotEmpty()) {
                saveTranslations(effective, translated)
            }
            onBatchProgress(index + 1, chunks.size)
        }
    }

    companion object {
        const val BATCH_SIZE = 60

        fun canonicalKey(text: String): String =
            text.trim().replace(Regex("\\s+"), " ")

        fun localize(englishText: String, translations: Map<String, String>): String {
            val key = canonicalKey(englishText)
            if (key.isEmpty()) return englishText
            return translations[key]?.takeIf { it.isNotBlank() } ?: englishText
        }

        fun sortByLocalizedName(
            items: List<SavedFoodConversionEntity>,
            translations: Map<String, String>,
            locale: Locale
        ): List<SavedFoodConversionEntity> {
            val collator = Collator.getInstance(locale).apply {
                strength = Collator.PRIMARY
            }
            return items.sortedWith { a, b ->
                val locA = localize(a.displayName, translations)
                val locB = localize(b.displayName, translations)
                val cmp = collator.compare(locA, locB)
                if (cmp != 0) cmp else a.displayName.lowercase(Locale.US).compareTo(b.displayName.lowercase(Locale.US))
            }
        }

        fun findLocalizedMatch(
            rawQuery: String,
            savedFoods: List<SavedFoodConversionEntity>,
            translations: Map<String, String>
        ): SavedFoodConversionEntity? {
            if (savedFoods.isEmpty()) return null
            val candidates = FoodNameNormalizer.candidateKeys(rawQuery)
            if (candidates.isNotEmpty()) {
                val byNorm = savedFoods.associateBy { it.normalizedName }
                for (candidate in candidates) {
                    val found = byNorm[candidate]
                    if (found != null) return found
                }
            }
            val cleanedQuery = canonicalKey(rawQuery).lowercase()
            if (cleanedQuery.isEmpty()) return null
            return savedFoods.firstOrNull { item ->
                val localized = localize(item.displayName, translations)
                canonicalKey(localized).lowercase() == cleanedQuery ||
                    canonicalKey(item.displayName).lowercase() == cleanedQuery
            }
        }
    }
}
