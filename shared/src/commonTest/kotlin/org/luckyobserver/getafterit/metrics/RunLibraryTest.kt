package org.luckyobserver.getafterit.metrics

import kotlinx.io.Buffer
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.files.SystemTemporaryDirectory
import kotlinx.io.writeString
import kotlin.random.Random
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class RunLibraryTest {
    private val dir = Path(SystemTemporaryDirectory, "runs-${Random.nextLong()}").also { SystemFileSystem.createDirectories(it) }
    private val saved = mutableListOf<String>()
    private val deleted = mutableListOf<String>()
    private var zones = listOf(100, 120, 140, 160, 180)
    private val library = RunLibrary(dir, { zones }, { PaceFilter.STOPPED_MPS }, { saved += it }, { deleted += it })

    @AfterTest fun deleteDir() {
        SystemFileSystem.list(dir).forEach { SystemFileSystem.delete(it) }
        SystemFileSystem.delete(dir)
    }

    private fun write(name: String, text: String) = SystemFileSystem.sink(Path(dir, name)).buffered().use { it.writeString(text) }

    private fun track(startMs: Long) =
        Track("Lunch", "Run", listOf((0..60).map { TrackPoint(startMs + it * 1000L, 44.0 + it * 3 / 111_195.0, -70.0, 3.0, 100.0, null) }))

    @Test fun attachmentsStayWithTheActivityThroughARenameAndGoWithIt() {
        write("a.gpx", RunRecorder.toGpx(track(1_700_000_000_000L)))
        fun bytes(text: String) = Buffer().apply { writeString(text) }
        library.attach("a.gpx", "photo.jpg", bytes("one"))
        library.attach("a.gpx", "photo.jpg", bytes("two"))
        assertEquals(listOf("photo (2).jpg", "photo.jpg"), library.attachments("a.gpx").map { it.name })
        assertEquals(listOf("a/photo.jpg", "a/photo (2).jpg"), saved)
        library.rename("a.gpx", "Renamed")
        assertEquals(2, library.attachments("a.gpx").size)
        assertEquals(listOf("a.gpx"), library.all().map { it.file })
        library.setCover("a.gpx", "photo.jpg")
        assertEquals("photo.jpg", library.cover("a.gpx")?.name)
        library.detach("a.gpx", "photo.jpg")
        assertNull(library.cover("a.gpx"))
        assertEquals(listOf("photo (2).jpg"), library.attachments("a.gpx").map { it.name })
        library.delete("a.gpx")
        assertEquals(setOf("a/photo.jpg", "a.gpx", "a/.cover", "a/photo (2).jpg"), deleted.toSet())
        assertEquals(emptyList(), library.attachments("a.gpx"))
    }

    @Test fun anEffortRatingIsSavedInTheGpxAndTheIndex() {
        write("a.gpx", RunRecorder.toGpx(track(1_700_000_000_000L)))
        library.all()
        library.setRpe("a.gpx", 7)
        assertEquals(7, library.all().single().rpe)
        assertEquals(7, library.track("a.gpx").rpe)
        library.setRpe("a.gpx", null)
        assertNull(library.track("a.gpx").rpe)
    }

    @Test fun anEnteredDistanceAndNotesReachTheGpxAndTheIndex() {
        write("a.gpx", RunRecorder.toGpx(track(1_700_000_000_000L)))
        library.all()
        library.setDistance("a.gpx", 5000.0)
        library.setNotes("a.gpx", "Treadmill, 1% incline")
        assertEquals(5000.0, library.all().single().distM)
        assertEquals("Treadmill, 1% incline", library.all().single().notes)
        assertEquals(5000.0, library.track("a.gpx").distanceM)
        // Read again from the file, as after an index rebuild.
        assertEquals(5000.0, summarize("a.gpx", library.track("a.gpx"), listOf(100, 120, 140, 160, 180), PaceFilter.STOPPED_MPS).distM)
        // Taken away, the distance is the track's own again.
        library.setDistance("a.gpx", null)
        assertNull(library.track("a.gpx").distanceM)
        assertEquals(180.0, library.all().single().distM, 1.0)
    }

    @Test fun newZonesMakeTheSummariesAgain() {
        val hr = Track("Lunch", "Run", listOf((0..60).map { TrackPoint(1_700_000_000_000L + it * 1000L, 44.0 + it * 3 / 111_195.0, -70.0, 3.0, 100.0, 130) }))
        write("a.gpx", RunRecorder.toGpx(hr))
        assertEquals(listOf(0L, 60_000L, 0L, 0L, 0L), library.all().single().zoneMs)
        zones = listOf(100, 110, 125, 150, 170)
        val again = library.all().single()
        assertEquals(zones, again.zoneStarts)
        assertEquals(listOf(0L, 0L, 60_000L, 0L, 0L), again.zoneMs)
    }

    @Test fun theIndexAsTheAppHasWrittenItIsRead() {
        write("a.gpx", RunRecorder.toGpx(track(1_700_000_000_000L)))
        // As org.json wrote it: whole doubles without ".0", and no key for a null.
        write("index.json", """{"version":14,"runs":[{"file":"a.gpx","title":"From the index","activity":"Run","startMs":1700000000000,
            "elapsedMs":60000,"movingMs":60000,"distM":180,"gainM":0,"lossM":0,"maxEleM":100,"skiRuns":0,"downhillM":0,
            "descentM":0,"topSpeedMps":3,"downhillMs":0,"liftMs":0,"maxSpeedMps":3,"lifts":0,"longestRunM":0,"tallestRunM":0,"bestDistances":{},"bestClimbs":{},"zoneMs":[0,0,0,0,0],"zoneStarts":[100,120,140,160,180],"stoppedMps":0.5,"hrByPace":{},"farthestM":{},"notes":""}]}""")
        val run = library.all().single()
        assertEquals("From the index", run.title)
        assertEquals(180.0, run.distM)
        assertNull(run.avgHr)
    }

    @Test fun importedActivitiesAreSavedOnceAndBackedUp() {
        val gpx = RunRecorder.toGpx(track(1_700_000_000_000L))
        val first = library.import("lunch.gpx", gpx)
        val again = library.import("lunch.gpx", gpx)
        assertEquals(listOf(1, 0), listOf(first.added, again.added))
        assertEquals(1, again.skipped)
        val run = library.all().single()
        assertEquals(listOf(run.file), saved)
        assertEquals("Lunch", run.title)
    }

    @Test fun renameAndRetypeReachTheFileAndTheIndex() {
        library.import("lunch.gpx", RunRecorder.toGpx(track(1_700_000_000_000L)))
        val file = library.all().single().file
        library.rename(file, "Hills & more")
        library.setActivity(file, "Hike")
        val run = library.all().single()
        assertEquals("Hills & more" to "Hike", run.title to run.activity)
        val inFile = library.track(file)
        assertEquals("Hills & more" to "Hike", inFile.name to inFile.activity)
    }

    @Test fun notesAreKeptInTheFileAndSurviveARetype() {
        library.import("lunch.gpx", RunRecorder.toGpx(track(1_700_000_000_000L)))
        val file = library.all().single().file
        saved.clear()
        library.setNotes(file, "Windy <cold> & wet\nsecond line")
        library.setActivity(file, "Hike")
        val inFile = library.track(file)
        assertEquals("Windy <cold> & wet\nsecond line" to "Hike", inFile.notes to inFile.activity)
        assertEquals(listOf(file, file), saved)
    }

    @Test fun deletedActivitiesLeaveTheIndexAndTheBackup() {
        library.import("lunch.gpx", RunRecorder.toGpx(track(1_700_000_000_000L)))
        val file = library.all().single().file
        library.delete(file)
        assertEquals(emptyList(), library.all())
        assertEquals(listOf(file), deleted)
    }

    @Test fun restoreKeepsAnActivityAlreadyHere() {
        library.restore("a.gpx", RunRecorder.toGpx(track(1_700_000_000_000L)).encodeToByteArray())
        library.restore("a.gpx", RunRecorder.toGpx(track(1_800_000_000_000L)).encodeToByteArray())
        assertEquals(1_700_000_000_000L, library.all().single().startMs)
        assertEquals(emptyList(), saved)
    }
}
