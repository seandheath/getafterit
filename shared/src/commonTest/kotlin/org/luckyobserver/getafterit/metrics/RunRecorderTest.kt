package org.luckyobserver.getafterit.metrics

import kotlinx.io.files.Path
import org.luckyobserver.getafterit.course.LatLon
import org.luckyobserver.getafterit.ui.fixed
import org.luckyobserver.getafterit.settings.TimerMode
import org.luckyobserver.getafterit.settings.WorkoutTimer
import org.luckyobserver.getafterit.exists
import org.luckyobserver.getafterit.mkdirs
import org.luckyobserver.getafterit.readText
import org.luckyobserver.getafterit.writeText
import kotlinx.io.IOException
import kotlinx.io.files.SystemTemporaryDirectory
import kotlin.math.sin
import kotlin.random.Random
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlin.test.Test

class RunRecorderTest {
    private val dir = Path(SystemTemporaryDirectory, "recorder-${Random.nextLong()}").also { it.mkdirs() }

    /** Three hours standing still at 100 m, a fix a second, GPS wandering ±10 m, the barometer drifting with the weather. */
    private fun recordStill(baroDriftMPerHour: Double, verticalAccuracyM: Float?): Pair<Double, RunRecorder.Totals> {
        val recorder = RunRecorder(dir, 3.0)
        recorder.start(PaceFilter.STOPPED_MPS)
        var ele = 0.0
        for (s in 0 until 3 * 3600) {
            val gps = 100 + 10 * sin(s / 300.0)
            ele = recorder.add(s * 1000L, null, null, gps, verticalAccuracyM, 50 + baroDriftMPerHour * s / 3600, null)!!
        }
        return ele to recorder.totals()
    }

    @Test fun theBarometerFollowsTheGpsSoTheWeatherDoesNotAddClimb() {
        val (ele, totals) = recordStill(baroDriftMPerHour = 8.0, verticalAccuracyM = 5f)
        assertEquals(100.0, ele, 6.0)
        // Unfollowed, the drift alone would count 24 m of climb.
        assertTrue(totals.gainM < 12, "gain ${totals.gainM}")
    }

    @Test fun withoutAVerticalAccuracyTheLevelStaysWhereItStarted() {
        val (ele, _) = recordStill(baroDriftMPerHour = 8.0, verticalAccuracyM = null)
        assertEquals(124.0, ele, 0.5)
    }

    @Test fun aRealClimbIsCountedInFull() {
        val recorder = RunRecorder(dir, 3.0)
        recorder.start(PaceFilter.STOPPED_MPS)
        // 100 m up in ten minutes, the GPS agreeing within its noise.
        for (s in 0..600) recorder.add(s * 1000L, null, null, 200 + s / 6.0 + 5 * sin(s / 30.0), 5f, 50 + s / 6.0, null)
        assertEquals(100.0, recorder.totals().gainM, 4.0)
    }


    /** [s] seconds north at 4 m/s, a fix a second, from [from] s. */
    private fun RunRecorder.runNorth(from: Int, s: Int) {
        for (t in from until from + s) add(t * 1000L, LatLon(40.0 + t * 4 / 111_195.0, -74.0), 4.0, null, null, null, null)
    }

    @Test fun lapsKeepWhereTheyStartedAndTheLastCanBeUndone() {
        val recorder = RunRecorder(dir, 3.0)
        recorder.start(PaceFilter.STOPPED_MPS)
        recorder.runNorth(0, 100)
        recorder.lap(99_000)
        recorder.runNorth(100, 100)
        recorder.lap(199_000)
        assertEquals(listOf(99_000L, 199_000L), recorder.totals().laps.map { it.timeMs })
        recorder.deleteLastLap()
        val lap = recorder.totals().laps.single()
        assertEquals(396.0, lap.distM, 8.0)  // distance counts in steps of 5 m or more
        // A restarted app finds the same laps.
        val again = RunRecorder(dir, 3.0)
        again.resume(PaceFilter.STOPPED_MPS)
        assertEquals(listOf(lap), again.totals().laps)
    }

    @Test fun theLastBookmarkCanBeUndone() {
        val recorder = RunRecorder(dir, 3.0)
        recorder.start(PaceFilter.STOPPED_MPS)
        recorder.runNorth(0, 100)
        recorder.bookmark(50_000, "water")
        recorder.bookmark(80_000, "oops")
        recorder.deleteLastBookmark()
        val file = recorder.finish(dir, "Run", null)!!
        var track: Track? = null
        readTracks(file.name, file.readText()) { track = it }
        assertEquals(listOf(Bookmark(50_000, "water")), track!!.bookmarks)
    }

    @Test fun lapsAndBookmarksTheWatchKeptLandAtTheirTimesAndTheirPlaceInTheRun() {
        val recorder = RunRecorder(dir, 3.0)
        recorder.start(PaceFilter.STOPPED_MPS)
        recorder.runNorth(0, 100)
        recorder.lap(99_000)
        recorder.bookmark(150_000, "water")
        recorder.runNorth(100, 100)
        // Pressed on the watch at 49 s, out of reach; the 99 s lap again, as the watch heard no reply to it.
        recorder.fillGaps(HeartRateLog(0, emptyList(), 200_000, laps = listOf(49_000, 98_000), bookmarks = listOf(120_000)), stopped = false)
        val laps = recorder.totals().laps
        assertEquals(listOf(49_000L, 99_000L), laps.map { it.timeMs })
        assertTrue(laps[0].distM < laps[1].distM, "the late lap starts where the run was at 49 s: $laps")
        val file = recorder.finish(dir, "Run", null)!!
        var track: Track? = null
        readTracks(file.name, file.readText()) { track = it }
        assertEquals(listOf(Bookmark(120_000, ""), Bookmark(150_000, "water")), track!!.bookmarks)
    }

    @Test fun lapsAndBookmarksUndoneStayUndoneWhenTheWatchSendsThemAgain() {
        val recorder = RunRecorder(dir, 3.0)
        recorder.start(PaceFilter.STOPPED_MPS)
        recorder.runNorth(0, 100)
        val watch = HeartRateLog(0, emptyList(), 200_000, laps = listOf(49_000), bookmarks = listOf(120_000))
        recorder.fillGaps(watch, stopped = false)
        recorder.deleteLastLap()
        recorder.deleteLastBookmark()
        recorder.fillGaps(watch, stopped = false)
        assertEquals(emptyList(), recorder.totals().laps)
        val file = recorder.finish(dir, "Run", null)!!
        var track: Track? = null
        readTracks(file.name, file.readText()) { track = it }
        assertEquals(emptyList(), track!!.bookmarks)
    }

    @Test fun splitsAreTheMovingTimeAtEachWholeKmAndMile() {
        val recorder = RunRecorder(dir, 3.0)
        recorder.start(PaceFilter.STOPPED_MPS)
        recorder.runNorth(0, 900)  // 3.6 km
        val t = recorder.totals()
        // To within the 2 s the 5 m distance steps take.
        listOf(250_000L, 500_000L, 750_000L).zip(t.kmSplits).forEach { (want, got) -> assertEquals(want.toDouble(), got.toDouble(), 2000.0) }
        assertEquals(2, t.miSplits.size)
        assertEquals(402_000.0, t.miSplits[0].toDouble(), 2000.0)
    }

    @Test fun aWorkoutTimerAndItsRoundsSurviveTheGpx() {
        val timer = TimerRecord(WorkoutTimer(TimerMode.WINDOW, rounds = 5, workS = 180), listOf(150_000, 180_000))
        val track = Track("t", "Workout", listOf(listOf(TrackPoint(0, null, null, null, null, 120))), rpe = 6, timer = timer)
        var read: Track? = null
        readTracks("t.gpx", RunRecorder.toGpx(track)) { read = it }
        assertEquals(timer, read!!.timer)
        assertEquals(6, read.rpe)
    }

    @Test fun rawReadingsSurviveTheRecordingFileAndTheGpx() {
        val raw = RawFix(2.7, 4.0, 181.5, 120.25, 3.0, 118.5)
        val recorder = RunRecorder(dir, 3.0)
        recorder.start(PaceFilter.NEVER_STOPPED_MPS)
        recorder.add(0, LatLon(44.5, -70.25), 2.5, 120.25, 3f, 118.5, 140, raw)
        recorder.resume(PaceFilter.NEVER_STOPPED_MPS)  // reads the recording file back
        assertEquals(raw, recorder.segments().single().single().raw)
        var read: Track? = null
        readTracks("t.gpx", RunRecorder.toGpx(Track("t", "Run", recorder.segments()))) { read = it }
        assertEquals(raw, read!!.segments.single().single().raw)
    }

    @Test fun unusedReadingsAreKeptApartFromTheTrack() {
        val recorder = RunRecorder(dir, 3.0)
        recorder.start(PaceFilter.NEVER_STOPPED_MPS)
        recorder.add(0, LatLon(44.5, -70.25), 2.5, null, null, null, null, RawFix(2.7, 4.0, null, null, null, null))
        val bad = TrackPoint(1000, 44.6, -70.2, null, null, 130, RawFix(9.0, 80.0, 10.0, 120.0, 40.0, null))
        recorder.unused(bad, UnusedReading.ACCURACY)
        val file = recorder.finish(Path(dir, "runs"), "running", null)!!
        val gpx = file.readText()
        assertTrue("""<gai:unused>""" in gpx.substringBefore("<trkseg>"), gpx)
        var read: Track? = null
        readTracks(file.name, gpx) { read = it }
        assertEquals(listOf(UnusedReading(bad, UnusedReading.ACCURACY)), read!!.unused)
        assertEquals(1, read.segments.single().size)
    }

    @Test fun gpxStandardFieldsAreTheRawReadingsAndGaiFieldsWhatWasDerived() {
        val gpx = RunRecorder.toGpx(Track(
            "2026-11-25 0730", "running",
            listOf(
                listOf(TrackPoint(0L, 44.5, -70.25, 3.0, 101.26, 142, RawFix(2.7, 4.0, 181.5, 99.5, 3.0, 102.25))),
                listOf(TrackPoint(1000L, 44.6, -70.26, null, null, null)),
            ),
        ))
        assertTrue("""<trkpt lat="44.5" lon="-70.25"><ele>99.5</ele><time>1970-01-01T00:00:00Z</time>""" in gpx, gpx)
        assertTrue("<gpxtpx:hr>142</gpxtpx:hr><gpxtpx:speed>2.7</gpxtpx:speed><gpxtpx:course>181.5</gpxtpx:course>" in gpx, gpx)
        assertTrue("<gai:ele>101.3</gai:ele><gai:speed>3.00</gai:speed><gai:accuracy>4.0</gai:accuracy>" +
            "<gai:vaccuracy>3.0</gai:vaccuracy><gai:baro>102.25</gai:baro>" in gpx, gpx)
        assertTrue("""<trkpt lat="44.6" lon="-70.26"><time>1970-01-01T00:00:01Z</time>""" in gpx, gpx)
        assertEquals(2, Regex("<trkseg>").findAll(gpx).count())
        assertTrue("gai:baro: the barometer's altitude in m, as read." in gpx.substringBefore("<trk>"), gpx)
        var read: Track? = null
        readTracks("t.gpx", gpx) { read = it }
        val p = read!!.segments.first().single()
        assertEquals(101.3, p.eleM)
        assertEquals(3.0, p.speedMps)
    }

    @Test fun anotherAppsGpxReadsItsStandardFieldsAsTheReadings() {
        val gpx = """<gpx xmlns:ns3="http://www.garmin.com/xmlschemas/TrackPointExtension/v1"><trk><trkseg><trkpt lat="44.5" lon="-70.25"><ele>99.5</ele><time>1970-01-01T00:00:00Z</time>
            <extensions><ns3:TrackPointExtension><ns3:speed>2.7</ns3:speed></ns3:TrackPointExtension></extensions></trkpt>
            </trkseg></trk></gpx>"""
        var read: Track? = null
        readTracks("t.gpx", gpx) { read = it }
        val p = read!!.segments.single().single()
        assertEquals(99.5, p.eleM)
        assertEquals(2.7, p.speedMps)
        assertEquals(RawFix(2.7, null, null, 99.5, null, null), p.raw)
    }

    @Test fun numbersAreWrittenAsJavasFormatterWrites() {
        assertEquals("101.3", 101.26.fixed(1))
        assertEquals("101.3", 101.25.fixed(1))
        assertEquals("-2.3", (-2.25).fixed(1))
        assertEquals("0.05", 0.049.fixed(2))
        assertEquals("3.00", 3.0.fixed(2))
    }

    @Test fun timesBetweenSecondsKeepTheirMilliseconds() {
        val gpx = RunRecorder.toGpx(Track("t", "running", listOf(listOf(TrackPoint(500L, 44.5, -70.25, null, null, null)))))
        assertTrue("<time>1970-01-01T00:00:00.500Z</time>" in gpx, gpx)
    }

    @Test fun failedFinishKeepsTheStagingFile() {
        val recorder = RunRecorder(dir, 3.0)
        recorder.start(PaceFilter.STOPPED_MPS)
        recorder.runNorth(0, 5)
        // A regular file where the runs directory should be makes finish() fail while writing.
        val blocked = Path(dir, "not-a-dir").apply { writeText("x") }
        assertFailsWith<IOException> { recorder.finish(blocked, "Run", null) }
        assertTrue(Path(dir, "run.csv").exists())
        val again = RunRecorder(dir, 3.0)
        again.resume(PaceFilter.STOPPED_MPS)
        assertEquals(5, again.segments().single().size)
    }

    @Test fun barometerBlendingStillFollowsUnderIntermittentGps() {
        val recorder = RunRecorder(dir, 3.0)
        recorder.start(PaceFilter.STOPPED_MPS)
        var ele = 0.0
        for (s in 0 until 3 * 3600) {
            val acc = if (s % 60 == 0) 5f else 50f
            ele = recorder.add(s * 1000L, null, null, 100.0, acc, 50 + 8.0 * s / 3600, null)!!
        }
        // Without keeping blendedAtMs on bad fixes, 24 m of baro drift would barely blend at all.
        assertEquals(100.0, ele, 6.0)
    }

    @Test fun inaccurateInitialGpsAltitudeDoesNotLatchBaroOffset() {
        val recorder = RunRecorder(dir, 3.0)
        recorder.start(PaceFilter.STOPPED_MPS)
        val ele = recorder.add(0L, null, null, 500.0, 80f, 50.0, null)!!
        assertEquals(50.0, ele, 1e-6)
    }
}
