package com.polaraicoach.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.polaraicoach.domain.analytics.ActivityAnalyzer
import com.polaraicoach.domain.analytics.ActivityPeriodStats
import com.polaraicoach.domain.analytics.BaselineCalculator
import com.polaraicoach.domain.analytics.Metric
import com.polaraicoach.domain.analytics.SeriesExtractor
import com.polaraicoach.ui.components.ChartLegend
import com.polaraicoach.ui.components.InsightList
import com.polaraicoach.ui.components.KeyValueRow
import com.polaraicoach.ui.components.RangeSelector
import com.polaraicoach.ui.components.SectionCard
import com.polaraicoach.ui.components.StatTile
import com.polaraicoach.ui.components.TrendChart
import com.polaraicoach.ui.theme.Pc
import com.polaraicoach.ui.vm.HealthUiState
import java.time.DayOfWeek

@Composable
fun ActivityScreen(state: HealthUiState) {
    var range by rememberSaveable { mutableIntStateOf(30) }
    val a = state.analyses?.activity ?: return
    val s = state.snapshot
    val to = state.today
    val from = to.minusDays(range.toLong() - 1)
    val period: ActivityPeriodStats = when (range) { 7 -> a.week; 30 -> a.month; else -> a.quarter }
    val steps = SeriesExtractor.series(s, Metric.STEPS)

    ScreenList("Aktywność", "Kroki, czas aktywności, kalorie i treningi") {
        item { RangeSelector(range, { range = it }) }
        item {
            TwoTiles(
                { m -> StatTile("Śr. kroki", fmtInt(period.avgSteps?.toInt()), m, sub = "${period.daysWithData} dni z danymi", delta = if (range == 7) a.stepsWeekVsPrevious.deltaPct else null, higherIsBetter = true) },
                { m -> StatTile("Dni z celem", if (period.daysWithData > 0) "${period.daysAtStepGoal}/${period.daysWithData}" else null, m, sub = "cel ${fmtInt(a.stepGoal)}", accent = Pc.Teal) },
            )
        }
        item {
            TwoTiles(
                { m -> StatTile("Śr. czas aktywności", period.avgActiveMin?.let { Metric.formatMinutes(it) }, m, delta = if (range == 7) a.activeWeekVsPrevious.deltaPct else null, higherIsBetter = true, accent = Pc.Blue) },
                { m -> StatTile("Treningi", if (period.exercises > 0) "${period.exercises}" else "0", m, sub = Metric.formatMinutes(period.exerciseMinutes), accent = Pc.Attention) },
            )
        }
        item {
            SectionCard("Kroki dziennie", "pasek = dzień, linia przerywana = cel, pas = Twoja norma (mediana ± SD z 30 dni)") {
                TrendChart(steps, from, to, bars = true, goal = a.stepGoal.toDouble(),
                    baseline = BaselineCalculator.baseline(steps, Metric.STEPS, to.plusDays(1)), color = Pc.Blue,
                    yLabel = { if (it >= 1000) "%.0fk".format(it / 1000) else "%.0f".format(it) })
                Spacer(Modifier.height(8.dp))
                ChartLegend(Pc.Blue to "kroki", Pc.Teal to "cel", Pc.Blue.copy(alpha = 0.4f) to "norma")
            }
        }
        item {
            SectionCard("Czas aktywności (min)") {
                TrendChart(SeriesExtractor.series(s, Metric.ACTIVE_MINUTES), from, to, color = Pc.Teal)
            }
        }
        item {
            SectionCard("Kalorie (kcal)") {
                TrendChart(SeriesExtractor.series(s, Metric.CALORIES), from, to, color = Pc.Cyan, bars = true)
            }
        }
        item {
            SectionCard("Podsumowanie okresu ($range dni)") {
                KeyValueRow("Suma kroków", fmtInt(period.totalSteps.takeIf { period.daysWithData > 0 }))
                KeyValueRow("Śr. kalorie / dzień", period.avgCalories?.let { "${fmtInt(it.toInt())} kcal" })
                KeyValueRow("Śr. dystans / dzień", period.avgDistanceKm?.let { "%.1f km".format(it) })
                KeyValueRow("Łączny czas aktywności", if (period.daysWithData > 0) Metric.formatMinutes(period.totalActiveMin) else null)
                KeyValueRow("Suma training load", period.trainingLoadSum?.let { "%.0f".format(it) })
                KeyValueRow("Trend kroków (30 dni)", a.stepsTrend30.direction.labelPl)
            }
        }
        if (a.weekdayAvgSteps.isNotEmpty()) {
            item {
                SectionCard("Wzorzec tygodniowy (90 dni)", "średnie kroki wg dnia tygodnia") {
                    val max = a.weekdayAvgSteps.values.max()
                    DayOfWeek.entries.forEach { d ->
                        val v = a.weekdayAvgSteps[d]
                        Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(ActivityAnalyzer.plDay(d).take(3), color = Pc.Muted, modifier = Modifier.weight(0.15f), style = MaterialTheme.typography.bodySmall)
                            Column(Modifier.weight(0.65f).padding(top = 4.dp)) {
                                if (v != null) androidx.compose.material3.LinearProgressIndicator(
                                    progress = { (v / max).toFloat() }, modifier = Modifier.fillMaxWidth(), color = Pc.Cyan, trackColor = Pc.Surface2,
                                )
                            }
                            Text(fmtInt(v?.toInt()) ?: "—", color = Pc.Text, modifier = Modifier.weight(0.2f), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
        item {
            SectionCard("Treningi (30 dni)") {
                if (a.recentExercises.isEmpty()) Text(
                    "Brak treningów w danych z AccessLink. API udostępnia treningi z ostatnich 30 dni – możliwe, że tylko te przesłane do Polar Flow " +
                        "po połączeniu z tą aplikacją. Trening rozpoczęty w Polar Flow lub wykryty automatycznie przez Loop pojawi się po kolejnej synchronizacji.",
                    color = Pc.Muted, style = MaterialTheme.typography.bodyMedium,
                )
                a.recentExercises.forEachIndexed { i, e ->
                    if (i > 0) HorizontalDivider(color = Pc.Outline, modifier = Modifier.padding(vertical = 6.dp))
                    Text("${e.detailedSport ?: e.sport ?: "Trening"} · ${e.start?.format(dateShort) ?: ""} ${e.start?.format(timeFmt) ?: ""}", color = Pc.Text, style = MaterialTheme.typography.bodyMedium)
                    Text(
                        listOfNotNull(
                            e.duration?.let { Metric.formatMinutes(it.seconds / 60.0) },
                            e.distanceMeters?.takeIf { it > 0 }?.let { "%.2f km".format(it / 1000) },
                            e.calories?.let { "$it kcal" },
                            e.heartRateAvg?.let { "HR śr. $it" },
                            e.heartRateMax?.let { "max $it" },
                            e.trainingLoad?.let { "load %.0f".format(it) },
                        ).joinToString(" · "),
                        color = Pc.Muted, style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
        item { SectionCard("Wnioski") { InsightList(a.insights) } }
    }
}
