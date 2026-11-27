package com.polaraicoach.domain.analytics

import com.polaraicoach.domain.model.HealthSnapshot

/**
 * Every metric the engine knows. [higherIsBetter] is used only to phrase comparisons
 * ("lepiej/gorzej"); null = neutral (direction has no intrinsic value judgement).
 */
enum class Metric(val labelPl: String, val unit: String, val higherIsBetter: Boolean?, val decimals: Int = 0) {
    STEPS("Kroki", "", true),
    CALORIES("Kalorie", "kcal", null),
    ACTIVE_CALORIES("Kalorie aktywne", "kcal", null),
    ACTIVE_MINUTES("Czas aktywności", "min", true),
    DISTANCE_KM("Dystans", "km", true, 1),
    SLEEP_TOTAL_MIN("Długość snu", "min", null),
    SLEEP_EFFICIENCY("Efektywność snu", "%", true),
    SLEEP_SCORE("Sleep score", "pkt", true),
    SLEEP_CONTINUITY("Ciągłość snu", "/5", true, 1),
    SLEEP_DEEP_MIN("Sen głęboki", "min", null),
    SLEEP_REM_MIN("Sen REM", "min", null),
    SLEEP_INTERRUPTIONS_MIN("Przerwy we śnie", "min", false),
    BEDTIME_MIN("Godzina zaśnięcia", "", null),
    WAKE_MIN("Godzina pobudki", "", null),
    NIGHT_HR("Tętno nocne (śr.)", "bpm", false),
    HRV("HRV (RMSSD)", "ms", true),
    BREATHING_RATE("Częstość oddechu", "odd./min", null, 1),
    ANS_CHARGE("ANS charge", "", true, 1),
    DAY_MIN_HR("Najniższe tętno dobowe", "bpm", false),
    CARDIO_LOAD("Cardio load", "", null, 1),
    CARDIO_LOAD_RATIO("Cardio load ratio", "", null, 2),
    ;

    fun format(value: Double): String = when (this) {
        BEDTIME_MIN, WAKE_MIN -> formatClock(value)
        SLEEP_TOTAL_MIN, SLEEP_DEEP_MIN, SLEEP_REM_MIN, ACTIVE_MINUTES, SLEEP_INTERRUPTIONS_MIN -> formatMinutes(value)
        SLEEP_EFFICIENCY -> "%.0f%%".format(value * 100)
        else -> {
            val n = "%.${decimals}f".format(value)
            if (unit.isBlank()) n else "$n $unit"
        }
    }

    companion object {
        fun formatMinutes(min: Double): String {
            val total = Math.round(min).toInt()
            val sign = if (total < 0) "-" else ""
            val a = kotlin.math.abs(total)
            return if (a >= 60) "$sign${a / 60} h ${a % 60} min" else "$sign$a min"
        }

        /** Clock minutes may exceed 1440 (after midnight, shifted). */
        fun formatClock(min: Double): String {
            val m = ((Math.round(min).toInt() % 1440) + 1440) % 1440
            return "%02d:%02d".format(m / 60, m % 60)
        }
    }
}

/** Extracts dated series for every metric from a snapshot. */
object SeriesExtractor {
    fun series(s: HealthSnapshot, metric: Metric): List<Point> = when (metric) {
        Metric.STEPS -> s.activities.mapNotNull { a -> a.steps?.let { Point(a.date, it.toDouble()) } }
        Metric.CALORIES -> s.activities.mapNotNull { a -> a.calories?.let { Point(a.date, it.toDouble()) } }
        Metric.ACTIVE_CALORIES -> s.activities.mapNotNull { a -> a.activeCalories?.let { Point(a.date, it.toDouble()) } }
        Metric.ACTIVE_MINUTES -> s.activities.mapNotNull { a -> a.activeDuration?.let { Point(a.date, it.seconds / 60.0) } }
        Metric.DISTANCE_KM -> s.activities.mapNotNull { a -> a.distanceMeters?.let { Point(a.date, it / 1000.0) } }
        Metric.SLEEP_TOTAL_MIN -> s.sleep.mapNotNull { n -> n.totalSleepSec?.let { Point(n.date, it / 60.0) } }
        Metric.SLEEP_EFFICIENCY -> s.sleep.mapNotNull { n -> n.efficiency?.let { Point(n.date, it) } }
        Metric.SLEEP_SCORE -> s.sleep.mapNotNull { n -> n.sleepScore?.let { Point(n.date, it.toDouble()) } }
        Metric.SLEEP_CONTINUITY -> s.sleep.mapNotNull { n -> n.continuity?.let { Point(n.date, it) } }
        Metric.SLEEP_DEEP_MIN -> s.sleep.mapNotNull { n -> n.deepSleepSec?.let { Point(n.date, it / 60.0) } }
        Metric.SLEEP_REM_MIN -> s.sleep.mapNotNull { n -> n.remSleepSec?.let { Point(n.date, it / 60.0) } }
        Metric.SLEEP_INTERRUPTIONS_MIN -> s.sleep.mapNotNull { n -> n.totalInterruptionSec?.let { Point(n.date, it / 60.0) } }
        Metric.BEDTIME_MIN -> s.sleep.mapNotNull { n -> n.start?.let { Point(n.date, eveningClockMinutes(it.hour * 60 + it.minute)) } }
        Metric.WAKE_MIN -> s.sleep.mapNotNull { n -> n.end?.let { Point(n.date, (it.hour * 60 + it.minute).toDouble()) } }
        Metric.NIGHT_HR -> s.recharge.mapNotNull { r -> r.heartRateAvg?.let { Point(r.date, it.toDouble()) } }
        Metric.HRV -> s.recharge.mapNotNull { r -> r.hrvAvgMs?.let { Point(r.date, it.toDouble()) } }
        Metric.BREATHING_RATE -> s.recharge.mapNotNull { r -> r.breathingRateAvg?.let { Point(r.date, it) } }
        Metric.ANS_CHARGE -> s.recharge.mapNotNull { r -> r.ansCharge?.let { Point(r.date, it) } }
        Metric.DAY_MIN_HR -> s.heartRate.mapNotNull { h -> h.min?.let { Point(h.date, it.toDouble()) } }
        Metric.CARDIO_LOAD -> s.cardioLoad.mapNotNull { c -> c.cardioLoad?.let { Point(c.date, it) } }
        Metric.CARDIO_LOAD_RATIO -> s.cardioLoad.mapNotNull { c -> c.ratio?.let { Point(c.date, it) } }
    }.groupBy { it.date }.map { (d, pts) -> Point(d, pts.map { it.value }.average()) }.sortedBy { it.date }

    /**
     * Bedtimes around midnight must be continuous: 23:30 -> 1410, 00:30 -> 1470.
     * Times between 12:00 and 23:59 stay as-is; 00:00-11:59 are shifted by +24h.
     */
    fun eveningClockMinutes(minuteOfDay: Int): Double =
        (if (minuteOfDay < 12 * 60) minuteOfDay + 1440 else minuteOfDay).toDouble()
}
