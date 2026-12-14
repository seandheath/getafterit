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

    @Test fun aNewRunStartsUnpaused() {
        val s = RunSession(file)
        s.start(1L)
        s.setPaused(true, 2L)
        s.start(2L)
        assertFalse(RunSession(file).paused)
    }
}
