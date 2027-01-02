package org.luckyobserver.getafterit.ui

import androidx.compose.runtime.snapshotFlow
import org.luckyobserver.getafterit.writeText
import org.luckyobserver.getafterit.delete
import org.luckyobserver.getafterit.exists
import org.luckyobserver.getafterit.metrics.RunRecorder
import androidx.compose.runtime.mutableIntStateOf
import kotlinx.io.RawSource
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.datetime.TimeZone
import kotlinx.datetime.todayIn
import kotlinx.io.IOException
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import org.jetbrains.compose.resources.DrawableResource
import org.luckyobserver.getafterit.backup.Backup
import org.luckyobserver.getafterit.backup.FolderLostException
import org.luckyobserver.getafterit.course.Course
import org.luckyobserver.getafterit.course.CourseStore
import org.luckyobserver.getafterit.course.parseGpx
import org.luckyobserver.getafterit.lastModifiedMs
import org.luckyobserver.getafterit.map.PisteMap
import org.luckyobserver.getafterit.map.TileStore
import org.luckyobserver.getafterit.metrics.ActivityDetail
import org.luckyobserver.getafterit.metrics.Bookmark
import org.luckyobserver.getafterit.metrics.RunLibrary
import org.luckyobserver.getafterit.metrics.RunSummary
import org.luckyobserver.getafterit.metrics.analyze
import org.luckyobserver.getafterit.readText
import org.luckyobserver.getafterit.peripheral.Peripheral
import org.luckyobserver.getafterit.recording.Tracker
import org.luckyobserver.getafterit.resources.Res
import org.luckyobserver.getafterit.resources.ic_history
import org.luckyobserver.getafterit.resources.ic_stats
import org.luckyobserver.getafterit.resources.ic_play_circle
import org.luckyobserver.getafterit.settings.Settings
import org.luckyobserver.getafterit.settings.SettingsStore
import kotlin.time.Clock
import androidx.compose.ui.graphics.ImageBitmap
import org.luckyobserver.getafterit.metrics.SkiArea

/** What a platform picker is for; the platform hands what was picked to [AppState]. */
enum class Pick { ATTACHMENTS, ROUTE, RUN_FILES, RUN_FOLDER, OFFLINE_MAP, OFFLINE_THEME, TRAIL_MAP, BACKUP_FOLDER, RESTORE_FOLDER }

/** A picked file to attach: its name, and how to read it. */
class PickedFile(val name: String, val open: () -> RawSource)

/** A picked track file: its name, and how to read its file name and GPX or KML text. */
class TrackFile(val name: String, val read: () -> Pair<String, String>)

/** What the app needs from the platform it runs on. */
interface Platform {
    /** What still needs doing before the first activity, each with what does it; empty when ready. */
    fun missingSetup(): List<SetupItem>
    fun pick(what: Pick)
    /** Offers [files] to other apps. */
    fun share(title: String, files: List<Path>)
    /** Opens [file] in whatever app handles its kind. */
    fun openFile(file: Path)
    /** Opens the camera to save a photo at [file]; [AppState.photoTaken] gets whether it did. */
    fun takePhoto(file: Path)
    /** Offers [images] to other apps as PNGs, each named for [title] and its name. */
    fun shareImages(title: String, images: List<Pair<String, ImageBitmap>>)
    /** Keeps the screen on while this is shown. */
    @Composable fun KeepScreenOn()
    /** The imported offline map and its style, which the platform renders. */
    fun offlineMap(): StoredFile?
    fun offlineTheme(): StoredFile?
    fun clearOfflineTheme()
    /** The paired heart rate strap's name, or null. */
    fun strapName(): String?
    /** Whether Bluetooth permission is granted for peripherals such as a chest strap. */
    fun canUseBluetooth(): Boolean
    fun pairStrap()
    fun forgetStrap()
    /** This release's tag (release-x.y.z), or null for a debug build, which a release doesn't install over. */
    val releaseTag: String?
    /** GitHub's newest release tag; throws when it can't be fetched. */
    fun latestReleaseTag(): String
}

/** Whether release tag [tag] is a later version than [than]. */
fun newerRelease(tag: String, than: String): Boolean {
    val a = tag.removePrefix("release-").split('.').map { it.toInt() }
    val b = than.removePrefix("release-").split('.').map { it.toInt() }
    return a.zip(b).firstOrNull { (x, y) -> x != y }?.let { (x, y) -> x > y } ?: false
}

fun releaseApkUrl(tag: String) = "https://github.com/seandheath/getafterit/releases/download/$tag/getafterit-$tag.apk"

enum class Tab(val title: String, val icon: DrawableResource) {
    START("Start", Res.drawable.ic_play_circle),
    STATS("Stats", Res.drawable.ic_stats),
    HISTORY("History", Res.drawable.ic_history),
}

/**
 * An OpenSkiMap file, kept as downloaded: its [file] name, its compressed size (checked 2026-12-12), and the trail
 * map drawn from it, or null for one kept only for details to come (ski areas: resort names and outlines).
 */
class OpenSkiMapFile(val file: String, val aboutMb: Int, val trailMap: String?)

val OPENSKIMAP_FILES = listOf(
    OpenSkiMapFile("runs", 267, "OpenSkiMap runs"),
    OpenSkiMapFile("lifts", 32, "OpenSkiMap lifts"),
    OpenSkiMapFile("ski_areas", 5, null),
)

/** What [Jobs] needs from the platform: OpenSkiMap's files, and a way to keep the app running for a job. */
interface JobPlatform {
    /** When OpenSkiMap last built its files. */
    fun openSkiMapBuiltMs(): Long
    /** When OpenSkiMap's [file] was downloaded, or null when it hasn't been. */
    fun openSkiMapSavedMs(file: String): Long?
    /** Bytes the kept OpenSkiMap files take. */
    fun openSkiMapKeptBytes(): Long
    /**
     * Downloads OpenSkiMap's [file] and keeps it as it came, reporting bytes read to [onBytes];
     * it stops, throwing a CancellationException, once [active] turns false.
     */
    fun downloadOpenSkiMap(file: String, onBytes: (Long) -> Unit, active: () -> Boolean)
    /** Keeps the runs and lifts of the downloaded OpenSkiMap [file] as trail map [name]. */
    fun importOpenSkiMap(file: String, name: String)
    /** OpenSkiMap's named ski areas, from the file kept; none before it's downloaded. */
    fun skiAreas(): List<SkiArea>
    /** Keeps the app running while [busy], with a notification, so leaving it doesn't end a job. */
    fun keepRunning(busy: Boolean)
}

/**
 * Imports, the OpenSkiMap download and restores, run in [scope], which lives as long as the app, so they carry on
 * when the screen goes; the app is kept running for them and while [backup] writes. While one runs, [marker]
 * names it: found at the start, it was cut short with the app. [onRestored] follows a restore.
 */
class Jobs(
    internal val scope: CoroutineScope,
    val platform: JobPlatform,
    private val pistes: PisteMap,
    private val runs: RunLibrary,
    private val backup: Backup,
    private val marker: Path,
    private val onRestored: () -> Unit,
) {
    var offlineStatus by mutableStateOf<String?>(null)
        private set
    var downloadingTrails by mutableStateOf(false)
        private set
    /** MB of the OpenSkiMap download so far, null while it checks for a build, of about [trailTotalMb]. */
    var trailDoneMb by mutableStateOf<Long?>(null)
        private set
    var trailTotalMb by mutableStateOf(0)
        private set
    /** True once the files are in and the trail maps are being drawn from them. */
    var buildingTrails by mutableStateOf(false)
        private set
    /** How the last OpenSkiMap download went. */
    var trailDownloadResult by mutableStateOf<String?>(null)
        private set
    /** How the last import of activities went, until it's shown; the files it couldn't read, one per line. */
    var importSummary by mutableStateOf<String?>(null)
    var importProblems by mutableStateOf<String?>(null)
        private set
    /** How the last restore went. */
    var restoreStatus by mutableStateOf<String?>(null)
        private set
    /** Bumped as each job ends, so what's shown is read again. */
    var finished by mutableIntStateOf(0)
        private set
    private var trailJob: Job? = null
    private var running = 0
    private var backingUp = false
    private var kept = false

    init {
        if (marker.exists()) {
            val what = marker.readText()
            marker.delete()
            when (what) {
                DOWNLOAD -> trailDownloadResult = "The download was cut short. Download again."
                ACTIVITIES -> importSummary = "The import was cut short: the activities read by then are in History."
                RESTORE -> restoreStatus = "The restore was cut short. Restore again."
                else -> offlineStatus = "The $what import was cut short. Import it again."
            }
        }
        scope.launch {
            backup.keepRunning.collect {
                backingUp = it
                keepRunning()
            }
        }
    }

    private fun keepRunning() {
        val want = running > 0 || backingUp
        if (want == kept) return
        kept = want
        platform.keepRunning(want)
    }

    private fun launch(what: String, body: suspend CoroutineScope.() -> Unit): Job {
        running++
        keepRunning()
        marker.writeText(what)
        return scope.launch {
            try {
                body()
            } finally {
                if (--running == 0) marker.delete()
                keepRunning()
                finished++
            }
        }
    }

    /** Adds the activities in [files], one by one, reporting how many and the files it couldn't read. */
    fun importRuns(files: () -> List<TrackFile>) {
        launch(ACTIVITIES) {
            val (summary, problems) = withContext(Dispatchers.IO) {
                var added = 0
                var skipped = 0
                val problems = mutableListOf<String>()
                for (f in files()) {
                    try {
                        val (file, xml) = f.read()
                        val result = runs.import(file, xml)
                        added += result.added
                        skipped += result.skipped
                    } catch (e: IllegalArgumentException) {
                        problems += "${f.name}: ${e.message}"
                    } catch (e: IOException) {
                        problems += "${f.name}: ${e.message}"
                    }
                }
                "Imported $added, skipped $skipped already here." to problems.joinToString("\n").ifEmpty { null }
            }
            importProblems = problems
            importSummary = summary
        }
    }

    /** Adds [folder]'s activities and routes and takes its settings; the backup folder stays as it was. */
    fun restore(folder: String) {
        restoreStatus = "Restoring…"
        launch(RESTORE) {
            // The folder's files come from outside the app, so a bad one is reported rather than crashing.
            restoreStatus = withContext(Dispatchers.IO) {
                try {
                    backup.restore(folder)?.let { "Restored, except: $it." } ?: "Restored."
                } catch (e: IOException) {
                    "Couldn't restore: ${e.message}"
                } catch (e: IllegalArgumentException) {
                    "Couldn't restore: ${e.message}"
                }
            }
            onRestored()
        }
    }

    // The files come from the user, so a bad one is reported on screen rather than crashing.
    fun importOffline(what: String, import: () -> Unit) {
        offlineStatus = "Importing $what…"
        launch(what) {
            offlineStatus = withContext(Dispatchers.IO) {
                try {
                    import()
                    "Imported."
                } catch (e: IllegalArgumentException) {
                    e.message
                } catch (e: IOException) {
                    "Couldn't import the $what: ${e.message}"
                }
            }
        }
    }

    /**
     * Downloads OpenSkiMap's files, worldwide, keeping them as they come, and draws trail maps of their runs and
     * lifts. Each is fetched only when OpenSkiMap has built it since the copy here was saved: it builds once a day
     * and allows a download at most that often.
     */
    fun downloadTrailMaps() {
        downloadingTrails = true
        trailDoneMb = null
        buildingTrails = false
        trailDownloadResult = null
        trailJob = launch(DOWNLOAD) {
            try {
                trailDownloadResult = withContext(Dispatchers.IO) {
                    try {
                        val built = platform.openSkiMapBuiltMs()
                        val stale = OPENSKIMAP_FILES.filter { (platform.openSkiMapSavedMs(it.file) ?: 0) < built }
                        // A trail map deleted since, or older than the file kept (its drawing was cut off), is
                        // drawn again from the file kept.
                        val toImport = OPENSKIMAP_FILES.filter { f ->
                            val map = pistes.all().firstOrNull { it.name == f.trailMap }
                            f.trailMap != null && (f in stale || map == null || map.file.lastModifiedMs() < (platform.openSkiMapSavedMs(f.file) ?: 0))
                        }
                        if (stale.isEmpty() && toImport.isEmpty()) return@withContext "The trail maps are OpenSkiMap's latest."
                        trailTotalMb = stale.sumOf { it.aboutMb }
                        var doneMb = 0
                        for (f in stale) {
                            var shownMb = -1L
                            platform.downloadOpenSkiMap(f.file, { bytes ->
                                val mb = bytes / 1_000_000
                                if (mb != shownMb) {
                                    shownMb = mb
                                    trailDoneMb = doneMb + mb
                                }
                            }, { isActive })
                            doneMb += f.aboutMb
                        }
                        trailDoneMb = null  // importing: no measure of how far
                        buildingTrails = true
                        for (f in toImport) f.trailMap?.let { platform.importOpenSkiMap(f.file, it) }
                        if (stale.isEmpty()) "Trail maps drawn again from the files kept." else "Downloaded."
                    } catch (e: IOException) {
                        "Couldn't download the trail maps: ${e.message}"
                    } catch (e: IllegalArgumentException) {
                        e.message
                    }
                }
            } catch (e: CancellationException) {
                trailDownloadResult = "Download cancelled."
                throw e
            } finally {
                downloadingTrails = false
            }
        }
    }

    fun cancelTrailDownload() {
        trailJob?.cancel()
    }

    private companion object {
        const val DOWNLOAD = "download"
        const val ACTIVITIES = "activities"
        const val RESTORE = "restore"
    }
}

/** A picked folder waiting on a yes: to restore from, or to back up to over the backup it holds. */
class BackupAsk(val folder: String, val name: String, val restore: Boolean)

/** What the app shows and does, apart from the platform; [scope] lives as long as the screen. */
class AppState(
    val platform: Platform,
    private val scope: CoroutineScope,
    val store: SettingsStore,
    private val runs: RunLibrary,
    private val courses: CourseStore,
    val pistes: PisteMap,
    val tiles: TileStore,
    val backup: Backup,
    val tracker: Tracker,
    val peripherals: List<Peripheral>,
    /** The map imports and downloads, which outlive the screen. */
    val jobs: Jobs,
) {
    var course by mutableStateOf(courses.get())
        private set
    /** OpenSkiMap's ski areas, for naming ski days' areas. */
    var skiAreas by mutableStateOf<List<SkiArea>>(emptyList())
        private set
    var courseError by mutableStateOf<String?>(null)
        private set
    var showSettings by mutableStateOf(false)
    var tab by mutableStateOf(Tab.START)
        private set
    var history by mutableStateOf<List<RunSummary>>(emptyList())
        private set
    /** Whether [history] has been read from storage yet: until then, empty doesn't mean no activities. */
    var historyLoaded by mutableStateOf(false)
        private set
    /** The activity whose screen is open. */
    var openRun by mutableStateOf<RunSummary?>(null)
    var routes by mutableStateOf<List<CourseStore.Saved>>(emptyList())
        private set
    /** Routes, activity files and trail maps deleted while their Undo is still offered. */
    var hiddenRoutes by mutableStateOf(setOf<String>())
        private set
    var hiddenRuns by mutableStateOf(setOf<String>())
        private set
    var hiddenPistes by mutableStateOf(setOf<String>())
        private set
    private var skiAreasSavedMs: Long? = Long.MIN_VALUE
    val snackbar = SnackbarHostState()
    /** Bumped whenever permissions may have changed, so the setup list recomputes. */
    var permissionCheck by mutableStateOf(0)
        private set

    var offlineMap by mutableStateOf<StoredFile?>(null)
        private set
    var offlineTheme by mutableStateOf<StoredFile?>(null)
        private set
    var trailMaps by mutableStateOf<List<StoredFile>>(emptyList())
    /** Bytes the downloaded OpenSkiMap files take. */
    var openSkiMapKept by mutableStateOf(0L)
        private set
    var strapName by mutableStateOf(platform.strapName())
        private set

    /** A newer release's tag, when the update check found one. */
    var update by mutableStateOf<String?>(null)
        private set
    /** How the update check stands, for Settings. */
    var updateStatus by mutableStateOf("")
        private set

    var backupFolder by mutableStateOf<String?>(null)
        private set
    var backupError by mutableStateOf<String?>(null)
        private set
    var backupStatus by mutableStateOf<String?>(null)
        private set
    /** Bytes in the folder, and in its archive. */
    var backupSize by mutableStateOf<Pair<Long, Long>?>(null)
        private set
    var backupAsk by mutableStateOf<BackupAsk?>(null)
        private set
    private var backupRefreshJob: Job? = null

    init {
        // Dismiss any active Undo snackbar when the screen closes so pending deletes finish on the process scope.
        scope.coroutineContext[Job]?.invokeOnCompletion {
            snackbar.currentSnackbarData?.dismiss()
        }
        checkUpdate()
        // Recordings from before activities were saved by name, or a rename the app was closed during.
        scope.launch { applyRenames() }
        // Writes fail in the background, the recording's too, so their errors are shown as they're recorded.
        scope.launch { backup.state.collect { refreshBackup() } }
        // An activity just stopped, here or on the watch, opens once History has it.
        scope.launch {
            tracker.saved.filterNotNull().collect { file ->
                refreshHistory()
                openRun = history.firstOrNull { it.file == file }
                askDistanceFor = openRun?.takeIf { store.get().asksDistance(it.activity) }?.file
                tracker.savedShown()
            }
        }
        scope.launch { backup.pending.collect { if (it == 0) refreshBackup() } }
        scope.launch {
            snapshotFlow { jobs.finished }.collect {
                // Only re-parse ski_areas.geojson.gz on startup or when its file timestamp changed.
                val savedMs = withContext(Dispatchers.IO) { jobs.platform.openSkiMapSavedMs("ski_areas") }
                if (savedMs != skiAreasSavedMs) {
                    skiAreasSavedMs = savedMs
                    skiAreas = withContext(Dispatchers.IO) { jobs.platform.skiAreas() }
                }
                reloadOffline()
                course = courses.get()
                refreshHistory()
                refreshRoutes()
            }
        }
        scope.launch {
            snapshotFlow { jobs.importSummary }.collect { summary ->
                if (summary == null) return@collect
                snackbar.showSnackbar(summary)
                jobs.importSummary = null
            }
        }
    }

    fun permissionsChanged() {
        permissionCheck++
    }

    fun saveSettings(next: Settings) {
        store.save(next)
        peripherals.forEach { it.settingsSaved(next) }
        tracker.updateSensors()
    }

    /** Saves settings edited on the Settings screen, backing up the maps when that was just turned on. */
    fun editSettings(saved: Settings) {
        val mapsTurnedOn = saved.backupMaps && !store.get().backupMaps
        val checkTurned = saved.updateCheck != store.get().updateCheck
        saveSettings(saved)
        if (mapsTurnedOn) backup.saveAllMaps()
        if (checkTurned) checkUpdate()
    }

    private fun checkUpdate() {
        update = null
        val installed = platform.releaseTag
        updateStatus = when {
            installed == null -> "This debug build doesn't check"
            !store.get().updateCheck -> "Off · $installed installed"
            else -> "Checking…"
        }
        if (installed == null || !store.get().updateCheck) return
        scope.launch {
            try {
                val latest = withContext(Dispatchers.IO) { platform.latestReleaseTag() }
                if (newerRelease(latest, installed)) {
                    update = latest
                    updateStatus = "$latest available · $installed installed"
                } else {
                    updateStatus = "$installed, up to date"
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                updateStatus = "Couldn't check: ${e.message}"
            }
        }
    }

    fun closeSettings() {
        showSettings = false
        scope.launch {
            applyRenames()
            refreshHistory()
        }
    }

    /** Saves recordings of renamed activities under their new names, then the settings to match. */
    private suspend fun applyRenames() {
        val renames = store.get().renames()
        if (renames.isEmpty()) return
        withContext(Dispatchers.IO) { runs.retype(renames) }
        saveSettings(store.get().namesAsIds())
    }

    private suspend fun refreshHistory() {
        history = withContext(Dispatchers.IO) { runs.all() }
        historyLoaded = true
    }

    private suspend fun refreshRoutes() {
        routes = withContext(Dispatchers.IO) { courses.library() }
    }

    fun selectTab(t: Tab) {
        tab = t
        scope.launch {
            when (t) {
                Tab.HISTORY, Tab.STATS -> refreshHistory()
                Tab.START -> {}
            }
        }
    }

    // The files come from the user, so a bad one is reported on screen rather than crashing.
    /** Says [what] was deleted and offers Undo; true if the snackbar went without Undo, so the delete stands. */
    private suspend fun deleteStands(what: String): Boolean =
        snackbar.showSnackbar("Deleted $what", actionLabel = "Undo", duration = SnackbarDuration.Short) != SnackbarResult.ActionPerformed

    /** Hides the route at once and deletes it unless Undo is tapped. */
    fun deleteRoute(name: String) {
        hiddenRoutes = hiddenRoutes + name
        jobs.scope.launch {
            if (deleteStands(name)) {
                withContext(Dispatchers.IO) { courses.delete(name) }
                course = courses.get()
                refreshRoutes()
            }
            hiddenRoutes = hiddenRoutes - name
        }
    }

    fun deleteRun(run: RunSummary) {
        hiddenRuns = hiddenRuns + run.parts
        jobs.scope.launch {
            if (deleteStands(run.title)) {
                withContext(Dispatchers.IO) { run.parts.forEach { runs.delete(it) } }
                refreshHistory()
            }
            hiddenRuns = hiddenRuns - run.parts.toSet()
        }
    }

    /** Hides the trail map at once and deletes it unless Undo is tapped. */
    fun deletePistes(name: String) {
        hiddenPistes = hiddenPistes + name
        jobs.scope.launch {
            if (deleteStands(name)) {
                withContext(Dispatchers.IO) { pistes.delete(name) }
                reloadOffline()
            }
            hiddenPistes = hiddenPistes - name
        }
    }

    fun renameRun(run: RunSummary, title: String) {
        scope.launch {
            withContext(Dispatchers.IO) { run.parts.forEach { runs.rename(it, title) } }
            openRun = run.copy(title = title)
            refreshHistory()
        }
    }

    fun changeActivity(run: RunSummary, activity: String) {
        scope.launch {
            withContext(Dispatchers.IO) { run.parts.forEach { runs.setActivity(it, activity) } }
            if (openRun?.file == run.file) openRun = run.copy(activity = activity)
            refreshHistory()
        }
    }

    /** Replaces [run]'s bookmarks; on a ski day each goes in the part it was made in, the first that ends at or after it. */
    suspend fun setBookmarks(run: RunSummary, marks: List<Bookmark>) = withContext(Dispatchers.IO) {
        val ends = run.parts.map { part -> runs.track(part).segments.flatten().last().timeMs }
        fun partOf(b: Bookmark) = ends.indexOfFirst { b.timeMs <= it }.takeIf { it >= 0 } ?: ends.lastIndex
        run.parts.forEachIndexed { i, part -> runs.setBookmarks(part, marks.filter { partOf(it) == i }) }
    }

    /** A ski day keeps its notes in its first part, which its detail is read from. */
    fun setRpe(run: RunSummary, rpe: Int?) {
        scope.launch {
            withContext(Dispatchers.IO) { runs.setRpe(run.parts.first(), rpe) }
            openRun = run.copy(rpe = rpe)
            refreshHistory()
        }
    }

    suspend fun setNotes(run: RunSummary, notes: String) = withContext(Dispatchers.IO) { runs.setNotes(run.parts.first(), notes) }

    fun setDistance(run: RunSummary, m: Double?) {
        askDistanceFor = null
        scope.launch {
            withContext(Dispatchers.IO) { runs.setDistance(run.file, m) }
            refreshHistory()
            openRun = history.first { it.file == run.file }
        }
    }

    suspend fun setLaps(run: RunSummary, laps: List<Long>) = withContext(Dispatchers.IO) { runs.setLaps(run.parts.first(), laps) }

    /**
     * Adds the GPX [read] gives to the routes as [name]; [follow] also makes it the route followed.
     * The file comes from the user, so a bad one is reported on screen rather than crashing.
     */
    fun loadCourse(name: String, follow: Boolean, read: () -> String) {
        try {
            val xml = read()
            if (follow) {
                courses.load(name, xml)
                saveSettings(store.get().copy(followRoute = true, routeLaps = 1))
            } else {
                courses.save(name, parseGpx(xml))
            }
            courseError = null
        } catch (e: IllegalArgumentException) {
            courseError = e.message
        } catch (e: IOException) {
            courseError = e.message
        }
        course = courses.get()
        scope.launch { refreshRoutes() }
    }

    /** Follows the saved route [name] from the Start screen. */
    fun followRoute(name: String) {
        courses.pick(name)
        course = courses.get()
        courseError = null
        saveSettings(store.get().copy(followRoute = true, routeLaps = 1))
    }

    fun renameRoute(from: String, to: String) {
        courses.rename(from, to)
        course = courses.get()
        scope.launch { refreshRoutes() }
    }

    fun refreshOffline() {
        scope.launch { reloadOffline() }
    }

    private suspend fun reloadOffline() {
        val snapshot = withContext(Dispatchers.IO) {
            OfflineSnapshot(
                openSkiMapKept = jobs.platform.openSkiMapKeptBytes(),
                offlineMap = platform.offlineMap(),
                offlineTheme = platform.offlineTheme(),
                trailMaps = pistes.all().map { StoredFile(it.name, SystemFileSystem.metadataOrNull(it.file)!!.size, it.file.lastModifiedMs()) },
            )
        }
        openSkiMapKept = snapshot.openSkiMapKept
        offlineMap = snapshot.offlineMap
        offlineTheme = snapshot.offlineTheme
        trailMaps = snapshot.trailMaps
    }

    private class OfflineSnapshot(
        val openSkiMapKept: Long,
        val offlineMap: StoredFile?,
        val offlineTheme: StoredFile?,
        val trailMaps: List<StoredFile>,
    )

    /** Called once the platform has a new strap, or none. */
    fun refreshStrap() {
        strapName = platform.strapName()
        tracker.updateSensors()
    }

    /** Restoring always asks first; so does backing up to a folder that already holds a backup. */
    fun pickedBackupFolder(folder: String, restore: Boolean) {
        scope.launch {
            val (has, name) = try {
                withContext(Dispatchers.IO) { backup.hasBackup(folder) to backup.folderName(folder) }
            } catch (e: IOException) {
                backupStatus = "Couldn't read that folder: ${e.message}"
                return@launch
            } catch (e: IllegalArgumentException) {
                backupStatus = "Couldn't read that folder: ${e.message}"
                return@launch
            }
            when {
                restore && !has -> backupStatus = "$name holds no backup to restore."
                restore || has -> backupAsk = BackupAsk(folder, name, restore)
                else -> backUpTo(folder)
            }
        }
    }

    fun answerBackup(yes: Boolean) {
        val ask = backupAsk!!
        backupAsk = null
        if (yes && ask.restore) restoreFrom(ask.folder) else if (yes) backUpTo(ask.folder)
    }

    fun stopBackup() {
        backup.setFolder(null)
        refreshBackup()
    }

    /** Backs up to [folder] from now on, starting with everything on the phone. */
    private fun backUpTo(folder: String) {
        scope.launch {
            withContext(Dispatchers.IO) {
                backup.setFolder(folder)
                backup.saveAll()
            }
            backupStatus = null
            refreshBackup()
        }
    }

    /** Adds [folder]'s activities and routes and takes its settings; the backup folder stays as it was. */
    private fun restoreFrom(folder: String) = jobs.restore(folder)

    private fun refreshBackup() {
        backupRefreshJob?.cancel()
        val (folder, error) = backup.state.value
        // Publish errors and cleared folder immediately so slow remote sizing never displays "Up to date" over a failure.
        backupError = error
        if (folder == null) {
            backupFolder = null
            backupSize = null
            return
        }
        // Sized only once every change is copied without error, as sizing lists the whole folder.
        val sizing = backup.pending.value == 0 && error == null
        backupRefreshJob = scope.launch {
            val (name, lost, size) = withContext(Dispatchers.IO) {
                try {
                    val measured = if (sizing) backup.size(folder) else null
                    Triple(backup.folderName(folder), null, measured)
                } catch (e: FolderLostException) {
                    Triple(backup.label(folder), "Can't reach the backup folder any more; pick it again. (${e.message})", null)
                } catch (e: IOException) {
                    Triple(backup.label(folder), error ?: "Couldn't read the backup folder: ${e.message}", null)
                }
            }
            if (sizing && lost == null) backupSize = size
            backupFolder = name
            backupError = lost ?: backup.state.value.error
        }
    }

    /** Opens the recording screen set up and waiting for Start, and the peripherals, which show it too. */
    fun getReady() {
        tracker.setReady(true)
        peripherals.forEach { it.started() }
    }

    /** Starts the run, and tells the peripherals, which show it. */
    fun start() {
        if (!tracker.start()) {
            tracker.setReady(false)
            permissionsChanged()
            scope.launch { snackbar.showSnackbar("Turn on Location and allow location all the time and background usage to record.") }
            return
        }
        peripherals.forEach { it.started() }
    }

    /** The activity just saved that asks for its distance, until it's entered or declined. */
    var askDistanceFor by mutableStateOf<String?>(null)

    /** Saves the run and opens it, to add notes or delete it. */
    fun stop() {
        if (tracker.recording.value == null) return
        scope.launch { tracker.stop() }
    }

    /** The activity a pick of attachments is for. */
    private var attachTo: RunSummary? = null
    /** Bumped when an activity's attachments change, so they're listed again. */
    var attachmentsVersion by mutableIntStateOf(0)
        private set

    fun pickAttachments(run: RunSummary) {
        attachTo = run
        platform.pick(Pick.ATTACHMENTS)
    }

    /** Copies [files] in as attachments of the activity they were picked for; any that fail are reported. */
    fun attach(files: List<PickedFile>) {
        val run = attachTo
        scope.launch {
            if (run == null) {
                snackbar.showSnackbar("Couldn't attach: the app was closed while picking. Try again.")
                return@launch
            }
            val failed = withContext(Dispatchers.IO) {
                files.mapNotNull { f ->
                    try {
                        f.open().use { runs.attach(run.file, f.name, it) }
                        null
                    } catch (e: IOException) {
                        "${f.name} (${e.message})"
                    }
                }
            }
            attachmentsVersion++
            if (failed.isNotEmpty()) snackbar.showSnackbar("Couldn't attach ${failed.joinToString()}")
        }
    }

    fun detach(run: RunSummary, name: String) {
        runs.detach(run.file, name)
        attachmentsVersion++
    }

    fun attachments(run: RunSummary) = runs.attachments(run.file)

    fun cover(run: RunSummary) = runs.cover(run.file)

    fun setCover(run: RunSummary, name: String?) {
        runs.setCover(run.file, name)
        attachmentsVersion++
    }

    /** The activity and file a photo is being taken for. */
    private var photo: Pair<RunSummary, Path>? = null

    fun takePhoto(run: RunSummary) {
        val file = runs.newAttachment(run.file, "Photo ${RunRecorder.fileName(Clock.System.now().toEpochMilliseconds())}.jpg")
        photo = run to file
        platform.takePhoto(file)
    }

    /** Attaches the photo just taken and makes it the cover; or, when none was taken, says so. */
    fun photoTaken(taken: Boolean) {
        val (run, file) = photo ?: return
        photo = null
        if (!taken || !file.exists()) {
            file.delete()
            scope.launch { snackbar.showSnackbar("No photo taken") }
            return
        }
        runs.attached(run.file, file)
        runs.setCover(run.file, file.name)
        attachmentsVersion++
    }

    /** Offers a saved run's GPX (each part's, for a ski day) to other apps (Strava, Files...). */
    fun shareRun(run: RunSummary) = platform.share(run.title, run.parts.map { Path(runs.dir, it) })

    /**
     * [run]'s map picture, at least [minPx] on its shorter side where it's that big; null without positions. It's drawn
     * the first time and kept beside its attachments once every tile was there for it; a later map style leaves it as drawn.
     */
    suspend fun mapPicture(run: RunSummary, minPx: Int): ImageBitmap? = withContext(Dispatchers.IO) {
        runs.mapPicture(run.file, run.parts.size)?.let { return@withContext decodeImage(it, minPx) }
        val d = loadDetail(run)
        val settings = store.get()
        val ski = settings.isSki(run.activity)
        val drawn = drawMapPicture(tiles, settings, d.samples, ski, if (ski) d.skiRuns else emptyList()) ?: return@withContext null
        if (drawn.complete) runs.saveMapPicture(run.file, run.parts.size, pngOf(drawn.argb, MAP_PX_W, MAP_PX_H))
        imageOf(drawn.argb, MAP_PX_W, MAP_PX_H)
    }

    /** A ski day's parts are analyzed as one track, the time between them a pause. */
    suspend fun loadDetail(run: RunSummary): ActivityDetail = withContext(Dispatchers.IO) {
        val tracks = run.parts.map { runs.track(it) }
        val track = tracks.first().copy(segments = tracks.flatMap { it.segments }, bookmarks = tracks.flatMap { it.bookmarks })
        val settings = store.get()
        analyze(track, if (settings.miles) METERS_PER_MILE else 1000.0, settings.zoneStarts(Clock.System.todayIn(TimeZone.currentSystemDefault())),
            settings.stoppedMpsOf(track.activity))
    }

    /** Adds a recorded activity's track to the saved routes, to follow later. */
    fun saveAsRoute(run: RunSummary) {
        scope.launch {
            val message = withContext(Dispatchers.IO) {
                try {
                    val parts = run.parts.map { parseGpx(Path(runs.dir, it).readText()) }
                    val ele = parts.map { it.eleM }.takeIf { null !in it }?.flatMap { it!! }
                    courses.save(run.title, Course(parts.flatMap { it.points }, ele))
                    "Saved ${run.title} to the saved routes."
                } catch (e: IllegalArgumentException) {
                    "Can't save ${run.title} as a route: ${e.message}"
                }
            }
            snackbar.showSnackbar(message)
        }
    }
}
