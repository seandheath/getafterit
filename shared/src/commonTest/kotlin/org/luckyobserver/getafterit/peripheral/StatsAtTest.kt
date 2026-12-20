package org.luckyobserver.getafterit.peripheral

import org.luckyobserver.getafterit.metrics.SkiState
import org.luckyobserver.getafterit.recording.Phase
import kotlin.test.Test
import kotlin.test.assertEquals

class StatsAtTest {
    private val stats = Stats(
        60_400, 0, null, 0, 0, 90_700, null, null, 1_000_000, 0, 0, 0, 0.0, SkiState.IDLE, 1, 0, 0, 0, null, 0, null,
        TimerStats(1, 5, Phase.WORK, 10_300, 20_000, 50_000), zoneMs = listOf(5_000, 7_000), zoneNowMs = 7_000,
        moving = true, zone = 1, timeMs = 80_700,
    )

    @Test fun theRunningTimesCountOnFromTheStats() {
        val s = stats.at(1_002_000)
        assertEquals(92_700, s.elapsedMs)
        assertEquals(82_700, s.timeMs)
        assertEquals(62_400, s.movingMs)
        assertEquals(listOf(5_000L, 9_000L), s.zoneMs)
        assertEquals(9_000, s.zoneNowMs)
        assertEquals(TimerStats(1, 5, Phase.WORK, 8_300, 22_000, 52_000), s.timer)
    }

    // Paused, the time stops too; elapsed time counts the pause.
    @Test fun pausedOnlyTheElapsedTimeCountsOn() {
        val s = stats.copy(moving = false, zone = null, paused = true).at(1_002_000)
        assertEquals(92_700, s.elapsedMs)
        assertEquals(80_700, s.timeMs)
        assertEquals(60_400, s.movingMs)
        assertEquals(listOf(5_000L, 7_000L), s.zoneMs)
        assertEquals(stats.timer, s.timer)
    }

    @Test fun doneTimerDoesNotCountOn() {
        val done = TimerStats(5, 5, Phase.DONE, null, 20_000, 50_000)
        val s = stats.copy(timer = done).at(1_005_000)
        assertEquals(done, s.timer)
    }
}
