package com.polaraicoach.domain

import com.polaraicoach.domain.analytics.ActivityAnalyzer
import com.polaraicoach.domain.analytics.AnomalyDetector
import com.polaraicoach.domain.analytics.BaselineCalculator
import com.polaraicoach.domain.analytics.LoadLevel
import com.polaraicoach.domain.analytics.Metric
import com.polaraicoach.domain.analytics.Point
import com.polaraicoach.domain.analytics.RecoveryAnalyzer
import com.polaraicoach.domain.analytics.Regularity
import com.polaraicoach.domain.analytics.ReportGenerator
import com.polaraicoach.domain.analytics.ReportType
import com.polaraicoach.domain.analytics.SeriesExtractor
import com.polaraicoach.domain.analytics.SleepAnalyzer
import com.polaraicoach.domain.analytics.Stats
import com.polaraicoach.domain.analytics.TrendAnalyzer
import com.polaraicoach.domain.analytics.TrendDirection
import com.polaraicoach.domain.coach.CoachAnalyses
import com.polaraicoach.domain.coach.CoachContextBuilder
import com.polaraicoach.domain.coach.RuleBasedCoach
import com.polaraicoach.domain.model.HealthSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalTime

class AnalyticsTest {
    private val t = Fixtures.today

    @Test fun medianAndRobustSd() {
        assertEquals(3.0, Stats.median(listOf(5.0, 1.0, 3.0))!!, 1e-9)
        assertEquals(2.5, Stats.median(listOf(1.0, 2.0, 3.0, 4.0))!!, 1e-9)
        val sd = Stats.robustSd(listOf(10.0, 11.0, 9.0, 10.0, 50.0))!!
        assertTrue("MAD must ignore the outlier", sd < 3.0)
    }

    @Test fun linearTrendDetectsSlope() {
        val pts = (0 until 30).map { Point(t.minusDays(29L - it), 6000.0 + it * 100) }
        val trend = TrendAnalyzer.trend(pts, Metric.STEPS, t, 30)
        assertEquals(TrendDirection.UP, trend.direction)
        assertEquals(100.0, trend.slopePerDay!!, 1e-6)
    }

    @Test fun trendNeedsEnoughData() {
        val pts = listOf(Point(t, 1.0), Point(t.minusDays(1), 2.0))
        assertEquals(TrendDirection.INSUFFICIENT, TrendAnalyzer.trend(pts, Metric.STEPS, t, 30).direction)
    }

    @Test fun baselineExcludesEvaluatedDayAndRequiresMinPoints() {
        val pts = (1..5).map { Point(t.minusDays(it.toLong()), 50.0) }
        assertNull(BaselineCalculator.baseline(pts, Metric.HRV, t))
        val more = (1..10).map { Point(t.minusDays(it.toLong()), 50.0 + it % 3) } + Point(t, 1000.0)
        val b = BaselineCalculator.baseline(more, Metric.HRV, t)!!
        assertEquals(10, b.n)
        assertTrue(b.median < 60)
    }

    @Test fun bedtimeAroundMidnightIsContinuous() {
        assertEquals(1410.0, SeriesExtractor.eveningClockMinutes(23 * 60 + 30), 0.0)
        assertEquals(1470.0, SeriesExtractor.eveningClockMinutes(30), 0.0)
        assertEquals("00:30", Metric.formatClock(1470.0))
    }

    @Test fun sleepRegularity() {
        val regular = (0 until 20).map { Fixtures.sleep(t.minusDays(it.toLong()), LocalTime.of(23, if (it % 2 == 0) 0 else 20), 450) }
        val a = SleepAnalyzer.analyze(HealthSnapshot(sleep = regular), t)
        assertEquals(Regularity.HIGH, a.bedtimeRegularity)
        assertEquals(450.0, a.week.avgTotalMin!!, 1e-6)
        assertTrue(a.week.stagesAvailable)

        val irregular = (0 until 20).map { Fixtures.sleep(t.minusDays(it.toLong()), if (it % 2 == 0) LocalTime.of(22, 0) else LocalTime.of(1, 30), 420) }
        assertEquals(Regularity.LOW, SleepAnalyzer.analyze(HealthSnapshot(sleep = irregular), t).bedtimeRegularity)
    }

    @Test fun recoveryFlagsElevatedHrAndLowHrv() {
        val base = (1..20).map { Fixtures.recharge(t.minusDays(it.toLong()), 52 + it % 3, 60 + it % 5) }
        val bad = Fixtures.recharge(t, 62, 35, ans = -5.0)
        val r = RecoveryAnalyzer.analyze(HealthSnapshot(recharge = base + bad), t)
        assertTrue(r.signals.any { it.metric == Metric.NIGHT_HR })
        assertTrue(r.signals.any { it.metric == Metric.HRV })
        assertTrue(r.loadLevel == LoadLevel.ELEVATED || r.loadLevel == LoadLevel.SLIGHT)

        val ok = RecoveryAnalyzer.analyze(HealthSnapshot(recharge = base + Fixtures.recharge(t, 53, 62)), t)
        assertEquals(LoadLevel.NORMAL, ok.loadLevel)
    }

    @Test fun emptySnapshotProducesGapsNotFakeValues() {
        val a = CoachAnalyses.compute(HealthSnapshot(), t)
        assertNull(a.activity.week.avgSteps)
        assertEquals(LoadLevel.UNKNOWN, a.recovery.loadLevel)
        val answer = RuleBasedCoach.answer("Dlaczego jestem dzisiaj bardziej zmęczony?", HealthSnapshot(), a)
        assertTrue(answer.contains("Ograniczenia danych") || answer.contains("Brak danych"))
    }

    @Test fun anomalyDetection() {
        val acts = (1..30).map { Fixtures.activity(t.minusDays(it.toLong()), 9000 + (it % 4) * 200) } + Fixtures.activity(t, 1500)
        val an = AnomalyDetector.detect(HealthSnapshot(activities = acts), t, t)
        assertTrue(an.any { it.metric == Metric.STEPS && !it.isHigh })
    }

    @Test fun reportComparesPeriods() {
        val acts = (0 until 14).map { Fixtures.activity(t.minusDays(it.toLong()), if (it < 7) 10000 else 5000) }
        val r = ReportGenerator.generate(HealthSnapshot(activities = acts), ReportType.WEEKLY, t)
        val steps = r.rows.first { it.metric == Metric.STEPS }
        assertEquals(10000.0, steps.current!!, 1e-6)
        assertEquals(5000.0, steps.previous!!, 1e-6)
        assertEquals("+100%", steps.deltaLabel())
        assertTrue(ReportGenerator.toPlainText(r).contains("Kroki"))
    }

    @Test fun activityAnalysisAndCoachIntents() {
        val acts = (0 until 30).map { Fixtures.activity(t.minusDays(it.toLong()), 7000) }
        val a = ActivityAnalyzer.analyze(HealthSnapshot(activities = acts), t)
        assertEquals(7000.0, a.week.avgSteps!!, 1e-6)
        assertEquals(0, a.week.daysAtStepGoal)
        assertEquals(RuleBasedCoach.Intent.SLEEP_TREND, RuleBasedCoach.detectIntent("Czy mój sen się poprawia?"))
        assertEquals(RuleBasedCoach.Intent.CHANGES_30, RuleBasedCoach.detectIntent("Jakie zmiany zauważasz w ostatnich 30 dniach?"))
        assertEquals(RuleBasedCoach.Intent.ACTIVITY_SUFFICIENT, RuleBasedCoach.detectIntent("Czy moja aktywność jest wystarczająca?"))
        assertEquals(RuleBasedCoach.Intent.RECOVERY_WEEK, RuleBasedCoach.detectIntent("Jak wygląda moja regeneracja w ostatnim tygodniu?"))
        val snap = HealthSnapshot(activities = acts)
        val ctx = CoachContextBuilder.build(snap, CoachAnalyses.compute(snap, t))
        assertNotNull(ctx)
        assertTrue(ctx.contains("Kroki"))
    }
}

class SleepWiseTest {
    private val t = Fixtures.today
    private val off = java.time.ZoneOffset.ofHours(1)

    private fun gate(d: java.time.LocalDate, h: Int, m: Int, prediction: Boolean = false): com.polaraicoach.domain.model.CircadianBedtime {
        val gs = java.time.OffsetDateTime.of(d.minusDays(1), java.time.LocalTime.of(h, m), off)
        return com.polaraicoach.domain.model.CircadianBedtime(
            gs.minusHours(2), gs.plusHours(10), gs, gs.plusHours(8), gs, gs.plusHours(1),
            "CIRCADIAN_BEDTIME_QUALITY_STRONG", if (prediction) "CIRCADIAN_BEDTIME_TYPE_PREDICTION" else "CIRCADIAN_BEDTIME_TYPE_HISTORY", "test",
        )
    }

    @Test fun adherenceCountsEarlyInLate() {
        val nights = listOf(
            Fixtures.sleep(t, LocalTime.of(22, 30), 450),               // in gate 22:00-23:00
            Fixtures.sleep(t.minusDays(1), LocalTime.of(23, 45), 420),  // late
            Fixtures.sleep(t.minusDays(2), LocalTime.of(21, 0), 480),   // early
        )
        val gates = (0..2).map { gate(t.minusDays(it.toLong()), 22, 0) }
        val a = com.polaraicoach.domain.analytics.SleepWiseAnalyzer.adherence(nights, gates, t, 14)
        assertEquals(3, a.nightsChecked)
        assertEquals(1, a.inGate); assertEquals(1, a.late); assertEquals(1, a.early)
    }

    @Test fun labelsAndLevels() {
        val sw = com.polaraicoach.domain.analytics.SleepWiseAnalyzer
        assertEquals("słaba", sw.classificationPl("GRADE_CLASSIFICATION_WEAK"))
        assertEquals(2, sw.alertnessLevel("ALERTNESS_LEVEL_VERY_LOW"))
        assertEquals(6, sw.alertnessLevel("ALERTNESS_LEVEL_VERY_HIGH"))
        assertEquals(5, sw.alertnessLevel("ALERTNESS_LEVEL_HIGH"))
        assertNull(sw.alertnessLevel("SOMETHING_NEW"))
    }

    @Test fun analysisWithoutDataIsGap() {
        val a = com.polaraicoach.domain.analytics.SleepWiseAnalyzer.analyze(HealthSnapshot(), t)
        assertTrue(a.insights.single().kind == com.polaraicoach.domain.analytics.InsightKind.DATA_GAP)
    }
}
