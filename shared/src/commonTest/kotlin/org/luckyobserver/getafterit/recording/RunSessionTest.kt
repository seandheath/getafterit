package org.luckyobserver.getafterit.recording

import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.files.SystemTemporaryDirectory
import kotlin.random.Random
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RunSessionTest {
    private val file = Path(SystemTemporaryDirectory, "run-${Random.nextLong()}.txt")

    @AfterTest fun deleteFile() = SystemFileSystem.delete(file, mustExist = false)

    @Test fun aRunAndItsPauseOutliveTheProcess() {
        RunSession(file).apply {
            start(1_700_000_000_000L)
            setPaused(true, 1_700_000_060_000L)
        }
        val after = RunSession(file)
        assertEquals(1_700_000_000_000L, after.startedAt)
        assertTrue(after.paused)
    }

    @Test fun aClearedRunIsGoneAfterARestart() {
        RunSession(file).apply {
            start(1_700_000_000_000L)
            clear()
        }
        val after = RunSession(file)
        assertFalse(after.active)
        assertNull(after.startedAt)
        assertFalse(after.paused)
    }

    @Test fun activeTimeLeavesOutPausesAcrossARestart() {
        RunSession(file).apply {
            start(0)
            setPaused(true, 60_000)
            setPaused(false, 90_000)
            setPaused(true, 100_000)
        }
        val after = RunSession(file)
        assertEquals(70_000, after.activeMs(500_000))
        after.setPaused(false, 500_000)
        assertEquals(80_000, after.activeMs(510_000))
    }

    @Test fun aPauseMadeEarlierCountsFromWhenItWasMade() {
        val run = RunSession(file).apply { start(0) }
        // Learned of at 100 s: paused at 30 s and resumed at 50 s.
        run.setPaused(true, 30_000)
        run.setPaused(false, 50_000)
        assertEquals(80_000, run.activeMs(100_000))
        // A resume before its pause counts no pause, rather than taking time off.
        run.setPaused(true, 90_000)
        run.setPaused(false, 85_000)
        assertEquals(80_000, run.activeMs(100_000))
    }

    @Test fun aPauseLearnedLateJoinsThoseItOverlapsAndMapsActiveTimeBothWays() {
        val run = RunSession(file).apply { start(0) }
        run.setPaused(true, 40_000)
        run.setPaused(false, 60_000)
        // The watch paused from 30 s to 50 s, overlapping the phone's own pause from 40 s.
        run.setPaused(true, 30_000)
        run.setPaused(false, 50_000)
        assertEquals(70_000, run.activeMs(100_000))
        assertEquals(30_000, run.activeAt(45_000))
        assertEquals(30_000, run.activeAt(30_000))
        assertEquals(65_000, run.wallAt(35_000))
        assertEquals(70_000, RunSession(file).activeMs(100_000), "the pauses outlive the process")
    }

    @Test fun aNewRunStartsUnpaused() {
        val s = RunSession(file)
        s.start(1L)
        s.setPaused(true, 2L)
        s.start(2L)
        assertFalse(RunSession(file).paused)
    }
}
