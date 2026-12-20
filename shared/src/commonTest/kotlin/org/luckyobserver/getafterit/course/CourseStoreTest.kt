package org.luckyobserver.getafterit.course

import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.files.SystemTemporaryDirectory
import kotlin.random.Random
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class CourseStoreTest {
    private val dir = Path(SystemTemporaryDirectory, "courses-${Random.nextLong()}").also { SystemFileSystem.createDirectories(it) }
    private val events = mutableListOf<String>()
    private fun store() = CourseStore(dir, { name, _ -> events += "saved $name" }, { events += "deleted $it" })

    @AfterTest fun deleteDir() {
        fun remove(p: Path) {
            if (SystemFileSystem.metadataOrNull(p)?.isDirectory == true) SystemFileSystem.list(p).forEach(::remove)
            SystemFileSystem.delete(p)
        }
        remove(dir)
    }

    private val gpx = """<gpx><trk><trkseg><trkpt lat="45.0" lon="-122.0"/><trkpt lat="45.01" lon="-122.0"/></trkseg></trk></gpx>"""

    @Test fun aLoadedRouteIsTheCourseAfterARestart() {
        store().load("Hill loop", gpx)
        val course = store().get()!!
        assertEquals("Hill loop", course.name)
        assertEquals(listOf(LatLon(45.0, -122.0), LatLon(45.01, -122.0)), course.course.points)
        assertEquals(listOf("saved Hill loop"), events)
    }

    @Test fun renamingTheCourseKeepsItLoaded() {
        val s = store()
        s.load("Hill loop", gpx)
        s.rename("Hill loop", "River / hill")
        assertEquals("River / hill", s.get()!!.name)
        assertEquals(listOf("River / hill"), s.library().map { it.name })
        assertEquals(listOf("saved Hill loop", "deleted Hill loop", "saved River / hill"), events)
    }

    @Test fun deletingTheCourseUnloadsIt() {
        val s = store()
        s.load("Hill loop", gpx)
        s.save("Other", Course(listOf(LatLon(1.0, 1.0), LatLon(2.0, 2.0))))
        s.delete("Hill loop")
        assertNull(store().get())
        assertEquals(listOf("Other"), s.library().map { it.name })
    }

    @Test fun newlinesInRouteNamesAreSanitizedAndRestoreDoesNotTriggerBackup() {
        val s = store()
        s.load("Hill\nloop", gpx)
        assertEquals("Hill loop", store().get()!!.name)
        events.clear()
        s.rename("Hill loop", "Hill loop")
        assertEquals(emptyList(), events)
        s.restore("Backed up", Course(listOf(LatLon(1.0, 1.0), LatLon(2.0, 2.0))))
        assertEquals(emptyList(), events)
        assertEquals(setOf("Hill loop", "Backed up"), store().library().map { it.name }.toSet())
    }
}
