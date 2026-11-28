package com.polaraicoach.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "daily_activity", primaryKeys = ["date", "sourceId"])
data class ActivityEntity(
    val date: String,
    val sourceId: String,
    val steps: Int?,
    val calories: Int?,
    val activeCalories: Int?,
    val activeDurationSec: Long?,
    val inactiveDurationSec: Long?,
    val distanceMeters: Double?,
    val activityScore: Double?,
    val inactivityAlerts: Int?,
    val updatedAt: Long,
)

@Entity(tableName = "sleep", primaryKeys = ["date", "sourceId"])
data class SleepEntity(
    val date: String,
    val sourceId: String,
    val start: String?,
    val end: String?,
    val lightSec: Int?,
    val deepSec: Int?,
    val remSec: Int?,
    val unrecognizedSec: Int?,
    val continuity: Double?,
    val continuityClass: Int?,
    val sleepScore: Int?,
    val sleepCharge: Int?,
    val totalInterruptionSec: Int?,
    val shortInterruptionSec: Int?,
    val longInterruptionSec: Int?,
    val sleepCycles: Int?,
    /** "offset:stage;offset:stage" */
    val hypnogram: String,
    /** "offset:bpm;offset:bpm" */
    val hrSamples: String,
    val updatedAt: Long,
)

@Entity(tableName = "nightly_recharge", primaryKeys = ["date", "sourceId"])
data class RechargeEntity(
    val date: String,
    val sourceId: String,
    val heartRateAvg: Int?,
    val beatToBeatAvgMs: Int?,
    val hrvAvgMs: Int?,
    val breathingRateAvg: Double?,
    val nightlyRechargeStatus: Int?,
    val ansCharge: Double?,
    val ansChargeStatus: Int?,
    val updatedAt: Long,
)

@Entity(tableName = "heart_rate_day", primaryKeys = ["date", "sourceId"])
data class HeartRateDayEntity(
    val date: String,
    val sourceId: String,
    /** "secondOfDay:bpm;..." */
    val samples: String,
    val minBpm: Int?,
    val maxBpm: Int?,
    val avgBpm: Double?,
    val updatedAt: Long,
)

@Entity(tableName = "exercise")
data class ExerciseEntity(
    @PrimaryKey val id: String,
    val sourceId: String,
    val start: String?,
    val durationSec: Long?,
    val calories: Int?,
    val distanceMeters: Double?,
    val heartRateAvg: Int?,
    val heartRateMax: Int?,
    val trainingLoad: Double?,
    val sport: String?,
    val detailedSport: String?,
    val updatedAt: Long,
)

@Entity(tableName = "cardio_load", primaryKeys = ["date", "sourceId"])
data class CardioLoadEntity(
    val date: String,
    val sourceId: String,
    val cardioLoad: Double?,
    val strain: Double?,
    val tolerance: Double?,
    val ratio: Double?,
    val status: String?,
    val updatedAt: Long,
)

@Entity(tableName = "data_availability", primaryKeys = ["type", "sourceId"])
data class AvailabilityEntity(
    val type: String,
    val sourceId: String,
    val status: String,
    val recordCount: Int,
    val checkedAt: Long?,
    val detail: String?,
)

@Entity(tableName = "sync_log")
data class SyncLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sourceId: String,
    val startedAt: Long,
    val finishedAt: Long,
    val success: Boolean,
    val summary: String,
)

@Entity(tableName = "sleepwise_alertness", primaryKeys = ["periodStart", "sourceId"])
data class AlertnessEntity(
    val periodStart: String,
    val sourceId: String,
    val date: String,
    val periodEnd: String?,
    val sleepStart: String?,
    val sleepEnd: String?,
    val grade: Double?,
    val gradeClassification: String?,
    val sleepInertia: String?,
    val resultType: String?,
    /** "isoStart|RAW_LEVEL;..." */
    val hourly: String,
    val updatedAt: Long,
)

@Entity(tableName = "sleepwise_bedtime", primaryKeys = ["periodStart", "sourceId"])
data class BedtimeEntity(
    val periodStart: String,
    val sourceId: String,
    val date: String,
    val periodEnd: String?,
    val preferredStart: String?,
    val preferredEnd: String?,
    val gateStart: String?,
    val gateEnd: String?,
    val quality: String?,
    val resultType: String?,
    val updatedAt: Long,
)
