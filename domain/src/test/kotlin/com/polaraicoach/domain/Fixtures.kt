package com.polaraicoach.domain

import com.polaraicoach.domain.model.DailyActivity
import com.polaraicoach.domain.model.NightlyRecharge
import com.polaraicoach.domain.model.SleepNight
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import java.time.OffsetDateTime
import java.time.ZoneOffset

/** Synthetic fixtures for unit tests only – never used by the app. */
object Fixtures {
    val today: LocalDate = LocalDate.of(2026, 11, 27)

    fun activity(d: LocalDate, steps: Int, activeMin: Long = 90) =
        DailyActivity(d, steps, 2300, 500, Duration.ofMinutes(activeMin), Duration.ofHours(10), steps * 0.75, 80.0, 0, "test")

    fun sleep(d: LocalDate, bed: LocalTime, totalMin: Int, deepMin: Int = 80, remMin: Int = 90): SleepNight {
        val startDate = if (bed.hour >= 12) d.minusDays(1) else d
        val start = OffsetDateTime.of(startDate, bed, ZoneOffset.ofHours(1))
        val end = start.plusMinutes(totalMin + 30L)
        return SleepNight(
            d, start, end, (totalMin - deepMin - remMin) * 60, deepMin * 60, remMin * 60, 0,
            3.5, 3, 80, 4, 1800, 900, 900, 5, emptyList(), emptyList(), "test",
        )
    }

    fun recharge(d: LocalDate, hr: Int, hrv: Int, ans: Double = 1.0) =
        NightlyRecharge(d, hr, 1000, hrv, 14.5, 4, ans, 0, "test")
}
