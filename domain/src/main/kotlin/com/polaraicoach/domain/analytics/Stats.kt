package com.polaraicoach.domain.analytics

import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlin.math.sqrt

/** A dated numeric observation. */
data class Point(val date: LocalDate, val value: Double)

object Stats {
    fun mean(v: List<Double>): Double? = if (v.isEmpty()) null else v.average()

    fun median(v: List<Double>): Double? {
        if (v.isEmpty()) return null
        val s = v.sorted()
        val m = s.size / 2
        return if (s.size % 2 == 0) (s[m - 1] + s[m]) / 2.0 else s[m]
    }

    fun stdDev(v: List<Double>): Double? {
        if (v.size < 2) return null
        val m = v.average()
        return sqrt(v.sumOf { (it - m) * (it - m) } / (v.size - 1))
    }

    /** Median absolute deviation scaled to be consistent with SD for normal data. */
    fun robustSd(v: List<Double>): Double? {
        val med = median(v) ?: return null
        val mad = median(v.map { abs(it - med) }) ?: return null
        val scaled = 1.4826 * mad
        return if (scaled > 1e-9) scaled else stdDev(v)
    }

    fun percentile(v: List<Double>, p: Double): Double? {
        if (v.isEmpty()) return null
        val s = v.sorted()
        val idx = (p.coerceIn(0.0, 1.0) * (s.size - 1))
        val lo = idx.toInt()
        val hi = minOf(lo + 1, s.size - 1)
        return s[lo] + (s[hi] - s[lo]) * (idx - lo)
    }

    /** Ordinary least squares on (day index, value). Returns slope per day and R². */
    fun linearTrend(points: List<Point>): LinearFit? {
        if (points.size < 3) return null
        val origin = points.minOf { it.date }
        val xs = points.map { ChronoUnit.DAYS.between(origin, it.date).toDouble() }
        val ys = points.map { it.value }
        val mx = xs.average()
        val my = ys.average()
        var sxx = 0.0
        var sxy = 0.0
        var syy = 0.0
        for (i in xs.indices) {
            sxx += (xs[i] - mx) * (xs[i] - mx)
            sxy += (xs[i] - mx) * (ys[i] - my)
            syy += (ys[i] - my) * (ys[i] - my)
        }
        if (sxx == 0.0) return null
        val slope = sxy / sxx
        val r2 = if (syy == 0.0) 0.0 else (sxy * sxy) / (sxx * syy)
        return LinearFit(slope, my - slope * mx, r2, points.size)
    }
}

data class LinearFit(val slopePerDay: Double, val intercept: Double, val r2: Double, val n: Int)

fun List<Point>.between(fromInclusive: LocalDate, toInclusive: LocalDate): List<Point> =
    filter { !it.date.isBefore(fromInclusive) && !it.date.isAfter(toInclusive) }

fun List<Point>.values(): List<Double> = map { it.value }
