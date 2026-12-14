package org.luckyobserver.getafterit.metrics

import kotlinx.io.files.Path
import org.luckyobserver.getafterit.course.LatLon
import org.luckyobserver.getafterit.settings.TimerMode
import org.luckyobserver.getafterit.settings.WorkoutTimer
import org.luckyobserver.getafterit.mkdirs
import kotlinx.io.files.SystemTemporaryDirectory
import kotlin.math.sin
import kotlin.random.Random
import kotlin.test.assertEquals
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

    @Test fun gpxCarriesPositionsElevationTimeAndHeartRate() {
        val gpx = RunRecorder.toGpx(Track(
            "2026-11-25 0730", "running",
            listOf(
                listOf(TrackPoint(0L, 44.5, -70.25, 3.0, 101.26, 142)),
                listOf(TrackPoint(1000L, 44.6, -70.26, null, null, null)),
            ),
        ))
        assertTrue("""<trkpt lat="44.5" lon="-70.25"><ele>101.3</ele><time>1970-01-01T00:00:00Z</time>""" in gpx, gpx)
        assertTrue("<gpxtpx:hr>142</gpxtpx:hr><gpxtpx:speed>3.00</gpxtpx:speed>" in gpx, gpx)
        assertTrue("""<trkpt lat="44.6" lon="-70.26"><time>1970-01-01T00:00:01Z</time>""" in gpx, gpx)
        assertEquals(2, Regex("<trkseg>").findAll(gpx).count())
    }

    @Test fun numbersAreWrittenAsJavasFormatterWrites() {
        assertEquals("101.3", fixed(101.26, 1))
        assertEquals("101.3", fixed(101.25, 1))
        assertEquals("-2.3", fixed(-2.25, 1))
        assertEquals("0.05", fixed(0.049, 2))
        assertEquals("3.00", fixed(3.0, 2))
    }

    @Test fun timesBetweenSecondsKeepTheirMilliseconds() {
        val gpx = RunRecorder.toGpx(Track("t", "running", listOf(listOf(TrackPoint(500L, 44.5, -70.25, null, null, null)))))
        assertTrue("<time>1970-01-01T00:00:00.500Z</time>" in gpx, gpx)
    }
}
