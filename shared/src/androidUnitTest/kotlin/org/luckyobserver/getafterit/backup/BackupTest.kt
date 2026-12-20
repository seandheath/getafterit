package org.luckyobserver.getafterit.backup

import org.luckyobserver.getafterit.metrics.STANDARD_EFFORTS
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
import kotlinx.io.readString
import kotlinx.io.writeString
import org.luckyobserver.getafterit.course.Course
import org.luckyobserver.getafterit.course.CourseStore
import org.luckyobserver.getafterit.course.LatLon
import org.luckyobserver.getafterit.deleteRecursively
import org.luckyobserver.getafterit.walkFiles
import org.luckyobserver.getafterit.map.PisteMap
import org.luckyobserver.getafterit.metrics.RunLibrary
import org.luckyobserver.getafterit.metrics.RunRecorder
import org.luckyobserver.getafterit.metrics.Track
import org.luckyobserver.getafterit.metrics.TrackPoint
import org.luckyobserver.getafterit.settings.SettingsStore
import java.security.MessageDigest
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.random.Random
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** A backup folder in memory: files by path, folders implied by them. */
private class MemoryFolder : BackupFolder {
    override var skipped = 0
    override val id = "any"
    val files = sortedMapOf<String, ByteArray>()
    var lost = false
    var onWrite: (String) -> Unit = {}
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
        onWrite(path)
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
        // One folder in memory, seen under whichever name it's opened by.
        override fun open(folder: String): BackupFolder = object : BackupFolder by this@BackupTest.folder { override val id = folder }
        override fun label(folder: String) = folder
    }

    @AfterTest fun deleteDir() = root.deleteRecursively()

    /** A phone's stores in [dir], backing up through [backup]. */
    private inner class Phone(name: String) {
        val dir = Path(root, name).also { SystemFileSystem.createDirectories(it) }
        val settings = SettingsStore(Path(dir, "settings.json")) { backup.saveSettings() }
        val runs = RunLibrary(Path(dir, "runs"), { listOf(100, 120, 140, 160, 180) }, { PaceFilter.STOPPED_MPS }, { STANDARD_EFFORTS }, { backup.saveActivity(it) }, { backup.deleteActivity(it) })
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

    @Test fun aFileAlreadyBackedUpAsItIsIsNotWrittenAgain() {
        val phone = Phone("a")
        record(phone, "a.gpx")
        phone.settings.save(phone.settings.get().copy(protectBackup = true))
        phone.backup.setFolder("tree")
        phone.backup.saveAll()
        phone.idle()
        record(phone, "b.gpx")
        val written = mutableListOf<String>()
        folder.onWrite = { written += it }
        phone.backup.saveAll()
        phone.idle()
        assertEquals(listOf("activities/b.gpx"), written.filter { it.startsWith("activities/") })
        assertFalse(folder.files.keys.any { it.startsWith("archive/") })
    }

    @Test fun theOfflineMapGoesUpAsOneTarOnlyWhenItChangesAndIsRestored() {
        val phone = Phone("a")
        val offline = Path(phone.dir, OFFLINE_MAPS)
        fun put(name: String, text: String) = Path(offline, name).let { file ->
            SystemFileSystem.createDirectories(file.parent!!)
            SystemFileSystem.sink(file).buffered().use { it.writeString(text) }
        }
        put("map.map", "the map")
        put("theme/ele-res/icon.svg", "<svg/>")
        put("theme/Elevate.xml", "x".repeat(700))
        // As earlier backups left it: the offline map's files one by one.
        folder.files["maps/offline/map.map"] = "old".encodeToByteArray()
        phone.settings.save(phone.settings.get().copy(backupMaps = true))
        phone.backup.setFolder("tree")
        val written = mutableListOf<String>()
        folder.onWrite = { written += it }
        phone.backup.saveAll()
        phone.idle()
        assertEquals(listOf("maps/offline.tar"), written.filter { it.startsWith("maps/") })
        assertFalse(folder.files.keys.any { it.startsWith("maps/offline/") })

        written.clear()
        phone.backup.saveOfflineMap()
        phone.idle()
        assertEquals(emptyList(), written)
        put("theme/Elevate.xml", "y")
        phone.backup.saveOfflineMap()
        phone.idle()
        assertEquals(listOf("maps/offline.tar"), written)

        val other = Phone("b")
        other.backup.restore("tree")
        val back = Path(other.dir, OFFLINE_MAPS)
        assertEquals(
            mapOf("map.map" to "the map", "theme/ele-res/icon.svg" to "<svg/>", "theme/Elevate.xml" to "y"),
            back.walkFiles().associate { it.toString().removePrefix("$back/") to SystemFileSystem.source(it).buffered().use { s -> s.readString() } },
        )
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

    @Test fun namelessEntriesAreLeftOutAndReportedWhileTheRestIsBackedUpAndRestored() {
        val phone = Phone("a")
        record(phone, "a.gpx")
        phone.backup.setFolder("tree")
        folder.skipped = 1
        phone.backup.saveAll()
        phone.idle()
        assertEquals(listOf("activities/a.gpx", "settings.json"), folder.files.keys.toList())
        val leftOut = "Backed up, except: left out 1 file that the backup folder's provider listed without a name."
        assertEquals(leftOut, phone.backup.state.value.error)

        val other = Phone("b")
        assertEquals("left out 1 file that the backup folder's provider listed without a name", other.backup.restore("tree"))
        assertEquals(listOf("a.gpx"), other.runs.all().map { it.file })
    }

    @Test fun filesLeftOutStayReportedUntilAFullBackupHasNoneOrItsDismissed() {
        val phone = Phone("a")
        phone.backup.setFolder("tree")
        folder.skipped = 1
        phone.backup.saveAll()
        phone.idle()
        folder.skipped = 0
        phone.backup.saveSettings()
        phone.idle()
        assertNotNull(phone.backup.state.value.error, "a write that didn't list the folder keeps it")
        phone.backup.saveAll()
        phone.idle()
        assertNull(phone.backup.state.value.error)

        folder.skipped = 1
        phone.backup.saveAll()
        phone.idle()
        phone.backup.dismissLeftOut()
        assertNull(phone.backup.state.value.error)
    }

    @Test fun switchingFolderMidWriteDoesNotPolluteTheNewFolderState() {
        val phone = Phone("a")
        phone.backup.setFolder("old")
        val entered = CountDownLatch(1)
        val finish = CountDownLatch(1)
        folder.onWrite = {
            entered.countDown()
            finish.await(5, TimeUnit.SECONDS)
        }
        phone.backup.saveSettings()
        assertTrue(entered.await(5, TimeUnit.SECONDS))
        phone.backup.setFolder("new")
        finish.countDown()
        phone.idle()
        assertEquals("new", phone.backup.state.value.folder)
        assertEquals(emptyMap(), phone.backup.state.value.written)
        assertNull(phone.backup.state.value.error)
    }

    @Test fun saveAllSkipsInProgressPartAttachmentsAndRestoreDoesNotReuploadRoutes() {
        val phone = Phone("a")
        record(phone, "a.gpx")
        val attDir = Path(phone.runs.dir, "a").also { SystemFileSystem.createDirectories(it) }
        SystemFileSystem.sink(Path(attDir, "photo.jpg.part")).buffered().use { it.writeString("partial") }
        phone.courses.save("Loop", Course(route))
        phone.backup.setFolder("tree")
        phone.backup.saveAll()
        phone.idle()
        assertTrue(folder.files.keys.none { it.endsWith(".part") })

        val other = Phone("b")
        other.backup.setFolder("tree")
        var writes = 0
        folder.onWrite = { writes++ }
        other.backup.restore("tree")
        other.idle()
        assertEquals(0, writes)
    }

    @Test fun failedOfflineMapRestoreKeepsExistingLocalMap() {
        val phone = Phone("a")
        val localDir = Path(phone.dir, OFFLINE_MAPS).also { SystemFileSystem.createDirectories(it) }
        SystemFileSystem.sink(Path(localDir, "map.map")).buffered().use { it.writeString("good-local") }
        folder.files["settings.json"] = phone.settings.json().encodeToByteArray()
        folder.files["maps/offline.tar"] = "replacement".encodeToByteArray()
        val broken = object : BackupFolder by platform.open("tree") {
            override fun source(path: String): RawSource {
                if (path == "maps/offline.tar") throw IOException("corrupt")
                return folder.source(path)
            }
        }
        val failingBackup = Backup(
            object : BackupPlatform by platform { override fun open(folder: String) = broken },
            Path(phone.dir, "backup2.json"), phone.dir, phone.settings, phone.runs, phone.courses, phone.pistes,
        ) {}
        assertFailsWith<IOException> { failingBackup.restore("tree") }
        assertEquals("good-local", SystemFileSystem.source(Path(localDir, "map.map")).buffered().use { it.readByteArray() }.decodeToString())
    }

    @Test fun keepRunningTracksOnlyBulkAndMapBackups() {
        val phone = Phone("a")
        phone.backup.setFolder("tree")
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        folder.onWrite = {
            entered.countDown()
            assertTrue(release.await(5, TimeUnit.SECONDS))
        }
        phone.backup.saveSettings()
        assertTrue(entered.await(5, TimeUnit.SECONDS))
        assertFalse(phone.backup.keepRunning.value)
        release.countDown()
        phone.idle()

        val bulkEntered = CountDownLatch(1)
        val bulkRelease = CountDownLatch(1)
        folder.onWrite = {
            bulkEntered.countDown()
            assertTrue(bulkRelease.await(5, TimeUnit.SECONDS))
        }
        phone.backup.saveAll()
        assertTrue(bulkEntered.await(5, TimeUnit.SECONDS))
        assertTrue(phone.backup.keepRunning.value)
        bulkRelease.countDown()
        phone.idle()
        assertFalse(phone.backup.keepRunning.value)
    }

    @Test fun unverifiedExistingFileSkipsSha256AndSizeWalksArchiveOnce() {
        val phone = Phone("a")
        folder.files["settings.json"] = "foreign".encodeToByteArray()
        folder.files["archive/2026-01-01/old.gpx"] = "12345".encodeToByteArray()
        var shaCalls = 0
        val listCalls = mutableListOf<String>()
        val spy = object : BackupFolder by platform.open("tree") {
            override fun sha256(path: String): String {
                shaCalls++
                return folder.sha256(path)
            }
            override fun list(dir: String): Map<String, Long?> {
                listCalls += dir
                return folder.list(dir)
            }
        }
        val b = Backup(
            object : BackupPlatform by platform { override fun open(folder: String) = spy },
            Path(phone.dir, "backup-spy.json"), phone.dir, phone.settings, phone.runs, phone.courses, phone.pistes,
        ) {}
        b.setFolder("tree")
        b.saveSettings()
        runBlocking { withTimeout(5000) { b.pending.first { it == 0 } } }
        assertEquals(0, shaCalls, "written[path] is null so sha256 should not be fetched")
        assertTrue(folder.files.keys.any { it.startsWith("archive/") && it.endsWith("/settings.json") })

        listCalls.clear()
        val (total, archived) = b.size("tree")
        assertTrue(total >= archived && archived >= 5L)
        assertEquals(1, listCalls.count { it == "archive" })
    }
}
