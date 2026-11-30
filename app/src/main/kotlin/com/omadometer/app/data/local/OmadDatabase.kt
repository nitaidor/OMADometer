package com.omadometer.app.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        MealEntity::class,
        MealItemEntity::class,
        DailyDaySnapshotEntity::class,
        SavedFoodConversionEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class OmadDatabase : RoomDatabase() {
    abstract fun mealDao(): MealDao
    abstract fun dailyDaySnapshotDao(): DailyDaySnapshotDao
    abstract fun foodConversionDao(): FoodConversionDao

    companion object {
        fun create(context: Context): OmadDatabase {
            return Room.databaseBuilder(
                context.applicationContext,
                OmadDatabase::class.java,
                "omadometer.db"
            ).build()
        }
    }
}
