package com.polaraicoach.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface HealthDao {
    @Upsert suspend fun upsertActivities(items: List<ActivityEntity>)
    @Upsert suspend fun upsertSleep(items: List<SleepEntity>)
    @Upsert suspend fun upsertRecharge(items: List<RechargeEntity>)
    @Upsert suspend fun upsertHeartRate(items: List<HeartRateDayEntity>)
    @Upsert suspend fun upsertExercises(items: List<ExerciseEntity>)
    @Upsert suspend fun upsertCardioLoad(items: List<CardioLoadEntity>)
    @Upsert suspend fun upsertAlertness(items: List<AlertnessEntity>)
    @Upsert suspend fun upsertBedtimes(items: List<BedtimeEntity>)
    @Upsert suspend fun upsertAvailability(items: List<AvailabilityEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSyncLog(item: SyncLogEntity)

    @Query("SELECT * FROM daily_activity WHERE date >= :from ORDER BY date")
    fun activities(from: String): Flow<List<ActivityEntity>>

    @Query("SELECT * FROM sleep WHERE date >= :from ORDER BY date")
    fun sleep(from: String): Flow<List<SleepEntity>>

    @Query("SELECT * FROM nightly_recharge WHERE date >= :from ORDER BY date")
    fun recharge(from: String): Flow<List<RechargeEntity>>

    /** Samples are large; the snapshot only loads the last few days with samples. */
    @Query("SELECT * FROM heart_rate_day WHERE date >= :from ORDER BY date")
    fun heartRate(from: String): Flow<List<HeartRateDayEntity>>

    @Query("SELECT * FROM exercise WHERE start >= :from ORDER BY start")
    fun exercises(from: String): Flow<List<ExerciseEntity>>

    @Query("SELECT * FROM cardio_load WHERE date >= :from ORDER BY date")
    fun cardioLoad(from: String): Flow<List<CardioLoadEntity>>

    @Query("SELECT * FROM sleepwise_alertness WHERE date >= :from ORDER BY periodStart")
    fun alertness(from: String): Flow<List<AlertnessEntity>>

    @Query("SELECT * FROM sleepwise_bedtime WHERE date >= :from ORDER BY periodStart")
    fun bedtimes(from: String): Flow<List<BedtimeEntity>>

    @Query("SELECT date FROM heart_rate_day WHERE sourceId = :sourceId AND date >= :from")
    suspend fun heartRateDates(sourceId: String, from: String): List<String>

    @Query("SELECT * FROM data_availability")
    fun availability(): Flow<List<AvailabilityEntity>>

    @Query("SELECT * FROM sync_log ORDER BY startedAt DESC LIMIT 20")
    fun syncLog(): Flow<List<SyncLogEntity>>

    @Query("SELECT MAX(date) FROM daily_activity WHERE sourceId = :sourceId")
    suspend fun lastActivityDate(sourceId: String): String?

    @Query("SELECT MAX(date) FROM heart_rate_day WHERE sourceId = :sourceId")
    suspend fun lastHeartRateDate(sourceId: String): String?

    @Query("SELECT COUNT(*) FROM daily_activity") suspend fun countActivities(): Int
    @Query("SELECT COUNT(*) FROM sleep") suspend fun countSleep(): Int
    @Query("SELECT COUNT(*) FROM nightly_recharge") suspend fun countRecharge(): Int

    @Query("DELETE FROM sync_log WHERE id NOT IN (SELECT id FROM sync_log ORDER BY startedAt DESC LIMIT 50)")
    suspend fun trimSyncLog()
}
