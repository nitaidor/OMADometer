package com.omadometer.app.data.repository

import com.omadometer.app.data.local.FoodConversionDao
import com.omadometer.app.data.local.SavedFoodConversionEntity
import com.omadometer.app.domain.model.FoodBaseline
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

private class FakeFoodConversionDao : FoodConversionDao {
    private val store = LinkedHashMap<String, SavedFoodConversionEntity>()
    private val flow = MutableStateFlow<List<SavedFoodConversionEntity>>(emptyList())

    override fun observeAll(): Flow<List<SavedFoodConversionEntity>> =
        flow.map { list -> list.sortedBy { it.displayName.lowercase() } }

    override suspend fun findByNormalizedNames(keys: List<String>): List<SavedFoodConversionEntity> {
        return keys.mapNotNull { store[it] }
    }

    override suspend fun upsert(entity: SavedFoodConversionEntity) {
        store[entity.normalizedName] = entity
        flow.value = store.values.toList()
    }

    override suspend fun upsertAll(entities: List<SavedFoodConversionEntity>) {
        entities.forEach { store[it.normalizedName] = it }
        flow.value = store.values.toList()
    }

    override suspend fun deleteByNormalizedName(normalizedName: String) {
        store.remove(normalizedName)
        flow.value = store.values.toList()
    }

    override suspend fun clearAll() {
        store.clear()
        flow.value = emptyList()
    }
}

class FoodConversionCacheTest {

    @Test
    fun initialAiScan_overwritesExistingEntry_andAddLookupMatchesVariants() = runTest {
        val repo = FoodConversionRepository(FakeFoodConversionDao(), clockMs = { 1000L })

        val oldRice = FoodBaseline(3.0, "spoons", 30.0, "g", 39.0, 0.8, 8.4, 0.1)
        repo.saveFromAddLookup("Cooked Rice", oldRice)

        val newRice = FoodBaseline(1.0, "cup", 158.0, "g", 205.0, 4.3, 44.5, 0.4)
        repo.overwriteFromInitialAi(listOf("  cooked   rice " to newRice))

        val hit = repo.findConversion("COOKED RICE")
        assertNotNull(hit)
        assertEquals("cup", hit!!.friendlyUnit)
        assertEquals(205.0, hit.baselineCalories, 0.001)

        val egg = FoodBaseline(1.0, "egg", 50.0, "g", 78.0, 6.3, 0.6, 5.3)
        repo.saveFromAddLookup("Boiled Eggs", egg)

        assertNotNull(repo.findConversion("boiled egg"))
        assertNotNull(repo.findConversion("Boiled   Eggs"))
        assertNull(repo.findConversion("Salmon"))
    }
}