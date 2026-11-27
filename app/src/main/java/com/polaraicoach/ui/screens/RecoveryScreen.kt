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
import com.polaraicoach.domain.analytics.LoadLevel
import com.polaraicoach.domain.analytics.Metric
import com.polaraicoach.domain.analytics.RecoveryAnalyzer
import com.polaraicoach.domain.analytics.SeriesExtractor
import com.polaraicoach.ui.components.EmptyState
import com.polaraicoach.ui.components.Gauge
import com.polaraicoach.ui.components.HeartRateDayChart
import com.polaraicoach.ui.components.InsightList
import com.polaraicoach.ui.components.KeyValueRow
import com.polaraicoach.ui.components.RangeSelector
import com.polaraicoach.ui.components.SectionCard
import com.polaraicoach.ui.components.TrendChart
import com.polaraicoach.ui.theme.Pc
import com.polaraicoach.ui.vm.HealthUiState

@Composable
fun RecoveryScreen(state: HealthUiState) {
    var range by rememberSaveable { mutableIntStateOf(30) }
    val a = state.analyses?.recovery ?: return
    val s = state.snapshot
    val to = state.today
    val from = to.minusDays(range.toLong() - 1)
    val hr = SeriesExtractor.series(s, Metric.NIGHT_HR)
    val hrv = SeriesExtractor.series(s, Metric.HRV)

    ScreenList("Regeneracja", "Nightly Recharge, HRV, tętno nocne, obciążenie") {
        val r = a.lastRecharge
        if (r == null) {
            item { EmptyState("Brak danych Nightly Recharge", "Nightly Recharge (HRV, tętno nocne, oddech) pojawia się po nocy z opaską i synchronizacji z Polar Flow. AccessLink udostępnia ostatnie 28 nocy.") }
        } else {
            item {
                SectionCard("Nightly Recharge", r.date.format(dateLong)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        Gauge(r.ansCharge, -10.0, 10.0, "ANS CHARGE", r.ansCharge?.let { "%+.1f".format(it) })
                        Gauge(r.nightlyRechargeStatus?.toDouble(), 1.0, 6.0, "STATUS", RecoveryAnalyzer.rechargeStatusPl(r.nightlyRechargeStatus), color = Pc.Teal)
                    }
                    Spacer(Modifier.height(10.dp))
                    KeyValueRow("Tętno nocne (śr.)", r.heartRateAvg?.let { "$it bpm" })
                    KeyValueRow("HRV – RMSSD (śr.)", r.hrvAvgMs?.let { "$it ms" })
                    KeyValueRow("Interwał RR (śr.)", r.beatToBeatAvgMs?.let { "$it ms" })
                    KeyValueRow("Częstość oddechu", r.breathingRateAvg?.let { "%.1f / min".format(it) })
                    a.nightHr?.let { KeyValueRow("Tętno vs norma", "%+.1f bpm (z = %.1f)".format(it.value - it.baseline.median, it.z ?: 0.0)) }
                    a.hrv?.let { KeyValueRow("HRV vs norma", "%+.0f%% (z = %.1f)".format(it.deltaPct ?: 0.0, it.z ?: 0.0)) }
                }
            }
        }
        item {
            val color = when (a.loadLevel) { LoadLevel.NORMAL -> Pc.Positive; LoadLevel.UNKNOWN -> Pc.Muted; else -> Pc.Attention }
            SectionCard("Sygnały obciążenia") {
                Text(a.loadLevel.labelPl.replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.titleLarge, color = color)
                Text("Liczba sygnałów odbiegających od Twojej normy: ${a.signals.size}", color = Pc.Muted, style = MaterialTheme.typography.bodySmall)
                a.signals.forEach { Text("• ${it.description}", color = Pc.Text, style = MaterialTheme.typography.bodyMedium) }
                Spacer(Modifier.height(6.dp))
                Text("Wskaźnik opisowy, nie diagnoza. Uwzględnia: tętno nocne, HRV, oddech, ANS charge, długość snu, cardio load ratio.",
                    color = Pc.Muted, style = MaterialTheme.typography.bodySmall)
            }
        }
        item { RangeSelector(range, { range = it }) }
        item {
            SectionCard("Tętno nocne (bpm)", "pas = Twoja norma (mediana ± SD z 30 dni)") {
                TrendChart(hr, from, to, baseline = BaselineCalculator.baseline(hr, Metric.NIGHT_HR, to.plusDays(1)), color = Pc.Negative)
            }
        }
        item {
            SectionCard("HRV – RMSSD (ms)", "wyższa wartość względem własnej normy zwykle oznacza lepszą regenerację") {
                TrendChart(hrv, from, to, baseline = BaselineCalculator.baseline(hrv, Metric.HRV, to.plusDays(1)), color = Pc.Teal)
            }
        }
        item {
            SectionCard("ANS charge") {
                TrendChart(SeriesExtractor.series(s, Metric.ANS_CHARGE), from, to, color = Pc.Cyan, yLabel = { "%.0f".format(it) })
            }
        }
        item {
            SectionCard("Częstość oddechu (/min)") {
                TrendChart(SeriesExtractor.series(s, Metric.BREATHING_RATE), from, to, color = Pc.Blue, yLabel = { "%.1f".format(it) })
            }
        }
        item {
            SectionCard("Cardio load", "strain vs tolerance (Polar)") {
                val c = a.lastCardio
                if (c == null) Text("Brak danych Cardio Load w AccessLink.", color = Pc.Muted, style = MaterialTheme.typography.bodyMedium)
                else {
                    KeyValueRow("Status", c.status)
                    KeyValueRow("Cardio load ratio", c.ratio?.let { "%.2f".format(it) })
                    KeyValueRow("Strain / tolerance", if (c.strain != null || c.tolerance != null) "${c.strain?.let { "%.1f".format(it) } ?: "—"} / ${c.tolerance?.let { "%.1f".format(it) } ?: "—"}" else null)
                    Spacer(Modifier.height(8.dp))
                    TrendChart(SeriesExtractor.series(s, Metric.CARDIO_LOAD), from, to, color = Pc.Attention, bars = true)
                }
            }
        }
        item {
            val day = s.heartRate.maxByOrNull { it.date }
            SectionCard("Tętno 24/7", day?.let { "${it.date.format(dateLong)} · min ${it.min} · śr. ${"%.0f".format(it.avg)} · max ${it.max} bpm" } ?: "brak danych") {
                HeartRateDayChart(day?.samples ?: emptyList())
            }
        }
        item {
            SectionCard("Najniższe tętno dobowe (bpm)", "z próbek tętna ciągłego") {
                TrendChart(SeriesExtractor.series(s, Metric.DAY_MIN_HR), from, to, color = Pc.Attention)
            }
        }
        item { SectionCard("Wnioski") { InsightList(a.insights) } }
    }
}
