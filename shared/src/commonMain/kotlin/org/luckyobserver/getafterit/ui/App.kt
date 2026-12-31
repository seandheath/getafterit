package org.luckyobserver.getafterit.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import org.luckyobserver.getafterit.Alerts
import androidx.compose.material3.TextButton
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import kotlinx.datetime.TimeZone
import org.jetbrains.compose.resources.painterResource
import org.luckyobserver.getafterit.metrics.skiDays
import org.luckyobserver.getafterit.resources.Res
import org.luckyobserver.getafterit.resources.ic_add
import org.luckyobserver.getafterit.resources.ic_logo
import org.luckyobserver.getafterit.resources.ic_settings
import kotlin.time.Clock
import org.luckyobserver.getafterit.metrics.ActivityDetail
import org.luckyobserver.getafterit.metrics.RunSummary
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
    val ready by tracker.ready.collectAsState()
    val saved by tracker.saved.collectAsState()
    val stats by tracker.stats.collectAsState()
    val fix by tracker.fix.collectAsState()
    val gps by tracker.gps.collectAsState()
    val trail by tracker.trail.collectAsState()
    // The watch can pick the activity too, so this follows the store rather than the app's own saves.
    val settings by state.store.flow.collectAsState()
    val peripherals = state.peripherals.map { it.view(settings) }
    // Each tab's saved state (History's period, filter and scroll) outlives a visit to an activity or another tab.
    val tabStates = rememberSaveableStateHolder()

    Alerts.message.collectAsState().value?.let { message ->
        AlertDialog(
            onDismissRequest = Alerts::dismiss,
            title = { Text("Something went wrong") },
            text = { Text(message) },
            confirmButton = { TextButton(onClick = Alerts::dismiss) { Text("OK") } },
        )
    }

    state.permissionCheck  // read so the setup list recomputes when it changes
    val missing = platform.missingSetup()
    // The GPS warms up while Start or Ready is in front, so an activity starts with a fix.
    val onStart = recording == null && missing.isEmpty() && !state.showSettings && state.openRun == null && (ready || state.tab == Tab.START)
    LifecycleStartEffect(onStart) {
        tracker.setWarm(onStart)
        onStopOrDispose { tracker.setWarm(false) }
    }
    val miles = settings.miles
    val uris = LocalUriHandler.current
    var shareTarget by remember { mutableStateOf<Pair<RunSummary, ActivityDetail?>?>(null) }
    LaunchedEffect(state.openRun?.file, state.showSettings, state.tab, recording != null || ready) { shareTarget = null }
    shareTarget?.let { (run, detail) ->
        ShareImages(run, detail, { state.loadDetail(run) }, miles, settings, state.tiles, state.pistes, { platform.shareImages(run.title, it) }) {
            shareTarget = null
        }
    }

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
                pistes = state.trailMaps.filter { it.name !in state.hiddenPistes },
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
                onDeletePistes = state::deletePistes,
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
                onDismissError = if (state.backup.state.collectAsState().value.leftOut) state.backup::dismissLeftOut else null,
            ),
            peripherals = peripherals,
            updateStatus = state.updateStatus,
            snackbar = state.snackbar,
            strap = StrapState(
                name = state.strapName,
                onPair = platform::pairStrap,
                onForget = {
                    platform.forgetStrap()
                    state.refreshStrap()
                },
                bluetooth = platform.canUseBluetooth(),
            ),
            onChange = state::editSettings,
            onBack = state::closeSettings,
        )
        return
    }
    state.openRun?.let { run ->
        val days = remember(state.history, settings) { skiDays(state.history, settings::isSki, TimeZone.currentSystemDefault()) }
        val area = remember(run, days, state.skiAreas, settings) {
            if (settings.isSki(run.activity)) {
                skiAreaDays(days.filter { settings.isSki(it.activity) }, state.skiAreas, settings.areaNames)
                    .firstOrNull { a -> a.days.any { it.file == run.file } }?.name
            } else null
        }
        val records = remember(run, days, settings) {
            val earlier = days.filter { it.activity == run.activity && it.startMs < run.startMs }
            recordsSet(run, earlier, settings.kindOf(run.activity), settings.effortsOf(run.activity))
        }
        ActivityScreen(
            run = run,
            area = area,
            records = records,
            miles = miles,
            settings = settings,
            tiles = state.tiles,
            pistes = state.pistes,
            load = { state.loadDetail(run) },
            mapPicture = { state.mapPicture(run, COVER_PX) },
            onBack = { state.openRun = null },
            onShare = { state.shareRun(run) },
            onShareImage = { shareTarget = run to it },
            onSaveAsRoute = { state.saveAsRoute(run) },
            onRename = { state.renameRun(run, it) },
            onChangeActivity = { state.changeActivity(run, it) },
            onBookmarks = { state.setBookmarks(run, it) },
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
    if (saved != null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                CircularProgressIndicator()
                Text("Saving…", style = MaterialTheme.typography.titleMedium)
            }
        }
        return
    }
    val map: MapSlot = { c, t, m -> PhoneMap(c, t, gps?.at, settings, state.tiles, state.pistes, m) }
    if (recording != null || ready) {
        // Back from Ready goes back to setting up.
        BackHandler(enabled = recording == null) { tracker.setReady(false) }
        RecordingScreen(
            ready = recording == null,
            onStart = state::start,
            onCancel = { tracker.setReady(false) },
            stats = stats,
            gps = gps,
            route = fix?.route,
            routeLaps = settings.routeLaps,
            course = state.course?.takeIf { settings.routeFollowed },
            trail = trail,
            miles = miles,
            clock24h = settings.clock24h,
            paused = recording?.paused == true,
            activity = settings.current,
            bookmarkNoteS = settings.bookmarkNoteS,
            stopHoldMs = settings.stopHoldMs,
            undoHoldMs = settings.undoHoldMs,
            onPause = tracker::setPaused,
            onStop = state::stop,
            onBookmark = tracker::bookmark,
            timer = settings.timer,
            onLap = { tracker.lap(Clock.System.now().toEpochMilliseconds()) },
            onDeleteLap = tracker::deleteLastLap,
            onDeleteBookmark = tracker::deleteLastBookmark,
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
        if (tab != Tab.START && !state.historyLoaded) {
            Box(content.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            return@Scaffold
        }
        val visibleDays = remember(state.history, state.hiddenRuns, settings) {
            skiDays(state.history.filter { it.file !in state.hiddenRuns }, settings::isSki, TimeZone.currentSystemDefault())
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
                onImportRoute = { platform.pick(Pick.ROUTE) },
                onReady = state::getReady,
                modifier = content,
                map = map,
            )
            Tab.HISTORY -> HistoryScreen(
                runs = visibleDays,
                miles = miles,
                settings = settings,
                importProblems = state.jobs.importProblems,
                onImportFolder = { platform.pick(Pick.RUN_FOLDER) },
                onShareRun = state::shareRun,
                onShareImage = { shareTarget = it to null },
                onAttach = state::pickAttachments,
                onTakePhoto = state::takePhoto,
                onSaveAsRoute = state::saveAsRoute,
                onChangeActivity = state::changeActivity,
                onDelete = state::deleteRun,
                onOpen = { state.openRun = it },
                mapPicture = { state.mapPicture(it, THUMB_PX) },
                modifier = content,
            )
            Tab.STATS -> StatsScreen(
                runs = visibleDays,
                skiAreas = state.skiAreas,
                miles = miles,
                settings = settings,
                onSettings = state::saveSettings,
                onImportFolder = { platform.pick(Pick.RUN_FOLDER) },
                onOpen = { state.openRun = it },
                mapPicture = { state.mapPicture(it, THUMB_PX) },
                modifier = content,
            )
        } }
    }
}
