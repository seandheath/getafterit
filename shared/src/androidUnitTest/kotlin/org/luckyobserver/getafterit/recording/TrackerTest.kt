package org.luckyobserver.getafterit.recording

import org.luckyobserver.getafterit.metrics.PaceFilter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.io.files.Path
import kotlinx.io.files.SystemTemporaryDirectory
import org.luckyobserver.getafterit.course.Course
import org.luckyobserver.getafterit.course.CourseStore
import org.luckyobserver.getafterit.course.LatLon
import org.luckyobserver.getafterit.deleteRecursively
import org.luckyobserver.getafterit.mkdirs
import org.luckyobserver.getafterit.map.PisteMap
import org.luckyobserver.getafterit.map.TilePlatform
import org.luckyobserver.getafterit.map.TileStore
import org.luckyobserver.getafterit.metrics.RunLibrary
import org.luckyobserver.getafterit.metrics.TimerRecord
import org.luckyobserver.getafterit.settings.Settings
import org.luckyobserver.getafterit.settings.SettingsStore
import org.luckyobserver.getafterit.settings.TimerMode
import org.luckyobserver.getafterit.settings.WorkoutTimer
import kotlin.random.Random
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TrackerTest {
    /** A phone whose permissions the test sets, noting which sensors were started. */
    private class Phone : Device {
        override var canLocate = true
        override var canRecord = true
        override var canUseBluetooth = true
        val started = mutableListOf<String>()
        var gps: ((GpsFix) -> Unit)? = null
        override fun elapsedMs() = 0L
        override fun startGps(onFix: (GpsFix) -> Unit) {
            started += "gps"
            gps = onFix
        }
        override fun stopGps() { gps = null }
        override fun lastPlace() = LatLon(1.0, 2.0)
        override fun locate(onPlace: (LatLon?) -> Unit) = onPlace(null)
        override val hasBarometer = false
        override fun startBarometer(onAltitudeM: (Double) -> Unit) {}
        override fun stopBarometer() {}
        override fun startStrap(onBpm: (Int) -> Unit) { started += "strap" }
        override fun stopStrap() {}
        override fun startForeground() { started += "foreground" }
        override fun stopForeground() {}
        var buzzes = 0
        override fun buzz() { buzzes++ }
    }

    private val dir = Path(SystemTemporaryDirectory, "tracker-${Random.nextLong()}").also { it.mkdirs() }
    private val store = SettingsStore(Path(dir, "settings.json")) {}
    private val phone = Phone()

    @AfterTest fun deleteDir() = dir.deleteRecursively()

    private fun tracker(): Tracker {
        val pistes = PisteMap(Path(dir, "pistes"), {}, {})
        val tiles = TileStore(Path(dir, "cache"), object : TilePlatform {
            override fun download(url: String) = error("no tiles in this test")
            override fun decode(png: ByteArray) = error("no tiles in this test")
            override fun renderOffline(z: Int, x: Int, y: Int) = error("no tiles in this test")
            override fun offlineCovers(z: Int, x: Int, y: Int) = error("no tiles in this test")
            override val offlineVersion = 0
        }, pistes)
        return Tracker(phone, store, RunLibrary(Path(dir, "runs"), { listOf(100, 120, 140, 160, 180) }, { PaceFilter.STOPPED_MPS }, {}, {}), CourseStore(dir, { _, _ -> }, {}), tiles, dir)
    }

    @Test fun withoutLocationAllTheTimeNothingIsRecorded() {
        phone.canRecord = false
        val tracker = tracker()
        assertFalse(tracker.start())
        assertNull(tracker.recording.value)
        assertEquals(emptyList(), phone.started)
    }

    @Test fun withoutLocationThereIsNoGpsOrLastPlace() {
        phone.canLocate = false
        phone.canRecord = false
        val tracker = tracker()
        tracker.setLive(true)
        assertNull(tracker.lastPlace())
        assertEquals(emptyList(), phone.started)
    }

    @Test fun withoutBluetoothTheStrapIsLeftAlone() {
        store.save(Settings().copy(strapHr = true))
        phone.canUseBluetooth = false
        val tracker = tracker()
        assertTrue(tracker.start())
        assertEquals(listOf("foreground", "gps"), phone.started)
        phone.canUseBluetooth = true
        tracker.updateSensors()
        assertEquals(listOf("foreground", "gps", "strap"), phone.started)
    }

    private fun fix(accuracyM: Float) = GpsFix(1, 1, LatLon(3.0, 4.0), accuracyM, 0f, null, null)

    @Test fun startShownRunsTheGpsEvenForAWorkoutAndReportsEveryFix() {
        store.save(Settings().copy(activity = "Workout"))
        val tracker = tracker()
        tracker.setWarm(true)
        phone.gps!!(fix(50f))
        runBlocking { withTimeout(5000) { tracker.gps.first { it != null } } }
        assertFalse(tracker.gps.value!!.usable)
        tracker.setWarm(false)
        assertNull(phone.gps)
        assertNull(tracker.gps.value)
    }

    @Test fun aRoughFixIsShownButNotUsed() {
        val tracker = tracker()
        tracker.setWarm(true)
        phone.gps!!(fix(50f))
        runBlocking { withTimeout(5000) { tracker.gps.first { it != null } } }
        assertNull(tracker.fix.value)
        phone.gps!!(fix(5f))
        runBlocking { withTimeout(5000) { tracker.fix.first { it != null } } }
        assertTrue(tracker.gps.value!!.usable)
    }

    /** [m] metres round a 400 m square loop, anticlockwise from its south-west corner. */
    private fun loopAt(m: Double): LatLon {
        val d = m % 400
        val (east, north) = when {
            d < 100 -> d to 0.0
            d < 200 -> 100.0 to d - 100
            d < 300 -> 300 - d to 100.0
            else -> 0.0 to 400 - d
        }
        return LatLon(40 + north / 111_195, -74 + east / (111_195 * kotlin.math.cos(Math.toRadians(40.0))))
    }

    /** Runs the loop at 4 m/s for [seconds], pressing Lap at each of [presses] seconds; the laps saved, by when they started. */
    // The GPS's own speed can read well under the ground covered, as on a run on 2026-12-09.
    @Test fun aRunsLivePaceIsTheDistanceCoveredNotTheGpsSpeed() {
        val tracker = tracker()
        assertTrue(tracker.start())
        for (t in 0..60) {
            val at = LatLon(40 + t * 3.0 / 111_195, -74.0)  // 3 m north each second
            phone.gps!!(GpsFix(t * 1000L, t * 1000L, at, 5f, 2.5f, null, null))
            runBlocking { withTimeout(5000) { tracker.fix.first { it?.at == at } } }
        }
        val pace = runBlocking { withTimeout(7000) { tracker.stats.first { it?.paceSKm != null } } }!!.paceSKm!!
        assertTrue(pace in 320..345, "$pace s/km at 3 m/s")
        runBlocking { tracker.stop() }
    }

    private fun lapsRunning(seconds: Int, presses: Set<Int>): List<Long> {
        CourseStore(dir, { _, _ -> }, {}).apply {
            save("Loop", Course((0..4).map { loopAt(it * 100.0) }))
            pick("Loop")
        }
        store.save(Settings().copy(followRoute = true, routeLaps = null))
        val tracker = tracker()
        assertTrue(tracker.start())
        for (t in 0..seconds) {
            val at = loopAt(t * 4.0 + 2)
            phone.gps!!(GpsFix(t * 1000L, t * 1000L, at, 5f, 4f, null, null))
            if (t in presses) tracker.lap(t * 1000L)
            runBlocking { withTimeout(5000) { tracker.fix.first { it?.at == at } } }
        }
        runBlocking { tracker.stop() }
        val runs = RunLibrary(Path(dir, "runs"), { listOf(100, 120, 140, 160, 180) }, { PaceFilter.STOPPED_MPS }, {}, {})
        return runs.track(runs.all().single().file).laps
    }

    // The line is crossed at 100 s and 200 s.
    @Test fun aRouteLapsAtItsStartLine() {
        assertEquals(2, lapsRunning(250, emptySet()).size)
    }

    @Test fun aPressJustAfterTheLineIsTheLapInsteadOfAnother() {
        assertEquals(listOf(110_000L, 200_000L).map { it / 1000 }, lapsRunning(250, setOf(110)).map { it / 1000 })
    }

    @Test fun aPressJustBeforeTheLineKeepsTheLineFromLappingAgain() {
        assertEquals(listOf(90_000L, 200_000L).map { it / 1000 }, lapsRunning(250, setOf(90)).map { it / 1000 })
    }

    /** A workout with [timer], pressing Lap [presses] times at once, then stopping after its first sample; the timer saved. */
    private fun timed(timer: WorkoutTimer, presses: Int): TimerRecord {
        store.save(Settings().copy(activity = "Workout", workoutTimer = timer))
        val tracker = tracker()
        // A workout records its samples once it has a place, here from the GPS warmed up on Start.
        tracker.setWarm(true)
        phone.gps!!(fix(5f))
        runBlocking { withTimeout(5000) { tracker.gps.first { it != null } } }
        assertTrue(tracker.start())
        repeat(presses) { tracker.lap(System.currentTimeMillis()) }
        Thread.sleep(5_500)  // a workout sample is taken every 5 s
        runBlocking { tracker.stop() }
        val runs = RunLibrary(Path(dir, "runs"), { listOf(100, 120, 140, 160, 180) }, { PaceFilter.STOPPED_MPS }, {}, {})
        return runs.track(runs.all().single().file).timer!!
    }

    @Test fun aRoundCounterCountsEachLapAsARound() {
        assertEquals(3, timed(WorkoutTimer(TimerMode.COUNTER), presses = 3).roundWorkMs.size)
    }

    @Test fun aRoundCountdownStopsTheWorkoutAtItsLastRound() {
        store.save(Settings().copy(activity = "Workout", workoutTimer = WorkoutTimer(TimerMode.COUNTDOWN, rounds = 2)))
        val tracker = tracker()
        tracker.setWarm(true)
        phone.gps!!(fix(5f))
        runBlocking { withTimeout(5000) { tracker.gps.first { it != null } } }
        assertTrue(tracker.start())
        Thread.sleep(5_500)  // a workout is saved once it has a sample, taken every 5 s
        repeat(2) { tracker.lap(System.currentTimeMillis()) }
        runBlocking { withTimeout(5000) { tracker.recording.first { it == null } } }
        val runs = RunLibrary(Path(dir, "runs"), { listOf(100, 120, 140, 160, 180) }, { PaceFilter.STOPPED_MPS }, {}, {})
        assertEquals(2, runs.track(runs.all().single().file).timer!!.roundWorkMs.size)
    }

    // The first round's work is ended by Lap; the second runs out its whole second, buzzing at each new phase.
    @Test fun aRoundWindowLogsAFullRoundWhenTimeRunsOut() {
        val work = timed(WorkoutTimer(TimerMode.WINDOW, rounds = 2, workS = 1), presses = 1).roundWorkMs
        assertEquals(2, work.size)
        assertTrue(work[0] < 500, "$work")
        assertEquals(1_000, work[1])
        assertEquals(3, phone.buzzes)
    }

    @Test fun aRunWhoseLocationWasTakenBackIsSavedRatherThanResumed() {
        assertTrue(tracker().start())
        phone.started.clear()
        phone.canRecord = false
        val restarted = tracker()
        runBlocking { withTimeout(5000) { restarted.recording.first { it == null } } }
        assertFalse("foreground" in phone.started)
    }
}
