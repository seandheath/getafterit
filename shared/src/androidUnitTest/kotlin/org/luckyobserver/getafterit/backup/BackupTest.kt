package org.luckyobserver.getafterit.backup

import org.luckyobserver.getafterit.metrics.PaceFilter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.io.Buffer
import kotlinx.io.IOException
import kotlinx.io.RawSource
import kotlinx.io.Sink
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.files.SystemTemporaryDirectory
import kotlinx.io.readByteArray
import kotlinx.io.writeString
import org.luckyobserver.getafterit.course.Course
import org.luckyobserver.getafterit.course.CourseStore
import org.luckyobserver.getafterit.course.LatLon
import org.luckyobserver.getafterit.deleteRecursively
import org.luckyobserver.getafterit.map.PisteMap
import org.luckyobserver.getafterit.metrics.RunLibrary
import org.luckyobserver.getafterit.metrics.RunRecorder
import org.luckyobserver.getafterit.metrics.Track
import org.luckyobserver.getafterit.metrics.TrackPoint
import org.luckyobserver.getafterit.settings.SettingsStore
import java.security.MessageDigest
import kotlin.random.Random
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** A backup folder in memory: files by path, folders implied by them. */
private class MemoryFolder : BackupFolder {
    val files = sortedMapOf<String, ByteArray>()
    var lost = false
    var onWrite: () -> Unit = {}
    override val name = "Backup"

    override fun list(dir: String): Map<String, Long?> {
        if (lost) throw FolderLostException("permission revoked")
        val prefix = if (dir.isEmpty()) "" else "$dir/"
        return files.filterKeys { it.startsWith(prefix) }.entries.associate { (path, bytes) ->
            val rest = path.removePrefix(prefix)
            if ('/' in rest) rest.substringBefore('/') to null else rest to bytes.size.toLong()
        }
    }

    override fun source(path: String): RawSource = Buffer().apply { write(files[path] ?: throw IOException("no $path")) }

    override fun write(path: String, body: (Sink) -> Unit): String {
        if (lost) throw FolderLostException("permission revoked")
        files[path] = Buffer().also(body).readByteArray()
        onWrite()
        return sha256(path)
    }

    override fun sha256(path: String): String = MessageDigest.getInstance("SHA-256").digest(files.getValue(path)).toHexString()

    override fun delete(path: String) {
        files.keys.removeAll { it == path || it.startsWith("$path/") }
    }
}

class BackupTest {
    private val root = Path(SystemTemporaryDirectory, "backup-${Random.nextLong()}")
    private val folder = MemoryFolder()
    private val platform = object : BackupPlatform {
        val kept = mutableListOf<String>()
        override fun keep(folder: String) { kept += folder }
        override fun release(folder: String) { kept -= folder }
        override fun open(folder: String): BackupFolder = this@BackupTest.folder
        override fun label(folder: String) = folder
    }

    @AfterTest fun deleteDir() = root.deleteRecursively()

    /** A phone's stores in [dir], backing up through [backup]. */
    private inner class Phone(name: String) {
        val dir = Path(root, name).also { SystemFileSystem.createDirectories(it) }
        val settings = SettingsStore(Path(dir, "settings.json")) { backup.saveSettings() }
        val runs = RunLibrary(Path(dir, "runs"), { listOf(100, 120, 140, 160, 180) }, { PaceFilter.STOPPED_MPS }, { backup.saveActivity(it) }, { backup.deleteActivity(it) })
        val courses = CourseStore(dir, { n, p -> backup.saveRoute(n, p) }, { backup.deleteRoute(it) })
        val pistes = PisteMap(Path(dir, TRAIL_MAP), { backup.saveTrailMap(it) }, { backup.deleteTrailMap(it) })
        val backup: Backup = Backup(platform, Path(dir, "backup.json"), dir, settings, runs, courses, pistes) {}

        fun idle() = runBlocking { withTimeout(10_000) { backup.pending.first { it == 0 } } }
    }

    private val route = listOf(LatLon(44.0, -70.0), LatLon(44.01, -70.0))

    private fun record(phone: Phone, file: String) {
        val track = Track("Lunch", "Run", listOf((0..60).map { TrackPoint(1_700_000_000_000L + it * 1000L, 44.0 + it / 40_000.0, -70.0, 3.0, 100.0, null) }))
        SystemFileSystem.createDirectories(phone.runs.dir)
        SystemFileSystem.sink(Path(phone.runs.dir, file)).buffered().use { it.writeString(RunRecorder.toGpx(track)) }
    }

    @Test fun everythingBackedUpIsRestoredOnAnotherPhone() {
        val phone = Phone("a")
        record(phone, "a.gpx")
        phone.courses.save("Loop", Course(route))
        phone.settings.save(phone.settings.get().copy(miles = false))
        phone.backup.setFolder("tree")
        phone.backup.saveAll()
        phone.idle()
        assertEquals(listOf("activities/a.gpx", "routes/Loop.gpx", "settings.json"), folder.files.keys.toList())
        assertEquals(listOf("tree"), platform.kept)

        val other = Phone("b")
        other.backup.restore("tree")
        assertEquals(listOf("a.gpx"), other.runs.all().map { it.file })
        assertEquals(route, other.courses.library().single { it.name == "Loop" }.course.points.map { LatLon(it.lat, it.lon) })
        assertEquals(false, other.settings.get().miles)
    }

    @Test fun theBytesCopiedCountUpToTheTotalThenProgressEnds() {
        val phone = Phone("a")
        record(phone, "a.gpx")
        record(phone, "b.gpx")
        val total = listOf("a.gpx", "b.gpx").sumOf { SystemFileSystem.metadataOrNull(Path(phone.runs.dir, it))!!.size }
        phone.backup.setFolder("tree")
        val seen = mutableListOf<Pair<Long, Long>?>()
        folder.onWrite = { seen += phone.backup.progress.value }
        phone.backup.saveAll()
        phone.idle()
        assertEquals<List<Pair<Long, Long>?>>(listOf(total / 2 to total, total to total, total to total), seen)
        assertNull(phone.backup.progress.value)
    }

    @Test fun withoutAFolderNothingWaitsToBeWritten() {
        val phone = Phone("a")
        phone.settings.save(phone.settings.get().copy(miles = false))
        assertEquals(0, phone.backup.pending.value)
    }

    @Test fun attachmentsAreBackedUpAndRestored() {
        val phone = Phone("a")
        record(phone, "a.gpx")
        phone.backup.setFolder("tree")
        phone.runs.attach("a.gpx", "photo.jpg", Buffer().apply { writeString("jpeg") })
        phone.idle()
        assertEquals("jpeg", folder.files.getValue("activities/a/photo.jpg").decodeToString())
        phone.backup.saveAll()
        phone.idle()

        val other = Phone("b")
        other.backup.restore("tree")
        assertEquals(listOf("photo.jpg"), other.runs.attachments("a.gpx").map { it.name })
        phone.runs.delete("a.gpx")
        phone.idle()
        assertEquals(emptyList(), folder.files.keys.filter { it.startsWith("activities/") })
    }

    @Test fun aFileChangedOutsideTheAppIsArchivedBeforeItsReplaced() {
        val phone = Phone("a")
        phone.backup.setFolder("tree")
        phone.backup.saveSettings()
        phone.backup.saveSettings()
        phone.idle()
        assertEquals(listOf("settings.json"), folder.files.keys.toList(), "a file as the app wrote it is replaced")
        folder.files["settings.json"] = "changed".encodeToByteArray()
        phone.backup.saveSettings()
        phone.idle()
        val archived = folder.files.keys.single { it.startsWith("archive/") }
        assertTrue(archived.endsWith("/settings.json"))
        assertEquals("changed", folder.files.getValue(archived).decodeToString())
    }

    @Test fun aDeletedActivityIsArchived() {
        val phone = Phone("a")
        record(phone, "a.gpx")
        phone.backup.setFolder("tree")
        phone.backup.saveActivity("a.gpx")
        phone.idle()
        phone.runs.delete("a.gpx")
        phone.idle()
        val archived = folder.files.keys.single()
        assertTrue(archived.startsWith("archive/") && archived.endsWith("/activities/a.gpx"), archived)
    }

    @Test fun aLostFolderIsReportedUntilAWriteWorks() {
        val phone = Phone("a")
        phone.backup.setFolder("tree")
        folder.lost = true
        phone.backup.saveSettings()
        phone.idle()
        assertEquals("Can't reach the backup folder any more; pick it again. (permission revoked)", phone.backup.state.value.error)
        assertEquals(phone.backup.state.value, Phone("a").backup.state.value, "the state survives a restart")
        folder.lost = false
        phone.backup.saveSettings()
        phone.idle()
        assertNull(phone.backup.state.value.error)
    }
}
