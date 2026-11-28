package com.polaraicoach

import com.polaraicoach.data.remote.ai.OpenAiCompatibleClient
import com.polaraicoach.data.remote.polar.PolarAuth
import com.polaraicoach.data.remote.polar.PolarParsers
import com.polaraicoach.domain.model.SleepStage
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.LocalDate

/** Payload shapes follow the AccessLink v3 reference documentation (values are illustrative). */
class PolarParsersTest {
    private fun parse(s: String) = Json.parseToJsonElement(s)

    @Test fun token() {
        val t = PolarAuth.parseToken("""{"access_token":"abc","token_type":"bearer","expires_in":461375961,"x_user_id":10001}""")
        assertEquals("abc", t.accessToken)
        assertEquals("10001", t.userId)
    }

    @Test fun sleepNights() {
        val json = """
        {"nights":[{"polar_user":"https://www.polaraccesslink.com/v3/users/1","date":"2026-11-26",
          "sleep_start_time":"2026-11-25T23:39:07+01:00","sleep_end_time":"2026-11-26T07:19:07+01:00",
          "device_id":"1111AAAA","continuity":2.1,"continuity_class":2,"light_sleep":13000,"deep_sleep":5000,"rem_sleep":6000,
          "unrecognized_sleep_stage":600,"sleep_score":78,"total_interruption_duration":1800,"sleep_charge":3,
          "sleep_rating":3,"short_interruption_duration":600,"long_interruption_duration":1200,"sleep_cycles":5,
          "hypnogram":{"23:39":0,"23:50":2,"00:40":4,"01:30":1,"07:10":0},
          "heart_rate_samples":{"23:40":60,"00:45":52}}]}
        """
        val n = PolarParsers.list(parse(json), "nights").mapNotNull(PolarParsers::sleep).single()
        assertEquals(LocalDate.of(2026, 11, 26), n.date)
        assertEquals(24600, n.totalSleepSec)
        assertEquals(78, n.sleepScore)
        assertEquals(SleepStage.WAKE, n.hypnogram.first().stage)
        assertEquals(0, n.hypnogram.first().minuteOffset)
        // 00:40 is 61 minutes after 23:39 – midnight wrap handled
        assertEquals(61, n.hypnogram.first { it.stage == SleepStage.DEEP }.minuteOffset)
        assertEquals(2, n.heartRateSamples.size)
        assertTrue(n.efficiency!! in 0.8..1.0)
    }

    @Test fun rechargeSnakeAndKebabCase() {
        val snake = """{"recharges":[{"polar_user":"x","date":"2026-11-26","heart_rate_avg":55,"beat_to_beat_avg":1090,
            "heart_rate_variability_avg":48,"breathing_rate_avg":14.2,"nightly_recharge_status":4,"ans_charge":1.5,"ans_charge_status":3}]}"""
        val kebab = """[{"date":"2026-11-25","heart-rate-avg":57,"heart-rate-variability-avg":41,"breathing-rate-avg":14.8,"ans-charge":-2.0}]"""
        val a = PolarParsers.list(parse(snake), "recharges").mapNotNull(PolarParsers::recharge).single()
        val b = PolarParsers.list(parse(kebab), "recharges").mapNotNull(PolarParsers::recharge).single()
        assertEquals(48, a.hrvAvgMs); assertEquals(1.5, a.ansCharge!!, 1e-9)
        assertEquals(41, b.hrvAvgMs); assertEquals(57, b.heartRateAvg)
        assertNull("missing fields must stay null", b.nightlyRechargeStatus)
    }

    @Test fun activities() {
        val json = """[{"start-time":"2026-11-26T00:00:00","end-time":"2026-11-26T23:59:59","date":"2026-11-26",
            "active-duration":"PT2H44M","inactive-duration":"PT14H13M20S","daily-activity":72.5,"calories":2450,
            "active-calories":690,"steps":11234,"inactivity-alert-count":1,"distance-from-steps":8120.4}]"""
        val a = PolarParsers.list(parse(json), "activities").mapNotNull(PolarParsers::activity).single()
        assertEquals(11234, a.steps)
        assertEquals(Duration.ofMinutes(164), a.activeDuration)
        assertEquals(8120.4, a.distanceMeters!!, 1e-9)
    }

    @Test fun activityWithoutStepsIsNullNotZero() {
        val a = PolarParsers.activity(parse("""{"date":"2026-11-26","calories":2000}""") as kotlinx.serialization.json.JsonObject)!!
        assertNull(a.steps)
    }

    @Test fun continuousHeartRate() {
        val json = """{"polar_user":"x","date":"2026-11-26","heart_rate_samples":[{"heart_rate":63,"sample_time":"00:02:08"},{"heart_rate":58,"sample_time":"03:10:00"}]}"""
        val d = PolarParsers.heartRateDay(parse(json), LocalDate.of(2026, 11, 26))!!
        assertEquals(58, d.min); assertEquals(128, d.samples.first().secondOfDay)
    }

    @Test fun exercise() {
        val json = """[{"id":"2AC312F","upload-time":"2026-11-26T12:00:00Z","polar-user":"x","device":"Polar Loop",
            "start-time":"2026-11-26T10:40:02","start-time-utc-offset":60,"duration":"PT45M30S","calories":420,
            "distance":6100.0,"heart-rate":{"average":132,"maximum":171},"training-load":64.0,"sport":"RUNNING",
            "has-route":false,"detailed-sport-info":"RUNNING"}]"""
        val e = PolarParsers.list(parse(json), "exercises").mapNotNull(PolarParsers::exercise).single()
        assertEquals(132, e.heartRateAvg)
        assertEquals(60 * 60, e.start!!.offset.totalSeconds)
        assertEquals(LocalDate.of(2026, 11, 26), e.date)
    }

    @Test fun cardioLoad() {
        val json = """[{"date":"2026-11-26","cardio_load_status":"PRODUCTIVE","cardio_load":45.2,"strain":40.1,"tolerance":38.0,
            "cardio_load_ratio":1.05,"cardio_load_level":{"very_low":10,"low":20,"medium":30,"high":40,"very_high":50}}]"""
        val c = PolarParsers.list(parse(json)).mapNotNull(PolarParsers::cardioLoad).single()
        assertEquals("PRODUCTIVE", c.status); assertEquals(1.05, c.ratio!!, 1e-9)
    }

    @Test fun probeCounting() {
        assertEquals(0, PolarParsers.countItems(parse("[]")))
        assertEquals(2, PolarParsers.countItems(parse("""[{"a":1},{"a":2}]""")))
        assertEquals(0, PolarParsers.countItems(null))
    }

    @Test fun openAiResponse() {
        val t = OpenAiCompatibleClient.parse("""{"choices":[{"index":0,"message":{"role":"assistant","content":" Fakty: ... "}}]}""")
        assertEquals("Fakty: ...", t)
        assertNotNull(t)
    }
    @Test fun sleepWiseAlertness() {
        val json = """[{"grade":7.2,"grade_validity_seconds":57600,"grade_type":"GRADE_TYPE_PRIMARY",
            "grade_classification":"GRADE_CLASSIFICATION_GOOD","validity":"VALIDITY_ESTIMATE","sleep_inertia":"SLEEP_INERTIA_MILD",
            "sleep_type":"SLEEP_TYPE_PRIMARY","result_type":"ALERTNESS_TYPE_HISTORY",
            "period_start_time":"2026-11-27T07:10:00","period_end_time":"2026-11-27T23:00:00",
            "sleep_period_start_time":"2026-11-26T23:20:00","sleep_period_end_time":"2026-11-27T07:10:00",
            "sleep_timezone_offset_minutes":60,
            "hourly_data":[{"validity":"VALIDITY_ESTIMATE","alertness_level":"ALERTNESS_LEVEL_LOW","start_time":"2026-11-27T08:00:00","end_time":"2026-11-27T09:00:00"},
                           {"validity":"VALIDITY_ESTIMATE","alertness_level":"ALERTNESS_LEVEL_HIGH","start_time":"2026-11-27T07:00:00","end_time":"2026-11-27T08:00:00"}]}]"""
        val a = PolarParsers.list(parse(json), "alertness").mapNotNull(PolarParsers::alertness).single()
        assertEquals(7.2, a.grade!!, 1e-9)
        assertEquals(60 * 60, a.periodStart.offset.totalSeconds)
        assertEquals(LocalDate.of(2026, 11, 27), a.date)
        assertEquals(2, a.hourly.size)
        assertEquals(7, a.hourly.first().start.hour) // sorted
        assertEquals(5, a.hourly.first().level)
    }

    @Test fun sleepWiseBedtime() {
        val json = """[{"validity":"VALIDITY_ESTIMATE","quality":"CIRCADIAN_BEDTIME_QUALITY_COMPROMISED",
            "result_type":"CIRCADIAN_BEDTIME_TYPE_PREDICTION","period_start_time":"2026-11-28T20:00:00+01:00",
            "period_end_time":"2026-11-29T10:00:00+01:00","preferred_sleep_period_start_time":"2026-11-28T23:00:00+01:00",
            "preferred_sleep_period_end_time":"2026-11-29T07:00:00+01:00","sleep_gate_start_time":"2026-11-28T22:40:00+01:00",
            "sleep_gate_end_time":"2026-11-28T23:40:00+01:00","sleep_timezone_offset_minutes":60}]"""
        val b = PolarParsers.list(parse(json)).mapNotNull(PolarParsers::bedtime).single()
        assertTrue(b.isPrediction)
        assertEquals(22, b.gateStart!!.hour); assertEquals(40, b.gateStart!!.minute)
    }
}

