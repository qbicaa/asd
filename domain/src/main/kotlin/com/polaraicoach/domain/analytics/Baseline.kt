package com.polaraicoach.domain.analytics

import java.time.LocalDate
import kotlin.math.abs

/**
 * Personal reference ("własna norma"): robust statistics over a trailing window that EXCLUDES the evaluated day.
 */
data class Baseline(
    val metric: Metric,
    val median: Double,
    val robustSd: Double?,
    val n: Int,
    val windowDays: Int,
) {
    fun zScore(value: Double): Double? = robustSd?.takeIf { it > 1e-9 }?.let { (value - median) / it }
    fun deltaPct(value: Double): Double? = if (abs(median) > 1e-9) (value - median) / abs(median) * 100 else null
}

object BaselineCalculator {
    const val DEFAULT_WINDOW = 30
    const val MIN_POINTS = 7

    fun baseline(series: List<Point>, metric: Metric, asOf: LocalDate, windowDays: Int = DEFAULT_WINDOW): Baseline? {
        val window = series.between(asOf.minusDays(windowDays.toLong()), asOf.minusDays(1))
        if (window.size < MIN_POINTS) return null
        val v = window.values()
        return Baseline(metric, Stats.median(v)!!, Stats.robustSd(v), v.size, windowDays)
    }
}

data class Deviation(
    val metric: Metric,
    val date: LocalDate,
    val value: Double,
    val baseline: Baseline,
    val z: Double?,
    val deltaPct: Double?,
)

fun deviation(series: List<Point>, metric: Metric, date: LocalDate): Deviation? {
    val point = series.firstOrNull { it.date == date } ?: return null
    val b = BaselineCalculator.baseline(series, metric, date) ?: return null
    return Deviation(metric, date, point.value, b, b.zScore(point.value), b.deltaPct(point.value))
}
