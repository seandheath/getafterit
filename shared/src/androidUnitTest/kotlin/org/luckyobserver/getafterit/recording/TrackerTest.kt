package org.luckyobserver.getafterit.recording

import org.luckyobserver.getafterit.metrics.STANDARD_EFFORTS
import org.luckyobserver.getafterit.metrics.PaceFilter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.luckyobserver.getafterit.peripheral.Recording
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
import org.luckyobserver.getafterit.metrics.HeartRateLog
import org.luckyobserver.getafterit.metrics.TrackPoint
import org.luckyobserver.getafterit.metrics.RunLibrary
import org.luckyobserver.getafterit.metrics.TimerRecord
import org.luckyobserver.getafterit.settings.Settings
import org.luckyobserver.getafterit.settings.SettingsStore
import org.luckyobserver.getafterit.settings.TimerMode
import org.luckyobserver.getafterit.settings.WorkoutTimer
import kotlin.math.abs
import kotlin.random.Random
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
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
        /** Answers at once, unless [placeLate], as indoors, where it can take half a minute. */
        var placeLate = false
        override fun locate(onPlace: (LatLon?) -> Unit) { if (!placeLate) onPlace(null) }
        override var hasBarometer = false
        var baro: ((Double) -> Unit)? = null
        override fun startBarometer(onAltitudeM: (Double) -> Unit) { baro = onAltitudeM }
        override fun stopBarometer() { baro = null }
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
        return Tracker(phone, store, RunLibrary(Path(dir, "runs"), { listOf(100, 120, 140, 160, 180) }, { PaceFilter.STOPPED_MPS }, { STANDARD_EFFORTS }, {}, {}), CourseStore(dir, { _, _ -> }, {}), tiles, dir)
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
        val runs = RunLibrary(Path(dir, "runs"), { listOf(100, 120, 140, 160, 180) }, { PaceFilter.STOPPED_MPS }, { STANDARD_EFFORTS }, {}, {})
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

    /** A workout with [timer], pressing Lap [presses] times at once, then stopping after 5.5 s; the timer saved. */
    private fun timed(timer: WorkoutTimer, presses: Int): TimerRecord {
        store.save(Settings().copy(activity = "Workout", workoutTimer = timer))
        val tracker = tracker()
        // A workout records its samples once it has a place, here from the GPS warmed up on Start.
        tracker.setWarm(true)
        phone.gps!!(fix(5f))
        runBlocking { withTimeout(5000) { tracker.gps.first { it != null } } }
        assertTrue(tracker.start())
        repeat(presses) { tracker.lap(System.currentTimeMillis()) }
        Thread.sleep(5_500)  // long enough for a round window's rounds to run out
        runBlocking { tracker.stop() }
        val runs = RunLibrary(Path(dir, "runs"), { listOf(100, 120, 140, 160, 180) }, { PaceFilter.STOPPED_MPS }, { STANDARD_EFFORTS }, {}, {})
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
        repeat(2) { tracker.lap(System.currentTimeMillis()) }
        runBlocking { withTimeout(5000) { tracker.recording.first { it == null } } }
        val runs = RunLibrary(Path(dir, "runs"), { listOf(100, 120, 140, 160, 180) }, { PaceFilter.STOPPED_MPS }, { STANDARD_EFFORTS }, {}, {})
        assertEquals(2, runs.track(runs.all().single().file).timer!!.roundWorkMs.size)
    }

    // The phone samples at the start and at the stop, so a workout's length isn't cut short by the 5 s between samples.
    @Test fun aWorkoutRunsFromStartToStop() {
        store.save(Settings().copy(activity = "Workout"))
        val tracker = tracker()
        tracker.setWarm(true)
        phone.gps!!(fix(5f))
        runBlocking { withTimeout(5000) { tracker.gps.first { it != null } } }
        val started = System.currentTimeMillis()
        assertTrue(tracker.start())
        Thread.sleep(2_000)
        runBlocking { tracker.stop() }
        val stopped = System.currentTimeMillis()
        val runs = RunLibrary(Path(dir, "runs"), { listOf(100, 120, 140, 160, 180) }, { PaceFilter.STOPPED_MPS }, { STANDARD_EFFORTS }, {}, {})
        val run = runs.all().single()
        assertTrue(run.startMs - started < 200, "first sample ${run.startMs - started} ms after the start")
        assertTrue(stopped - (run.startMs + run.elapsedMs) < 200, "last sample ${stopped - run.startMs - run.elapsedMs} ms before the stop")
    }

    // The saved time leaves the pause out to within a sample's lateness, as the live time does.
    @Test fun aPausedWorkoutSavesItsTimeLessThePause() {
        store.save(Settings().copy(activity = "Workout"))
        val tracker = tracker()
        tracker.setWarm(true)
        phone.gps!!(fix(5f))
        runBlocking { withTimeout(5000) { tracker.gps.first { it != null } } }
        assertTrue(tracker.start())
        Thread.sleep(1_000)
        tracker.setPaused(true)
        Thread.sleep(1_500)
        tracker.setPaused(false)
        Thread.sleep(1_000)
        val live = tracker.stats.value!!.at(System.currentTimeMillis())
        runBlocking { tracker.stop() }
        val runs = RunLibrary(Path(dir, "runs"), { listOf(100, 120, 140, 160, 180) }, { PaceFilter.STOPPED_MPS }, { STANDARD_EFFORTS }, {}, {})
        val run = runs.all().single()
        assertTrue(abs(run.timeMs - 2_000) < 200, "saved time ${run.timeMs} ms")
        assertTrue(abs(live.timeMs - run.timeMs) < 200, "live ${live.timeMs} ms, saved ${run.timeMs} ms")
        assertTrue(run.elapsedMs - run.timeMs > 1_300, "elapsed ${run.elapsedMs} ms counts the pause")
    }

    // Laps and a pause the watch kept while the phone couldn't hear: the rounds are as if the phone had heard each then.
    @Test fun aRoundCounterTakesLapsAndPausesThatCameLate() {
        store.save(Settings().copy(activity = "Workout", workoutTimer = WorkoutTimer(TimerMode.COUNTER)))
        val tracker = tracker()
        tracker.setWarm(true)
        phone.gps!!(fix(5f))
        runBlocking { withTimeout(5000) { tracker.gps.first { it != null } } }
        assertTrue(tracker.start())
        val start = tracker.recording.value!!.startedAtMs
        Thread.sleep(1_200)
        val log = HeartRateLog(start, emptyList(), start + 1_200, laps = listOf(start + 300, start + 1_000),
            pauses = listOf(start + 500 to true, start + 700 to false))
        runBlocking {
            tracker.backfill("Workout", log, stopped = false)
            tracker.backfill("Workout", log, stopped = false)  // sent again, as when the watch heard no reply
            tracker.stop()
        }
        val runs = RunLibrary(Path(dir, "runs"), { listOf(100, 120, 140, 160, 180) }, { PaceFilter.STOPPED_MPS }, { STANDARD_EFFORTS }, {}, {})
        val track = runs.track(runs.all().single().file)
        assertEquals(listOf(300L, 500L), track.timer!!.roundWorkMs.take(2), "the second round's work leaves out the pause")
        assertEquals(listOf(start + 300, start + 1_000), track.laps)
    }

    private fun watchLog(start: Long, seconds: Int, laps: List<Long> = emptyList()) =
        HeartRateLog(start, (0 until seconds / 5).map { TrackPoint(start + it * 5_000L, null, null, null, null, 140) }, start + seconds * 1000L, laps = laps)

    // Started and stopped on the watch away from the phone, which hears of it only after: saved from the watch's copy.
    @Test fun aWorkoutThePhoneNeverHeardIsSavedFromTheWatchsCopy() {
        store.save(Settings().copy(activity = "Run", workoutTimer = WorkoutTimer(TimerMode.COUNTDOWN, rounds = 5)))
        val tracker = tracker()
        val start = System.currentTimeMillis() / 1000 * 1000 - 600_000
        val log = watchLog(start, 300, laps = listOf(start + 100_000, start + 250_000))
        // No recording, even for a moment: the watch would take it for a run started on the phone.
        val seen = mutableListOf<Recording?>()
        val watching = CoroutineScope(Dispatchers.Unconfined).launch { tracker.recording.collect { seen += it } }
        assertTrue(runBlocking { tracker.backfill("Workout", log, stopped = true) })
        watching.cancel()
        assertEquals(listOf<Recording?>(null), seen)
        val runs = RunLibrary(Path(dir, "runs"), { listOf(100, 120, 140, 160, 180) }, { PaceFilter.STOPPED_MPS }, { STANDARD_EFFORTS }, {}, {})
        val run = runs.all().single()
        assertEquals("Workout", run.activity)
        assertEquals(start, run.startMs)
        assertEquals(295_000, run.elapsedMs)
        assertEquals(listOf(100_000L, 150_000L), runs.track(run.file).timer!!.roundWorkMs)
        assertEquals(listOf(start + 100_000, start + 250_000), runs.track(run.file).laps)
    }

    // Stopped on the watch away from the phone, which has started another since: both are kept.
    @Test fun aWorkoutTheWatchStoppedAwayIsSavedApartFromTheRunThePhoneRecordsSince() {
        store.save(Settings().copy(activity = "Run"))
        val tracker = tracker()
        assertTrue(tracker.start())
        val start = System.currentTimeMillis() / 1000 * 1000 - 600_000
        assertTrue(runBlocking { tracker.backfill("Workout", watchLog(start, 300, laps = listOf(start + 100_000)), stopped = true) })
        assertNotNull(tracker.recording.value)
        val runs = RunLibrary(Path(dir, "runs"), { listOf(100, 120, 140, 160, 180) }, { PaceFilter.STOPPED_MPS }, { STANDARD_EFFORTS }, {}, {})
        val run = runs.all().single()
        assertEquals("Workout", run.activity)
        assertEquals(start, run.startMs)
        assertEquals(listOf(start + 100_000), runs.track(run.file).laps)
    }

    // The watch's copy of a run the phone stopped while it was away, sent while the phone records the next: it goes to
    // the stopped run, not the next.
    @Test fun aWatchCopyOfTheLastRunFillsThatRunNotTheNext() {
        store.save(Settings().copy(activity = "Workout"))
        val tracker = tracker()
        val start = System.currentTimeMillis() / 1000 * 1000 - 30_000
        assertTrue(tracker.start(start))
        runBlocking { tracker.stop() }
        assertTrue(tracker.start())
        val next = tracker.recording.value!!.startedAtMs
        assertTrue(runBlocking { tracker.backfill("Workout", watchLog(start, 60), stopped = false) })
        assertEquals(next, tracker.recording.value!!.startedAtMs)
        val runs = RunLibrary(Path(dir, "runs"), { listOf(100, 120, 140, 160, 180) }, { PaceFilter.STOPPED_MPS }, { STANDARD_EFFORTS }, {}, {})
        assertEquals(start, runs.all().single().startMs)
    }

    // Started on the watch away from the phone and still going: the phone records from the watch's start.
    @Test fun aRunTheWatchStartedIsJoinedFromItsStart() {
        store.save(Settings().copy(activity = "Workout"))
        val tracker = tracker()
        tracker.setReady(true)
        val start = System.currentTimeMillis() / 1000 * 1000 - 60_000
        assertTrue(tracker.start(start))
        assertFalse(tracker.ready.value)
        assertEquals(start, tracker.recording.value!!.startedAtMs)
        runBlocking {
            tracker.backfill("Workout", watchLog(start, 60), stopped = false)
            tracker.stop()
        }
        val runs = RunLibrary(Path(dir, "runs"), { listOf(100, 120, 140, 160, 180) }, { PaceFilter.STOPPED_MPS }, { STANDARD_EFFORTS }, {}, {})
        assertEquals(start, runs.all().single().startMs)
        assertTrue(tracker.lastRunEndMs() >= start + 60_000)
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

    @Test fun stopReturnsSavedFileNameAndPausedFixesStayOutOfTrail() {
        val tracker = tracker()
        assertTrue(tracker.start())
        val p1 = LatLon(40.0, -74.0)
        val pPaused = LatLon(40.002, -74.0)
        val p2 = LatLon(40.004, -74.0)
        phone.gps!!(GpsFix(1000, 1000, p1, 5f, 3f, 100.0, null))
        runBlocking { withTimeout(5000) { tracker.fix.first { it?.at == p1 } } }
        tracker.setPaused(true)
        phone.gps!!(GpsFix(2000, 2000, pPaused, 5f, 3f, 100.0, null))
        runBlocking { withTimeout(5000) { tracker.fix.first { it?.at == pPaused } } }
        assertEquals(listOf(p1), tracker.trail.value)
        tracker.setPaused(false)
        phone.gps!!(GpsFix(3000, 3000, p2, 5f, 3f, 100.0, null))
        runBlocking { withTimeout(5000) { tracker.fix.first { it?.at == p2 } } }
        assertEquals(listOf(p1, p2), tracker.trail.value)
        val file = runBlocking { tracker.stop() }
        val runs = RunLibrary(Path(dir, "runs"), { listOf(100, 120, 140, 160, 180) }, { PaceFilter.STOPPED_MPS }, { STANDARD_EFFORTS }, {}, {})
        assertEquals(runs.all().single().file, file)
        assertEquals(emptyList(), tracker.trail.value)
    }

    @Test fun baroFilterResetsBetweenRuns() {
        phone.hasBarometer = true
        val tracker = tracker()
        assertTrue(tracker.start())
        repeat(10) { phone.baro!!(100.0) }
        val p1 = LatLon(40.0, -74.0)
        phone.gps!!(GpsFix(1000, 1000, p1, 5f, 3f, 100.0, null))
        runBlocking { withTimeout(5000) { tracker.fix.first { it?.at == p1 } } }
        runBlocking { tracker.stop() }

        assertTrue(tracker.start())
        phone.baro!!(500.0)
        val p2 = LatLon(40.001, -74.0)
        phone.gps!!(GpsFix(2000, 2000, p2, 5f, 3f, 500.0, null))
        val fix2 = runBlocking { withTimeout(5000) { tracker.fix.first { it?.at == p2 } } }!!
        assertEquals(500.0, fix2.elevationM!!, 1e-6)
        runBlocking { tracker.stop() }
    }

    @Test fun aWorkoutStoppedBeforeItsPlaceIsKnownIsStillSaved() = runBlocking {
        store.save(Settings().copy(activity = "Workout"))
        phone.placeLate = true
        val tracker = tracker()
        assertTrue(tracker.start())
        delay(200)
        assertNotNull(tracker.stop(), "saved")
        Unit
    }

    // Totals otherwise come every few seconds, leaving the screen blank until the first.
    @Test fun totalsComeAsSoonAsARunStarts() = runBlocking {
        val tracker = tracker()
        assertTrue(tracker.start())
        val stats = withTimeout(1_000) { tracker.stats.first { it != null } }!!
        assertEquals(0, stats.distM)
        runBlocking { tracker.stop() }
        Unit
    }

    @Test fun concurrentStopAndPauseNeverResurrectsStats() = runBlocking {
        val tracker = tracker()
        assertTrue(tracker.start())
        val p1 = LatLon(40.0, -74.0)
        phone.gps!!(GpsFix(1000, 1000, p1, 5f, 3f, 100.0, null))
        withTimeout(5000) { tracker.fix.first { it?.at == p1 } }
        tracker.setPaused(true)
        val file = tracker.stop()
        assertTrue(file != null)
        // A second stop and late pause/lap calls are no-ops and leave stats cleared.
        assertNull(tracker.stop())
        tracker.setPaused(false)
        tracker.lap(2000)
        assertNull(tracker.recording.value)
        assertNull(tracker.stats.value)
    }
}
