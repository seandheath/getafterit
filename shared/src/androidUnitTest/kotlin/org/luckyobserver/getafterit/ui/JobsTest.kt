package org.luckyobserver.getafterit.ui

import org.luckyobserver.getafterit.metrics.STANDARD_EFFORTS
import org.luckyobserver.getafterit.metrics.PaceFilter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.files.SystemTemporaryDirectory
import org.luckyobserver.getafterit.backup.Backup
import org.luckyobserver.getafterit.backup.BackupFolder
import org.luckyobserver.getafterit.backup.BackupPlatform
import org.luckyobserver.getafterit.course.CourseStore
import org.luckyobserver.getafterit.deleteRecursively
import org.luckyobserver.getafterit.exists
import org.luckyobserver.getafterit.map.PisteMap
import org.luckyobserver.getafterit.metrics.RunLibrary
import org.luckyobserver.getafterit.metrics.RunRecorder
import org.luckyobserver.getafterit.metrics.Track
import org.luckyobserver.getafterit.metrics.TrackPoint
import org.luckyobserver.getafterit.settings.SettingsStore
import org.luckyobserver.getafterit.writeText
import kotlin.random.Random
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class JobsTest {
    private val dir = Path(SystemTemporaryDirectory, "jobs-${Random.nextLong()}").also { SystemFileSystem.createDirectories(it) }
    private val marker = Path(dir, "job")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    private val kept = mutableListOf<Boolean>()
    private var savedMs = 0L  // when each OpenSkiMap file was downloaded
    private val imported = mutableListOf<String>()
    private val platform = object : JobPlatform {
        override fun openSkiMapBuiltMs() = 0L
        override fun openSkiMapSavedMs(file: String) = savedMs
        override fun openSkiMapKeptBytes() = error("not used")
        override fun downloadOpenSkiMap(file: String, onBytes: (Long) -> Unit, active: () -> Boolean) = error("not used")
        override fun importOpenSkiMap(file: String, name: String) {
            imported += name
        }
        override fun skiAreas() = error("not used")
        override fun keepRunning(busy: Boolean) {
            kept += busy
        }
    }
    private val runs = RunLibrary(Path(dir, "runs"), { listOf(100, 120, 140, 160, 180) }, { PaceFilter.STOPPED_MPS }, { STANDARD_EFFORTS }, {}, {})
    private val pistes = PisteMap(Path(dir, "pistes"), {}, {})

    // No folder is picked, so the backup writes nothing.
    private val backup = Backup(
        object : BackupPlatform {
            override fun keep(folder: String) = Unit
            override fun release(folder: String) = Unit
            override fun open(folder: String): BackupFolder = error("no folder")
            override fun label(folder: String) = folder
        },
        Path(dir, "backup.json"), dir, SettingsStore(Path(dir, "settings.json")) {}, runs, CourseStore(dir, { _, _ -> }, {}), pistes,
    ) {}

    private fun jobs() = Jobs(scope, platform, pistes, runs, backup, marker) {}

    @AfterTest fun cleanUp() {
        scope.cancel()
        dir.deleteRecursively()
    }

    @Test fun aJobCutShortWithTheAppIsReportedOnTheNextStart() {
        marker.writeText("trail map")
        assertEquals("The trail map import was cut short. Import it again.", jobs().offlineStatus)
        assertFalse(marker.exists())
        marker.writeText("download")
        assertEquals("The download was cut short. Download again.", jobs().trailDownloadResult)
    }

    @Test fun aTrailMapOlderThanItsDownloadIsDrawnAgain() = runBlocking {
        for (name in listOf("OpenSkiMap runs", "OpenSkiMap lifts")) Path(dir, "pistes", "$name.txt").apply {
            SystemFileSystem.createDirectories(parent!!)
            writeText("$name\n44.0,-71.0,45.0,-70.0\n\n")
        }
        val jobs = jobs()
        // Downloaded before the trail maps were drawn: they're up to date.
        savedMs = 0
        jobs.downloadTrailMaps()
        withTimeout(10_000) { while (jobs.downloadingTrails) delay(10) }
        assertEquals("The trail maps are OpenSkiMap's latest.", jobs.trailDownloadResult)
        assertEquals(emptyList(), imported)
        // Downloaded after them: drawing them from it was cut off.
        savedMs = System.currentTimeMillis() + 60_000
        jobs.downloadTrailMaps()
        withTimeout(10_000) { while (jobs.downloadingTrails) delay(10) }
        assertEquals(listOf("OpenSkiMap runs", "OpenSkiMap lifts"), imported)
    }

    @Test fun theAppIsKeptRunningWhileAnImportRunsAndItsSummaryIsShown() = runBlocking {
        val track = Track("Lunch", "Run", listOf((0..60).map { TrackPoint(1_700_000_000_000L + it * 1000L, 44.0 + it / 40_000.0, -70.0, 3.0, 100.0, null) }))
        val jobs = jobs()
        jobs.importRuns { listOf(TrackFile("a.gpx") { "a.gpx" to RunRecorder.toGpx(track) }) }
        // Polled: outside Compose, nothing tells a snapshotFlow of a change.
        withTimeout(10_000) { while (jobs.finished == 0) delay(10) }
        assertEquals("Imported 1, skipped 0 already here.", jobs.importSummary)
        assertEquals(listOf(true, false), kept)
        assertFalse(marker.exists())
        assertEquals(1, runs.all().size)
    }
}
