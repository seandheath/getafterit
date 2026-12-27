package org.luckyobserver.getafterit.ui

import org.luckyobserver.getafterit.metrics.STANDARD_EFFORTS
import org.luckyobserver.getafterit.metrics.PaceFilter
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.datetime.TimeZone
import kotlinx.datetime.todayIn
import kotlinx.io.files.Path
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.luckyobserver.getafterit.App
import org.luckyobserver.getafterit.appDevice
import org.luckyobserver.getafterit.backup.Backup
import org.luckyobserver.getafterit.backup.SafBackup
import org.luckyobserver.getafterit.course.CourseStore
import org.luckyobserver.getafterit.map.AndroidTiles
import org.luckyobserver.getafterit.map.PisteMap
import org.luckyobserver.getafterit.map.TileStore
import org.luckyobserver.getafterit.metrics.RunLibrary
import org.luckyobserver.getafterit.recording.Tracker
import org.luckyobserver.getafterit.settings.SettingsStore
import java.io.File
import kotlin.time.Clock

class HistoryStateTest {
    @get:Rule val compose = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val dir = File(context.cacheDir, "history-test-${System.nanoTime()}").apply { mkdirs() }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    /** A ready platform with nothing attached. */
    private val platform = object : Platform {
        override fun missingSetup() = emptyList<SetupItem>()
        override fun pick(what: Pick) {}
        override fun share(title: String, files: List<Path>) {}
        override fun openFile(file: Path) {}
        override fun takePhoto(file: Path) {}
        override fun shareImages(title: String, images: List<Pair<String, ImageBitmap>>) {}
        @Composable override fun KeepScreenOn() {}
        override fun offlineMap(): StoredFile? = null
        override fun offlineTheme(): StoredFile? = null
        override fun clearOfflineTheme() {}
        override fun strapName(): String? = null
        override fun canUseBluetooth() = true
        override fun pairStrap() {}
        override fun forgetStrap() {}
        override val releaseTag: String? = null
        override fun latestReleaseTag() = error("not asked")
    }

    @After fun tearDown() {
        scope.cancel()
        dir.deleteRecursively()
    }

    /** A GPX activity named [name] of [type], at [hour] UTC on day [day] of March 2025. */
    private fun gpx(name: String, type: String, day: Int, hour: Int): String {
        val d = day.toString().padStart(2, '0')
        return """<gpx version="1.1" xmlns="http://www.topografix.com/GPX/1/1"><trk><name>$name</name><type>$type</type><trkseg>
            <trkpt lat="40.78" lon="-73.965"><time>2025-03-${d}T$hour:00:00Z</time></trkpt>
            <trkpt lat="40.79" lon="-73.965"><time>2025-03-${d}T$hour:10:00Z</time></trkpt>
            </trkseg></trk></gpx>"""
    }

    private fun appState(): AppState {
        val files = Path(dir.path)
        lateinit var backup: Backup
        val settings = SettingsStore(Path(dir.path, "settings.json")) { backup.saveSettings() }
        val runs = RunLibrary(Path(dir.path, "runs"), { listOf(100, 120, 140, 160, 180) }, { PaceFilter.STOPPED_MPS }, { STANDARD_EFFORTS }, { backup.saveActivity(it) }, { backup.deleteActivity(it) })
        val courses = CourseStore(files, { name, points -> backup.saveRoute(name, points) }, { backup.deleteRoute(it) })
        val pistes = PisteMap(Path(dir.path, "pistes"), {}, {})
        backup = Backup(SafBackup(context), Path(dir.path, "backup.json"), files, settings, runs, courses, pistes) {}
        val tiles = TileStore(Path(dir.path, "cache"), AndroidTiles(context), pistes)
        // Run 1 is the oldest, last in the list, with Walk 1 just above it, later that day.
        for (day in 1..25) runs.import("run$day.gpx", gpx("Run $day", "Run", day, 12))
        for (day in 1..5) runs.import("walk$day.gpx", gpx("Walk $day", "Walk", day, 13))
        val tracker = Tracker(appDevice(context), settings, runs, courses, tiles, files)
        val jobs = Jobs(scope, context.applicationContext as App, pistes, runs, backup, Path(dir.path, "job")) {}
        return AppState(platform, scope, settings, runs, courses, pistes, tiles, backup, tracker, emptyList(), jobs)
    }

    private val runChip = hasText("Run") and isSelectable()

    @Test fun backFromAnActivityKeepsHistorysPeriodFilterAndScroll() {
        val state = appState()
        compose.setContent { App(state) }
        compose.onNodeWithText("History").performClick()
        compose.onNodeWithText("Year").performClick()
        repeat(Clock.System.todayIn(TimeZone.currentSystemDefault()).year - 2025) {
            compose.onNodeWithContentDescription("Previous year").performClick()
        }
        compose.onNode(runChip).performClick()
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Run 1"))
        compose.onNodeWithText("Run 1").performClick()
        compose.onNodeWithContentDescription("Back").performClick()

        // Still scrolled to the oldest run of 2025, with the walks filtered out.
        compose.onNodeWithText("Run 1").assertIsDisplayed()
        compose.onNodeWithText("Walk 1").assertDoesNotExist()
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(0)
        compose.onNode(runChip).assertIsSelected()
        compose.onNodeWithText("2025").assertIsDisplayed()
    }
}
