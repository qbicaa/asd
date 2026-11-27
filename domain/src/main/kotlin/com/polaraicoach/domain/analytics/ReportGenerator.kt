package com.polaraicoach.domain.analytics

import com.polaraicoach.domain.model.HealthSnapshot
import java.time.LocalDate

enum class ReportType(val labelPl: String, val days: Int) { DAILY("Raport dzienny", 1), WEEKLY("Raport tygodniowy", 7), MONTHLY("Raport miesięczny", 30) }

data class MetricRow(
    val metric: Metric,
    val current: Double?,
    val previous: Double?,
    val nCurrent: Int,
    val nPrevious: Int,
) {
    val delta: Double? get() = if (current != null && previous != null) current - previous else null
    fun deltaLabel(): String {
        val d = delta ?: return "—"
        return when (metric) {
            Metric.BEDTIME_MIN, Metric.WAKE_MIN -> "${if (d >= 0) "+" else ""}${d.toInt()} min"
            else -> {
                val p = previous!!
                if (kotlin.math.abs(p) > 1e-9) pct(d / kotlin.math.abs(p) * 100) else "%+.1f".format(d)
            }
        }
    }
}

data class Report(
    val type: ReportType,
    val from: LocalDate,
    val to: LocalDate,
    val previousFrom: LocalDate,
    val previousTo: LocalDate,
    val rows: List<MetricRow>,
    val anomalies: List<Anomaly>,
    val highlights: List<Insight>,
    val dataGaps: List<String>,
)

object ReportGenerator {
    private val reportMetrics = listOf(
        Metric.STEPS, Metric.ACTIVE_MINUTES, Metric.CALORIES, Metric.DISTANCE_KM,
        Metric.SLEEP_TOTAL_MIN, Metric.SLEEP_SCORE, Metric.SLEEP_EFFICIENCY, Metric.SLEEP_CONTINUITY,
        Metric.BEDTIME_MIN, Metric.WAKE_MIN,
        Metric.NIGHT_HR, Metric.HRV, Metric.ANS_CHARGE, Metric.BREATHING_RATE, Metric.CARDIO_LOAD,
    )

    fun generate(s: HealthSnapshot, type: ReportType, endDate: LocalDate): Report {
        val days = type.days.toLong()
        val from = endDate.minusDays(days - 1)
        val prevTo = from.minusDays(1)
        val prevFrom = prevTo.minusDays(days - 1)
        val rows = reportMetrics.map { m ->
            val series = SeriesExtractor.series(s, m)
            val cur = series.between(from, endDate).values()
            val prev = series.between(prevFrom, prevTo).values()
            MetricRow(m, Stats.mean(cur), Stats.mean(prev), cur.size, prev.size)
        }
        val anomalies = AnomalyDetector.detect(s, from, endDate)
        val highlights = buildList {
            val sleep = SleepAnalyzer.analyze(s, endDate)
            val act = ActivityAnalyzer.analyze(s, endDate)
            val rec = RecoveryAnalyzer.analyze(s, endDate)
            addAll(act.insights.filter { it.kind == InsightKind.FACT }.take(3))
            addAll(sleep.insights.filter { it.kind == InsightKind.FACT }.take(3))
            addAll(rec.insights.filter { it.kind == InsightKind.FACT }.take(3))
            rows.filter { r -> r.delta != null && r.previous != null && kotlin.math.abs(r.previous) > 1e-9 &&
                kotlin.math.abs(r.delta!! / r.previous) >= 0.15 && r.metric != Metric.BEDTIME_MIN && r.metric != Metric.WAKE_MIN }
                .forEach { r -> add(fact("${r.metric.labelPl}: ${r.metric.format(r.current!!)} vs ${r.metric.format(r.previous!!)} w poprzednim okresie (${r.deltaLabel()}).", Severity.ATTENTION)) }
        }
        val gaps = rows.filter { it.nCurrent == 0 }.map { "${it.metric.labelPl}: brak danych w okresie" }
        return Report(type, from, endDate, prevFrom, prevTo, rows, anomalies, highlights, gaps)
    }

    /** Plain-text rendering, used for sharing (only on explicit user action) and as AI input. */
    fun toPlainText(r: Report): String = buildString {
        appendLine("${r.type.labelPl}: ${r.from} – ${r.to} (porównanie z ${r.previousFrom} – ${r.previousTo})")
        appendLine()
        r.rows.forEach { row ->
            val cur = row.current?.let { row.metric.format(it) } ?: "brak"
            val prev = row.previous?.let { row.metric.format(it) } ?: "brak"
            appendLine("- ${row.metric.labelPl}: $cur (n=${row.nCurrent}) | poprzednio $prev (n=${row.nPrevious}) | zmiana ${row.deltaLabel()}")
        }
        if (r.anomalies.isNotEmpty()) {
            appendLine(); appendLine("Anomalie (|z| ≥ 2 względem 30-dniowej normy):")
            r.anomalies.forEach { appendLine("- ${it.describePl()}") }
        }
        if (r.dataGaps.isNotEmpty()) {
            appendLine(); appendLine("Braki danych:"); r.dataGaps.forEach { appendLine("- $it") }
        }
    }
}
