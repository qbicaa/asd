package com.polaraicoach.domain.model

import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime

/**
 * Domain models are source-agnostic. Every value that a device/API may not deliver is nullable:
 * `null` means "not provided by the source", never "zero".
 */

data class DailyActivity(
    val date: LocalDate,
    val steps: Int?,
    val calories: Int?,
    val activeCalories: Int?,
    val activeDuration: Duration?,
    val inactiveDuration: Duration?,
    val distanceMeters: Double?,
    val activityScore: Double?,
    val inactivityAlerts: Int?,
    val sourceId: String,
)

enum class SleepStage { WAKE, REM, LIGHT, DEEP, UNKNOWN }

data class HypnogramPoint(val minuteOffset: Int, val stage: SleepStage)

data class SleepNight(
    val date: LocalDate,
    val start: OffsetDateTime?,
    val end: OffsetDateTime?,
    val lightSleepSec: Int?,
    val deepSleepSec: Int?,
    val remSleepSec: Int?,
    val unrecognizedSec: Int?,
    val continuity: Double?,
    val continuityClass: Int?,
    val sleepScore: Int?,
    val sleepCharge: Int?,
    val totalInterruptionSec: Int?,
    val shortInterruptionSec: Int?,
    val longInterruptionSec: Int?,
    val sleepCycles: Int?,
    val hypnogram: List<HypnogramPoint>,
    val heartRateSamples: List<Pair<Int, Int>>, // minute offset from start -> bpm
    val sourceId: String,
) {
    /** Total sleep time = light + deep + REM (+ unrecognized), as Polar defines actual sleep. */
    val totalSleepSec: Int?
        get() {
            val parts = listOf(lightSleepSec, deepSleepSec, remSleepSec)
            if (parts.all { it == null }) return null
            return parts.sumOf { it ?: 0 } + (unrecognizedSec ?: 0)
        }

    val timeInBedSec: Long?
        get() = if (start != null && end != null) Duration.between(start, end).seconds else null

    val efficiency: Double?
        get() {
            val tst = totalSleepSec ?: return null
            val tib = timeInBedSec ?: return null
            return if (tib > 0) tst.toDouble() / tib else null
        }
}

data class NightlyRecharge(
    val date: LocalDate,
    val heartRateAvg: Int?,
    val beatToBeatAvgMs: Int?,
    val hrvAvgMs: Int?,
    val breathingRateAvg: Double?,
    val nightlyRechargeStatus: Int?,
    val ansCharge: Double?,
    val ansChargeStatus: Int?,
    val sourceId: String,
)

data class HeartRateSample(val secondOfDay: Int, val bpm: Int)

data class HeartRateDay(
    val date: LocalDate,
    val samples: List<HeartRateSample>,
    val sourceId: String,
) {
    val min: Int? get() = samples.minOfOrNull { it.bpm }
    val max: Int? get() = samples.maxOfOrNull { it.bpm }
    val avg: Double? get() = if (samples.isEmpty()) null else samples.map { it.bpm }.average()
}

data class Exercise(
    val id: String,
    val start: OffsetDateTime?,
    val duration: Duration?,
    val calories: Int?,
    val distanceMeters: Double?,
    val heartRateAvg: Int?,
    val heartRateMax: Int?,
    val trainingLoad: Double?,
    val sport: String?,
    val detailedSport: String?,
    val sourceId: String,
) {
    val date: LocalDate? get() = start?.toLocalDate()
}

data class CardioLoadDay(
    val date: LocalDate,
    val cardioLoad: Double?,
    val strain: Double?,
    val tolerance: Double?,
    val ratio: Double?,
    val status: String?,
    val sourceId: String,
)

/** Everything the analytics engine needs, loaded from local storage. */
data class HealthSnapshot(
    val activities: List<DailyActivity> = emptyList(),
    val sleep: List<SleepNight> = emptyList(),
    val recharge: List<NightlyRecharge> = emptyList(),
    val heartRate: List<HeartRateDay> = emptyList(),
    val exercises: List<Exercise> = emptyList(),
    val cardioLoad: List<CardioLoadDay> = emptyList(),
    val alertness: List<AlertnessPeriod> = emptyList(),
    val bedtimes: List<CircadianBedtime> = emptyList(),
    val availability: List<DataAvailability> = emptyList(),
    val lastSync: Instant? = null,
)

/** Data categories that a source may (or may not) deliver for a given device. */
enum class DataType(val labelPl: String) {
    DAILY_ACTIVITY("Aktywność dzienna"),
    SLEEP("Sen (Sleep Plus Stages)"),
    NIGHTLY_RECHARGE("Nightly Recharge / HRV"),
    CONTINUOUS_HR("Tętno 24/7"),
    EXERCISES("Treningi"),
    CARDIO_LOAD("Cardio Load"),
    SLEEPWISE("SleepWise (czujność)"),
    SKIN_TEMPERATURE("Temperatura skóry"),
    SPO2("SpO2"),
    ECG("EKG"),
}

enum class AvailabilityStatus(val labelPl: String) {
    AVAILABLE("Dostępne"),
    NO_DATA("Brak danych z urządzenia"),
    NOT_AUTHORIZED("Brak zgody / autoryzacji"),
    NOT_SUPPORTED("Niedostępne w API"),
    ERROR("Błąd pobierania"),
    NOT_CHECKED("Nie sprawdzono"),
}

data class DataAvailability(
    val type: DataType,
    val status: AvailabilityStatus,
    val recordCount: Int,
    val checkedAt: Instant?,
    val detail: String?,
)

/** Polar SleepWise alertness prediction for one wake period (after one sleep). */
data class AlertnessPeriod(
    val periodStart: OffsetDateTime,
    val periodEnd: OffsetDateTime?,
    val sleepStart: OffsetDateTime?,
    val sleepEnd: OffsetDateTime?,
    val grade: Double?,
    /** Raw Polar enum, e.g. GRADE_CLASSIFICATION_WEAK. */
    val gradeClassification: String?,
    /** Raw Polar enum, e.g. SLEEP_INERTIA_MODERATE. */
    val sleepInertia: String?,
    /** ALERTNESS_TYPE_HISTORY or ..._PREDICTION */
    val resultType: String?,
    val hourly: List<AlertnessHour>,
    val sourceId: String,
) {
    val date: LocalDate get() = periodStart.toLocalDate()
}

data class AlertnessHour(val start: OffsetDateTime, val level: Int?, val rawLevel: String)

/** Polar SleepWise circadian bedtime: the recommended sleep window ("sleep gate"). */
data class CircadianBedtime(
    val periodStart: OffsetDateTime,
    val periodEnd: OffsetDateTime?,
    val preferredStart: OffsetDateTime?,
    val preferredEnd: OffsetDateTime?,
    val gateStart: OffsetDateTime?,
    val gateEnd: OffsetDateTime?,
    /** Raw enum, e.g. CIRCADIAN_BEDTIME_QUALITY_COMPROMISED */
    val quality: String?,
    /** CIRCADIAN_BEDTIME_TYPE_HISTORY or CIRCADIAN_BEDTIME_TYPE_PREDICTION */
    val resultType: String?,
    val sourceId: String,
) {
    val isPrediction: Boolean get() = resultType?.contains("PREDICTION") == true
}
