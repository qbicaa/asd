package com.polaraicoach.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.polaraicoach.ui.theme.Pc
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

val PL: Locale = Locale.forLanguageTag("pl-PL")
val dateLong: DateTimeFormatter = DateTimeFormatter.ofPattern("EEEE, d MMMM", PL)
val dateShort: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM", PL)
val timeFmt: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm", PL)
private val syncFmt = DateTimeFormatter.ofPattern("d MMM, HH:mm", PL)

fun formatSync(i: Instant?): String = i?.atZone(ZoneId.systemDefault())?.format(syncFmt) ?: "nigdy"

fun fmtInt(v: Number?): String? = v?.let { String.format(PL, "%,d", it.toLong()).replace('\u00A0', ' ').replace('\u202F', ' ') }

@Composable
fun ScreenList(
    title: String,
    subtitle: String? = null,
    actions: @Composable RowScope.() -> Unit = {},
    content: LazyListScope.() -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.headlineMedium, color = Pc.Text)
                    if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = Pc.Muted)
                }
                actions()
            }
        }
        content()
        item { Spacer(Modifier.height(8.dp)) }
    }
}

@Composable
fun TwoTiles(a: @Composable (Modifier) -> Unit, b: @Composable (Modifier) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        a(Modifier.weight(1f))
        b(Modifier.weight(1f))
    }
}
