package com.omadometer.app.data.repository

import com.omadometer.app.data.local.FoodConversionDao
import com.omadometer.app.data.local.SavedFoodConversionEntity
import com.omadometer.app.domain.logic.FoodNameNormalizer
import com.omadometer.app.domain.model.FoodBaseline
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first

interface FoodConversionStore {
    fun observeAll(): Flow<List<SavedFoodConversionEntity>>
    suspend fun getAllList(): List<SavedFoodConversionEntity>
    suspend fun findConversion(rawName: String): SavedFoodConversionEntity?
    suspend fun saveNewFromInitialAi(items: List<Pair<String, FoodBaseline>>)
    suspend fun overwriteFromInitialAi(items: List<Pair<String, FoodBaseline>>) {
        saveNewFromInitialAi(items)
    }
    suspend fun saveFromAddLookup(rawName: String, baseline: FoodBaseline)
    suspend fun deleteEntry(normalizedName: String)
    suspend fun clearAll()
}

class FoodConversionRepository(
    private val dao: FoodConversionDao,
    private val clockMs: () -> Long = { System.currentTimeMillis() }
) : FoodConversionStore {

    override fun observeAll(): Flow<List<SavedFoodConversionEntity>> = dao.observeAll()

    override suspend fun getAllList(): List<SavedFoodConversionEntity> = dao.observeAll().first()

    override suspend fun findConversion(rawName: String): SavedFoodConversionEntity? {
        val candidates = FoodNameNormalizer.candidateKeys(rawName)
        if (candidates.isEmpty()) return null
        val matches = dao.findByNormalizedNames(candidates)
        if (matches.isEmpty()) return null
        val byKey = matches.associateBy { it.normalizedName }
        for (candidate in candidates) {
            val found = byKey[candidate]
            if (found != null) return found
        }
        return matches.firstOrNull()
    }

    /**
     * Initial Photo Scan and Batch Text entries now ONLY insert new foods.
     * Any food already saved in your conversion chart is preserved and NEVER overwritten.
     */
    override suspend fun saveNewFromInitialAi(items: List<Pair<String, FoodBaseline>>) {
        val now = clockMs()
        val entities = items.mapNotNull { (rawName, baseline) ->
            toEntity(rawName, baseline, now)
        }
        if (entities.isNotEmpty()) {
            dao.insertAllIfAbsent(entities)
        }
    }

    /**
     * When adding an item or editing an entry in the conversion chart,
     * this updates or creates the saved ratio locally.
     */
    override suspend fun saveFromAddLookup(rawName: String, baseline: FoodBaseline) {
        val entity = toEntity(rawName, baseline, clockMs()) ?: return
        dao.upsert(entity)
    }

    override suspend fun deleteEntry(normalizedName: String) {
        dao.deleteByNormalizedName(normalizedName)
    }

    override suspend fun clearAll() {
        dao.clearAll()
    }

    private fun toEntity(
        rawName: String,
        baseline: FoodBaseline,
        timestampMs: Long
    ): SavedFoodConversionEntity? {
        val normalized = FoodNameNormalizer.normalize(rawName)
        if (normalized.isEmpty()) return null
        val safe = baseline.sanitized()
        return SavedFoodConversionEntity(
            normalizedName = normalized,
            displayName = rawName.trim().replace(Regex("\\s+"), " "),
            friendlyUnit = safe.friendlyUnit,
            baselineFriendlyAmount = safe.friendlyAmount,
            detailedUnit = safe.detailedUnit,
            baselineDetailedAmount = safe.detailedAmount,
            baselineCalories = safe.calories,
            baselineProteinGrams = safe.proteinGrams,
            baselineCarbsGrams = safe.carbsGrams,
            baselineFatGrams = safe.fatGrams,
            updatedAtEpochMs = timestampMs
        )
    }
}

fun SavedFoodConversionEntity.toBaseline(): FoodBaseline = FoodBaseline(
    friendlyAmount = baselineFriendlyAmount,
    friendlyUnit = friendlyUnit,
    detailedAmount = baselineDetailedAmount,
    detailedUnit = detailedUnit,
    calories = baselineCalories,
    proteinGrams = baselineProteinGrams,
    carbsGrams = baselineCarbsGrams,
    fatGrams = baselineFatGrams
).sanitized()