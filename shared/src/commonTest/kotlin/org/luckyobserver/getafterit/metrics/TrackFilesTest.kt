package org.luckyobserver.getafterit.metrics

import nl.adaptivity.xmlutil.XmlException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TrackFilesTest {

    private fun read(name: String, xml: String): List<Track> =
        mutableListOf<Track>().also { tracks -> readTracks(name, xml) { tracks += it } }

    // Shaped like OpenTracks' KML 2.3 export: a marker first, then the track with two segments.
    private val kml = """
        <?xml version="1.0" encoding="UTF-8"?>
        <kml xmlns="http://www.opengis.net/kml/2.3" xmlns:opentracks="http://opentracksapp.com/xmlschemas/v1">
        <Document>
        <Placemark><name>Marker</name><styleUrl>#waypoint</styleUrl><Point><coordinates>-70.0,44.0</coordinates></Point></Placemark>
        <Placemark>
          <name>Morning trail</name>
          <opentracks:trackid>3f2a</opentracks:trackid>
          <ExtendedData><Data name="type"><value>Trail run</value></Data><Data name="activityType"><value>trail_running</value></Data></ExtendedData>
          <MultiTrack>
            <Track>
              <when>2024-05-01T07:00:00.000-04:00</when>
              <when>2024-05-01T07:00:01.000-04:00</when>
              <when>2024-05-01T07:00:02.000-04:00</when>
              <coord/>
              <coord>-70.0 44.0 100.5</coord>
              <coord>-70.0 44.0001 102.0</coord>
              <ExtendedData><SchemaData schemaUrl="#schema">
                <SimpleArrayData name="speed"><value/><value>0.2</value><value>3.1</value></SimpleArrayData>
                <SimpleArrayData name="heartrate"><value>120.0</value><value>130.0</value><value/></SimpleArrayData>
                <SimpleArrayData name="elevation_gain"><value/><value>0.5</value><value>1.5</value></SimpleArrayData>
                <SimpleArrayData name="elevation_loss"><value/><value/><value>0.2</value></SimpleArrayData>
              </SchemaData></ExtendedData>
            </Track>
            <Track>
              <when>2024-05-01T07:10:00.000-04:00</when>
              <coord>-70.0 44.0002 103.0</coord>
            </Track>
          </MultiTrack>
        </Placemark>
        </Document></kml>
    """.trimIndent()

    @Test fun readsOpenTracksKml() {
        val t = read("backup.kml", kml).single()
        assertEquals("Morning trail", t.name)
        assertEquals("trail_running", t.activity)
        assertEquals(2, t.segments.size)
        val (stopped, moving) = t.segments[0]
        assertEquals(1714561201000L, stopped.timeMs)
        assertEquals(44.0, stopped.lat!!, 0.0)
        assertEquals(-70.0, stopped.lon!!, 0.0)
        assertEquals(100.5, stopped.eleM!!, 0.0)
        assertEquals(130, stopped.hr)
        assertNull(stopped.speedMps, "0.2 m/s is stopped")
        assertEquals(3.1, moving.speedMps!!, 0.0)
    }

    @Test fun ourGpxReadsBackWithTheSameTotals() {
        val segments = listOf(
            (0..60).map { TrackPoint(it * 1000L, 44.0 + it * 3 / 111_195.0, -70.0, 3.0, 100.0 + it / 2.0, 140) },
            (0..10).map { TrackPoint(100_000L + it * 1000L, 44.1, -70.0, null, 130.0, null) },
        )
        val track = Track("Lunch & hills", "running", segments)
        val back = read("run.gpx", RunRecorder.toGpx(track)).single()
        assertEquals("Lunch & hills", back.name)
        val before = summarize("a.gpx", track, listOf(100, 120, 140, 160, 180), PaceFilter.STOPPED_MPS, STANDARD_EFFORTS)
        val after = summarize("a.gpx", back, listOf(100, 120, 140, 160, 180), PaceFilter.STOPPED_MPS, STANDARD_EFFORTS)
        assertEquals(before.distM, after.distM, 0.5)
        assertEquals(before.movingMs, after.movingMs)
        assertEquals(before.gainM, after.gainM, 0.2)
        assertEquals(140, after.maxHr)
        assertEquals(2, back.segments.size)
    }

    @Test fun ourGpxKeepsSlowAndStandingMovementItRecordedAsMoving() {
        // A hike's 0.3 m/s line and auto-pause off: below a run's 0.5 m/s, and even 0, still moving.
        val points = listOf(0.3, 0.0, 0.0).mapIndexed { i, v -> TrackPoint(i * 1000L, 44.0, -70.0, v, null, null) } +
            TrackPoint(3000L, 44.0, -70.0, null, null, null)
        val back = read("run.gpx", RunRecorder.toGpx(Track("x", "Hike", listOf(points)))).single().segments.single()
        assertEquals(listOf(true, true, true, false), back.map { it.speedMps != null })
    }

    @Test fun bookmarksAndTheirNotesReadBackFromOurGpx() {
        val points = (0..100).map { TrackPoint(1_700_000_000_000L + it * 1000L, 44.0 + it * 3 / 111_195.0, -70.0, 3.0, 100.0, null) }
        val marks = listOf(Bookmark(1_700_000_020_000L, "Trail <junction> & bridge"), Bookmark(1_700_000_050_000L, ""))
        val back = read("run.gpx", RunRecorder.toGpx(Track("x", "Run", listOf(points), bookmarks = marks))).single()
        assertEquals(marks, back.bookmarks)
        assertEquals(emptyList<Long>(), back.laps)
    }

    @Test fun lapTimesReadBackFromOurGpx() {
        val points = (0..100).map { TrackPoint(1_700_000_000_000L + it * 1000L, 44.0 + it * 3 / 111_195.0, -70.0, 3.0, 100.0, null) }
        val laps = listOf(1_700_000_030_000L, 1_700_000_070_000L)
        val back = read("run.gpx", RunRecorder.toGpx(Track("x", "running", listOf(points), laps))).single()
        assertEquals(laps, back.laps)
    }

    @Test fun workoutPointsWithoutPositionReadBackWithTheirHeartRate() {
        val points = (0..10).map { TrackPoint(1_700_000_000_000L + it * 5000L, null, null, null, null, 120 + it) }
        val back = read("w.gpx", RunRecorder.toGpx(Track("x", "Workout", listOf(points), bookmarks = listOf(Bookmark(1_700_000_010_000L, ""))))).single()
        assertEquals(points, back.segments.single())
        assertEquals(1, back.bookmarks.size)
    }

    @Test fun gpxWithoutSpeedGetsItFromPositions() {
        val gpx = """
            <gpx version="1.1" xmlns="http://www.topografix.com/GPX/1/1"><trk><name>x</name><trkseg>
            <trkpt lat="44.0" lon="-70.0"><time>2024-05-01T11:00:00Z</time></trkpt>
            <trkpt lat="44.00003" lon="-70.0"><time>2024-05-01T11:00:01Z</time></trkpt>
            <trkpt lat="44.00003" lon="-70.0"><time>2024-05-01T11:00:02Z</time></trkpt>
            </trkseg></trk></gpx>
        """.trimIndent()
        val points = read("x.gpx", gpx).single().segments.single()
        assertEquals(3.3, points[1].speedMps!!, 0.1)
        assertNull(points[2].speedMps)
    }

    @Test fun summaryWorksClimbOutFromElevationsNotTheFilesGainArrays() {
        val s = summarize("a.gpx", read("backup.kml", kml).single(), listOf(100, 120, 140, 160, 180), PaceFilter.STOPPED_MPS, STANDARD_EFFORTS)
        // Elevations 100.5, 102, 103 stay inside the 3 m dead band; the file's own arrays claim 2 m.
        assertEquals(0.0, s.gainM, 0.0)
        assertEquals(130, s.avgHr, "the 120 reading had no position")
        assertEquals(103.0, s.maxEleM!!, 0.0)
        assertEquals("Morning trail", s.title)
    }

    @Test fun aFileThatIsNotXmlFailsAsAnXmlError() {
        assertFailsWith<XmlException> { read("x.gpx", "<gpx><trk><name>x</trk></gpx>") }
    }

    @Test fun thirdPartyExtensionTagsDoNotConflictWithGaiExtensions() {
        val gpx = """
            <gpx version="1.1" xmlns="http://www.topografix.com/GPX/1/1" xmlns:gpxdata="http://www.cluetrust.com/XML/GPXDATA/1/0">
              <trk><name>Third party</name>
                <extensions><gpxdata:distance>0</gpxdata:distance><gpxdata:rpe>99</gpxdata:rpe></extensions>
                <trkseg>
                  <trkpt lat="44.0" lon="-70.0"><time>2024-05-01T11:00:00Z</time>
                    <extensions><gpxdata:hr>0</gpxdata:hr><gpxdata:accuracy>bad</gpxdata:accuracy></extensions>
                  </trkpt>
                </trkseg>
              </trk>
            </gpx>
        """.trimIndent()
        val track = read("third.gpx", gpx).single()
        assertNull(track.distanceM)
        assertNull(track.rpe)
        assertNull(track.segments.single().single().hr)
    }

    @Test fun multiTrackGpxScopesWaypointsPerTrackAndRejectsNonFiniteLat() {
        val gpx = """
            <gpx version="1.1" xmlns="http://www.topografix.com/GPX/1/1">
              <wpt lat="44.0" lon="-70.0"><time>2024-05-01T07:01:00Z</time><name>Lap 2</name></wpt>
              <wpt lat="44.0" lon="-70.0"><time>2024-05-01T09:01:00Z</time><name>Bookmark</name><desc>second</desc></wpt>
              <trk><name>First</name><trkseg>
                <trkpt lat="44.0" lon="-70.0"><time>2024-05-01T07:00:00Z</time></trkpt>
                <trkpt lat="44.001" lon="-70.0"><time>2024-05-01T07:05:00Z</time></trkpt>
              </trkseg></trk>
              <trk><name>Second</name><trkseg>
                <trkpt lat="44.0" lon="-70.0"><time>2024-05-01T09:00:00Z</time></trkpt>
                <trkpt lat="44.001" lon="-70.0"><time>2024-05-01T09:05:00Z</time></trkpt>
              </trkseg></trk>
            </gpx>
        """.trimIndent()
        val tracks = read("multi.gpx", gpx)
        assertEquals(2, tracks.size)
        assertEquals(1, tracks[0].laps.size)
        assertEquals(0, tracks[0].bookmarks.size)
        assertEquals(0, tracks[1].laps.size)
        assertEquals(listOf("second"), tracks[1].bookmarks.map { it.note })

        val bad = """<gpx><trk><trkseg><trkpt lat="NaN" lon="-70.0"><time>2024-05-01T07:00:00Z</time></trkpt></trkseg></trk></gpx>"""
        assertFailsWith<IllegalArgumentException> { read("bad.gpx", bad) }
    }

    @Test fun kmlExportToGpxPreservesStandardElevationAndSpeed() {
        val track = read("backup.kml", kml).single()
        val exported = RunRecorder.toGpx(track)
        assertTrue("<ele>100.5</ele>" in exported, exported)
        assertTrue("<gpxtpx:speed>3.1</gpxtpx:speed>" in exported, exported)
    }
}
