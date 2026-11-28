package com.polaraicoach.data.remote.polar

import com.polaraicoach.domain.model.AlertnessHour
import com.polaraicoach.domain.model.AlertnessPeriod
import com.polaraicoach.domain.model.CardioLoadDay
import com.polaraicoach.domain.model.CircadianBedtime
import com.polaraicoach.domain.model.DailyActivity
import com.polaraicoach.domain.model.Exercise
import com.polaraicoach.domain.model.HeartRateDay
import com.polaraicoach.domain.model.HeartRateSample
import com.polaraicoach.domain.model.HypnogramPoint
import com.polaraicoach.domain.model.NightlyRecharge
import com.polaraicoach.domain.model.SleepNight
import com.polaraicoach.domain.model.SleepStage
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZoneOffset

/**
 * Lenient JSON -> domain parsing. Missing fields stay null (never defaulted to 0) so that the UI can
 * show "brak danych" instead of fabricated numbers.
 */
object PolarParsers {
    const val SOURCE = "polar"

    // ---------- helpers ----------
    private fun JsonObject.f(name: String): JsonElement? {
        val v = this[name] ?: this[name.replace('_', '-')] ?: this[name.replace('-', '_')]
        return if (v is JsonNull) null else v
    }
    private fun JsonObject.str(n: String): String? = (f(n) as? JsonPrimitive)?.takeIf { it.isString || it.content.isNotEmpty() }?.content
    private fun JsonObject.int(n: String): Int? = (f(n) as? JsonPrimitive)?.let { it.intOrNull ?: it.doubleOrNull?.toInt() }
    private fun JsonObject.dbl(n: String): Double? = (f(n) as? JsonPrimitive)?.doubleOrNull
    private fun JsonObject.obj(n: String): JsonObject? = f(n) as? JsonObject
    private fun JsonObject.bool(n: String): Boolean? = (f(n) as? JsonPrimitive)?.booleanOrNull

    /** Extracts the list from either a bare array or an object wrapper like {"nights":[...]}. */
    fun list(root: JsonElement?, vararg wrapperKeys: String): List<JsonObject> = when (root) {
        is JsonArray -> root.filterIsInstance<JsonObject>()
        is JsonObject -> wrapperKeys.firstNotNullOfOrNull { root[it] as? JsonArray }?.filterIsInstance<JsonObject>()
            ?: root.values.firstOrNull { it is JsonArray }?.let { (it as JsonArray).filterIsInstance<JsonObject>() }
            ?: emptyList()
        else -> emptyList()
    }

    fun duration(s: String?): Duration? = s?.let { runCatching { Duration.parse(it) }.getOrNull() }

    fun dateTime(s: String?, utcOffsetMin: Int? = null): OffsetDateTime? {
        if (s.isNullOrBlank()) return null
        runCatching { return OffsetDateTime.parse(s) }
        return runCatching {
            val ldt = LocalDateTime.parse(s.removeSuffix("Z"))
            val off = utcOffsetMin?.let { ZoneOffset.ofTotalSeconds(it * 60) } ?: ZoneId.systemDefault().rules.getOffset(ldt)
            ldt.atOffset(off)
        }.getOrNull()
    }

    private fun date(s: String?): LocalDate? = s?.let { runCatching { LocalDate.parse(it.take(10)) }.getOrNull() }

    // ---------- daily activity ----------
    fun activity(o: JsonObject): DailyActivity? {
        val d = date(o.str("date")) ?: dateTime(o.str("start-time"))?.toLocalDate() ?: return null
        return DailyActivity(
            date = d,
            steps = o.int("steps") ?: o.int("active-steps"),
            calories = o.int("calories"),
            activeCalories = o.int("active-calories"),
            activeDuration = duration(o.str("active-duration") ?: o.str("duration")),
            inactiveDuration = duration(o.str("inactive-duration")),
            distanceMeters = o.dbl("distance-from-steps"),
            activityScore = o.dbl("daily-activity"),
            inactivityAlerts = o.int("inactivity-alert-count"),
            sourceId = SOURCE,
        )
    }

    // ---------- sleep ----------
    /** Polar hypnogram codes: 0 WAKE, 1 REM, 2 LIGHTER NON-REM, 3 LIGHT NON-REM, 4 DEEP NON-REM, 5 UNKNOWN. */
    fun stage(code: Int): SleepStage = when (code) {
        0 -> SleepStage.WAKE
        1 -> SleepStage.REM
        2, 3 -> SleepStage.LIGHT
        4 -> SleepStage.DEEP
        else -> SleepStage.UNKNOWN
    }

    /** Converts "HH:mm" keys to minute offsets from sleep start, handling the midnight wrap. */
    internal fun clockMapToOffsets(map: JsonObject?, start: OffsetDateTime?): List<Pair<Int, Int>> {
        if (map == null || start == null) return emptyList()
        val startMin = start.hour * 60 + start.minute
        return map.entries.mapNotNull { (k, v) ->
            val t = runCatching { LocalTime.parse(if (k.length == 5) k else k.take(5)) }.getOrNull() ?: return@mapNotNull null
            val value = (v as? JsonPrimitive)?.intOrNull ?: return@mapNotNull null
            var off = t.hour * 60 + t.minute - startMin
            if (off < -60) off += 1440
            off to value
        }.sortedBy { it.first }
    }

    fun sleep(o: JsonObject): SleepNight? {
        val d = date(o.str("date")) ?: return null
        val start = dateTime(o.str("sleep_start_time"))
        return SleepNight(
            date = d,
            start = start,
            end = dateTime(o.str("sleep_end_time")),
            lightSleepSec = o.int("light_sleep"),
            deepSleepSec = o.int("deep_sleep"),
            remSleepSec = o.int("rem_sleep"),
            unrecognizedSec = o.int("unrecognized_sleep_stage"),
            continuity = o.dbl("continuity"),
            continuityClass = o.int("continuity_class"),
            sleepScore = o.int("sleep_score"),
            sleepCharge = o.int("sleep_charge"),
            totalInterruptionSec = o.int("total_interruption_duration"),
            shortInterruptionSec = o.int("short_interruption_duration"),
            longInterruptionSec = o.int("long_interruption_duration"),
            sleepCycles = o.int("sleep_cycles"),
            hypnogram = clockMapToOffsets(o.obj("hypnogram"), start).map { HypnogramPoint(it.first, stage(it.second)) },
            heartRateSamples = clockMapToOffsets(o.obj("heart_rate_samples"), start),
            sourceId = SOURCE,
        )
    }

    // ---------- nightly recharge ----------
    fun recharge(o: JsonObject): NightlyRecharge? {
        val d = date(o.str("date")) ?: return null
        return NightlyRecharge(
            date = d,
            heartRateAvg = o.int("heart_rate_avg"),
            beatToBeatAvgMs = o.int("beat_to_beat_avg"),
            hrvAvgMs = o.int("heart_rate_variability_avg"),
            breathingRateAvg = o.dbl("breathing_rate_avg"),
            nightlyRechargeStatus = o.int("nightly_recharge_status"),
            ansCharge = o.dbl("ans_charge"),
            ansChargeStatus = o.int("ans_charge_status"),
            sourceId = SOURCE,
        )
    }

    // ---------- continuous heart rate ----------
    fun heartRateDay(root: JsonElement?, requested: LocalDate): HeartRateDay? {
        val o = root as? JsonObject ?: return null
        val d = date(o.str("date")) ?: requested
        val arr = o.f("heart_rate_samples") as? JsonArray ?: return null
        val samples = arr.filterIsInstance<JsonObject>().mapNotNull { s ->
            val bpm = s.int("heart_rate") ?: return@mapNotNull null
            val t = s.str("sample_time")?.let { runCatching { LocalTime.parse(it) }.getOrNull() } ?: return@mapNotNull null
            HeartRateSample(t.toSecondOfDay(), bpm)
        }.sortedBy { it.secondOfDay }
        return if (samples.isEmpty()) null else HeartRateDay(d, samples, SOURCE)
    }

    // ---------- exercises ----------
    fun exercise(o: JsonObject): Exercise? {
        val id = o.str("id") ?: return null
        val hr = o.obj("heart-rate")
        return Exercise(
            id = id,
            start = dateTime(o.str("start-time"), o.int("start-time-utc-offset")),
            duration = duration(o.str("duration")),
            calories = o.int("calories"),
            distanceMeters = o.dbl("distance"),
            heartRateAvg = hr?.int("average"),
            heartRateMax = hr?.int("maximum"),
            trainingLoad = o.dbl("training-load"),
            sport = o.str("sport"),
            detailedSport = o.str("detailed-sport-info"),
            sourceId = SOURCE,
        )
    }

    // ---------- cardio load ----------
    fun cardioLoad(o: JsonObject): CardioLoadDay? {
        val d = date(o.str("date")) ?: return null
        return CardioLoadDay(
            date = d,
            cardioLoad = o.dbl("cardio_load"),
            strain = o.dbl("strain"),
            tolerance = o.dbl("tolerance"),
            ratio = o.dbl("cardio_load_ratio"),
            status = o.str("cardio_load_status"),
            sourceId = SOURCE,
        )
    }

    // ---------- SleepWise ----------
    fun alertness(o: JsonObject): AlertnessPeriod? {
        val off = o.int("sleep_timezone_offset_minutes")
        val start = dateTime(o.str("period_start_time"), off) ?: return null
        val hourly = (o.f("hourly_data") as? JsonArray).orEmpty().filterIsInstance<JsonObject>().mapNotNull { h ->
            val t = dateTime(h.str("start_time"), off) ?: return@mapNotNull null
            val raw = h.str("alertness_level") ?: return@mapNotNull null
            AlertnessHour(t, com.polaraicoach.domain.analytics.SleepWiseAnalyzer.alertnessLevel(raw), raw)
        }.sortedBy { it.start }
        return AlertnessPeriod(
            periodStart = start,
            periodEnd = dateTime(o.str("period_end_time"), off),
            sleepStart = dateTime(o.str("sleep_period_start_time"), off),
            sleepEnd = dateTime(o.str("sleep_period_end_time"), off),
            grade = o.dbl("grade"),
            gradeClassification = o.str("grade_classification"),
            sleepInertia = o.str("sleep_inertia"),
            resultType = o.str("result_type"),
            hourly = hourly,
            sourceId = SOURCE,
        )
    }

    fun bedtime(o: JsonObject): CircadianBedtime? {
        val off = o.int("sleep_timezone_offset_minutes")
        val start = dateTime(o.str("period_start_time"), off) ?: return null
        return CircadianBedtime(
            periodStart = start,
            periodEnd = dateTime(o.str("period_end_time"), off),
            preferredStart = dateTime(o.str("preferred_sleep_period_start_time"), off),
            preferredEnd = dateTime(o.str("preferred_sleep_period_end_time"), off),
            gateStart = dateTime(o.str("sleep_gate_start_time"), off),
            gateEnd = dateTime(o.str("sleep_gate_end_time"), off),
            quality = o.str("quality"),
            resultType = o.str("result_type"),
            sourceId = SOURCE,
        )
    }

    /** Counts items in an arbitrary probe response (array, or object containing an array). */
    fun countItems(root: JsonElement?): Int = when (root) {
        null, is JsonNull -> 0
        is JsonArray -> root.size
        is JsonObject -> root.values.filterIsInstance<JsonArray>().sumOf { it.size }.let { if (it == 0 && root.isNotEmpty()) 1 else it }
        else -> 0
    }
}
