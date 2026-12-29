package com.omadometer.app.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        MealEntity::class,
        MealItemEntity::class,
        DailyDaySnapshotEntity::class,
        SavedFoodConversionEntity::class,
        ActivityEntity::class,
        WeighInEntity::class,
        TextTranslationEntity::class,
        DailySummaryEntity::class
    ],
    version = OmadDatabase.DATABASE_VERSION,
    exportSchema = false
)
abstract class OmadDatabase : RoomDatabase() {
    abstract fun mealDao(): MealDao
    abstract fun activityDao(): ActivityDao
    abstract fun weighInDao(): WeighInDao
    abstract fun dailyDaySnapshotDao(): DailyDaySnapshotDao
    abstract fun foodConversionDao(): FoodConversionDao
    abstract fun textTranslationDao(): TextTranslationDao
    abstract fun dailySummaryDao(): DailySummaryDao

    companion object {
        const val DATABASE_VERSION = 8

        val MIGRATION_1_2: Migration = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `activities` (
                        `id` TEXT NOT NULL,
                        `dateIso` TEXT NOT NULL,
                        `timestampEpochMs` INTEGER NOT NULL,
                        `minutesOfDay` INTEGER NOT NULL,
                        `title` TEXT NOT NULL,
                        `caloriesBurned` REAL NOT NULL,
                        `notes` TEXT,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_activities_dateIso` ON `activities` (`dateIso`)"
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `weigh_ins` (
                        `id` TEXT NOT NULL,
                        `dateIso` TEXT NOT NULL,
                        `timestampEpochMs` INTEGER NOT NULL,
                        `minutesOfDay` INTEGER NOT NULL,
                        `weightKg` REAL NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_weigh_ins_dateIso` ON `weigh_ins` (`dateIso`)"
                )
                db.execSQL(
                    "ALTER TABLE `daily_day_snapshots` ADD COLUMN `targetCaloriesBurned` INTEGER"
                )
            }
        }

        val MIGRATION_2_3: Migration = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `text_translations` (
                        `sourceText` TEXT NOT NULL,
                        `langCode` TEXT NOT NULL,
                        `translatedText` TEXT NOT NULL,
                        `updatedAtEpochMs` INTEGER NOT NULL,
                        PRIMARY KEY(`sourceText`, `langCode`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_text_translations_langCode` ON `text_translations` (`langCode`)"
                )
            }
        }

        val MIGRATION_3_4: Migration = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `daily_summaries` (
                        `dateIso` TEXT NOT NULL,
                        `headline` TEXT NOT NULL,
                        `overview` TEXT NOT NULL,
                        `dailyMeals` TEXT NOT NULL,
                        `scheduleAndTargets` TEXT NOT NULL,
                        `activity` TEXT,
                        `weightAndGoal` TEXT,
                        `actionableTipsJson` TEXT NOT NULL,
                        `generatedAtEpochMs` INTEGER NOT NULL,
                        `languageCode` TEXT NOT NULL,
                        PRIMARY KEY(`dateIso`)
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_4_5: Migration = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE `daily_summaries` ADD COLUMN `followUpsJson` TEXT NOT NULL DEFAULT '[]'"
                )
            }
        }

        val MIGRATION_5_6: Migration = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE `daily_day_snapshots` ADD COLUMN `restingCalories` INTEGER"
                )
                db.execSQL(
                    "ALTER TABLE `daily_day_snapshots` ADD COLUMN `dailyDeficitTarget` INTEGER"
                )
            }
        }

        val MIGRATION_6_7: Migration = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE `daily_day_snapshots` ADD COLUMN `activityProteinPct` INTEGER"
                )
                db.execSQL(
                    "ALTER TABLE `daily_day_snapshots` ADD COLUMN `activityCarbsPct` INTEGER"
                )
                db.execSQL(
                    "ALTER TABLE `daily_day_snapshots` ADD COLUMN `activityFatPct` INTEGER"
                )
            }
        }

        val MIGRATION_7_8: Migration = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE `daily_day_snapshots` ADD COLUMN `eatingWindowsJson` TEXT"
                )
            }
        }

        fun create(context: Context): OmadDatabase {
            return Room.databaseBuilder(
                context.applicationContext,
                OmadDatabase::class.java,
                "omadometer.db"
            )
                .addMigrations(
                    MIGRATION_1_2,
                    MIGRATION_2_3,
                    MIGRATION_3_4,
                    MIGRATION_4_5,
                    MIGRATION_5_6,
                    MIGRATION_6_7,
                    MIGRATION_7_8
                )
                .build()
        }
    }
}