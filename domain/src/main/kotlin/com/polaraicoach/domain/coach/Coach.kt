package com.polaraicoach.domain.coach

import com.polaraicoach.domain.analytics.ActivityAnalysis
import com.polaraicoach.domain.analytics.ActivityAnalyzer
import com.polaraicoach.domain.analytics.Anomaly
import com.polaraicoach.domain.analytics.AnomalyDetector
import com.polaraicoach.domain.analytics.Insight
import com.polaraicoach.domain.analytics.InsightKind
import com.polaraicoach.domain.analytics.LoadLevel
import com.polaraicoach.domain.analytics.Metric
import com.polaraicoach.domain.analytics.RecoveryAnalysis
import com.polaraicoach.domain.analytics.RecoveryAnalyzer
import com.polaraicoach.domain.analytics.ReportGenerator
import com.polaraicoach.domain.analytics.ReportType
import com.polaraicoach.domain.analytics.SeriesExtractor
import com.polaraicoach.domain.analytics.SleepAnalysis
import com.polaraicoach.domain.analytics.SleepAnalyzer
import com.polaraicoach.domain.analytics.SleepWiseAnalysis
import com.polaraicoach.domain.analytics.SleepWiseAnalyzer
import com.polaraicoach.domain.analytics.TrendAnalyzer
import com.polaraicoach.domain.analytics.TrendDirection
import com.polaraicoach.domain.model.AvailabilityStatus
import com.polaraicoach.domain.model.HealthSnapshot
import java.time.LocalDate

data class ChatMessage(val role: Role, val text: String) {
    enum class Role { USER, ASSISTANT }
}

/** Pluggable LLM backend (OpenAI direct, own backend proxy, ...). */
interface LlmClient {
    val name: String
    suspend fun complete(systemPrompt: String, history: List<ChatMessage>, userMessage: String): Result<String>
}

/** All precomputed analyses for one evaluation date. */
data class CoachAnalyses(
    val asOf: LocalDate,
    val sleep: SleepAnalysis,
    val activity: ActivityAnalysis,
    val recovery: RecoveryAnalysis,
    val sleepWise: SleepWiseAnalysis,
    val anomalies30: List<Anomaly>,
) {
    companion object {
        fun compute(s: HealthSnapshot, asOf: LocalDate, stepGoal: Int = 8000) = CoachAnalyses(
            asOf,
            SleepAnalyzer.analyze(s, asOf),
            ActivityAnalyzer.analyze(s, asOf, stepGoal),
            RecoveryAnalyzer.analyze(s, asOf),
            SleepWiseAnalyzer.analyze(s, asOf),
            AnomalyDetector.detect(s, asOf.minusDays(29), asOf),
        )
    }
}

/**
 * Builds the factual context sent to an LLM. Only aggregates are sent (no raw sample streams, no identifiers).
 */
object CoachContextBuilder {
    val SYSTEM_PROMPT = """
        Jesteś analitycznym asystentem zdrowia, snu, aktywności i regeneracji w aplikacji POLAR AI COACH.
        Zasady:
        1. Opieraj się WYŁĄCZNIE na danych z sekcji DANE. Nie wymyślaj wartości. Jeśli danych brakuje – powiedz to wprost.
        2. Każdą odpowiedź dziel na sekcje: "Fakty" (liczby z danych, z datami i porównaniem do normy), "Możliwe interpretacje" (wyraźnie oznaczone jako przypuszczenia), "Proponowane działania" (konkretne, mierzalne, możliwe do sprawdzenia w danych), "Ograniczenia danych".
        3. Nie stawiaj diagnoz medycznych i nie sugeruj chorób. Przy niepokojących, utrzymujących się zmianach zasugeruj konsultację z lekarzem.
        4. Unikaj pustych pochwał i ogólników. Podawaj liczby, różnice procentowe i okresy (7/30/90 dni).
        5. "Norma" oznacza medianę z poprzednich 30 dni użytkownika; z-score liczony jest odpornym odchyleniem (MAD).
        6. Odpowiadaj po polsku, zwięźle.
    """.trimIndent()

    fun build(s: HealthSnapshot, a: CoachAnalyses): String = buildString {
        appendLine("DANE (stan na ${a.asOf}, źródło: Polar AccessLink):")
        appendLine()
        appendLine("Dostępność danych:")
        s.availability.forEach { appendLine("- ${it.type.labelPl}: ${it.status.labelPl}${if (it.recordCount > 0) " (${it.recordCount} rekordów)" else ""}") }
        appendLine()
        fun section(title: String, list: List<Insight>) {
            appendLine("$title:")
            list.filter { it.kind == InsightKind.FACT || it.kind == InsightKind.DATA_GAP }.forEach { appendLine("- ${it.text}") }
            appendLine()
        }
        section("Aktywność", a.activity.insights)
        section("Sen", a.sleep.insights)
        section("Regeneracja", a.recovery.insights)
        section("SleepWise (czujność i rytm dobowy, wyliczane przez Polar)", a.sleepWise.insights)
        appendLine("Poziom sygnałów obciążenia: ${a.recovery.loadLevel.labelPl}")
        appendLine()
        appendLine("Średnie okresowe (7 / 30 / 90 dni):")
        val metrics = listOf(Metric.STEPS, Metric.ACTIVE_MINUTES, Metric.SLEEP_TOTAL_MIN, Metric.SLEEP_SCORE, Metric.BEDTIME_MIN, Metric.WAKE_MIN, Metric.NIGHT_HR, Metric.HRV, Metric.ANS_CHARGE)
        metrics.forEach { m ->
            val ser = SeriesExtractor.series(s, m)
            val cells = listOf(7, 30, 90).map { d ->
                val c = TrendAnalyzer.comparePeriods(ser, m, a.asOf, d)
                c.currentMean?.let { "${m.format(it)} (n=${c.nCurrent})" } ?: "brak"
            }
            val t = TrendAnalyzer.trend(ser, m, a.asOf, 30)
            appendLine("- ${m.labelPl}: ${cells.joinToString(" / ")}; trend 30 dni: ${t.direction.labelPl}")
        }
        appendLine()
        appendLine("Anomalie (30 dni, |z| ≥ 2):")
        if (a.anomalies30.isEmpty()) appendLine("- brak") else a.anomalies30.take(15).forEach { appendLine("- ${it.describePl()}") }
        appendLine()
        appendLine(ReportGenerator.toPlainText(ReportGenerator.generate(s, ReportType.WEEKLY, a.asOf)))
    }
}

/**
 * Deterministic, offline coach. Works without any AI key; answers the common questions directly from analyses.
 * Always separates facts from hypotheses.
 */
object RuleBasedCoach {
    enum class Intent { FATIGUE, SLEEP_TREND, RECOVERY_WEEK, ACTIVITY_SUFFICIENT, CHANGES_30, GENERAL }

    fun detectIntent(q: String): Intent {
        val t = q.lowercase()
        return when {
            listOf("zmęcz", "zmecz", "senny", "energi", "wyczerp").any { it in t } -> Intent.FATIGUE
            listOf("30 dni", "miesiąc", "miesiac", "zmian").any { it in t } -> Intent.CHANGES_30
            listOf("regener", "hrv", "recharge", "tętno", "tetno").any { it in t } -> Intent.RECOVERY_WEEK
            listOf("sen", "śpi", "spie", "spię", "spa", "zasyp", "budz").any { it in t } -> Intent.SLEEP_TREND
            listOf("aktywn", "krok", "ruch", "trening", "wystarcz").any { it in t } -> Intent.ACTIVITY_SUFFICIENT
            else -> Intent.GENERAL
        }
    }

    fun answer(question: String, s: HealthSnapshot, a: CoachAnalyses): String {
        val intent = detectIntent(question)
        val facts = mutableListOf<String>()
        val hyps = mutableListOf<String>()
        val actions = mutableListOf<String>()
        val limits = mutableListOf<String>()

        fun take(list: List<Insight>) {
            list.forEach {
                when (it.kind) {
                    InsightKind.FACT -> facts += it.text
                    InsightKind.HYPOTHESIS -> hyps += it.text
                    InsightKind.SUGGESTION -> actions += it.text
                    InsightKind.DATA_GAP -> limits += it.text
                }
            }
        }

        when (intent) {
            Intent.FATIGUE -> {
                take(a.recovery.insights); take(a.sleep.insights.take(4)); take(a.sleepWise.insights)
                if (a.recovery.signals.isEmpty() && a.recovery.loadLevel != LoadLevel.UNKNOWN)
                    hyps += "Obiektywne wskaźniki (tętno nocne, HRV, sen) nie odbiegają od Twojej normy – zmęczenie może mieć przyczyny, których opaska nie mierzy (stres, nawodnienie, dieta, choroba)."
                val ex = a.activity.week
                facts += "Obciążenie ostatnich 7 dni: ${ex.exercises} treningów, ${Metric.formatMinutes(ex.exerciseMinutes)}; śr. ${ex.avgSteps?.toInt() ?: "—"} kroków/dzień."
            }
            Intent.SLEEP_TREND -> {
                take(a.sleep.insights)
                take(a.sleepWise.insights.filter { it.kind == InsightKind.FACT })
                val t = a.sleep.trend30
                facts += when (t.direction) {
                    TrendDirection.INSUFFICIENT -> "Za mało nocy (${t.n}) do oceny trendu 30-dniowego."
                    else -> "Trend długości snu 30 dni: ${t.direction.labelPl}${t.changeOverPeriod?.let { " (${Metric.formatMinutes(it)})" } ?: ""}. Trend 90 dni: ${a.sleep.trend90.direction.labelPl}."
                }
                a.sleep.month.avgScore?.let { facts += "Średni sleep score 30 dni: ${"%.0f".format(it)}; 7 dni: ${a.sleep.week.avgScore?.let { s7 -> "%.0f".format(s7) } ?: "—"}." }
            }
            Intent.RECOVERY_WEEK -> take(a.recovery.insights)
            Intent.ACTIVITY_SUFFICIENT -> {
                take(a.activity.insights)
                val w = a.activity.week
                if (w.avgActiveMin != null) {
                    facts += "Łączny czas aktywności w 7 dniach: ${Metric.formatMinutes(w.totalActiveMin)} (${w.daysWithData} dni z danymi)."
                }
                limits += "AccessLink nie podaje tu minut w strefach intensywności dla aktywności dziennej, więc nie da się bezpośrednio sprawdzić normy WHO 150–300 min umiarkowanej aktywności."
            }
            Intent.CHANGES_30 -> {
                val cmp = listOf(Metric.STEPS, Metric.SLEEP_TOTAL_MIN, Metric.SLEEP_SCORE, Metric.NIGHT_HR, Metric.HRV).mapNotNull { m ->
                    val c = TrendAnalyzer.comparePeriods(SeriesExtractor.series(s, m), m, a.asOf, 30)
                    if (c.currentMean == null) null
                    else "${m.labelPl}: ${m.format(c.currentMean)} (30 dni)" + (c.previousMean?.let { p -> " vs ${m.format(p)} (poprzednie 30 dni)" } ?: " – brak danych z poprzednich 30 dni")
                }
                facts += cmp
                if (a.anomalies30.isNotEmpty()) facts += "Wykryte anomalie (${a.anomalies30.size}): " + a.anomalies30.take(5).joinToString("; ") { it.describePl() }
                else facts += "Brak anomalii |z| ≥ 2 w ostatnich 30 dniach."
                take(a.sleep.insights.filter { it.kind != InsightKind.FACT })
                take(a.recovery.insights.filter { it.kind != InsightKind.FACT })
            }
            Intent.GENERAL -> { take(a.activity.insights.take(3)); take(a.sleep.insights.take(3)); take(a.recovery.insights.take(3)) }
        }

        s.availability.filter { it.status != AvailabilityStatus.AVAILABLE && it.status != AvailabilityStatus.NOT_CHECKED }
            .take(4).forEach { limits += "${it.type.labelPl}: ${it.status.labelPl.lowercase()}." }

        return buildString {
            appendLine("Fakty")
            if (facts.isEmpty()) appendLine("• Brak danych do odpowiedzi na to pytanie. Zsynchronizuj opaskę z Polar Flow, a następnie dane w aplikacji.")
            facts.distinct().forEach { appendLine("• $it") }
            if (hyps.isNotEmpty()) { appendLine(); appendLine("Możliwe interpretacje (przypuszczenia)"); hyps.distinct().forEach { appendLine("• $it") } }
            if (actions.isNotEmpty()) { appendLine(); appendLine("Proponowane działania"); actions.distinct().forEach { appendLine("• $it") } }
            if (limits.isNotEmpty()) { appendLine(); appendLine("Ograniczenia danych"); limits.distinct().forEach { appendLine("• $it") } }
            appendLine()
            append("Analiza lokalna (bez modelu AI). To nie jest porada medyczna.")
        }.trim()
    }
}
