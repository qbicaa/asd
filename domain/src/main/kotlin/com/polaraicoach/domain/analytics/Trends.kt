package com.polaraicoach.domain.analytics

import java.time.LocalDate

enum class TrendDirection(val labelPl: String) { UP("rosnący"), DOWN("malejący"), STABLE("stabilny"), INSUFFICIENT("za mało danych") }

data class Trend(
    val metric: Metric,
    val days: Int,
    val direction: TrendDirection,
    val slopePerDay: Double?,
    val changeOverPeriod: Double?,
    val r2: Double?,
    val n: Int,
)

data class PeriodComparison(
    val metric: Metric,
    val currentMean: Double?,
    val previousMean: Double?,
    val nCurrent: Int,
    val nPrevious: Int,
) {
    val delta: Double? get() = if (currentMean != null && previousMean != null) currentMean - previousMean else null
    val deltaPct: Double?
        get() = if (currentMean != null && previousMean != null && kotlin.math.abs(previousMean) > 1e-9)
            (currentMean - previousMean) / kotlin.math.abs(previousMean) * 100 else null
}

object TrendAnalyzer {
    /**
     * Trend over [days] ending at [asOf]. A trend counts as UP/DOWN only when the fitted change over the
     * period exceeds [minRelativeChange] of the mean AND the fit explains a meaningful share of variance.
     */
    fun trend(series: List<Point>, metric: Metric, asOf: LocalDate, days: Int, minRelativeChange: Double = 0.05): Trend {
        val pts = series.between(asOf.minusDays(days.toLong() - 1), asOf)
        val minN = maxOf(4, days / 4)
        if (pts.size < minN) return Trend(metric, days, TrendDirection.INSUFFICIENT, null, null, null, pts.size)
        val fit = Stats.linearTrend(pts) ?: return Trend(metric, days, TrendDirection.INSUFFICIENT, null, null, null, pts.size)
        val change = fit.slopePerDay * (days - 1)
        val mean = pts.values().average()
        val rel = if (kotlin.math.abs(mean) > 1e-9) kotlin.math.abs(change / mean) else kotlin.math.abs(change)
        val dir = when {
            rel < minRelativeChange || fit.r2 < 0.1 -> TrendDirection.STABLE
            change > 0 -> TrendDirection.UP
            else -> TrendDirection.DOWN
        }
        return Trend(metric, days, dir, fit.slopePerDay, change, fit.r2, pts.size)
    }

    /** Compares the [days]-long period ending at [asOf] with the directly preceding period of equal length. */
    fun comparePeriods(series: List<Point>, metric: Metric, asOf: LocalDate, days: Int): PeriodComparison {
        val cur = series.between(asOf.minusDays(days.toLong() - 1), asOf).values()
        val prev = series.between(asOf.minusDays(2L * days - 1), asOf.minusDays(days.toLong())).values()
        return PeriodComparison(metric, Stats.mean(cur), Stats.mean(prev), cur.size, prev.size)
    }
}
