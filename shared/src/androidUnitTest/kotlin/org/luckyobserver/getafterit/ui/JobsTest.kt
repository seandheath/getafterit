package org.luckyobserver.getafterit.ui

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
    private val platform = object : JobPlatform {
        override fun openSkiMapBuiltMs() = error("not used")
        override fun openSkiMapSavedMs(file: String) = error("not used")
        override fun openSkiMapKeptBytes() = error("not used")
        override fun downloadOpenSkiMap(file: String, onBytes: (Long) -> Unit, active: () -> Boolean) = error("not used")
        override fun importOpenSkiMap(file: String, name: String) = error("not used")
        override fun skiAreas() = error("not used")
        override fun keepRunning(busy: Boolean) {
            kept += busy
        }
    }
    private val runs = RunLibrary(Path(dir, "runs"), { listOf(100, 120, 140, 160, 180) }, { PaceFilter.STOPPED_MPS }, {}, {})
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
