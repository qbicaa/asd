package com.polaraicoach.ui.vm

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.polaraicoach.AppContainer
import com.polaraicoach.SyncState
import com.polaraicoach.data.local.SyncLogEntity
import com.polaraicoach.data.settings.SettingsState
import com.polaraicoach.domain.coach.CoachAnalyses
import com.polaraicoach.domain.model.HealthSnapshot
import com.polaraicoach.domain.source.SyncTrigger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate

data class HealthUiState(
    val loading: Boolean = true,
    val snapshot: HealthSnapshot = HealthSnapshot(),
    val analyses: CoachAnalyses? = null,
    val today: LocalDate = LocalDate.now(),
)

class HealthViewModel(val container: AppContainer) : ViewModel() {

    val settings: StateFlow<SettingsState> = container.settings.state
    val connected: StateFlow<Boolean> = container.connected
    val syncState: StateFlow<SyncState> = container.syncState

    val ui: StateFlow<HealthUiState> = combine(
        container.repository.snapshot { container.lastSyncInstant() },
        container.settings.state,
    ) { snap, s ->
        val today = LocalDate.now()
        HealthUiState(false, snap, CoachAnalyses.compute(snap, today, s.stepGoal), today)
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HealthUiState())

    val syncLog: StateFlow<List<SyncLogEntity>> = container.repository.syncLog()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val messages: SharedFlow<String> = _messages

    init { viewModelScope.launch { container.refreshConnected() } }

    fun syncNow() = viewModelScope.launch {
        if (!container.connected.value) { _messages.tryEmit("Najpierw połącz konto Polar (Ustawienia)."); return@launch }
        val r = container.runSync(SyncTrigger.MANUAL)
        _messages.tryEmit(if (r.success) "Synchronizacja zakończona." else "Synchronizacja przerwana – szczegóły w Ustawieniach.")
    }

    fun authorizationUri(): Result<Uri> = container.beginAuthorization()

    fun handleOAuthCallback(uri: Uri) = viewModelScope.launch {
        container.completeAuthorization(uri)
            .onSuccess { _messages.tryEmit("Połączono z Polar. Trwa pierwsza synchronizacja (90 dni aktywności, 28 nocy)…") }
            .onFailure { _messages.tryEmit(it.message ?: "Błąd autoryzacji") }
    }

    fun disconnect() = viewModelScope.launch {
        container.disconnectPolar()
            .onSuccess { _messages.tryEmit("Odłączono Polar. Autoryzacja została odwołana.") }
            .onFailure { _messages.tryEmit("Odłączono lokalnie, ale Polar zwrócił błąd: ${it.message}") }
    }

    fun wipeAll() = viewModelScope.launch {
        container.wipeEverything()
        _messages.tryEmit("Usunięto wszystkie dane z urządzenia.")
    }

    fun updateSettings(block: (SettingsState) -> SettingsState) {
        val before = container.settings.state.value
        container.settings.update(block)
        val after = container.settings.state.value
        if (connected.value && (before.syncIntervalHours != after.syncIntervalHours || before.wifiOnlySync != after.wifiOnlySync)) {
            container.rescheduleSync()
        }
    }

    fun secret(key: String): String? = container.secureStore.get(key)
    fun putSecret(key: String, value: String?) = container.secureStore.put(key, value?.trim())

    fun toast(msg: String) { _messages.tryEmit(msg) }

    fun testAi() = viewModelScope.launch {
        _messages.tryEmit("Testuję połączenie z AI…")
        container.testAi().onSuccess { _messages.tryEmit(it) }.onFailure { _messages.tryEmit(it.message ?: "Błąd połączenia z AI") }
    }

    /** 40 random URL-safe characters for APP_TOKEN. */
    fun newAppToken(): String {
        val alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789"
        val rnd = java.security.SecureRandom()
        return (1..40).map { alphabet[rnd.nextInt(alphabet.length)] }.joinToString("")
    }
}
