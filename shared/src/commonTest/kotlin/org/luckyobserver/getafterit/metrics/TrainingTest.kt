package org.luckyobserver.getafterit.metrics

import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class TrainingTest {
    private val cal = Calendar(TimeZone.UTC, DayOfWeek.MONDAY)

    private fun run(day: String = "2026-12-01", zoneMin: List<Long> = listOf(0, 30, 0, 0, 0), rpe: Int? = null, avgHr: Int? = 140,
                    speedCv: Double? = 0.05, hrByPace: Map<Int, Int> = emptyMap()) =
        RunSummary(day, day, "Run", cal.millis(LocalDate.parse(day)) + 36_000_000, 3_600_000, 1_800_000, 6000.0, 0.0, 0.0, null, avgHr, null,
            0, 0.0, 0.0, 0.0, 0, 0, null, 0.0, null, null, 0, 0.0, 0.0, emptyMap(), emptyMap(),
            zoneMin.map { it * 60_000 }, listOf(100, 120, 140, 160, 180), PaceFilter.STOPPED_MPS, rpe, speedCv, null, hrByPace, emptyMap(), null, null, "", null)

    @Test fun loadIsZoneMinutesTimesTheZoneOrSessionRpeForARatedWorkout() {
        assertEquals(10.0 * 1 + 20.0 * 4, load(run(zoneMin = listOf(10, 0, 0, 20, 0)), workout = false))
        assertEquals(7 * 60.0, load(run(rpe = 7), workout = true))
        assertEquals(60.0, load(run(rpe = 7), workout = false))  // a rating counts only for workouts
    }

    @Test fun fitnessAndFatigueFollowLoadAtTheirOwnRates() {
        val form = cal.form(listOf(run("2026-12-01")), { 42.0 }, today = LocalDate.parse("2026-12-03"))
        assertEquals(3, form.size)
        assertEquals(1.0, form[0].fitness, 1e-9)
        assertEquals(6.0, form[0].fatigue, 1e-9)
        assertEquals(6.0 * 6 / 7 * 6 / 7, form[2].fatigue, 1e-9)
    }

    @Test fun efficiencyIsOnlyForSteadyEasyActivities() {
        assertEquals(6000.0 / 30 / 140, efficiency(run())!!, 1e-9)
        assertNull(efficiency(run(zoneMin = listOf(0, 10, 20, 0, 0))))  // mostly zone 3
        assertNull(efficiency(run(speedCv = 0.4)))  // intervals
        assertNull(efficiency(run(avgHr = null)))
    }

    @Test fun hrAtPaceIsTheMonthsMedianInTheBand() {
        val runs = listOf(
            run("2026-11-03", hrByPace = mapOf(330 to 150, 345 to 152, 400 to 120)),
            run("2026-11-20", hrByPace = mapOf(330 to 146)),
            run("2026-12-02", hrByPace = mapOf(345 to 144)),
        )
        assertEquals(listOf(LocalDate.parse("2026-11-01") to 150, LocalDate.parse("2026-12-01") to 144), cal.hrAtPace(runs, 330, 360))
    }
}
