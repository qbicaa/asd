package com.polaraicoach.domain.analytics

/** FACT = computed directly from data; HYPOTHESIS = a possible interpretation; SUGGESTION = actionable idea. */
enum class InsightKind(val labelPl: String) { FACT("Fakt"), HYPOTHESIS("Przypuszczenie"), SUGGESTION("Sugestia"), DATA_GAP("Brak danych") }

enum class Severity { POSITIVE, NEUTRAL, ATTENTION }

data class Insight(val kind: InsightKind, val severity: Severity, val text: String)

internal fun fact(text: String, severity: Severity = Severity.NEUTRAL) = Insight(InsightKind.FACT, severity, text)
internal fun hypothesis(text: String) = Insight(InsightKind.HYPOTHESIS, Severity.NEUTRAL, text)
internal fun suggestion(text: String) = Insight(InsightKind.SUGGESTION, Severity.NEUTRAL, text)
internal fun gap(text: String) = Insight(InsightKind.DATA_GAP, Severity.NEUTRAL, text)

internal fun pct(v: Double, signed: Boolean = true): String =
    if (signed) "%+.0f%%".format(v) else "%.0f%%".format(v)
