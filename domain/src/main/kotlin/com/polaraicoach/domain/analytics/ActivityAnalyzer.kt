package com.polaraicoach.domain.analytics

import com.polaraicoach.domain.model.DailyActivity
import com.polaraicoach.domain.model.Exercise
import com.polaraicoach.domain.model.HealthSnapshot
import java.time.DayOfWeek
import java.time.LocalDate

data class ActivityPeriodStats(
    val days: Int,
    val daysWithData: Int,
    val avgSteps: Double?,
    val totalSteps: Long,
    val avgActiveMin: Double?,
    val totalActiveMin: Double,
    val avgCalories: Double?,
    val avgDistanceKm: Double?,
    val daysAtStepGoal: Int,
    val exercises: Int,
    val exerciseMinutes: Double,
    val trainingLoadSum: Double?,
)

data class ActivityAnalysis(
    val asOf: LocalDate,
    val today: DailyActivity?,
    val stepGoal: Int,
    val week: ActivityPeriodStats,
    val month: ActivityPeriodStats,
    val quarter: ActivityPeriodStats,
    val stepsTrend30: Trend,
    val stepsWeekVsPrevious: PeriodComparison,
    val activeWeekVsPrevious: PeriodComparison,
    val todayVsBaseline: Deviation?,
    val weekdayAvgSteps: Map<DayOfWeek, Double>,
    val recentExercises: List<Exercise>,
    val insights: List<Insight>,
)

object ActivityAnalyzer {
    fun periodStats(acts: List<DailyActivity>, ex: List<Exercise>, asOf: LocalDate, days: Int, stepGoal: Int): ActivityPeriodStats {
        val from = asOf.minusDays(days.toLong() - 1)
        val a = acts.filter { !it.date.isBefore(from) && !it.date.isAfter(asOf) }
        val e = ex.filter { d -> d.date?.let { !it.isBefore(from) && !it.isAfter(asOf) } == true }
        val steps = a.mapNotNull { it.steps?.toDouble() }
        val active = a.mapNotNull { it.activeDuration?.seconds?.div(60.0) }
        val loads = e.mapNotNull { it.trainingLoad }
        return ActivityPeriodStats(
            days = days,
            daysWithData = a.size,
            avgSteps = Stats.mean(steps),
            totalSteps = steps.sum().toLong(),
            avgActiveMin = Stats.mean(active),
            totalActiveMin = active.sum(),
            avgCalories = Stats.mean(a.mapNotNull { it.calories?.toDouble() }),
            avgDistanceKm = Stats.mean(a.mapNotNull { it.distanceMeters?.div(1000.0) }),
            daysAtStepGoal = steps.count { it >= stepGoal },
            exercises = e.size,
            exerciseMinutes = e.sumOf { (it.duration?.seconds ?: 0L) / 60.0 },
            trainingLoadSum = if (loads.isEmpty()) null else loads.sum(),
        )
    }

    fun analyze(s: HealthSnapshot, asOf: LocalDate, stepGoal: Int = 8000): ActivityAnalysis {
        val acts = s.activities.sortedBy { it.date }
        val steps = SeriesExtractor.series(s, Metric.STEPS)
        val active = SeriesExtractor.series(s, Metric.ACTIVE_MINUTES)
        val week = periodStats(acts, s.exercises, asOf, 7, stepGoal)
        val month = periodStats(acts, s.exercises, asOf, 30, stepGoal)
        val quarter = periodStats(acts, s.exercises, asOf, 90, stepGoal)
        val today = acts.lastOrNull { it.date == asOf }
        val trend = TrendAnalyzer.trend(steps, Metric.STEPS, asOf, 30)
        val cmpSteps = TrendAnalyzer.comparePeriods(steps, Metric.STEPS, asOf, 7)
        val cmpActive = TrendAnalyzer.comparePeriods(active, Metric.ACTIVE_MINUTES, asOf, 7)
        // Today's numbers are partial until the day ends, so compare the last COMPLETE day with the norm.
        val lastFull = acts.lastOrNull { it.date.isBefore(asOf) && it.steps != null }
        val dev = lastFull?.let { deviation(steps, Metric.STEPS, it.date) }
        val weekday = acts.filter { it.date.isAfter(asOf.minusDays(90)) && it.date.isBefore(asOf) }
            .filter { it.steps != null }
            .groupBy { it.date.dayOfWeek }
            .mapValues { (_, l) -> l.map { it.steps!!.toDouble() }.average() }
        val recentEx = s.exercises.filter { it.date?.isAfter(asOf.minusDays(30)) == true }.sortedByDescending { it.start }

        val ins = mutableListOf<Insight>()
        if (acts.isEmpty()) {
            ins += gap("Brak danych o aktywności dziennej. Endpoint /v3/users/activities zwraca dane po synchronizacji opaski z Polar Flow.")
        } else {
            week.avgSteps?.let {
                ins += fact("Średnio ${"%,.0f".format(it).replace(',', ' ')} kroków/dzień w ostatnich 7 dniach; cel $stepGoal osiągnięty w ${week.daysAtStepGoal} z ${week.daysWithData} dni.")
            }
            cmpSteps.deltaPct?.let { ins += fact("Kroki względem poprzedniego tygodnia: ${pct(it)} (${cmpSteps.nCurrent} vs ${cmpSteps.nPrevious} dni).", if (it < -20) Severity.ATTENTION else Severity.NEUTRAL) }
            val weeklyActive = week.totalActiveMin * 7.0 / maxOf(1, week.daysWithData)
            if (week.avgActiveMin != null) {
                ins += fact("Czas aktywności wg Polar: śr. ${Metric.formatMinutes(week.avgActiveMin)}/dzień (≈ ${Metric.formatMinutes(weeklyActive)} tygodniowo, z aktywnością lekką włącznie).")
            }
            if (week.exercises > 0) ins += fact("Treningi w ostatnich 7 dniach: ${week.exercises}, łącznie ${Metric.formatMinutes(week.exerciseMinutes)}.")
            else ins += fact("Brak zarejestrowanych treningów w ostatnich 7 dniach.")
            dev?.z?.let { z ->
                if (kotlin.math.abs(z) >= 1.5) ins += fact("Ostatni pełny dzień (${dev.date}): ${dev.value.toInt()} kroków, ${pct(dev.deltaPct ?: 0.0)} względem 30-dniowej mediany.", Severity.ATTENTION)
            }
            if (trend.direction == TrendDirection.UP || trend.direction == TrendDirection.DOWN) {
                ins += fact("Trend kroków (30 dni): ${trend.direction.labelPl}, ok. ${"%+.0f".format(trend.slopePerDay!!)} kroków/dzień na dzień.")
            }
            if (weekday.size >= 5) {
                val lo = weekday.minBy { it.value }
                val hi = weekday.maxBy { it.value }
                ins += fact("Najmniej aktywny dzień tygodnia (90 dni): ${plDay(lo.key)} (${lo.value.toInt()} kroków), najbardziej: ${plDay(hi.key)} (${hi.value.toInt()}).")
            }
            ins += hypothesis("Czas aktywności Polar obejmuje również aktywność lekką – nie jest równoważny 150 min aktywności umiarkowanej z zaleceń WHO.")
            if ((week.avgSteps ?: Double.MAX_VALUE) < stepGoal) {
                ins += suggestion("Dodaj 1–2 spacery po 15 min w dni o najniższej aktywności (${weekday.minByOrNull { it.value }?.key?.let(::plDay) ?: "—"}).")
            }
        }
        return ActivityAnalysis(asOf, today, stepGoal, week, month, quarter, trend, cmpSteps, cmpActive, dev, weekday, recentEx, ins)
    }

    fun plDay(d: DayOfWeek): String = when (d) {
        DayOfWeek.MONDAY -> "poniedziałek"
        DayOfWeek.TUESDAY -> "wtorek"
        DayOfWeek.WEDNESDAY -> "środa"
        DayOfWeek.THURSDAY -> "czwartek"
        DayOfWeek.FRIDAY -> "piątek"
        DayOfWeek.SATURDAY -> "sobota"
        DayOfWeek.SUNDAY -> "niedziela"
    }
}
