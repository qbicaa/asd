package com.polaraicoach.domain.analytics

import com.polaraicoach.domain.model.HealthSnapshot
import com.polaraicoach.domain.model.SleepNight
import java.time.LocalDate

data class SleepPeriodStats(
    val days: Int,
    val nights: Int,
    val avgTotalMin: Double?,
    val avgTimeInBedMin: Double?,
    val avgEfficiency: Double?,
    val avgScore: Double?,
    val avgContinuity: Double?,
    val avgInterruptionsMin: Double?,
    val bedtimeMeanMin: Double?,
    val bedtimeSdMin: Double?,
    val wakeMeanMin: Double?,
    val wakeSdMin: Double?,
    val deepPct: Double?,
    val remPct: Double?,
    val lightPct: Double?,
    val nightsUnder7h: Int,
    val stagesAvailable: Boolean,
)

enum class Regularity(val labelPl: String) { HIGH("wysoka"), MODERATE("umiarkowana"), LOW("niska"), UNKNOWN("brak danych") }

data class SleepAnalysis(
    val asOf: LocalDate,
    val last: SleepNight?,
    val week: SleepPeriodStats,
    val month: SleepPeriodStats,
    val quarter: SleepPeriodStats,
    val bedtimeRegularity: Regularity,
    val wakeRegularity: Regularity,
    val trend30: Trend,
    val trend90: Trend,
    val weekVsPrevious: PeriodComparison,
    val lastVsBaseline: Deviation?,
    val insights: List<Insight>,
)

object SleepAnalyzer {
    fun regularityFromSd(sd: Double?): Regularity = when {
        sd == null -> Regularity.UNKNOWN
        sd <= 30 -> Regularity.HIGH
        sd <= 60 -> Regularity.MODERATE
        else -> Regularity.LOW
    }

    fun periodStats(nights: List<SleepNight>, asOf: LocalDate, days: Int): SleepPeriodStats {
        val n = nights.filter { !it.date.isAfter(asOf) && it.date.isAfter(asOf.minusDays(days.toLong())) }
        val total = n.mapNotNull { it.totalSleepSec?.div(60.0) }
        val bed = n.mapNotNull { it.start?.let { s -> SeriesExtractor.eveningClockMinutes(s.hour * 60 + s.minute) } }
        val wake = n.mapNotNull { it.end?.let { e -> (e.hour * 60 + e.minute).toDouble() } }
        val staged = n.filter { it.deepSleepSec != null && it.remSleepSec != null && it.lightSleepSec != null && (it.totalSleepSec ?: 0) > 0 }
        fun stagePct(sel: (SleepNight) -> Int?): Double? =
            if (staged.isEmpty()) null else staged.map { sel(it)!!.toDouble() / it.totalSleepSec!! }.average() * 100
        return SleepPeriodStats(
            days = days,
            nights = n.size,
            avgTotalMin = Stats.mean(total),
            avgTimeInBedMin = Stats.mean(n.mapNotNull { it.timeInBedSec?.div(60.0) }),
            avgEfficiency = Stats.mean(n.mapNotNull { it.efficiency }),
            avgScore = Stats.mean(n.mapNotNull { it.sleepScore?.toDouble() }),
            avgContinuity = Stats.mean(n.mapNotNull { it.continuity }),
            avgInterruptionsMin = Stats.mean(n.mapNotNull { it.totalInterruptionSec?.div(60.0) }),
            bedtimeMeanMin = Stats.mean(bed),
            bedtimeSdMin = Stats.stdDev(bed),
            wakeMeanMin = Stats.mean(wake),
            wakeSdMin = Stats.stdDev(wake),
            deepPct = stagePct { it.deepSleepSec },
            remPct = stagePct { it.remSleepSec },
            lightPct = stagePct { it.lightSleepSec },
            nightsUnder7h = total.count { it < 7 * 60 },
            stagesAvailable = staged.isNotEmpty(),
        )
    }

    fun analyze(s: HealthSnapshot, asOf: LocalDate): SleepAnalysis {
        val nights = s.sleep.sortedBy { it.date }
        val totalSeries = SeriesExtractor.series(s, Metric.SLEEP_TOTAL_MIN)
        val week = periodStats(nights, asOf, 7)
        val month = periodStats(nights, asOf, 30)
        val quarter = periodStats(nights, asOf, 90)
        val last = nights.lastOrNull { !it.date.isAfter(asOf) }
        val trend30 = TrendAnalyzer.trend(totalSeries, Metric.SLEEP_TOTAL_MIN, asOf, 30)
        val trend90 = TrendAnalyzer.trend(totalSeries, Metric.SLEEP_TOTAL_MIN, asOf, 90)
        val cmp = TrendAnalyzer.comparePeriods(totalSeries, Metric.SLEEP_TOTAL_MIN, asOf, 7)
        val dev = last?.let { deviation(totalSeries, Metric.SLEEP_TOTAL_MIN, it.date) }
        val bedReg = regularityFromSd(if (month.nights >= 5) month.bedtimeSdMin else week.bedtimeSdMin)
        val wakeReg = regularityFromSd(if (month.nights >= 5) month.wakeSdMin else week.wakeSdMin)

        val ins = mutableListOf<Insight>()
        if (nights.isEmpty()) {
            ins += gap("Brak zapisanych nocy. Sen pojawia się w AccessLink po synchronizacji opaski z aplikacją Polar Flow; API udostępnia ostatnie 28 nocy.")
        } else {
            week.avgTotalMin?.let {
                ins += fact("Średni sen w ostatnich 7 dniach: ${Metric.formatMinutes(it)} (${week.nights} nocy).",
                    if (it < 7 * 60) Severity.ATTENTION else Severity.NEUTRAL)
            }
            if (week.nightsUnder7h > 0) ins += fact("Nocy krótszych niż 7 h w ostatnim tygodniu: ${week.nightsUnder7h} z ${week.nights}.", Severity.ATTENTION)
            cmp.delta?.let { d ->
                ins += fact("Względem poprzedniego tygodnia: ${if (d >= 0) "+" else ""}${Metric.formatMinutes(d)} snu na noc (${cmp.nCurrent} vs ${cmp.nPrevious} nocy).")
            }
            dev?.let { d ->
                d.z?.let { z ->
                    if (kotlin.math.abs(z) >= 1.5) ins += fact(
                        "Ostatnia noc (${Metric.formatMinutes(d.value)}) odbiega od Twojej 30-dniowej normy (mediana ${Metric.formatMinutes(d.baseline.median)}), z = ${"%.1f".format(z)}.",
                        Severity.ATTENTION,
                    )
                }
            }
            month.bedtimeSdMin?.let { sd ->
                ins += fact("Regularność zasypiania (30 dni): ${bedReg.labelPl}, odchylenie standardowe ${"%.0f".format(sd)} min, średnio ${Metric.formatClock(month.bedtimeMeanMin!!)}.",
                    if (bedReg == Regularity.LOW) Severity.ATTENTION else Severity.NEUTRAL)
            }
            month.wakeSdMin?.let { sd ->
                ins += fact("Regularność pobudki (30 dni): ${wakeReg.labelPl}, SD ${"%.0f".format(sd)} min, średnio ${Metric.formatClock(month.wakeMeanMin!!)}.")
            }
            if (!month.stagesAvailable) ins += gap("Brak podziału na fazy snu w pobranych danych.")
            if (trend30.direction == TrendDirection.UP || trend30.direction == TrendDirection.DOWN) {
                ins += fact("Trend długości snu (30 dni): ${trend30.direction.labelPl}, ${Metric.formatMinutes(trend30.changeOverPeriod!!)} w okresie (R² ${"%.2f".format(trend30.r2)}).")
            }
            if (bedReg == Regularity.LOW) {
                ins += hypothesis("Duża zmienność pory zasypiania może obniżać jakość regeneracji – to zależność obserwowana populacyjnie, nie wniosek z Twoich danych.")
                ins += suggestion("Spróbuj przez 2 tygodnie trzymać porę zasypiania w oknie ±30 min i porównaj wynik w raporcie tygodniowym.")
            }
            if ((week.avgTotalMin ?: Double.MAX_VALUE) < 7 * 60) {
                ins += suggestion("Celem kontrolnym może być wydłużenie snu o 20–30 min (wcześniejsze położenie się), a następnie obserwacja HRV i tętna nocnego.")
            }
        }
        return SleepAnalysis(asOf, last, week, month, quarter, bedReg, wakeReg, trend30, trend90, cmp, dev, ins)
    }
}
