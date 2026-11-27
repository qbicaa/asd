package com.polaraicoach.domain.analytics

import com.polaraicoach.domain.model.CardioLoadDay
import com.polaraicoach.domain.model.HealthSnapshot
import com.polaraicoach.domain.model.NightlyRecharge
import java.time.LocalDate

enum class LoadLevel(val labelPl: String) {
    NORMAL("w normie"),
    SLIGHT("lekko podwyższone"),
    ELEVATED("podwyższone"),
    UNKNOWN("za mało danych"),
}

/** A single objective signal of increased load relative to the personal baseline. */
data class LoadSignal(val metric: Metric, val description: String)

data class RecoveryAnalysis(
    val asOf: LocalDate,
    val lastRecharge: NightlyRecharge?,
    val lastCardio: CardioLoadDay?,
    val nightHr: Deviation?,
    val hrv: Deviation?,
    val breathing: Deviation?,
    val ansCharge: Double?,
    val hrvTrend30: Trend,
    val nightHrTrend30: Trend,
    val hrvWeekVsPrevious: PeriodComparison,
    val nightHrWeekVsPrevious: PeriodComparison,
    val signals: List<LoadSignal>,
    val loadLevel: LoadLevel,
    val insights: List<Insight>,
)

object RecoveryAnalyzer {
    /** Polar nightly_recharge_status is 1..6 (very poor .. very good). */
    fun rechargeStatusPl(status: Int?): String = when (status) {
        1 -> "bardzo słaba"
        2 -> "słaba"
        3 -> "przeciętna"
        4 -> "OK"
        5 -> "dobra"
        6 -> "bardzo dobra"
        else -> "brak"
    }

    fun analyze(s: HealthSnapshot, asOf: LocalDate): RecoveryAnalysis {
        val hrS = SeriesExtractor.series(s, Metric.NIGHT_HR)
        val hrvS = SeriesExtractor.series(s, Metric.HRV)
        val brS = SeriesExtractor.series(s, Metric.BREATHING_RATE)
        val sleepS = SeriesExtractor.series(s, Metric.SLEEP_TOTAL_MIN)
        val last = s.recharge.filter { !it.date.isAfter(asOf) }.maxByOrNull { it.date }
        val lastCardio = s.cardioLoad.filter { !it.date.isAfter(asOf) }.maxByOrNull { it.date }
        val d = last?.date
        val hr = d?.let { deviation(hrS, Metric.NIGHT_HR, it) }
        val hrv = d?.let { deviation(hrvS, Metric.HRV, it) }
        val br = d?.let { deviation(brS, Metric.BREATHING_RATE, it) }
        val lastSleep = s.sleep.filter { !it.date.isAfter(asOf) }.maxByOrNull { it.date }
        val sleepDev = lastSleep?.let { deviation(sleepS, Metric.SLEEP_TOTAL_MIN, it.date) }

        val signals = mutableListOf<LoadSignal>()
        hr?.z?.let { if (it >= 1.5) signals += LoadSignal(Metric.NIGHT_HR, "Tętno nocne ${hr.value.toInt()} bpm, ${"%+.1f".format(hr.value - hr.baseline.median)} bpm ponad medianę (z = ${"%.1f".format(it)}).") }
        hrv?.z?.let { if (it <= -1.5) signals += LoadSignal(Metric.HRV, "HRV ${hrv.value.toInt()} ms, ${pct(hrv.deltaPct ?: 0.0)} względem mediany ${hrv.baseline.median.toInt()} ms (z = ${"%.1f".format(it)}).") }
        br?.z?.let { if (it >= 2.0) signals += LoadSignal(Metric.BREATHING_RATE, "Częstość oddechu ${"%.1f".format(br.value)}/min, wyraźnie powyżej normy (z = ${"%.1f".format(it)}).") }
        last?.ansCharge?.let { if (it <= -3.0) signals += LoadSignal(Metric.ANS_CHARGE, "ANS charge ${"%.1f".format(it)} (skala Polar -10…+10) – poniżej typowego zakresu.") }
        sleepDev?.let { sd -> if ((sd.value - sd.baseline.median) <= -60) signals += LoadSignal(Metric.SLEEP_TOTAL_MIN, "Sen ${Metric.formatMinutes(sd.value)}, o ${Metric.formatMinutes(sd.baseline.median - sd.value)} krócej niż mediana.") }
        lastCardio?.ratio?.let { if (it > 1.5) signals += LoadSignal(Metric.CARDIO_LOAD_RATIO, "Cardio load ratio ${"%.2f".format(it)} – obciążenie krótkoterminowe wyraźnie przewyższa tolerancję.") }

        val enoughData = hr != null || hrv != null
        val level = when {
            !enoughData -> LoadLevel.UNKNOWN
            signals.size >= 3 -> LoadLevel.ELEVATED
            signals.size >= 1 -> LoadLevel.SLIGHT
            else -> LoadLevel.NORMAL
        }

        val hrvTrend = TrendAnalyzer.trend(hrvS, Metric.HRV, asOf, 30)
        val hrTrend = TrendAnalyzer.trend(hrS, Metric.NIGHT_HR, asOf, 30)
        val hrvCmp = TrendAnalyzer.comparePeriods(hrvS, Metric.HRV, asOf, 7)
        val hrCmp = TrendAnalyzer.comparePeriods(hrS, Metric.NIGHT_HR, asOf, 7)

        val ins = mutableListOf<Insight>()
        if (s.recharge.isEmpty()) {
            ins += gap("Brak danych Nightly Recharge (HRV, tętno nocne). Pojawiają się po nocy z opaską i synchronizacji z Polar Flow; API udostępnia ostatnie 28 dni.")
        } else {
            last?.let { r ->
                ins += fact("Ostatni Nightly Recharge (${r.date}): status ${rechargeStatusPl(r.nightlyRechargeStatus)}, ANS charge ${r.ansCharge?.let { "%.1f".format(it) } ?: "—"}, HRV ${r.hrvAvgMs ?: "—"} ms, tętno ${r.heartRateAvg ?: "—"} bpm.")
            }
            if (hr == null && hrv == null) ins += gap("Do wyznaczenia własnej normy potrzeba min. ${BaselineCalculator.MIN_POINTS} nocy z ostatnich 30 dni.")
            hrvCmp.deltaPct?.let { ins += fact("HRV tydzień do tygodnia: ${pct(it)} (śr. ${hrvCmp.currentMean!!.toInt()} vs ${hrvCmp.previousMean!!.toInt()} ms).") }
            hrCmp.delta?.let { ins += fact("Tętno nocne tydzień do tygodnia: ${"%+.1f".format(it)} bpm.") }
            if (hrvTrend.direction != TrendDirection.INSUFFICIENT && hrvTrend.direction != TrendDirection.STABLE)
                ins += fact("Trend HRV (30 dni): ${hrvTrend.direction.labelPl} (${"%+.1f".format(hrvTrend.changeOverPeriod!!)} ms w okresie).")
            signals.forEach { ins += fact(it.description, Severity.ATTENTION) }
            if (level == LoadLevel.SLIGHT || level == LoadLevel.ELEVATED) {
                ins += hypothesis("Takie zestawienie sygnałów bywa związane z wysokim obciążeniem treningowym, stresem, krótkim snem, alkoholem lub początkiem infekcji. Dane nie pozwalają wskazać przyczyny.")
                ins += suggestion("Rozważ dzień o niższej intensywności i wcześniejsze położenie się; sprawdź, czy sygnały ustąpią w ciągu 1–2 nocy.")
            }
            if (level == LoadLevel.NORMAL) ins += fact("Wskaźniki regeneracji mieszczą się w Twojej 30-dniowej normie.", Severity.POSITIVE)
        }
        lastCardio?.let { c ->
            ins += fact("Cardio load (${c.date}): status ${c.status ?: "—"}, ratio ${c.ratio?.let { "%.2f".format(it) } ?: "—"}, strain ${c.strain?.let { "%.1f".format(it) } ?: "—"}, tolerance ${c.tolerance?.let { "%.1f".format(it) } ?: "—"}.")
        }
        return RecoveryAnalysis(asOf, last, lastCardio, hr, hrv, br, last?.ansCharge, hrvTrend, hrTrend, hrvCmp, hrCmp, signals, level, ins)
    }
}
