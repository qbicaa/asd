package com.polaraicoach.ui.screens

import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.polaraicoach.BuildConfig
import com.polaraicoach.data.local.SyncLogEntity
import com.polaraicoach.data.security.SecureStore
import com.polaraicoach.data.settings.AiMode
import com.polaraicoach.data.settings.SettingsState
import com.polaraicoach.ui.components.KeyValueRow
import com.polaraicoach.ui.components.SectionCard
import com.polaraicoach.ui.theme.Pc
import com.polaraicoach.ui.vm.HealthViewModel
import java.time.Instant

@Composable
fun SettingsScreen(
    vm: HealthViewModel,
    settings: SettingsState,
    connected: Boolean,
    syncLog: List<SyncLogEntity>,
    onOpenAuth: (Uri) -> Unit,
    onOpenAvailability: () -> Unit,
    onBack: () -> Unit,
) {
    var clientId by remember { mutableStateOf(vm.secret(SecureStore.KEY_CLIENT_ID).orEmpty()) }
    var clientSecret by remember { mutableStateOf(vm.secret(SecureStore.KEY_CLIENT_SECRET).orEmpty()) }
    var redirect by remember { mutableStateOf(vm.secret(SecureStore.KEY_REDIRECT_URI) ?: BuildConfig.DEFAULT_REDIRECT_URI) }
    var pasted by remember { mutableStateOf("") }
    var aiKey by remember { mutableStateOf(vm.secret(SecureStore.KEY_OPENAI_KEY).orEmpty()) }
    var proxy by remember(settings.proxyUrl) { mutableStateOf(settings.proxyUrl) }
    var model by remember(settings.aiModel) { mutableStateOf(settings.aiModel) }
    var goal by remember(settings.stepGoal) { mutableStateOf(settings.stepGoal.toString()) }
    var confirmWipe by remember { mutableStateOf(false) }
    val clipboard = LocalClipboardManager.current
    var confirmDisconnect by remember { mutableStateOf(false) }

    ScreenList("Ustawienia", "Połączenie, synchronizacja, AI, prywatność", actions = {
        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Wstecz", tint = Pc.Text) }
    }) {
        item {
            SectionCard("Polar AccessLink", if (connected) "Połączono" else "Nie połączono") {
                Text(
                    "1. Zaloguj się na admin.polaraccesslink.com i utwórz klienta API.\n" +
                        "2. Ustaw Redirect URL dokładnie na: $redirect\n" +
                        "3. Wpisz poniżej Client ID i Client Secret (zapisywane zaszyfrowane w Android Keystore).\n" +
                        "4. Naciśnij „Połącz z Polar” i zaloguj się kontem Polar Flow.",
                    color = Pc.Muted, style = MaterialTheme.typography.bodySmall,
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(clientId, { clientId = it }, label = { Text("Client ID") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(clientSecret, { clientSecret = it }, label = { Text("Client Secret") }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
                OutlinedTextField(redirect, { redirect = it }, label = { Text("Redirect URI") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = {
                        vm.putSecret(SecureStore.KEY_CLIENT_ID, clientId)
                        vm.putSecret(SecureStore.KEY_CLIENT_SECRET, clientSecret)
                        vm.putSecret(SecureStore.KEY_REDIRECT_URI, redirect)
                        vm.authorizationUri().onSuccess(onOpenAuth).onFailure { vm.toast(it.message ?: "Błąd") }
                    }) { Text(if (connected) "Połącz ponownie" else "Połącz z Polar") }
                    if (connected) OutlinedButton(onClick = { confirmDisconnect = true }) { Text("Odłącz") }
                }
                Spacer(Modifier.height(10.dp))
                Text("Jeśli przeglądarka nie wróciła do aplikacji (np. używasz redirect https://), wklej tu pełny adres, na który przekierował Polar:",
                    color = Pc.Muted, style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(pasted, { pasted = it }, label = { Text("Adres przekierowania z ?code=…") }, modifier = Modifier.fillMaxWidth())
                TextButton(enabled = pasted.contains("code="), onClick = { vm.handleOAuthCallback(Uri.parse(pasted.trim())); pasted = "" }) { Text("Zakończ autoryzację") }
            }
        }
        item {
            SectionCard("Synchronizacja", "Ostatnia: ${formatSync(settings.lastSyncEpochMs?.let(Instant::ofEpochMilli))}") {
                settings.lastSyncMessage?.let { Text(it, color = Pc.Muted, style = MaterialTheme.typography.bodySmall) }
                Spacer(Modifier.height(8.dp))
                Text("Interwał synchronizacji w tle", color = Pc.Text)
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf(3, 6, 12, 24).forEach { h ->
                        Row(Modifier.selectable(settings.syncIntervalHours == h) { vm.updateSettings { it.copy(syncIntervalHours = h) } }, verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(settings.syncIntervalHours == h, null); Text("$h h", color = Pc.Text)
                        }
                    }
                }
                SwitchRow("Tylko przez Wi-Fi", settings.wifiOnlySync) { v -> vm.updateSettings { it.copy(wifiOnlySync = v) } }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { vm.syncNow() }, enabled = connected) { Text("Synchronizuj teraz") }
                    OutlinedButton(onClick = onOpenAvailability) { Text("Dostępność danych") }
                }
                if (syncLog.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    Text("Historia synchronizacji", color = Pc.Text, style = MaterialTheme.typography.titleSmall)
                    syncLog.take(5).forEach { l ->
                        HorizontalDivider(color = Pc.Outline, modifier = Modifier.padding(vertical = 4.dp))
                        Text("${formatSync(Instant.ofEpochMilli(l.startedAt))} · ${if (l.success) "OK" else "przerwana"}", color = if (l.success) Pc.Positive else Pc.Attention, style = MaterialTheme.typography.bodySmall)
                        Text(l.summary, color = Pc.Muted, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
        item {
            SectionCard("Cele") {
                OutlinedTextField(goal, { goal = it.filter(Char::isDigit).take(6) }, label = { Text("Dzienny cel kroków") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth())
                TextButton(onClick = { goal.toIntOrNull()?.takeIf { it in 1000..100000 }?.let { g -> vm.updateSettings { it.copy(stepGoal = g) } } }) { Text("Zapisz cel") }
            }
        }
        item {
            SectionCard("AI Coach", "Moduł opcjonalny") {
                AiMode.entries.forEach { m ->
                    Row(Modifier.fillMaxWidth().selectable(settings.aiMode == m) { vm.updateSettings { it.copy(aiMode = m) } }.padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(settings.aiMode == m, null)
                        Text(m.labelPl, color = Pc.Text, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                if (settings.aiMode != AiMode.LOCAL_ONLY) {
                    Spacer(Modifier.height(6.dp))
                    SwitchRow("Zgoda na wysyłanie zagregowanych statystyk do modelu AI", settings.aiConsent) { v -> vm.updateSettings { it.copy(aiConsent = v) } }
                    Text(
                        "Wysyłane są: średnie, trendy, odchylenia od normy i anomalie (tekst). Nie są wysyłane: identyfikator Polar, tokeny, surowe próbki tętna ani hipnogramy. " +
                            "Bez zgody AI Coach działa wyłącznie lokalnie.",
                        color = Pc.Muted, style = MaterialTheme.typography.bodySmall,
                    )
                    if (settings.aiMode == AiMode.BACKEND_PROXY) {
                        OutlinedTextField(proxy, { proxy = it }, label = { Text("URL backendu (https://…)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    }
                    OutlinedTextField(aiKey, { aiKey = it }, singleLine = true, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth(),
                        label = { Text(if (settings.aiMode == AiMode.OPENAI_DIRECT) "Klucz OpenAI API" else "Token aplikacji (APP_TOKEN)") })
                    if (settings.aiMode == AiMode.BACKEND_PROXY) {
                        TextButton(onClick = {
                            aiKey = vm.newAppToken()
                            clipboard.setText(AnnotatedString(aiKey))
                            vm.toast("Wygenerowano token i skopiowano do schowka – wklej go jako sekret APP_TOKEN w Cloudflare.")
                        }) { Text("Wygeneruj token i skopiuj") }
                    }
                    OutlinedTextField(model, { model = it }, label = { Text("Model") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = {
                            vm.putSecret(SecureStore.KEY_OPENAI_KEY, aiKey)
                            vm.updateSettings { it.copy(proxyUrl = proxy.trim().trimEnd('/'), aiModel = model.trim().ifEmpty { "gpt-4o-mini" }) }
                            vm.toast("Zapisano ustawienia AI")
                        }) { Text("Zapisz") }
                        TextButton(onClick = {
                            vm.putSecret(SecureStore.KEY_OPENAI_KEY, aiKey)
                            vm.updateSettings { it.copy(proxyUrl = proxy.trim().trimEnd('/'), aiModel = model.trim().ifEmpty { "gpt-4o-mini" }) }
                            vm.testAi()
                        }) { Text("Zapisz i testuj połączenie") }
                    }
                    if (settings.aiMode == AiMode.OPENAI_DIRECT) {
                        Text("Tryb deweloperski: klucz jest przechowywany zaszyfrowany na urządzeniu, ale w produkcji zalecany jest backend pośredniczący (klucz po stronie serwera).",
                            color = Pc.Attention, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
        item {
            SectionCard("Prywatność") {
                KeyValueRow("Baza danych", "zaszyfrowana (SQLCipher AES-256)")
                KeyValueRow("Sekrety i tokeny", "Android Keystore (AES-GCM)")
                KeyValueRow("Kopia zapasowa w chmurze", "wyłączona")
                KeyValueRow("Udostępnianie", "tylko na Twoje żądanie")
                Spacer(Modifier.height(8.dp))
                Button(onClick = { confirmWipe = true }, colors = ButtonDefaults.buttonColors(containerColor = Pc.Negative)) { Text("Usuń wszystkie dane") }
            }
        }
        item { Text("POLAR AI COACH ${BuildConfig.VERSION_NAME} · niezależna aplikacja, nie jest produktem Polar Electro.", color = Pc.Muted, style = MaterialTheme.typography.bodySmall) }
    }

    if (confirmWipe) {
        AlertDialog(
            onDismissRequest = { confirmWipe = false },
            title = { Text("Usunąć wszystkie dane?") },
            text = { Text("Zostaną odwołane uprawnienia Polar i trwale usunięte: dane zdrowotne, tokeny, klucze i ustawienia. Operacji nie można cofnąć.") },
            confirmButton = { TextButton(onClick = { confirmWipe = false; vm.wipeAll(); clientId = ""; clientSecret = ""; aiKey = "" }) { Text("Usuń", color = Pc.Negative) } },
            dismissButton = { TextButton(onClick = { confirmWipe = false }) { Text("Anuluj") } },
        )
    }
    if (confirmDisconnect) {
        AlertDialog(
            onDismissRequest = { confirmDisconnect = false },
            title = { Text("Odłączyć Polar?") },
            text = { Text("Autoryzacja zostanie odwołana w Polar AccessLink (DELETE /v3/users), a token usunięty. Pobrane dane pozostaną na urządzeniu, dopóki ich nie usuniesz.") },
            confirmButton = { TextButton(onClick = { confirmDisconnect = false; vm.disconnect() }) { Text("Odłącz") } },
            dismissButton = { TextButton(onClick = { confirmDisconnect = false }) { Text("Anuluj") } },
        )
    }
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = Pc.Text, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Switch(checked, onChange)
    }
}
