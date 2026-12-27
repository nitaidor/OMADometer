package com.omadometer.app.data.local

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation

@Entity(
    tableName = "meals",
    indices = [Index("dateIso")]
)
data class MealEntity(
    @PrimaryKey val id: String,
    val dateIso: String,          // Canonical "yyyy-MM-dd"
    val timestampEpochMs: Long,
    val minutesOfDay: Int,        // 0..1439
    val title: String,
    val thumbnailPath: String?,   // Local private JPEG path
    val sourceType: String        // "PHOTO_SCAN" | "TEXT_BATCH" | "MANUAL"
)

@Entity(
    tableName = "meal_items",
    foreignKeys = [
        ForeignKey(
            entity = MealEntity::class,
            parentColumns = ["id"],
            childColumns = ["mealId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("mealId")]
)
data class MealItemEntity(
    @PrimaryKey val id: String,
    val mealId: String,
    val sortOrder: Int,
    val name: String,
    val friendlyUnit: String,
    val baselineFriendlyAmount: Double,
    val detailedUnit: String,
    val baselineDetailedAmount: Double,
    val baselineCalories: Double,
    val baselineProteinGrams: Double,
    val baselineCarbsGrams: Double,
    val baselineFatGrams: Double,
    val scaleFactor: Double
)

data class MealWithItems(
    @Embedded val meal: MealEntity,
    @Relation(
        parentColumn = "id",
        entityColumn = "mealId"
    )
    val items: List<MealItemEntity>
)

@Entity(
    tableName = "activities",
    indices = [Index("dateIso")]
)
data class ActivityEntity(
    @PrimaryKey val id: String,
    val dateIso: String,          // Canonical "yyyy-MM-dd"
    val timestampEpochMs: Long,
    val minutesOfDay: Int,        // 0..1439
    val title: String,
    val caloriesBurned: Double,
    val notes: String? = null
)

@Entity(
    tableName = "weigh_ins",
    indices = [Index("dateIso")]
)
data class WeighInEntity(
    @PrimaryKey val id: String,
    val dateIso: String,          // Canonical "yyyy-MM-dd"
    val timestampEpochMs: Long,
    val minutesOfDay: Int,        // 0..1439
    val weightKg: Double
)

@Entity(tableName = "daily_day_snapshots")
data class DailyDaySnapshotEntity(
    @PrimaryKey val dateIso: String,  // "yyyy-MM-dd"
    val mode: String,                 // "OFF" | "SINGLE_MEAL_TIME" | "EATING_WINDOW"
    val startMinutesOfDay: Int,
    val endMinutesOfDay: Int?,
    val targetCalories: Int?,
    val targetProteinGrams: Int?,
    val targetCarbsGrams: Int?,
    val targetFatGrams: Int?,
    val targetCaloriesBurned: Int? = null,
    val restingCalories: Int? = null,
    val dailyDeficitTarget: Int? = null,
    val activityProteinPct: Int? = null,
    val activityCarbsPct: Int? = null,
    val activityFatPct: Int? = null,
    val eatingWindowsJson: String? = null
)

@Entity(tableName = "saved_food_conversions")
data class SavedFoodConversionEntity(
    @PrimaryKey val normalizedName: String,
    val displayName: String,
    val friendlyUnit: String,
    val baselineFriendlyAmount: Double,
    val detailedUnit: String,
    val baselineDetailedAmount: Double,
    val baselineCalories: Double,
    val baselineProteinGrams: Double,
    val baselineCarbsGrams: Double,
    val baselineFatGrams: Double,
    val updatedAtEpochMs: Long
)

@Entity(
    tableName = "text_translations",
    primaryKeys = ["sourceText", "langCode"],
    indices = [Index("langCode")]
)
data class TextTranslationEntity(
    val sourceText: String,
    val langCode: String,
    val translatedText: String,
    val updatedAtEpochMs: Long
)

@Entity(tableName = "daily_summaries")
data class DailySummaryEntity(
    @PrimaryKey val dateIso: String, // "yyyy-MM-dd"
    val headline: String,
    val overview: String,
    val dailyMeals: String,
    val scheduleAndTargets: String,
    val activity: String?,
    val weightAndGoal: String?,
    val actionableTipsJson: String,  // JSON array of strings
    val generatedAtEpochMs: Long,
    val languageCode: String,
    val followUpsJson: String = "[]"
)