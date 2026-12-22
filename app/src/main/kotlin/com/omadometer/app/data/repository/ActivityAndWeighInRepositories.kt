package com.omadometer.app.data.repository

import androidx.room.withTransaction
import com.omadometer.app.data.local.ActivityDao
import com.omadometer.app.data.local.ActivityEntity
import com.omadometer.app.data.local.DailyDaySnapshotDao
import com.omadometer.app.data.local.OmadDatabase
import com.omadometer.app.data.local.WeighInDao
import com.omadometer.app.data.local.WeighInEntity
import com.omadometer.app.domain.model.NutritionTargets
import com.omadometer.app.domain.model.OmadScheduleConfig
import kotlinx.coroutines.flow.Flow

class ActivityRepository(
    private val database: OmadDatabase,
    private val activityDao: ActivityDao = database.activityDao(),
    private val snapshotDao: DailyDaySnapshotDao = database.dailyDaySnapshotDao()
) {

    fun observeActivitiesForDate(dateIso: String): Flow<List<ActivityEntity>> =
        activityDao.observeActivitiesForDate(dateIso)

    fun observeActivitiesInRange(startDateIso: String, endDateIso: String): Flow<List<ActivityEntity>> =
        activityDao.observeActivitiesInRange(startDateIso, endDateIso)

    fun observeActivity(activityId: String): Flow<ActivityEntity?> =
        activityDao.observeActivity(activityId)

    suspend fun getActivity(activityId: String): ActivityEntity? =
        activityDao.getActivity(activityId)

    suspend fun saveActivity(
        activity: ActivityEntity,
        fallbackSchedule: OmadScheduleConfig,
        fallbackTargets: NutritionTargets
    ) {
        database.withTransaction {
            activityDao.upsertActivity(activity)
            snapshotDao.insertIfAbsent(
                MealRepository.createSnapshotEntity(activity.dateIso, fallbackSchedule, fallbackTargets)
            )
        }
    }

    suspend fun deleteActivity(activityId: String) {
        activityDao.deleteActivityById(activityId)
    }

    companion object {
        fun computeTotalBurned(activities: List<ActivityEntity>): Double {
            var burned = 0.0
            for (activity in activities) {
                burned += activity.caloriesBurned.coerceAtLeast(0.0)
            }
            return burned
        }
    }
}

class WeighInRepository(
    private val weighInDao: WeighInDao
) {

    fun observeWeighInsForDate(dateIso: String): Flow<List<WeighInEntity>> =
        weighInDao.observeWeighInsForDate(dateIso)

    fun observeLatestWeighInForDate(dateIso: String): Flow<WeighInEntity?> =
        weighInDao.observeLatestWeighInForDate(dateIso)

    fun observeLatestWeighInOverall(): Flow<WeighInEntity?> =
        weighInDao.observeLatestWeighInOverall()

    fun observeEarliestWeighInOverall(): Flow<WeighInEntity?> =
        weighInDao.observeEarliestWeighInOverall()

    fun observeWeighInsInRange(startDateIso: String, endDateIso: String): Flow<List<WeighInEntity>> =
        weighInDao.observeWeighInsInRange(startDateIso, endDateIso)

    fun observeLatestWeighInBefore(beforeDateIso: String): Flow<WeighInEntity?> =
        weighInDao.observeLatestWeighInBefore(beforeDateIso)

    fun observeEarliestDayWeighInAfter(afterDateIso: String): Flow<WeighInEntity?> =
        weighInDao.observeEarliestDayWeighInAfter(afterDateIso)

    suspend fun getLatestWeighInOverall(): WeighInEntity? =
        weighInDao.getLatestWeighInOverall()

    suspend fun getWeighIn(id: String): WeighInEntity? =
        weighInDao.getWeighIn(id)

    suspend fun saveWeighIn(weighIn: WeighInEntity) {
        weighInDao.upsertWeighIn(weighIn)
    }

    suspend fun deleteWeighIn(id: String) {
        weighInDao.deleteWeighInById(id)
    }
}