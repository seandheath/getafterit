package org.luckyobserver.getafterit.course

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.cos

class CourseTest {

    private fun gpx(text: String) = parseGpx(text.byteInputStream())

    // Points due north of 45,-122; about 111.2 m per 0.001 degree of latitude.
    private fun line(vararg latOffsets: Double) = Course(latOffsets.map { LatLon(45 + it, -122.0) })

    @Test fun haversineMatchesOneDegreeOfLatitude() {
        assertEquals(111195.0, haversine(LatLon(0.0, 0.0), LatLon(1.0, 0.0)), 1.0)
    }

    @Test fun parsesTrackPoints() {
        val points = gpx("""<?xml version="1.0"?><gpx xmlns="http://www.topografix.com/GPX/1/1"><trk><trkseg>
            <trkpt lat="45.1" lon="-122.2"><ele>100.5</ele></trkpt>
            <trkpt lon='-122.3' lat='45.2'/>
            </trkseg></trk></gpx>""")
        assertEquals(listOf(LatLon(45.1, -122.2), LatLon(45.2, -122.3)), points)
    }

    @Test fun parsesRoutePoints() {
        assertEquals(2, gpx("""<gpx><rte><rtept lat="1" lon="2"/><rtept lat="3" lon="4"/></rte></gpx>""").size)
    }

    @Test fun prefersTrackOverPlannedRoutePoints() {
        // OsmAnd's planned routes carry the placed points as <rte> and the routed line as <trk>.
        val points = gpx("""<gpx><rte><rtept lat="1" lon="1"/><rtept lat="2" lon="2"/></rte>
            <trk><trkseg><trkpt lat="1" lon="1"/><trkpt lat="1.5" lon="1.4"/><trkpt lat="2" lon="2"/></trkseg></trk></gpx>""")
        assertEquals(listOf(LatLon(1.0, 1.0), LatLon(1.5, 1.4), LatLon(2.0, 2.0)), points)
    }

    @Test fun rejectsFileWithoutPoints() {
        val e = assertThrows(IllegalArgumentException::class.java) { gpx("""<gpx><wpt lat="1" lon="2"/></gpx>""") }
        assertTrue(e.message!!.contains("fewer than 2"))
    }

    @Test fun rejectsPointWithoutLat() {
        val e = assertThrows(IllegalArgumentException::class.java) {
            gpx("""<gpx><trkpt lon="2"/><trkpt lat="1" lon="2"/></gpx>""")
        }
        assertTrue(e.message!!.contains("invalid lat/lon"))
    }

    @Test fun progressAlongStraightCourse() {
        val course = line(0.0, 0.005, 0.01)
        val p = course.progress(LatLon(45.005, -122.0), 1)
        assertEquals(1112.0, course.totalM, 1.0)
        assertEquals(556.0, p.remainingM!!, 1.0)
        assertFalse(p.offCourse)
    }

    @Test fun offCourseBeyond50mKeepsProgress() {
        val course = line(0.0, 0.005, 0.01)
        course.progress(LatLon(45.003, -122.0), 1)
        // 0.001 degree of longitude at 45N is about 79 m.
        val p = course.progress(LatLon(45.006, -122.001), 1)
        assertTrue(p.offCourse)
        assertEquals(course.totalM - 333.6, p.remainingM!!, 1.0)
    }

    @Test fun outAndBackMatchesTheLegTheRunnerIsOn() {
        val course = line(0.0, 0.0025, 0.005, 0.0025, 0.0)
        val out = course.progress(LatLon(45.001, -122.0), 1)
        assertEquals(course.totalM - 111.2, out.remainingM!!, 1.0)
        for (lat in listOf(0.002, 0.003, 0.004, 0.005, 0.004, 0.003, 0.002)) course.progress(LatLon(45 + lat, -122.0), 1)
        val back = course.progress(LatLon(45.001, -122.0), 1)
        assertEquals(111.2, back.remainingM!!, 1.0)
    }

    // A square loop [sideDeg] of latitude on each side, starting and ending at its south-west corner.
    private fun loop(sideDeg: Double): Course {
        val lon = sideDeg / cos(45 * PI / 180)  // the same length east-west
        return Course(listOf(LatLon(45.0, -122.0), LatLon(45 + sideDeg, -122.0), LatLon(45 + sideDeg, -122 + lon),
            LatLon(45.0, -122 + lon), LatLon(45.0, -122.0)))
    }

    // Walks the loop's west and north sides and back along its south side to the start, in 4 steps a side.
    private fun lapOf(course: Course, laps: Int?, sideDeg: Double): Progress {
        val lon = sideDeg / cos(45 * PI / 180)
        var p: Progress? = null
        for (k in 1..4) p = course.progress(LatLon(45 + sideDeg * k / 4, -122.0), laps)
        for (k in 1..4) p = course.progress(LatLon(45 + sideDeg, -122 + lon * k / 4), laps)
        for (k in 1..4) p = course.progress(LatLon(45 + sideDeg * (4 - k) / 4, -122 + lon), laps)
        for (k in 1..4) p = course.progress(LatLon(45.0, -122 + lon * (4 - k) / 4), laps)
        return p!!
    }

    @Test fun secondLapStartsAtTheLine() {
        val course = loop(0.005)
        assertEquals(1, course.progress(LatLon(45.001, -122.0), 2).lap)
        lapOf(course, 2, 0.005)
        val p = course.progress(LatLon(45.001, -122.0), 2)
        assertEquals(2, p.lap)
        assertEquals(course.totalM - 111.2, p.lapRemainingM, 1.0)
        assertEquals(course.totalM - 111.2, p.remainingM!!, 1.0)
    }

    @Test fun replayingTheRunAfterAResetLandsOnTheSameLap() {
        // Two laps and a bit of a third, then the app restarts and replays where the run has been.
        val course = loop(0.005)
        val been = mutableListOf<LatLon>()
        val lon = 0.005 / cos(45 * PI / 180)
        repeat(2) {
            for (k in 1..20) been += LatLon(45 + 0.005 * k / 20, -122.0)
            for (k in 1..20) been += LatLon(45.005, -122 + lon * k / 20)
            for (k in 1..20) been += LatLon(45 + 0.005 * (20 - k) / 20, -122 + lon)
            for (k in 1..20) been += LatLon(45.0, -122 + lon * (20 - k) / 20)
        }
        been += LatLon(45.002, -122.0)
        val live = been.map { course.progress(it, 3) }.last()
        course.reset()
        val replayed = been.map { course.progress(it, 3) }.last()
        assertEquals(3, replayed.lap)
        assertEquals(live.remainingM!!, replayed.remainingM!!, 1e-6)
    }

    @Test fun firstLapCountsBothLapsToGo() {
        val course = loop(0.005)
        val p = course.progress(LatLon(45.001, -122.0), 2)
        assertEquals(1, p.lap)
        assertEquals(2 * course.totalM - 111.2, p.remainingM!!, 1.0)
        assertEquals(course.totalM - 111.2, p.lapRemainingM, 1.0)
    }

    @Test fun detourNearTheStartOnALaterLapKeepsTheLap() {
        val course = line(0.0, 0.0025, 0.005, 0.0025, 0.0)
        val out = listOf(0.001, 0.002, 0.003, 0.004, 0.005, 0.004, 0.003, 0.002, 0.001, 0.0)
        repeat(2) { for (lat in out) course.progress(LatLon(45 + lat, -122.0), 3) }
        course.progress(LatLon(45.001, -122.0), 3)
        // 0.001 degree of longitude at 45N is about 79 m: off course, then back on.
        assertTrue(course.progress(LatLon(45.0015, -122.001), 3).offCourse)
        val p = course.progress(LatLon(45.002, -122.0), 3)
        assertEquals(3, p.lap)
        assertEquals(course.totalM - 222.4, p.remainingM!!, 1.0)
    }

    @Test fun repeatCountsLapsWithoutEnd() {
        val course = loop(0.001)  // about 445 m, shorter than the search window
        repeat(6) { lapOf(course, null, 0.001) }
        val p = course.progress(LatLon(45.0005, -122.0), null)
        assertEquals(7, p.lap)
        assertNull(p.remainingM)
        assertEquals(course.totalM - 55.6, p.lapRemainingM, 1.0)
    }

    @Test fun lastLapEndsAtTheLastLap() {
        val course = loop(0.001)
        repeat(3) { lapOf(course, 2, 0.001) }
        val p = course.progress(LatLon(45.0, -122.0), 2)
        assertEquals(2, p.lap)
        assertEquals(0.0, p.remainingM!!, 1.0)
    }

    @Test fun gpsGapLandsOnTheCurrentLap() {
        val course = line(0.0, 0.01, 0.02, 0.01, 0.0)  // 4.4 km out and back
        for (lat in listOf(0.0, 0.005, 0.01, 0.015, 0.02, 0.015, 0.01, 0.005, 0.0, 0.002)) course.progress(LatLon(45 + lat, -122.0), 2)
        // No fix for 1.5 km of the second lap's way out.
        val p = course.progress(LatLon(45.0155, -122.0), 2)
        assertFalse(p.offCourse)
        assertEquals(2, p.lap)
        assertEquals(course.totalM / 2 + 500.4, p.lapRemainingM, 2.0)
    }

    @Test fun closedWhenTheEndIsBackAtTheStart() {
        assertTrue(loop(0.005).closed)
        assertTrue(line(0.0, 0.005, 0.0).closed)
        assertFalse(line(0.0, 0.005).closed)
    }
}
