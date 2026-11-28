package com.polaraicoach.domain.analytics

import com.polaraicoach.domain.model.AlertnessPeriod
import com.polaraicoach.domain.model.CircadianBedtime
import com.polaraicoach.domain.model.HealthSnapshot
import com.polaraicoach.domain.model.SleepNight
import java.time.Duration
import java.time.LocalDate
import java.time.OffsetDateTime

data class GateAdherence(val nightsChecked: Int, val inGate: Int, val early: Int, val late: Int, val avgDeviationMin: Double?)

data class SleepWiseAnalysis(
    val latestAlertness: AlertnessPeriod?,
    val nextGate: CircadianBedtime?,
    val adherence14: GateAdherence,
    val avgGrade7: Double?,
    val avgGradePrev7: Double?,
    val insights: List<Insight>,
)

object SleepWiseAnalyzer {
    /** Polar enum suffix -> Polish label. Unknown values are shown raw (never guessed). */
    fun classificationPl(raw: String?): String? = raw?.let {
        when {
            it.endsWith("_WEAK") -> "słaba"
            it.endsWith("_FAIR") -> "przeciętna"
            it.endsWith("_GOOD") -> "dobra"
            it.endsWith("_STRONG") || it.endsWith("_EXCELLENT") -> "bardzo dobra"
            else -> it.substringAfterLast("CLASSIFICATION_").lowercase()
        }
    }

    fun inertiaPl(raw: String?): String? = raw?.let {
        when {
            it.endsWith("_NO_INERTIA") || it.endsWith("_NONE") -> "brak"
            it.endsWith("_MILD") || it.endsWith("_LOW") -> "łagodna"
            it.endsWith("_MODERATE") -> "umiarkowana"
            it.endsWith("_HIGH") || it.endsWith("_HEAVY") || it.endsWith("_SEVERE") -> "silna"
            else -> it.substringAfterLast("INERTIA_").lowercase()
        }
    }

    fun qualityPl(raw: String?): String? = raw?.let {
        when {
            it.endsWith("_COMPROMISED") -> "zaburzona (niepewna prognoza)"
            it.endsWith("_WEAK") -> "słaba"
            it.endsWith("_GOOD") || it.endsWith("_STRONG") || it.endsWith("_CLEAR") -> "wyraźna"
            else -> it.substringAfterLast("QUALITY_").lowercase()
        }
    }

    /** ALERTNESS_LEVEL_MINIMAL .. ALERTNESS_LEVEL_HIGH -> 1..5; null if unknown. */
    fun alertnessLevel(raw: String): Int? = when {
        raw.endsWith("_MINIMAL") -> 1
        raw.endsWith("_VERY_LOW") -> 2
        raw.endsWith("_LOW") -> 3
        raw.endsWith("_MODERATE") || raw.endsWith("_MEDIUM") -> 4
        raw.endsWith("_VERY_HIGH") -> 6
        raw.endsWith("_HIGH") -> 5
        else -> null
    }

    /** Finds the HISTORY gate that applied to a given night (gate window containing/nearest to sleep start). */
    private fun gateFor(night: SleepNight, gates: List<CircadianBedtime>): CircadianBedtime? {
        val start = night.start ?: return null
        return gates.filter { !it.isPrediction && it.gateStart != null && it.gateEnd != null }
            .filter { Duration.between(it.gateStart!!, start).abs() < Duration.ofHours(10) }
            .minByOrNull { Duration.between(it.gateStart!!, start).abs() }
    }

    fun adherence(nights: List<SleepNight>, gates: List<CircadianBedtime>, asOf: LocalDate, days: Int): GateAdherence {
        var inGate = 0; var early = 0; var late = 0
        val devs = mutableListOf<Double>()
        nights.filter { it.date.isAfter(asOf.minusDays(days.toLong())) && !it.date.isAfter(asOf) }.forEach { n ->
            val g = gateFor(n, gates) ?: return@forEach
            val s = n.start!!
            val gs = g.gateStart!!
            val ge = g.gateEnd!!
            when {
                s.isBefore(gs) -> { early++; devs += -Duration.between(s, gs).toMinutes().toDouble() }
                s.isAfter(ge) -> { late++; devs += Duration.between(ge, s).toMinutes().toDouble() }
                else -> { inGate++; devs += 0.0 }
            }
        }
        return GateAdherence(inGate + early + late, inGate, early, late, Stats.mean(devs))
    }

    fun analyze(s: HealthSnapshot, asOf: LocalDate, now: OffsetDateTime = OffsetDateTime.now()): SleepWiseAnalysis {
        val latest = s.alertness.filter { !it.date.isAfter(asOf) && it.resultType?.contains("PREDICTION") != true }
            .maxByOrNull { it.periodStart }
            ?: s.alertness.filter { !it.date.isAfter(asOf) }.maxByOrNull { it.periodStart }
        val next = s.bedtimes.filter { it.gateEnd != null && it.gateEnd.isAfter(now) }.minByOrNull { it.gateStart ?: it.periodStart }
            ?: s.bedtimes.filter { it.isPrediction }.maxByOrNull { it.periodStart }
        val adh = adherence(s.sleep, s.bedtimes, asOf, 14)
        fun avgGrade(from: LocalDate, to: LocalDate) = Stats.mean(
            s.alertness.filter { !it.date.isBefore(from) && !it.date.isAfter(to) && it.resultType?.contains("PREDICTION") != true }.mapNotNull { it.grade },
        )
        val g7 = avgGrade(asOf.minusDays(6), asOf)
        val gPrev = avgGrade(asOf.minusDays(13), asOf.minusDays(7))

        val ins = mutableListOf<Insight>()
        if (s.alertness.isEmpty() && s.bedtimes.isEmpty()) {
            ins += gap("Brak danych SleepWise. Polar wylicza je po kilku nocach z opaską.")
        } else {
            latest?.let { a ->
                ins += fact("Czujność (SleepWise) ${a.date}: ocena ${a.grade?.let { "%.1f".format(it) } ?: "—"}" +
                    (classificationPl(a.gradeClassification)?.let { " ($it)" } ?: "") +
                    (inertiaPl(a.sleepInertia)?.let { ", inercja senna: $it" } ?: "") + ".",
                    if (a.gradeClassification?.endsWith("_WEAK") == true) Severity.ATTENTION else Severity.NEUTRAL)
            }
            if (g7 != null && gPrev != null) ins += fact("Średnia ocena czujności: ${"%.1f".format(g7)} (7 dni) vs ${"%.1f".format(gPrev)} (poprzednie 7 dni).")
            next?.let { b ->
                if (b.gateStart != null && b.gateEnd != null) {
                    ins += fact("Zalecane okno zaśnięcia (sleep gate): ${b.gateStart.toLocalTime().hhmm()}–${b.gateEnd.toLocalTime().hhmm()}" +
                        (qualityPl(b.quality)?.let { ", rytm dobowy: $it" } ?: "") + ".")
                }
            }
            if (adh.nightsChecked >= 3) {
                ins += fact("Zaśnięcie w oknie SleepWise: ${adh.inGate} z ${adh.nightsChecked} nocy (14 dni); za wcześnie ${adh.early}, za późno ${adh.late}.",
                    if (adh.late > adh.nightsChecked / 2) Severity.ATTENTION else Severity.NEUTRAL)
                if (adh.late > adh.inGate) {
                    ins += hypothesis("Zasypianie po zamknięciu okna snu może utrudniać szybkie zaśnięcie i obniżać czujność następnego dnia – to mechanizm, na którym opiera się SleepWise, a nie wniosek z Twoich danych.")
                    ins += suggestion("Przez tydzień celuj w zaśnięcie w oknie SleepWise i porównaj ocenę czujności w raporcie tygodniowym.")
                }
            }
        }
        return SleepWiseAnalysis(latest, next, adh, g7, gPrev, ins)
    }

    private fun java.time.LocalTime.hhmm() = "%02d:%02d".format(hour, minute)
}
