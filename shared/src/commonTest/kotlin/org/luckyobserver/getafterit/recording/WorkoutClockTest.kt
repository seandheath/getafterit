package org.luckyobserver.getafterit.recording

import org.luckyobserver.getafterit.settings.TimerMode
import org.luckyobserver.getafterit.settings.WorkoutTimer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class WorkoutClockTest {
    private fun WorkoutTimer.at(activeMs: Long, progress: TimerProgress = TimerProgress()) = advance(progress, activeMs).second

    @Test fun fixedIntervalsSwitchByThemselvesAndEndWithTheLastWork() {
        val tabata = WorkoutTimer(TimerMode.INTERVALS, rounds = 8, workS = 20, restS = 10)
        assertEquals(TimerState(1, Phase.WORK, 15_000, 5_000, 5_000), tabata.at(5_000))
        assertEquals(TimerState(1, Phase.REST, 5_000, 25_000, 20_000), tabata.at(25_000))
        assertEquals(TimerState(2, Phase.WORK, 20_000, 0, 20_000), tabata.at(30_000))
        assertEquals(Phase.WORK, tabata.at(229_000).phase)
        assertEquals(TimerState(8, Phase.DONE, null, 0, 160_000), tabata.at(230_000))
        assertNull(tabata.press(TimerProgress(), 5_000))
    }

    // Lap presses learned late, in any order, give the timer live presses would have.
    @Test fun aReplayOfThePressesIsTheTimerAsPressedLive() {
        val window = WorkoutTimer(TimerMode.WINDOW, rounds = 5, workS = 180)
        val live = window.press(window.press(TimerProgress(), 150_000)!!.copy(pressedAt = listOf(150_000)), 300_000)!!
        val replayed = window.replay(listOf(300_000, 150_000, 170_000)) { it }
        assertEquals(listOf(150_000L, 300_000L), replayed.pressedAt, "the press in the rest meant nothing")
        assertEquals(window.advance(live, 400_000).first.roundWorkMs, window.advance(replayed, 400_000).first.roundWorkMs)
    }

    @Test fun roundsStartAtTheirPressesOrTheirTimes() {
        val countdown = WorkoutTimer(TimerMode.COUNTDOWN, rounds = 2)
        assertEquals(listOf(10L), countdown.roundStarts(countdown.replay(listOf(10, 20)) { it }) { it }, "the last round's press ends the workout")
        val tabata = WorkoutTimer(TimerMode.INTERVALS, rounds = 3, workS = 20, restS = 10)
        // A 5 s pause after the start puts each round 5 s later on the clock.
        assertEquals(listOf(35_000L, 65_000L), tabata.roundStarts(tabata.advance(TimerProgress(), 90_000).first) { it + 5_000 })
    }

    // 5 rounds of 3 minutes: rest the remainder of each.
    @Test fun aRoundWindowRestsOutTheRoundOnceTheWorkIsDone() {
        val window = WorkoutTimer(TimerMode.WINDOW, rounds = 5, workS = 180)
        val done = window.press(TimerProgress(), 150_000)!!
        assertEquals(TimerState(1, Phase.REST, 20_000, 160_000, 150_000), window.at(160_000, done))
        assertNull(window.press(done, 170_000))
        val (next, state) = window.advance(done, 200_000)
        assertEquals(TimerState(2, Phase.WORK, 160_000, 20_000, 170_000), state)
        assertEquals(listOf(150_000L), next.roundWorkMs)
    }

    @Test fun aRoundWindowRunOutLogsTheWholeRound() {
        val window = WorkoutTimer(TimerMode.WINDOW, rounds = 2, workS = 60)
        val (p, state) = window.advance(TimerProgress(), 130_000)
        assertEquals(listOf(60_000L, 60_000L), p.roundWorkMs)
        assertEquals(TimerState(2, Phase.DONE, null, 0, 120_000), state)
    }

    @Test fun aRoundCounterCountsLapsWithinItsCap() {
        val amrap = WorkoutTimer(TimerMode.COUNTER, capS = 600)
        val p = amrap.press(amrap.press(TimerProgress(), 90_000)!!, 200_000)!!
        assertEquals(TimerState(3, Phase.WORK, 350_000, 50_000, 250_000), amrap.at(250_000, p))
        assertEquals(Phase.DONE, amrap.at(600_000, p).phase)
        assertNull(amrap.press(p, 600_000))
        assertEquals(listOf(90_000L, 110_000L), amrap.roundsWorked(p, 650_000))
        assertNull(WorkoutTimer(TimerMode.COUNTER).at(1_000_000).leftMs)
    }

    @Test fun aRoundCountdownIsDoneAfterItsLastRound() {
        val countdown = WorkoutTimer(TimerMode.COUNTDOWN, rounds = 2)
        val p = countdown.press(TimerProgress(), 90_000)!!
        assertEquals(TimerState(2, Phase.WORK, null, 10_000, 100_000), countdown.at(100_000, p))
        val done = countdown.press(p, 200_000)!!
        assertEquals(Phase.DONE, countdown.at(200_000, done).phase)
        assertNull(countdown.press(done, 210_000))
        assertEquals(listOf(90_000L, 110_000L), countdown.roundsWorked(done, 250_000))
    }

    @Test fun theRoundUnderWayCountsWhenTheWorkoutStops() {
        val window = WorkoutTimer(TimerMode.WINDOW, rounds = 5, workS = 180)
        assertEquals(listOf(180_000L, 40_000L), window.roundsWorked(TimerProgress(), 220_000))
    }
}
