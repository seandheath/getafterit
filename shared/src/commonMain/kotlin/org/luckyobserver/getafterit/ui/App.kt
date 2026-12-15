package org.luckyobserver.getafterit.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.datetime.TimeZone
import org.jetbrains.compose.resources.painterResource
import org.luckyobserver.getafterit.metrics.skiDays
import org.luckyobserver.getafterit.resources.Res
import org.luckyobserver.getafterit.resources.ic_add
import org.luckyobserver.getafterit.resources.ic_logo
import org.luckyobserver.getafterit.resources.ic_settings
import kotlin.time.Clock
import org.luckyobserver.getafterit.metrics.recordsSet
import org.luckyobserver.getafterit.metrics.skiAreaDays

/**
 * The whole app: the setup checklist while anything is missing, otherwise the Start, Routes and History
 * tabs, or the Recording screen during a run; Settings via the gear.
 */
@Composable
fun App(state: AppState) {
    AppTheme {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            AppContent(state)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AppContent(state: AppState) {
    val platform = state.platform
    val tracker = state.tracker
    val recording by tracker.recording.collectAsState()
    val stats by tracker.stats.collectAsState()
    val fix by tracker.fix.collectAsState()
    val gps by tracker.gps.collectAsState()
    val trail by tracker.trail.collectAsState()
    // The watch can pick the activity too, so this follows the store rather than the app's own saves.
    val settings by state.store.flow.collectAsState()
    val peripherals = state.peripherals.map { it.view(settings) }
    var nowMs by remember { mutableStateOf(Clock.System.now().toEpochMilliseconds()) }
    // Each tab's saved state (History's period, filter and scroll) outlives a visit to an activity or another tab.
    val tabStates = rememberSaveableStateHolder()

    // Ticks on each whole second, and is that second exactly however late the tick runs, so the recording screen's
    // timers, worked out from it, go up by exactly one second each tick.
    LaunchedEffect(Unit) {
        while (true) {
            val next = (Clock.System.now().toEpochMilliseconds() / 1000 + 1) * 1000
            delay(next - Clock.System.now().toEpochMilliseconds())
            nowMs = next
        }
    }

    state.permissionCheck  // read so the setup list recomputes when it changes
    val missing = platform.missingSetup()
    // The GPS warms up while Start is in front, so an activity starts with a fix.
    val onStart = recording == null && missing.isEmpty() && !state.showSettings && state.openRun == null && state.tab == Tab.START
    LifecycleStartEffect(onStart) {
        tracker.setWarm(onStart)
        onStopOrDispose { tracker.setWarm(false) }
    }
    val miles = settings.miles
    val uris = LocalUriHandler.current

    if (state.showSettings) {
        SettingsScreen(
            initial = settings,
            offline = OfflineMapState(
                map = state.offlineMap,
                theme = state.offlineTheme,
                status = state.jobs.offlineStatus,
                onPickMap = { platform.pick(Pick.OFFLINE_MAP) },
                onPickTheme = { platform.pick(Pick.OFFLINE_THEME) },
                onClearTheme = {
                    platform.clearOfflineTheme()
                    state.refreshOffline()
                },
                onOpenPage = { uris.openUri(it) },
                pistes = state.trailMaps,
                onPickPistes = { platform.pick(Pick.TRAIL_MAP) },
                pistesDownloading = state.jobs.downloadingTrails,
                pistesDoneMb = state.jobs.trailDoneMb,
                pistesTotalMb = state.jobs.trailTotalMb,
                pistesBuilding = state.jobs.buildingTrails,
                pistesDownloadResult = state.jobs.trailDownloadResult,
                openSkiMapKept = state.openSkiMapKept,
                onDownloadPistes = state.jobs::downloadTrailMaps,
                onCancelPistesDownload = state.jobs::cancelTrailDownload,
                onRenamePistes = { from, to ->
                    state.pistes.rename(from, to)
                    state.refreshOffline()
                },
                onDeletePistes = { name ->
                    state.pistes.delete(name)
                    state.refreshOffline()
                },
            ),
            backup = BackupState(
                folder = state.backupFolder,
                error = state.backupError,
                copying = state.backup.pending.collectAsState().value > 0,
                progress = state.backup.progress.collectAsState().value,
                size = state.backupSize,
                status = state.backupStatus ?: state.jobs.restoreStatus,
                ask = state.backupAsk?.name,
                askRestore = state.backupAsk?.restore == true,
                onPick = { platform.pick(Pick.BACKUP_FOLDER) },
                onRestore = { platform.pick(Pick.RESTORE_FOLDER) },
                onStop = state::stopBackup,
                onAnswer = state::answerBackup,
            ),
            peripherals = peripherals,
            updateStatus = state.updateStatus,
            strap = StrapState(
                name = state.strapName,
                onPair = platform::pairStrap,
                onForget = {
                    platform.forgetStrap()
                    state.refreshStrap()
                },
            ),
            onChange = state::editSettings,
            onBack = state::closeSettings,
        )
        return
    }
    state.openRun?.let { run ->
        val days = skiDays(state.history, settings::isSki, TimeZone.currentSystemDefault())
        val earlier = days.filter { it.activity == run.activity && it.startMs < run.startMs }
        ActivityScreen(
            run = run,
            area = if (settings.isSki(run.activity)) {
                skiAreaDays(days.filter { settings.isSki(it.activity) }, state.skiAreas, settings.areaNames)
                    .firstOrNull { a -> a.days.any { it.file == run.file } }?.name
            } else null,
            records = recordsSet(run, earlier, settings.kindOf(run.activity), settings.effortsOf(run.activity)),
            miles = miles,
            settings = settings,
            tiles = state.tiles,
            pistes = state.pistes,
            load = { state.loadDetail(run) },
            onBack = { state.openRun = null },
            onShare = { state.shareRun(run) },
            onShareImage = { platform.shareImage(run.title, it) },
            onSaveAsRoute = { state.saveAsRoute(run) },
            onRename = { state.renameRun(run, it) },
            onChangeActivity = { state.changeActivity(run, it) },
            onBookmarkNote = { timeMs, note -> state.setBookmarkNote(run, timeMs, note) },
            onNotes = { state.setNotes(run, it) },
            onLaps = { state.setLaps(run, it) },
            onRpe = { state.setRpe(run, it) },
            askDistance = state.askDistanceFor == run.file,
            onDistance = { state.setDistance(run, it) },
            onNoDistance = { state.askDistanceFor = null },
            onDelete = {
                state.openRun = null
                state.deleteRun(run)
            },
            attachments = remember(run.file, state.attachmentsVersion) { state.attachments(run) },
            cover = remember(run.file, state.attachmentsVersion) { state.cover(run) },
            onAttach = { state.pickAttachments(run) },
            onTakePhoto = { state.takePhoto(run) },
            onOpenAttachment = platform::openFile,
            onDetach = { state.detach(run, it) },
            onSetCover = { state.setCover(run, it) },
            snackbar = state.snackbar,
        )
        return
    }
    val map: MapSlot = { c, t, m -> PhoneMap(c, t, gps?.at, settings, state.tiles, state.pistes, m) }
    recording?.let { run ->
        RecordingScreen(
            stats = stats,
            gps = gps,
            route = fix?.route,
            routeLaps = settings.routeLaps,
            course = state.course?.takeIf { settings.routeFollowed },
            trail = trail,
            nowMs = nowMs,
            miles = miles,
            clock24h = settings.clock24h,
            paused = run.paused,
            activity = settings.current,
            bookmarkNoteS = settings.bookmarkNoteS,
            stopHoldMs = settings.stopHoldMs,
            onPause = tracker::setPaused,
            onStop = state::stop,
            onBookmark = tracker::bookmark,
            timer = settings.timer,
            onLap = { tracker.lap(Clock.System.now().toEpochMilliseconds()) },
            onDeleteLap = tracker::deleteLastLap,
            onSettings = { state.showSettings = true },
            map = map,
        )
        platform.KeepScreenOn()
        return
    }

    val tab = state.tab
    BackHandler(enabled = missing.isEmpty() && tab != Tab.START) { state.selectTab(Tab.START) }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (missing.isNotEmpty()) "Set up Get After It" else tab.title) },
                navigationIcon = {
                    if (missing.isNotEmpty() || tab == Tab.START) {
                        Image(painterResource(Res.drawable.ic_logo), null, modifier = Modifier.padding(horizontal = 12.dp).size(36.dp))
                    }
                },
                actions = {
                    if (missing.isEmpty() && tab == Tab.HISTORY) {
                        OverflowMenu("Import", listOf(
                            "Import folder" to { platform.pick(Pick.RUN_FOLDER) },
                            "Import files" to { platform.pick(Pick.RUN_FILES) },
                        ))
                    }
                    IconButton(onClick = { state.showSettings = true }) { Icon(painterResource(Res.drawable.ic_settings), "Settings") }
                },
            )
        },
        bottomBar = {
            if (missing.isEmpty()) NavigationBar {
                for (t in Tab.entries) {
                    NavigationBarItem(
                        selected = t == tab,
                        onClick = { state.selectTab(t) },
                        icon = { Icon(painterResource(t.icon), null) },
                        label = { Text(t.title) },
                    )
                }
            }
        },
        snackbarHost = { SnackbarHost(state.snackbar) },
    ) { padding ->
        val content = Modifier.padding(padding).consumeWindowInsets(padding)
        if (missing.isNotEmpty()) {
            SetupScreen(missing, content)
            return@Scaffold
        }
        tabStates.SaveableStateProvider(tab.name) { when (tab) {
            Tab.START -> StartScreen(
                activities = settings.activities,
                picked = settings.current,
                onPick = { state.saveSettings(settings.copy(activity = it.id)) },
                followRoute = settings.followRoute,
                routeLaps = settings.routeLaps,
                onRouteLaps = { state.saveSettings(settings.copy(routeLaps = it)) },
                routeLapsAuto = settings.routeLapsAuto,
                onRouteLapsAuto = { state.saveSettings(settings.copy(routeLapsAuto = it)) },
                timer = settings.workoutTimer,
                onTimer = { state.saveSettings(settings.copy(workoutTimer = it)) },
                onNoRoute = { state.saveSettings(settings.copy(followRoute = false)) },
                peripherals = peripherals.mapNotNull { it.status },
                gps = gps,
                backupError = state.backupError,
                onBackupProblem = { state.showSettings = true },
                update = state.update,
                onUpdate = { uris.openUri(releaseApkUrl(it)) },
                course = state.course,
                courseError = state.courseError,
                miles = miles,
                routes = state.routes.filter { it.name !in state.hiddenRoutes },
                onPickRoute = state::followRoute,
                onRenameRoute = state::renameRoute,
                onDeleteRoute = state::deleteRoute,
                onImportRoute = {
                    state.saveSettings(settings.copy(followRoute = true))
                    platform.pick(Pick.ROUTE)
                },
                onStart = state::start,
                modifier = content,
                map = map,
            )
            Tab.HISTORY -> HistoryScreen(
                runs = skiDays(state.history.filter { it.file !in state.hiddenRuns }, settings::isSki, TimeZone.currentSystemDefault()),
                miles = miles,
                settings = settings,
                importProblems = state.jobs.importProblems,
                onImportFolder = { platform.pick(Pick.RUN_FOLDER) },
                onShareRun = state::shareRun,
                onAttach = state::pickAttachments,
                onSaveAsRoute = state::saveAsRoute,
                onDelete = state::deleteRun,
                onOpen = { state.openRun = it },
                modifier = content,
            )
            Tab.STATS -> StatsScreen(
                runs = skiDays(state.history.filter { it.file !in state.hiddenRuns }, settings::isSki, TimeZone.currentSystemDefault()),
                skiAreas = state.skiAreas,
                miles = miles,
                settings = settings,
                onSettings = state::saveSettings,
                onImportFolder = { platform.pick(Pick.RUN_FOLDER) },
                onOpen = { state.openRun = it },
                modifier = content,
            )
        } }
    }
}
