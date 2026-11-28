package com.polaraicoach.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.polaraicoach.domain.analytics.BaselineCalculator
import com.polaraicoach.domain.analytics.Metric
import com.polaraicoach.domain.analytics.SeriesExtractor
import com.polaraicoach.domain.analytics.SleepPeriodStats
import com.polaraicoach.domain.analytics.SleepWiseAnalyzer
import com.polaraicoach.ui.components.AlertnessChart
import com.polaraicoach.ui.components.ChartLegend
import com.polaraicoach.ui.components.EmptyState
import com.polaraicoach.ui.components.Gauge
import com.polaraicoach.ui.components.HypnogramChart
import com.polaraicoach.ui.components.InsightList
import com.polaraicoach.ui.components.KeyValueRow
import com.polaraicoach.ui.components.RangeSelector
import com.polaraicoach.ui.components.SectionCard
import com.polaraicoach.ui.components.StageBar
import com.polaraicoach.ui.components.TrendChart
import com.polaraicoach.ui.theme.Pc
import com.polaraicoach.ui.vm.HealthUiState

@Composable
fun SleepScreen(state: HealthUiState) {
    var range by rememberSaveable { mutableIntStateOf(30) }
    val a = state.analyses?.sleep ?: return
    val s = state.snapshot
    val to = state.today
    val from = to.minusDays(range.toLong() - 1)
    val p: SleepPeriodStats = when (range) { 7 -> a.week; 30 -> a.month; else -> a.quarter }
    val total = SeriesExtractor.series(s, Metric.SLEEP_TOTAL_MIN)

    ScreenList("Sen", "Długość, regularność, fazy i ciągłość snu") {
        val n = a.last
        if (n == null) {
            item { EmptyState("Brak danych o śnie", "Polar AccessLink udostępnia sen z ostatnich 28 nocy. Dłuższa historia buduje się lokalnie z kolejnych synchronizacji.") }
        } else {
            item {
                SectionCard("Ostatnia noc", n.date.format(dateLong)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        Gauge(n.sleepScore?.toDouble(), 0.0, 100.0, "SLEEP SCORE", n.sleepScore?.toString())
                        Gauge(n.efficiency?.let { it * 100 }, 50.0, 100.0, "EFEKTYWNOŚĆ", n.efficiency?.let { "%.0f%%".format(it * 100) }, color = Pc.Teal)
                    }
                    Spacer(Modifier.height(12.dp))
                    KeyValueRow("Sen (bez przerw)", n.totalSleepSec?.let { Metric.formatMinutes(it / 60.0) })
                    KeyValueRow("Czas w łóżku", n.timeInBedSec?.let { Metric.formatMinutes(it / 60.0) })
                    KeyValueRow("Zaśnięcie → pobudka", if (n.start != null && n.end != null) "${n.start!!.format(timeFmt)} → ${n.end!!.format(timeFmt)}" else null)
                    KeyValueRow("Przerwy łącznie", n.totalInterruptionSec?.let { Metric.formatMinutes(it / 60.0) })
                    KeyValueRow("Ciągłość", n.continuity?.let { "%.1f / 5".format(it) })
                    KeyValueRow("Cykle snu", n.sleepCycles?.toString())
                    a.lastVsBaseline?.let { d -> KeyValueRow("Vs 30-dniowa norma", "${if (d.value >= d.baseline.median) "+" else ""}${Metric.formatMinutes(d.value - d.baseline.median)}") }
                    if (n.deepSleepSec != null && n.remSleepSec != null && n.lightSleepSec != null) {
                        Spacer(Modifier.height(12.dp))
                        StageBar(n.deepSleepSec!! / 60.0, n.remSleepSec!! / 60.0, n.lightSleepSec!! / 60.0, (n.totalInterruptionSec ?: 0) / 60.0)
                    } else {
                        Text("Fazy snu: brak danych", color = Pc.Muted, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            if (n.hypnogram.isNotEmpty()) {
                item {
                    SectionCard("Hipnogram") {
                        HypnogramChart(n.hypnogram, ((n.timeInBedSec ?: 0L) / 60).toInt())
                        Spacer(Modifier.height(6.dp))
                        Text("${n.start?.format(timeFmt) ?: ""} – ${n.end?.format(timeFmt) ?: ""}", color = Pc.Muted, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
        state.analyses?.sleepWise?.let { sw ->
            item {
                SectionCard("SleepWise", "czujność i rytm dobowy wyliczane przez Polar") {
                    val g = sw.nextGate
                    KeyValueRow("Okno zaśnięcia (sleep gate)", if (g?.gateStart != null && g.gateEnd != null) "${g.gateStart!!.format(timeFmt)} – ${g.gateEnd!!.format(timeFmt)}" else null)
                    KeyValueRow("Zalecany sen", if (g?.preferredStart != null && g.preferredEnd != null) "${g.preferredStart!!.format(timeFmt)} – ${g.preferredEnd!!.format(timeFmt)}" else null)
                    KeyValueRow("Rytm dobowy", SleepWiseAnalyzer.qualityPl(g?.quality))
                    val al = sw.latestAlertness
                    KeyValueRow("Ocena czujności", al?.grade?.let { "%.1f".format(it) + (SleepWiseAnalyzer.classificationPl(al.gradeClassification)?.let { c -> " ($c)" } ?: "") })
                    KeyValueRow("Inercja senna", SleepWiseAnalyzer.inertiaPl(al?.sleepInertia))
                    KeyValueRow("Zaśnięcie w oknie (14 dni)", if (sw.adherence14.nightsChecked > 0) "${sw.adherence14.inGate}/${sw.adherence14.nightsChecked}" else null)
                    if (al != null && al.hourly.isNotEmpty()) {
                        Spacer(Modifier.height(10.dp))
                        Text("Prognoza czujności (godzinowo)", color = Pc.Muted, style = MaterialTheme.typography.labelSmall)
                        AlertnessChart(al.hourly)
                    }
                    Spacer(Modifier.height(8.dp))
                    InsightList(sw.insights)
                }
            }
        }
        item { RangeSelector(range, { range = it }) }
        item {
            SectionCard("Długość snu", "linia przerywana = mediana z 30 dni, pas = ± SD") {
                TrendChart(total, from, to, baseline = BaselineCalculator.baseline(total, Metric.SLEEP_TOTAL_MIN, to.plusDays(1)),
                    color = Pc.Cyan, yLabel = { "%.1fh".format(it / 60) })
            }
        }
        item {
            SectionCard("Pora zasypiania i pobudki", "regularność = odchylenie standardowe godzin") {
                TrendChart(SeriesExtractor.series(s, Metric.BEDTIME_MIN), from, to, color = Pc.Blue, height = 120.dp, yLabel = { Metric.formatClock(it) })
                Spacer(Modifier.height(4.dp))
                TrendChart(SeriesExtractor.series(s, Metric.WAKE_MIN), from, to, color = Pc.Teal, height = 120.dp, yLabel = { Metric.formatClock(it) })
                ChartLegend(Pc.Blue to "zaśnięcie", Pc.Teal to "pobudka")
                Spacer(Modifier.height(8.dp))
                KeyValueRow("Regularność zasypiania", "${a.bedtimeRegularity.labelPl}${p.bedtimeSdMin?.let { " (SD %.0f min)".format(it) } ?: ""}")
                KeyValueRow("Regularność pobudki", "${a.wakeRegularity.labelPl}${p.wakeSdMin?.let { " (SD %.0f min)".format(it) } ?: ""}")
            }
        }
        item {
            SectionCard("Statystyki okresu ($range dni, ${p.nights} nocy)") {
                KeyValueRow("Średni sen", p.avgTotalMin?.let { Metric.formatMinutes(it) })
                KeyValueRow("Średni czas w łóżku", p.avgTimeInBedMin?.let { Metric.formatMinutes(it) })
                KeyValueRow("Średnia efektywność", p.avgEfficiency?.let { "%.0f%%".format(it * 100) })
                KeyValueRow("Średni sleep score", p.avgScore?.let { "%.0f".format(it) })
                KeyValueRow("Średnia ciągłość", p.avgContinuity?.let { "%.1f / 5".format(it) })
                KeyValueRow("Średnie przerwy", p.avgInterruptionsMin?.let { Metric.formatMinutes(it) })
                KeyValueRow("Śr. godzina zaśnięcia", p.bedtimeMeanMin?.let { Metric.formatClock(it) })
                KeyValueRow("Śr. godzina pobudki", p.wakeMeanMin?.let { Metric.formatClock(it) })
                KeyValueRow("Udział faz: głęboki / REM / lekki", if (p.stagesAvailable) "%.0f%% / %.0f%% / %.0f%%".format(p.deepPct, p.remPct, p.lightPct) else null)
                KeyValueRow("Noce < 7 h", if (p.nights > 0) "${p.nightsUnder7h}" else null)
                KeyValueRow("Trend 30 dni / 90 dni", "${a.trend30.direction.labelPl} / ${a.trend90.direction.labelPl}")
            }
        }
        item {
            SectionCard("Sleep score") {
                TrendChart(SeriesExtractor.series(s, Metric.SLEEP_SCORE), from, to, color = Pc.Teal, bars = true)
            }
        }
        item { SectionCard("Wnioski") { InsightList(a.insights) } }
    }
}
