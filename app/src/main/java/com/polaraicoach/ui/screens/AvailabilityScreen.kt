package com.polaraicoach.ui.screens

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.polaraicoach.domain.model.AvailabilityStatus
import com.polaraicoach.domain.model.DataType
import com.polaraicoach.ui.components.SectionCard
import com.polaraicoach.ui.theme.Pc
import com.polaraicoach.ui.vm.HealthUiState

/** What Polar Loop is expected to deliver (from Polar product info) – the real answer is the measured status. */
private fun expectation(t: DataType): String = when (t) {
    DataType.DAILY_ACTIVITY -> "Polar Loop: kroki, kalorie, czas aktywności – oczekiwane."
    DataType.SLEEP -> "Polar Loop: Sleep Plus Stages – oczekiwane."
    DataType.NIGHTLY_RECHARGE -> "Polar Loop: Nightly Recharge z HRV i oddechem – oczekiwane."
    DataType.CONTINUOUS_HR -> "Polar Loop: tętno 24/7 – dostępne. Szczegóły odpowiedzi API dla każdego dnia powyżej."
    DataType.EXERCISES -> "Treningi wykryte automatycznie lub zapisane w Polar Flow."
    DataType.CARDIO_LOAD -> "Zależy od zarejestrowanych treningów z tętnem."
    DataType.SLEEPWISE -> "Polar Loop: potwierdzone na prawdziwym koncie (11.2026)."
    DataType.SKIN_TEMPERATURE -> "Polar Loop: API nie zwróciło danych (pomiar 11.2026)."
    DataType.SPO2 -> "Polar Loop: API nie zwróciło danych (pomiar 11.2026)."
    DataType.ECG -> "Polar Loop: API nie zwróciło danych (pomiar 11.2026)."
}

@Composable
fun AvailabilityScreen(state: HealthUiState, onBack: () -> Unit) {
    ScreenList("Dostępność danych", "Zmierzona przy ostatniej synchronizacji z AccessLink", actions = {
        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Wstecz", tint = Pc.Text) }
    }) {
        item {
            Text(
                "Aplikacja nie zakłada, że Polar Loop udostępnia wszystkie pomiary. Każdy typ danych jest sprawdzany na żywo w API. " +
                    "Jeśli dane nie są dostępne, ekrany pokazują „brak danych” – wartości nigdy nie są symulowane.",
                color = Pc.Muted, style = MaterialTheme.typography.bodySmall,
            )
        }
        state.snapshot.availability.forEach { a ->
            item {
                val color = when (a.status) {
                    AvailabilityStatus.AVAILABLE -> Pc.Positive
                    AvailabilityStatus.NOT_CHECKED -> Pc.Muted
                    AvailabilityStatus.NO_DATA -> Pc.Attention
                    else -> Pc.Negative
                }
                SectionCard(a.type.labelPl) {
                    Text(a.status.labelPl + if (a.recordCount > 0) " · ${a.recordCount} rekordów" else "", color = color, style = MaterialTheme.typography.titleMedium)
                    a.detail?.let { Text(it, color = Pc.Muted, style = MaterialTheme.typography.bodySmall) }
                    a.checkedAt?.let { Text("Sprawdzono: ${formatSync(it)}", color = Pc.Muted, style = MaterialTheme.typography.bodySmall) }
                    Spacer(Modifier.height(4.dp))
                    Text(expectation(a.type), color = Pc.Muted, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        item {
            Text(
                "Okna danych AccessLink: sen i Nightly Recharge – 28 nocy wstecz; treningi – 30 dni; aktywność dzienna – do 28 dni na zapytanie. " +
                    "Dłuższa historia (90 dni) gromadzi się lokalnie z kolejnych synchronizacji.",
                color = Pc.Muted, style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}
