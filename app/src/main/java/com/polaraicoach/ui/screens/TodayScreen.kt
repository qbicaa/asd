package com.polaraicoach.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Assessment
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.polaraicoach.SyncState
import com.polaraicoach.domain.analytics.InsightKind
import com.polaraicoach.domain.analytics.LoadLevel
import com.polaraicoach.domain.analytics.Metric
import com.polaraicoach.domain.analytics.RecoveryAnalyzer
import com.polaraicoach.domain.analytics.SeriesExtractor
import com.polaraicoach.domain.analytics.Severity
import com.polaraicoach.domain.analytics.deviation
import com.polaraicoach.ui.components.EmptyState
import com.polaraicoach.ui.components.InsightList
import com.polaraicoach.ui.components.SectionCard
import com.polaraicoach.ui.components.StatTile
import com.polaraicoach.ui.theme.Pc
import com.polaraicoach.ui.vm.HealthUiState

@Composable
fun TodayScreen(
    state: HealthUiState,
    connected: Boolean,
    sync: SyncState,
    onSync: () -> Unit,
    onOpenReports: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val a = state.analyses
    val s = state.snapshot
    ScreenList(
        title = "Dzisiaj",
        subtitle = state.today.format(dateLong).replaceFirstChar { it.uppercase() },
        actions = {
            IconButton(onClick = onSync, enabled = sync !is SyncState.Running) {
                if (sync is SyncState.Running) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = Pc.Cyan)
                else Icon(Icons.Outlined.Sync, "Synchronizuj", tint = Pc.Cyan)
            }
            IconButton(onClick = onOpenReports) { Icon(Icons.Outlined.Assessment, "Raporty", tint = Pc.Text) }
            IconButton(onClick = onOpenSettings) { Icon(Icons.Outlined.Settings, "Ustawienia", tint = Pc.Text) }
        },
    ) {
        item {
            Text(
                "Ostatnia synchronizacja: ${formatSync(s.lastSync)}" + if (sync is SyncState.Running) " · trwa…" else "",
                style = MaterialTheme.typography.bodySmall, color = Pc.Muted,
            )
        }
        if (!connected) {
            item {
                EmptyState(
                    "Połącz Polar Flow",
                    "Aplikacja pobiera dane z oficjalnego Polar AccessLink API. Potrzebujesz Client ID i Client Secret z admin.polaraccesslink.com – skonfigurujesz je w Ustawieniach.",
                ) { Button(onClick = onOpenSettings) { Text("Przejdź do ustawień") } }
            }
        }
        if (a == null) return@ScreenList
        val act = a.activity.today
        val stepsSeries = SeriesExtractor.series(s, Metric.STEPS)
        val stepsBase = com.polaraicoach.domain.analytics.BaselineCalculator.baseline(stepsSeries, Metric.STEPS, state.today)
        item { SectionHeader("Aktywność dzienna", if (act == null) "brak danych za dziś" else "dane częściowe – dzień trwa") }
        item {
            TwoTiles(
                { m -> StatTile("Kroki", fmtInt(act?.steps), m, sub = stepsBase?.let { "norma ${fmtInt(it.median.toInt())}" }, accent = Pc.Cyan) },
                { m -> StatTile("Kalorie", act?.calories?.let { "${fmtInt(it)} kcal" }, m, sub = act?.activeCalories?.let { "aktywne ${fmtInt(it)}" }, accent = Pc.Blue) },
            )
        }
        item {
            TwoTiles(
                { m -> StatTile("Czas aktywności", act?.activeDuration?.let { Metric.formatMinutes(it.seconds / 60.0) }, m, accent = Pc.Teal) },
                { m -> StatTile("Dystans", act?.distanceMeters?.let { "%.1f km".format(it / 1000) }, m, sub = "szacowany z kroków", accent = Pc.Blue) },
            )
        }

        val night = a.sleep.last
        val sleepDev = night?.let { deviation(SeriesExtractor.series(s, Metric.SLEEP_TOTAL_MIN), Metric.SLEEP_TOTAL_MIN, it.date) }
        item { SectionHeader("Sen", night?.let { "noc ${it.date.format(dateShort)}" } ?: "brak danych") }
        item {
            TwoTiles(
                { m -> StatTile("Długość snu", night?.totalSleepSec?.let { Metric.formatMinutes(it / 60.0) }, m, delta = sleepDev?.deltaPct, higherIsBetter = null, sub = sleepDev?.let { "vs norma" }) },
                { m -> StatTile("Sleep score", night?.sleepScore?.toString(), m, sub = night?.continuity?.let { "ciągłość %.1f/5".format(it) }, accent = Pc.Blue) },
            )
        }

        val sw = a.sleepWise
        if (sw.nextGate != null || sw.latestAlertness != null) {
            item {
                val g = sw.nextGate
                TwoTiles(
                    { m -> StatTile("Okno snu", if (g?.gateStart != null && g.gateEnd != null) "${g.gateStart!!.format(timeFmt)}–${g.gateEnd!!.format(timeFmt)}" else null, m, sub = "SleepWise", accent = Pc.Blue) },
                    { m -> StatTile("Czujność", sw.latestAlertness?.grade?.let { "%.1f".format(it) }, m, sub = com.polaraicoach.domain.analytics.SleepWiseAnalyzer.classificationPl(sw.latestAlertness?.gradeClassification), accent = Pc.Teal) },
                )
            }
        }

        val r = a.recovery
        item { SectionHeader("Tętno i regeneracja", r.lastRecharge?.let { "Nightly Recharge ${it.date.format(dateShort)}" } ?: "brak danych") }
        item {
            val dayHr = s.heartRate.maxByOrNull { it.date }
            TwoTiles(
                { m -> StatTile("Tętno nocne", r.lastRecharge?.heartRateAvg?.let { "$it bpm" }, m, delta = r.nightHr?.deltaPct, higherIsBetter = false, sub = r.nightHr?.let { "vs norma" }, accent = Pc.Negative) },
                { m -> StatTile("Min. tętno dobowe", dayHr?.min?.let { "$it bpm" }, m, sub = dayHr?.let { "${it.date.format(dateShort)} · max ${it.max}" }, accent = Pc.Attention) },
            )
        }
        item {
            TwoTiles(
                { m -> StatTile("HRV (RMSSD)", r.lastRecharge?.hrvAvgMs?.let { "$it ms" }, m, delta = r.hrv?.deltaPct, higherIsBetter = true, sub = r.hrv?.let { "vs norma" }, accent = Pc.Teal) },
                { m ->
                    StatTile(
                        "Regeneracja", if (r.loadLevel == LoadLevel.UNKNOWN) null else r.loadLevel.labelPl, m,
                        sub = r.lastRecharge?.let { "Recharge: ${RecoveryAnalyzer.rechargeStatusPl(it.nightlyRechargeStatus)}" },
                        accent = when (r.loadLevel) { LoadLevel.NORMAL -> Pc.Positive; LoadLevel.UNKNOWN -> Pc.Muted; else -> Pc.Attention },
                    )
                },
            )
        }

        val key = (a.recovery.insights + a.sleep.insights + a.activity.insights)
            .filter { it.kind == InsightKind.FACT && it.severity == Severity.ATTENTION }.take(4)
        val anomalies = a.anomalies30.filter { it.date >= state.today.minusDays(2) }
        if (key.isNotEmpty() || anomalies.isNotEmpty()) {
            item {
                SectionCard("Na co zwrócić uwagę") {
                    InsightList(key)
                    if (anomalies.isNotEmpty()) {
                        Spacer(Modifier.size(10.dp))
                        anomalies.take(4).forEach { Text("• " + it.describePl(), style = MaterialTheme.typography.bodySmall, color = Pc.Attention) }
                    }
                }
            }
        }
        item {
            Text("Analizy porównują wartości z Twoją normą (mediana z poprzednich 30 dni). To nie jest ocena medyczna.",
                style = MaterialTheme.typography.bodySmall, color = Pc.Muted)
        }
    }
}

@Composable
fun SectionHeader(title: String, hint: String? = null) {
    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.Start) {
        Text(title, style = MaterialTheme.typography.titleMedium, color = Pc.Text)
        if (hint != null) {
            Spacer(Modifier.width(8.dp))
            Text(hint, style = MaterialTheme.typography.bodySmall, color = Pc.Muted)
        }
    }
}
