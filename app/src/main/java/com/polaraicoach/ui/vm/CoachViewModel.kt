package com.polaraicoach.ui.vm

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.polaraicoach.AppContainer
import com.polaraicoach.domain.analytics.ReportGenerator
import com.polaraicoach.domain.analytics.ReportType
import com.polaraicoach.domain.coach.ChatMessage
import com.polaraicoach.domain.coach.CoachAnalyses
import com.polaraicoach.domain.coach.CoachContextBuilder
import com.polaraicoach.domain.coach.RuleBasedCoach
import com.polaraicoach.domain.model.HealthSnapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class CoachUiState(
    val messages: List<ChatMessage> = emptyList(),
    val busy: Boolean = false,
    val engineLabel: String = "Analiza lokalna",
)

class CoachViewModel(private val container: AppContainer) : ViewModel() {
    private val _state = MutableStateFlow(CoachUiState())
    val state: StateFlow<CoachUiState> = _state.asStateFlow()

    fun refreshEngine() {
        _state.value = _state.value.copy(engineLabel = container.llmClient()?.name ?: "Analiza lokalna (bez AI w chmurze)")
    }

    fun ask(question: String, snapshot: HealthSnapshot, analyses: CoachAnalyses?) {
        if (question.isBlank() || _state.value.busy) return
        val history = _state.value.messages
        _state.value = _state.value.copy(messages = history + ChatMessage(ChatMessage.Role.USER, question), busy = true)
        viewModelScope.launch {
            val a = analyses ?: withContext(Dispatchers.Default) { CoachAnalyses.compute(snapshot, java.time.LocalDate.now()) }
            val answer = answer(question, snapshot, a, history)
            _state.value = _state.value.copy(messages = _state.value.messages + ChatMessage(ChatMessage.Role.ASSISTANT, answer), busy = false)
        }
    }

    /** Summary of a report: AI if configured and consented, otherwise deterministic text. */
    suspend fun summarizeReport(type: ReportType, snapshot: HealthSnapshot, analyses: CoachAnalyses): String {
        val report = ReportGenerator.generate(snapshot, type, analyses.asOf)
        val client = container.llmClient() ?: return ReportGenerator.toPlainText(report)
        val prompt = "Przygotuj zwięzłe podsumowanie (${type.labelPl.lowercase()}) na podstawie danych. Wskaż 3 najważniejsze zmiany, anomalie i 2–3 konkretne działania."
        return client.complete(CoachContextBuilder.SYSTEM_PROMPT + "\n\n" + CoachContextBuilder.build(snapshot, analyses), emptyList(), prompt)
            .getOrElse { "${it.message}\n\n" + ReportGenerator.toPlainText(report) }
    }

    private suspend fun answer(q: String, s: HealthSnapshot, a: CoachAnalyses, history: List<ChatMessage>): String {
        val local = withContext(Dispatchers.Default) { RuleBasedCoach.answer(q, s, a) }
        val client = container.llmClient() ?: return local
        val context = withContext(Dispatchers.Default) { CoachContextBuilder.build(s, a) }
        return client.complete(CoachContextBuilder.SYSTEM_PROMPT + "\n\n" + context, history, q)
            .getOrElse { e -> "⚠ ${e.message ?: "Błąd AI"} – poniżej analiza lokalna.\n\n$local" }
    }

    fun clear() { _state.value = _state.value.copy(messages = emptyList()) }
}
