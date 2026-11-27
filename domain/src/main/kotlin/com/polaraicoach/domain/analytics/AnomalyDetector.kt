package com.polaraicoach.domain.analytics

import com.polaraicoach.domain.model.HealthSnapshot
import java.time.LocalDate
import kotlin.math.abs

data class Anomaly(
    val date: LocalDate,
    val metric: Metric,
    val value: Double,
    val baselineMedian: Double,
    val z: Double,
) {
    val isHigh: Boolean get() = z > 0
    fun describePl(): String {
        val dir = if (isHigh) "powyżej" else "poniżej"
        return "$date · ${metric.labelPl}: ${metric.format(value)} – $dir normy (mediana ${metric.format(baselineMedian)}, z = ${"%.1f".format(z)})"
    }
}

object AnomalyDetector {
    val monitored = listOf(
        Metric.STEPS, Metric.ACTIVE_MINUTES, Metric.SLEEP_TOTAL_MIN, Metric.SLEEP_SCORE,
        Metric.BEDTIME_MIN, Metric.WAKE_MIN, Metric.SLEEP_INTERRUPTIONS_MIN,
        Metric.NIGHT_HR, Metric.HRV, Metric.BREATHING_RATE, Metric.DAY_MIN_HR,
    )

    /** Points in [from, to] whose robust z-score vs the trailing 30-day baseline is at least [threshold]. */
    fun detect(s: HealthSnapshot, from: LocalDate, to: LocalDate, threshold: Double = 2.0): List<Anomaly> =
        monitored.flatMap { m ->
            val series = SeriesExtractor.series(s, m)
            series.between(from, to).mapNotNull { p ->
                val b = BaselineCalculator.baseline(series, m, p.date) ?: return@mapNotNull null
                val z = b.zScore(p.value) ?: return@mapNotNull null
                if (abs(z) >= threshold) Anomaly(p.date, m, p.value, b.median, z) else null
            }
        }.sortedWith(compareByDescending<Anomaly> { it.date }.thenByDescending { abs(it.z) })
}
