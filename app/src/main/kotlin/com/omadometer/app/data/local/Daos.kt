package com.omadometer.app.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface MealDao {

    @Transaction
    @Query("SELECT * FROM meals WHERE dateIso = :dateIso ORDER BY minutesOfDay ASC, timestampEpochMs ASC")
    fun observeMealsWithItemsForDate(dateIso: String): Flow<List<MealWithItems>>

    @Transaction
    @Query("SELECT * FROM meals WHERE dateIso BETWEEN :startDateIso AND :endDateIso ORDER BY dateIso ASC, minutesOfDay ASC")
    fun observeMealsWithItemsInRange(startDateIso: String, endDateIso: String): Flow<List<MealWithItems>>

    @Transaction
    @Query("SELECT * FROM meals WHERE id = :mealId LIMIT 1")
    fun observeMealWithItems(mealId: String): Flow<MealWithItems?>

    @Transaction
    @Query("SELECT * FROM meals WHERE id = :mealId LIMIT 1")
    suspend fun getMealWithItems(mealId: String): MealWithItems?

    @Query("SELECT * FROM meals WHERE id = :mealId LIMIT 1")
    suspend fun getMeal(mealId: String): MealEntity?

    @Query("SELECT MIN(dateIso) FROM meals")
    suspend fun getEarliestMealDate(): String?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMeal(meal: MealEntity)

    @Query("DELETE FROM meal_items WHERE mealId = :mealId")
    suspend fun deleteItemsForMeal(mealId: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertItems(items: List<MealItemEntity>)

    @Transaction
    suspend fun saveMealWithItems(meal: MealEntity, items: List<MealItemEntity>) {
        upsertMeal(meal)
        deleteItemsForMeal(meal.id)
        if (items.isNotEmpty()) {
            insertItems(items)
        }
    }

    @Query("DELETE FROM meals WHERE id = :mealId")
    suspend fun deleteMealById(mealId: String)
}

@Dao
interface ActivityDao {

    @Query("SELECT * FROM activities WHERE dateIso = :dateIso ORDER BY minutesOfDay ASC, timestampEpochMs ASC")
    fun observeActivitiesForDate(dateIso: String): Flow<List<ActivityEntity>>

    @Query("SELECT * FROM activities WHERE dateIso BETWEEN :startDateIso AND :endDateIso ORDER BY dateIso ASC, minutesOfDay ASC, timestampEpochMs ASC")
    fun observeActivitiesInRange(startDateIso: String, endDateIso: String): Flow<List<ActivityEntity>>

    @Query("SELECT * FROM activities WHERE id = :activityId LIMIT 1")
    fun observeActivity(activityId: String): Flow<ActivityEntity?>

    @Query("SELECT * FROM activities WHERE id = :activityId LIMIT 1")
    suspend fun getActivity(activityId: String): ActivityEntity?

    @Query("SELECT MIN(dateIso) FROM activities")
    suspend fun getEarliestActivityDate(): String?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertActivity(activity: ActivityEntity)

    @Query("DELETE FROM activities WHERE id = :activityId")
    suspend fun deleteActivityById(activityId: String)
}

@Dao
interface WeighInDao {

    @Query("SELECT * FROM weigh_ins WHERE dateIso = :dateIso ORDER BY minutesOfDay DESC, timestampEpochMs DESC")
    fun observeWeighInsForDate(dateIso: String): Flow<List<WeighInEntity>>

    @Query("SELECT * FROM weigh_ins WHERE dateIso = :dateIso ORDER BY minutesOfDay DESC, timestampEpochMs DESC LIMIT 1")
    fun observeLatestWeighInForDate(dateIso: String): Flow<WeighInEntity?>

    @Query("SELECT * FROM weigh_ins ORDER BY dateIso DESC, minutesOfDay DESC, timestampEpochMs DESC LIMIT 1")
    fun observeLatestWeighInOverall(): Flow<WeighInEntity?>

    @Query("SELECT * FROM weigh_ins WHERE dateIso BETWEEN :startDateIso AND :endDateIso ORDER BY dateIso ASC, minutesOfDay ASC, timestampEpochMs ASC")
    fun observeWeighInsInRange(startDateIso: String, endDateIso: String): Flow<List<WeighInEntity>>

    @Query("SELECT * FROM weigh_ins WHERE dateIso < :beforeDateIso ORDER BY dateIso DESC, minutesOfDay DESC, timestampEpochMs DESC LIMIT 1")
    fun observeLatestWeighInBefore(beforeDateIso: String): Flow<WeighInEntity?>

    @Query(
        "SELECT * FROM weigh_ins " +
            "WHERE dateIso = (SELECT MIN(dateIso) FROM weigh_ins WHERE dateIso > :afterDateIso) " +
            "ORDER BY minutesOfDay DESC, timestampEpochMs DESC LIMIT 1"
    )
    fun observeEarliestDayWeighInAfter(afterDateIso: String): Flow<WeighInEntity?>

    @Query("SELECT * FROM weigh_ins ORDER BY dateIso DESC, minutesOfDay DESC, timestampEpochMs DESC LIMIT 1")
    suspend fun getLatestWeighInOverall(): WeighInEntity?

    @Query("SELECT * FROM weigh_ins WHERE id = :id LIMIT 1")
    suspend fun getWeighIn(id: String): WeighInEntity?

    @Query("SELECT MIN(dateIso) FROM weigh_ins")
    suspend fun getEarliestWeighInDate(): String?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertWeighIn(weighIn: WeighInEntity)

    @Query("DELETE FROM weigh_ins WHERE id = :id")
    suspend fun deleteWeighInById(id: String)
}

@Dao
interface DailyDaySnapshotDao {

    @Query("SELECT * FROM daily_day_snapshots WHERE dateIso = :dateIso LIMIT 1")
    fun observeSnapshot(dateIso: String): Flow<DailyDaySnapshotEntity?>

    @Query("SELECT * FROM daily_day_snapshots WHERE dateIso BETWEEN :startDateIso AND :endDateIso")
    fun observeSnapshotsInRange(startDateIso: String, endDateIso: String): Flow<List<DailyDaySnapshotEntity>>

    @Query("SELECT * FROM daily_day_snapshots WHERE dateIso = :dateIso LIMIT 1")
    suspend fun getSnapshot(dateIso: String): DailyDaySnapshotEntity?

    @Query("SELECT MIN(dateIso) FROM daily_day_snapshots")
    suspend fun getEarliestSnapshotDate(): String?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSnapshot(snapshot: DailyDaySnapshotEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIfAbsent(snapshot: DailyDaySnapshotEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAllIfAbsent(snapshots: List<DailyDaySnapshotEntity>)
}

@Dao
interface FoodConversionDao {

    @Query("SELECT * FROM saved_food_conversions ORDER BY displayName COLLATE NOCASE ASC")
    fun observeAll(): Flow<List<SavedFoodConversionEntity>>

    @Query("SELECT * FROM saved_food_conversions WHERE normalizedName IN (:keys)")
    suspend fun findByNormalizedNames(keys: List<String>): List<SavedFoodConversionEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: SavedFoodConversionEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entities: List<SavedFoodConversionEntity>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAllIfAbsent(entities: List<SavedFoodConversionEntity>)

    @Query("DELETE FROM saved_food_conversions WHERE normalizedName = :normalizedName")
    suspend fun deleteByNormalizedName(normalizedName: String)

    @Query("DELETE FROM saved_food_conversions")
    suspend fun clearAll()
}

@Dao
interface TextTranslationDao {

    @Query("SELECT * FROM text_translations WHERE langCode = :langCode")
    fun observeForLanguage(langCode: String): Flow<List<TextTranslationEntity>>

    @Query("SELECT * FROM text_translations WHERE langCode = :langCode")
    suspend fun getForLanguage(langCode: String): List<TextTranslationEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entities: List<TextTranslationEntity>)
}