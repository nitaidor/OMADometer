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

    override suspend fun insertAllIfAbsent(entities: List<SavedFoodConversionEntity>) {
        entities.forEach { entity ->
            if (!store.containsKey(entity.normalizedName)) {
                store[entity.normalizedName] = entity
            }
        }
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
    fun initialAiScan_doesNotOverwriteExistingSavedEntry_butAddsNewFoods() = runTest {
        val repo = FoodConversionRepository(FakeFoodConversionDao(), clockMs = { 1000L })

        // User customizes steak in their conversion chart
        val customSteak = FoodBaseline(1.0, "fillet", 250.0, "g", 500.0, 55.0, 0.0, 30.0)
        repo.saveFromAddLookup("Steak", customSteak)

        // Later AI scan returns steak with different numbers + a new food (Broccoli)
        val aiSteak = FoodBaseline(1.0, "piece", 150.0, "g", 300.0, 35.0, 0.0, 18.0)
        val aiBroccoli = FoodBaseline(1.0, "cup", 91.0, "g", 31.0, 2.5, 6.0, 0.4)
        repo.saveNewFromInitialAi(listOf("Steak" to aiSteak, "Broccoli" to aiBroccoli))

        // Existing Steak MUST preserve the user's custom units and macros!
        val steakHit = repo.findConversion("steak")
        assertNotNull(steakHit)
        assertEquals("fillet", steakHit!!.friendlyUnit)
        assertEquals(500.0, steakHit.baselineCalories, 0.001)

        // New Broccoli IS successfully added to the chart
        val broccoliHit = repo.findConversion("broccoli")
        assertNotNull(broccoliHit)
        assertEquals("cup", broccoliHit!!.friendlyUnit)
        assertEquals(31.0, broccoliHit.baselineCalories, 0.001)
    }

    @Test
    fun addLookup_matchesSingularPluralVariants() = runTest {
        val repo = FoodConversionRepository(FakeFoodConversionDao(), clockMs = { 1000L })

        val egg = FoodBaseline(1.0, "egg", 50.0, "g", 78.0, 6.3, 0.6, 5.3)
        repo.saveFromAddLookup("Boiled Eggs", egg)

        assertNotNull(repo.findConversion("boiled egg"))
        assertNotNull(repo.findConversion("Boiled   Eggs"))
        assertNull(repo.findConversion("Salmon"))
    }
}