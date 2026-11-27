package com.polaraicoach.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.polaraicoach.domain.analytics.Insight
import com.polaraicoach.domain.analytics.InsightKind
import com.polaraicoach.domain.analytics.Severity
import com.polaraicoach.ui.theme.Pc

@Composable
fun SectionCard(title: String? = null, subtitle: String? = null, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { visible = true }
    AnimatedVisibility(visible, enter = fadeIn(tween(350)) + slideInVertically(tween(350)) { it / 8 }) {
        Card(
            modifier = modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = Pc.Surface),
            border = BorderStroke(1.dp, Pc.Outline),
        ) {
            Column(Modifier.padding(16.dp)) {
                if (title != null) {
                    Text(title.uppercase(), style = MaterialTheme.typography.labelSmall, color = Pc.Muted)
                    if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = Pc.Muted)
                    Spacer(Modifier.height(10.dp))
                }
                content()
            }
        }
    }
}

/** Big number tile. [value] null renders "brak danych" – never a fake 0. */
@Composable
fun StatTile(label: String, value: String?, modifier: Modifier = Modifier, sub: String? = null, accent: Color = Pc.Cyan, delta: Double? = null, higherIsBetter: Boolean? = null) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = Pc.Surface),
        border = BorderStroke(1.dp, Pc.Outline),
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(6.dp).background(accent, CircleShape))
                Spacer(Modifier.width(6.dp))
                Text(label.uppercase(), style = MaterialTheme.typography.labelSmall, color = Pc.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.height(8.dp))
            if (value != null) {
                Text(value, style = MaterialTheme.typography.headlineSmall, color = Pc.Text, maxLines = 1)
            } else {
                Text("brak danych", style = MaterialTheme.typography.titleMedium, color = Pc.Muted)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (delta != null) DeltaBadge(delta, higherIsBetter)
                if (sub != null) {
                    if (delta != null) Spacer(Modifier.width(6.dp))
                    Text(sub, style = MaterialTheme.typography.bodySmall, color = Pc.Muted, maxLines = 2)
                }
            }
        }
    }
}

@Composable
fun DeltaBadge(deltaPct: Double, higherIsBetter: Boolean?) {
    val color = when {
        kotlin.math.abs(deltaPct) < 3 || higherIsBetter == null -> Pc.Muted
        (deltaPct > 0) == higherIsBetter -> Pc.Positive
        else -> Pc.Attention
    }
    val arrow = if (deltaPct > 0) "▲" else if (deltaPct < 0) "▼" else "•"
    Text(
        "$arrow ${"%.0f".format(kotlin.math.abs(deltaPct))}%",
        color = color,
        style = MaterialTheme.typography.labelMedium,
        modifier = Modifier.background(color.copy(alpha = 0.12f), RoundedCornerShape(6.dp)).padding(horizontal = 6.dp, vertical = 2.dp),
    )
}

@Composable
fun InsightList(insights: List<Insight>) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        insights.forEach { InsightRow(it) }
    }
}

@Composable
fun InsightRow(i: Insight) {
    val (color, tag) = when (i.kind) {
        InsightKind.FACT -> (if (i.severity == Severity.ATTENTION) Pc.Attention else if (i.severity == Severity.POSITIVE) Pc.Positive else Pc.Cyan) to "FAKT"
        InsightKind.HYPOTHESIS -> Pc.Blue to "PRZYPUSZCZENIE"
        InsightKind.SUGGESTION -> Pc.Teal to "SUGESTIA"
        InsightKind.DATA_GAP -> Pc.Muted to "BRAK DANYCH"
    }
    Row {
        Box(Modifier.padding(top = 6.dp).size(width = 3.dp, height = 14.dp).background(color, RoundedCornerShape(2.dp)))
        Spacer(Modifier.width(10.dp))
        Column {
            Text(tag, style = MaterialTheme.typography.labelSmall, color = color)
            Text(i.text, style = MaterialTheme.typography.bodyMedium, color = Pc.Text)
        }
    }
}

@Composable
fun RangeSelector(selected: Int, onSelect: (Int) -> Unit, options: List<Int> = listOf(7, 30, 90)) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { d ->
            FilterChip(
                selected = selected == d,
                onClick = { onSelect(d) },
                label = { Text("$d dni") },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = Pc.Cyan.copy(alpha = 0.15f),
                    selectedLabelColor = Pc.Cyan,
                    labelColor = Pc.Muted,
                ),
            )
        }
    }
}

@Composable
fun KeyValueRow(label: String, value: String?, valueColor: Color = Pc.Text) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, color = Pc.Muted, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Text(value ?: "brak danych", color = if (value == null) Pc.Muted else valueColor, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
    }
}

@Composable
fun EmptyState(title: String, body: String, action: (@Composable () -> Unit)? = null) {
    SectionCard {
        Text(title, style = MaterialTheme.typography.titleMedium, color = Pc.Text)
        Spacer(Modifier.height(6.dp))
        Text(body, style = MaterialTheme.typography.bodyMedium, color = Pc.Muted)
        if (action != null) { Spacer(Modifier.height(12.dp)); action() }
    }
}
