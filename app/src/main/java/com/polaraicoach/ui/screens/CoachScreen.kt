package com.polaraicoach.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.polaraicoach.domain.coach.ChatMessage
import com.polaraicoach.ui.theme.Pc
import com.polaraicoach.ui.vm.CoachUiState
import com.polaraicoach.ui.vm.HealthUiState

val SUGGESTED_QUESTIONS = listOf(
    "Dlaczego jestem dzisiaj bardziej zmęczony?",
    "Czy mój sen się poprawia?",
    "Jak wygląda moja regeneracja w ostatnim tygodniu?",
    "Czy moja aktywność jest wystarczająca?",
    "Jakie zmiany zauważasz w ostatnich 30 dniach?",
)

@Composable
fun CoachScreen(health: HealthUiState, coach: CoachUiState, onAsk: (String) -> Unit, onClear: () -> Unit) {
    var input by rememberSaveable { mutableStateOf("") }
    val listState = rememberLazyListState()
    LaunchedEffect(coach.messages.size) { if (coach.messages.isNotEmpty()) listState.animateScrollToItem(coach.messages.size) }

    Column(Modifier.fillMaxSize().imePadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("AI Coach", style = MaterialTheme.typography.headlineMedium, color = Pc.Text)
                Text("Silnik: ${coach.engineLabel}", style = MaterialTheme.typography.bodySmall, color = Pc.Muted)
            }
            IconButton(onClick = onClear) { Icon(Icons.Outlined.DeleteSweep, "Wyczyść", tint = Pc.Muted) }
        }
        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Text(
                    "Odpowiedzi opierają się na Twoich danych z ostatnich 7, 30 i 90 dni oraz Twojej normie (mediana 30 dni). " +
                        "Fakty są oddzielone od przypuszczeń. Coach nie stawia diagnoz medycznych.",
                    style = MaterialTheme.typography.bodySmall, color = Pc.Muted,
                )
            }
            items(coach.messages) { m -> Bubble(m) }
            if (coach.busy) item { Row(verticalAlignment = Alignment.CenterVertically) { CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = Pc.Cyan); Text("  analizuję dane…", color = Pc.Muted) } }
        }
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(SUGGESTED_QUESTIONS) { q ->
                AssistChip(
                    onClick = { onAsk(q) }, label = { Text(q) },
                    colors = AssistChipDefaults.assistChipColors(labelColor = Pc.Cyan),
                )
            }
        }
        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = input, onValueChange = { input = it },
                modifier = Modifier.weight(1f),
                placeholder = { Text("Zapytaj o sen, aktywność, regenerację…") },
                maxLines = 4,
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Pc.Cyan, unfocusedBorderColor = Pc.Outline),
            )
            IconButton(onClick = { onAsk(input); input = "" }, enabled = input.isNotBlank() && !coach.busy && !health.loading) {
                Icon(Icons.AutoMirrored.Filled.Send, "Wyślij", tint = if (input.isNotBlank()) Pc.Cyan else Pc.Muted)
            }
        }
    }
}

@Composable
private fun Bubble(m: ChatMessage) {
    val user = m.role == ChatMessage.Role.USER
    Box(Modifier.fillMaxWidth(), contentAlignment = if (user) Alignment.CenterEnd else Alignment.CenterStart) {
        SelectionContainer {
            Text(
                m.text,
                modifier = Modifier
                    .widthIn(max = 340.dp)
                    .background(if (user) Pc.Blue.copy(alpha = 0.25f) else Pc.Surface2, RoundedCornerShape(16.dp))
                    .padding(12.dp),
                color = Pc.Text,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
    Spacer(Modifier.size(2.dp))
}
