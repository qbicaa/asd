package com.polaraicoach.data.local

import com.polaraicoach.domain.analytics.SleepWiseAnalyzer
import com.polaraicoach.domain.model.AlertnessHour
import com.polaraicoach.domain.model.AlertnessPeriod
import com.polaraicoach.domain.model.AvailabilityStatus
import com.polaraicoach.domain.model.CircadianBedtime
import com.polaraicoach.domain.model.CardioLoadDay
import com.polaraicoach.domain.model.DailyActivity
import com.polaraicoach.domain.model.DataAvailability
import com.polaraicoach.domain.model.DataType
import com.polaraicoach.domain.model.Exercise
import com.polaraicoach.domain.model.HeartRateDay
import com.polaraicoach.domain.model.HeartRateSample
import com.polaraicoach.domain.model.HypnogramPoint
import com.polaraicoach.domain.model.NightlyRecharge
import com.polaraicoach.domain.model.SleepNight
import com.polaraicoach.domain.model.SleepStage
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime

private fun now() = System.currentTimeMillis()

private fun encodePairs(p: List<Pair<Int, Int>>) = p.joinToString(";") { "${it.first}:${it.second}" }
private fun decodePairs(s: String): List<Pair<Int, Int>> =
    if (s.isBlank()) emptyList() else s.split(';').mapNotNull { e ->
        val i = e.indexOf(':'); if (i <= 0) null else e.substring(0, i).toIntOrNull()?.let { a -> e.substring(i + 1).toIntOrNull()?.let { a to it } }
    }

private fun odt(s: String?) = s?.let { runCatching { OffsetDateTime.parse(it) }.getOrNull() }

fun DailyActivity.toEntity() = ActivityEntity(
    date.toString(), sourceId, steps, calories, activeCalories, activeDuration?.seconds, inactiveDuration?.seconds,
    distanceMeters, activityScore, inactivityAlerts, now(),
)

fun ActivityEntity.toDomain() = DailyActivity(
    LocalDate.parse(date), steps, calories, activeCalories, activeDurationSec?.let(Duration::ofSeconds),
    inactiveDurationSec?.let(Duration::ofSeconds), distanceMeters, activityScore, inactivityAlerts, sourceId,
)

fun SleepNight.toEntity() = SleepEntity(
    date.toString(), sourceId, start?.toString(), end?.toString(), lightSleepSec, deepSleepSec, remSleepSec, unrecognizedSec,
    continuity, continuityClass, sleepScore, sleepCharge, totalInterruptionSec, shortInterruptionSec, longInterruptionSec,
    sleepCycles, encodePairs(hypnogram.map { it.minuteOffset to it.stage.ordinal }), encodePairs(heartRateSamples), now(),
)

fun SleepEntity.toDomain() = SleepNight(
    LocalDate.parse(date), odt(start), odt(end), lightSec, deepSec, remSec, unrecognizedSec, continuity, continuityClass,
    sleepScore, sleepCharge, totalInterruptionSec, shortInterruptionSec, longInterruptionSec, sleepCycles,
    decodePairs(hypnogram).map { HypnogramPoint(it.first, SleepStage.entries.getOrElse(it.second) { SleepStage.UNKNOWN }) },
    decodePairs(hrSamples), sourceId,
)

fun NightlyRecharge.toEntity() = RechargeEntity(
    date.toString(), sourceId, heartRateAvg, beatToBeatAvgMs, hrvAvgMs, breathingRateAvg, nightlyRechargeStatus, ansCharge, ansChargeStatus, now(),
)

fun RechargeEntity.toDomain() = NightlyRecharge(
    LocalDate.parse(date), heartRateAvg, beatToBeatAvgMs, hrvAvgMs, breathingRateAvg, nightlyRechargeStatus, ansCharge, ansChargeStatus, sourceId,
)

fun HeartRateDay.toEntity() = HeartRateDayEntity(
    date.toString(), sourceId, encodePairs(samples.map { it.secondOfDay to it.bpm }), min, max, avg, now(),
)

fun HeartRateDayEntity.toDomain() = HeartRateDay(
    LocalDate.parse(date), decodePairs(samples).map { HeartRateSample(it.first, it.second) }, sourceId,
)

fun Exercise.toEntity() = ExerciseEntity(
    id, sourceId, start?.toString(), duration?.seconds, calories, distanceMeters, heartRateAvg, heartRateMax,
    trainingLoad, sport, detailedSport, now(),
)

fun ExerciseEntity.toDomain() = Exercise(
    id, odt(start), durationSec?.let(Duration::ofSeconds), calories, distanceMeters, heartRateAvg, heartRateMax,
    trainingLoad, sport, detailedSport, sourceId,
)

fun CardioLoadDay.toEntity() = CardioLoadEntity(date.toString(), sourceId, cardioLoad, strain, tolerance, ratio, status, now())
fun CardioLoadEntity.toDomain() = CardioLoadDay(LocalDate.parse(date), cardioLoad, strain, tolerance, ratio, status, sourceId)

fun DataAvailability.toEntity(sourceId: String) =
    AvailabilityEntity(type.name, sourceId, status.name, recordCount, checkedAt?.toEpochMilli(), detail)

fun AvailabilityEntity.toDomain(): DataAvailability? {
    val t = runCatching { DataType.valueOf(type) }.getOrNull() ?: return null
    val s = runCatching { AvailabilityStatus.valueOf(status) }.getOrDefault(AvailabilityStatus.ERROR)
    return DataAvailability(t, s, recordCount, checkedAt?.let(Instant::ofEpochMilli), detail)
}

fun AlertnessPeriod.toEntity() = AlertnessEntity(
    periodStart.toString(), sourceId, date.toString(), periodEnd?.toString(), sleepStart?.toString(), sleepEnd?.toString(),
    grade, gradeClassification, sleepInertia, resultType,
    hourly.joinToString(";") { "${it.start}|${it.rawLevel}" }, now(),
)

fun AlertnessEntity.toDomain(): AlertnessPeriod? {
    val start = odt(periodStart) ?: return null
    val hours = if (hourly.isBlank()) emptyList() else hourly.split(';').mapNotNull { e ->
        val i = e.indexOf('|'); if (i <= 0) return@mapNotNull null
        val t = odt(e.substring(0, i)) ?: return@mapNotNull null
        val raw = e.substring(i + 1)
        AlertnessHour(t, SleepWiseAnalyzer.alertnessLevel(raw), raw)
    }
    return AlertnessPeriod(start, odt(periodEnd), odt(sleepStart), odt(sleepEnd), grade, gradeClassification, sleepInertia, resultType, hours, sourceId)
}

fun CircadianBedtime.toEntity() = BedtimeEntity(
    periodStart.toString(), sourceId, periodStart.toLocalDate().toString(), periodEnd?.toString(), preferredStart?.toString(),
    preferredEnd?.toString(), gateStart?.toString(), gateEnd?.toString(), quality, resultType, now(),
)

fun BedtimeEntity.toDomain(): CircadianBedtime? {
    val start = odt(periodStart) ?: return null
    return CircadianBedtime(start, odt(periodEnd), odt(preferredStart), odt(preferredEnd), odt(gateStart), odt(gateEnd), quality, resultType, sourceId)
}
