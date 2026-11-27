package com.polaraicoach.ui.screens

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.polaraicoach.domain.analytics.Metric
import com.polaraicoach.domain.analytics.ReportGenerator
import com.polaraicoach.domain.analytics.ReportType
import com.polaraicoach.domain.analytics.SeriesExtractor
import com.polaraicoach.ui.components.InsightList
import com.polaraicoach.ui.components.SectionCard
import com.polaraicoach.ui.components.TrendChart
import com.polaraicoach.ui.theme.Pc
import com.polaraicoach.ui.vm.CoachViewModel
import com.polaraicoach.ui.vm.HealthUiState
import kotlinx.coroutines.launch

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun ReportsScreen(state: HealthUiState, coachVm: CoachViewModel, onBack: () -> Unit) {
    var type by rememberSaveable { mutableStateOf(ReportType.WEEKLY) }
    var summary by remember(type) { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current
    val analyses = state.analyses ?: return
    val report = remember(state.snapshot, type) { ReportGenerator.generate(state.snapshot, type, state.today) }

    ScreenList(
        title = "Raporty",
        subtitle = "${report.from.format(dateShort)} – ${report.to.format(dateShort)} vs ${report.previousFrom.format(dateShort)} – ${report.previousTo.format(dateShort)}",
        actions = {
            IconButton(onClick = {
                // Sharing happens only on explicit user action, via the system share sheet.
                val text = ReportGenerator.toPlainText(report) + (summary?.let { "\n\n$it" } ?: "")
                ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), "Udostępnij raport"))
            }) { Icon(Icons.Outlined.Share, "Udostępnij", tint = Pc.Text) }
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Wstecz", tint = Pc.Text) }
        },
    ) {
        item {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                ReportType.entries.forEachIndexed { i, t ->
                    SegmentedButton(
                        selected = type == t, onClick = { type = t },
                        shape = SegmentedButtonDefaults.itemShape(i, ReportType.entries.size),
                        colors = SegmentedButtonDefaults.colors(activeContainerColor = Pc.Cyan.copy(alpha = 0.15f), activeContentColor = Pc.Cyan),
                    ) { Text(t.labelPl.removePrefix("Raport ").replaceFirstChar { it.uppercase() }) }
                }
            }
        }
        item {
            SectionCard("Porównanie z poprzednim okresem") {
                Row(Modifier.fillMaxWidth()) {
                    Text("Metryka", Modifier.weight(0.4f), color = Pc.Muted, style = MaterialTheme.typography.labelSmall)
                    Text("Teraz", Modifier.weight(0.22f), color = Pc.Muted, style = MaterialTheme.typography.labelSmall)
                    Text("Wcześniej", Modifier.weight(0.22f), color = Pc.Muted, style = MaterialTheme.typography.labelSmall)
                    Text("Zmiana", Modifier.weight(0.16f), color = Pc.Muted, style = MaterialTheme.typography.labelSmall)
                }
                report.rows.forEach { r ->
                    HorizontalDivider(color = Pc.Outline, modifier = Modifier.padding(vertical = 5.dp))
                    Row(Modifier.fillMaxWidth()) {
                        Text(r.metric.labelPl, Modifier.weight(0.4f), color = Pc.Text, style = MaterialTheme.typography.bodySmall)
                        Text(r.current?.let { r.metric.format(it) } ?: "—", Modifier.weight(0.22f), color = Pc.Text, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                        Text(r.previous?.let { r.metric.format(it) } ?: "—", Modifier.weight(0.22f), color = Pc.Muted, style = MaterialTheme.typography.bodySmall)
                        val d = r.delta
                        val col = when {
                            d == null || r.metric.higherIsBetter == null -> Pc.Muted
                            (d > 0) == r.metric.higherIsBetter -> Pc.Positive
                            else -> Pc.Attention
                        }
                        Text(r.deltaLabel(), Modifier.weight(0.16f), color = col, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
        if (type != ReportType.DAILY) {
            item {
                SectionCard("Trendy", "kroki i długość snu w okresie raportu i poprzednim") {
                    TrendChart(SeriesExtractor.series(state.snapshot, Metric.STEPS), report.previousFrom, report.to, bars = true, color = Pc.Blue, height = 130.dp,
                        yLabel = { if (it >= 1000) "%.0fk".format(it / 1000) else "%.0f".format(it) })
                    Spacer(Modifier.height(6.dp))
                    TrendChart(SeriesExtractor.series(state.snapshot, Metric.SLEEP_TOTAL_MIN), report.previousFrom, report.to, color = Pc.Cyan, height = 130.dp,
                        yLabel = { "%.1fh".format(it / 60) })
                }
            }
        }
        item {
            SectionCard("Anomalie", "|z| ≥ 2 względem 30-dniowej normy") {
                if (report.anomalies.isEmpty()) Text("Brak wykrytych anomalii w okresie.", color = Pc.Muted, style = MaterialTheme.typography.bodyMedium)
                report.anomalies.forEach { Text("• ${it.describePl()}", color = Pc.Attention, style = MaterialTheme.typography.bodySmall) }
            }
        }
        item { SectionCard("Najważniejsze fakty") { InsightList(report.highlights.distinct()) } }
        if (report.dataGaps.isNotEmpty()) {
            item { SectionCard("Braki danych") { report.dataGaps.forEach { Text("• $it", color = Pc.Muted, style = MaterialTheme.typography.bodySmall) } } }
        }
        item {
            SectionCard("Podsumowanie AI") {
                Text(
                    "Gdy AI jest włączone (Ustawienia → AI), do modelu wysyłane są wyłącznie zagregowane statystyki – bez identyfikatorów i surowych próbek. W przeciwnym razie generowane jest podsumowanie lokalne.",
                    color = Pc.Muted, style = MaterialTheme.typography.bodySmall,
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(enabled = !busy, onClick = {
                        busy = true
                        scope.launch { summary = coachVm.summarizeReport(type, state.snapshot, analyses); busy = false }
                    }) { Text("Generuj podsumowanie") }
                    if (busy) CircularProgressIndicator(Modifier.size(24.dp), color = Pc.Cyan, strokeWidth = 2.dp)
                }
                summary?.let { Spacer(Modifier.height(10.dp)); Text(it, color = Pc.Text, style = MaterialTheme.typography.bodyMedium) }
            }
        }
    }
}
