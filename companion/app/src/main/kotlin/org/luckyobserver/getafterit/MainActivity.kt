package org.luckyobserver.getafterit

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.DocumentsContract
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.content.IntentCompat
import androidx.core.net.toUri
import androidx.lifecycle.lifecycleScope
import io.rebble.pebblekit2.client.DefaultPebbleInfoRetriever
import io.rebble.pebblekit2.client.PebbleInfoRetriever
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import java.io.File
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.xml.sax.SAXException
import java.io.IOException
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeParseException
import org.luckyobserver.getafterit.cdm.CdmManager
import org.luckyobserver.getafterit.course.CourseStore
import org.luckyobserver.getafterit.course.parseGpx
import org.luckyobserver.getafterit.hr.StrapStore
import org.luckyobserver.getafterit.ui.StrapState
import org.luckyobserver.getafterit.map.OfflineMap
import org.luckyobserver.getafterit.map.PisteMap
import org.luckyobserver.getafterit.metrics.ActivityDetail
import org.luckyobserver.getafterit.metrics.RunLibrary
import org.luckyobserver.getafterit.metrics.Track
import org.luckyobserver.getafterit.metrics.analyze
import org.luckyobserver.getafterit.metrics.skiDays
import org.luckyobserver.getafterit.metrics.readTracks
import org.luckyobserver.getafterit.ui.ActivityScreen
import org.luckyobserver.getafterit.ui.METERS_PER_MILE
import org.luckyobserver.getafterit.metrics.RunSummary
import org.luckyobserver.getafterit.ui.OfflineMapState
import org.luckyobserver.getafterit.settings.Settings
import org.luckyobserver.getafterit.settings.SettingsStore
import org.luckyobserver.getafterit.ui.SettingsScreen
import org.luckyobserver.getafterit.pebble.PebbleListenerService
import org.luckyobserver.getafterit.pebble.PebbleMessenger
import org.luckyobserver.getafterit.pebble.RunSession
import org.luckyobserver.getafterit.pebble.LiveRun
import org.luckyobserver.getafterit.ui.HistoryScreen
import org.luckyobserver.getafterit.ui.AppTheme
import org.luckyobserver.getafterit.ui.OverflowMenu
import org.luckyobserver.getafterit.ui.RecordingScreen
import org.luckyobserver.getafterit.ui.RoutesScreen
import org.luckyobserver.getafterit.ui.StartScreen
import org.luckyobserver.getafterit.ui.SetupItem
import org.luckyobserver.getafterit.ui.SetupScreen

/**
 * Single activity: the setup checklist while anything is missing, otherwise
 * the Ready screen, or the Running screen during a run; Settings via the gear.
 */
class MainActivity : ComponentActivity() {

    private var pebbleConnected by mutableStateOf(false)
    /** A run is in progress ([RunSession.active]); refreshed by a Compose tick. */
    private var runActive by mutableStateOf(false)
    private var runPaused by mutableStateOf(false)
    /** Mirrors [CdmManager.isPaired]; re-read on resume and after pairing. */
    private var paired by mutableStateOf(false)

    private var course by mutableStateOf<CourseStore.Saved?>(null)
    private var showSettings by mutableStateOf(false)
    private var tab by mutableStateOf(Tab.START)
    private var history by mutableStateOf<List<RunSummary>>(emptyList())
    /** The activity whose screen is open. */
    private var openRun by mutableStateOf<RunSummary?>(null)
    /** Files the last import couldn't read, one per line; null when it read them all. */
    private var importProblems by mutableStateOf<String?>(null)
    private var routes by mutableStateOf<List<CourseStore.Saved>>(emptyList())
    /** Routes and activity files deleted while their Undo is still offered. */
    private var hiddenRoutes by mutableStateOf(setOf<String>())
    private var hiddenRuns by mutableStateOf(setOf<String>())
    private val snackbar = SnackbarHostState()

    // Bumped whenever permissions may have changed, so the setup list recomputes.
    private var permissionCheck by mutableStateOf(0)
    private var courseError by mutableStateOf<String?>(null)

    /**
     * Cached info retriever. PebbleKitAndroid2 binds lazily on first call.
     * Note: per the library README, [PebbleInfoRetriever] works only when the
     * app is in the foreground — fine for Home, which is foreground-only.
     */
    private val infoRetriever: PebbleInfoRetriever by lazy {
        DefaultPebbleInfoRetriever(this)
    }

    /**
     * Runtime permission request handle for the dangerous permissions we need:
     *
     *  - **BLUETOOTH_CONNECT** (API 31+): required by PebbleKitAndroid2 for
     *    its IPC, and — crucially — required by Android 14+'s
     *    `connectedDevice` foreground-service-type check. Without it,
     *    `startForeground(... FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)`
     *    throws `SecurityException` and crashes the process the moment
     *    a run promotes PebbleListenerService.
     *
     * POST_NOTIFICATIONS is deliberately not requested. See the manifest
     * comment near the FOREGROUND_SERVICE block — Android's FGS contract
     * needs a Notification object, not a permission to *display* it.
     */
    private val runtimePermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        for ((perm, granted) in grants) {
            Log.d(TAG, "$perm granted=$granted")
        }
        permissionCheck++
    }

    // Android only grants background location in a request of its own, made
    // after foreground location; on 11+ it opens the "Allow all the time" page.
    private val backgroundLocationLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        Log.d(TAG, "ACCESS_BACKGROUND_LOCATION granted=$granted")
        permissionCheck++
    }

    private val importRunsLauncher = registerForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris -> if (uris.isNotEmpty()) importRuns(uris) }

    private val importFolderLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { tree -> if (tree != null) importRuns(trackFilesIn(tree)) }

    /** The GPX, KML and KMZ files directly inside the picked folder. */
    private fun trackFilesIn(tree: Uri): List<Uri> {
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        val columns = arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME)
        return contentResolver.query(children, columns, null, null, null)!!.use { c ->
            buildList {
                while (c.moveToNext()) {
                    if (c.getString(1).substringAfterLast('.').lowercase() in setOf("gpx", "kml", "kmz")) {
                        add(DocumentsContract.buildDocumentUriUsingTree(tree, c.getString(0)))
                    }
                }
            }
        }
    }

    // The files come from the user, so a bad one is reported on screen rather than crashing.
    private fun importRuns(uris: List<Uri>) {
        lifecycleScope.launch {
            val (summary, problems) = withContext(Dispatchers.IO) {
                var added = 0
                var skipped = 0
                val problems = mutableListOf<String>()
                for (uri in uris) {
                    val name = CourseStore.displayName(this@MainActivity, uri)
                    try {
                        val result = contentResolver.openInputStream(uri)!!.use { RunLibrary.import(this@MainActivity, name, it) }
                        added += result.added
                        skipped += result.skipped
                    } catch (e: IllegalArgumentException) {
                        problems += "$name: ${e.message}"
                    } catch (e: IOException) {
                        problems += "$name: ${e.message}"
                    } catch (e: SAXException) {
                        problems += "$name isn't valid XML: ${e.message}"
                    } catch (e: DateTimeParseException) {
                        problems += "$name has a time it can't read: ${e.parsedString}"
                    }
                }
                "Imported $added, skipped $skipped already here." to problems.joinToString("\n").ifEmpty { null }
            }
            importProblems = problems
            refreshHistory()
            snackbar.showSnackbar(summary)
        }
    }

    private suspend fun refreshHistory() {
        history = withContext(Dispatchers.IO) { RunLibrary.all(this@MainActivity) }
    }

    private suspend fun refreshRoutes() {
        routes = withContext(Dispatchers.IO) { CourseStore.library(this@MainActivity) }
    }

    private fun selectTab(t: Tab) {
        tab = t
        lifecycleScope.launch {
            when (t) {
                Tab.ROUTES -> refreshRoutes()
                Tab.HISTORY -> refreshHistory()
                Tab.START -> {}
            }
        }
    }

    /** Says [what] was deleted and offers Undo; true if the snackbar went without Undo, so the delete stands. */
    private suspend fun deleteStands(what: String): Boolean =
        snackbar.showSnackbar("Deleted $what", actionLabel = "Undo", duration = SnackbarDuration.Short) != SnackbarResult.ActionPerformed

    /** Hides the route at once and deletes it unless Undo is tapped. */
    private fun deleteRoute(name: String) {
        hiddenRoutes = hiddenRoutes + name
        lifecycleScope.launch {
            if (deleteStands(name)) {
                withContext(Dispatchers.IO) { CourseStore.delete(this@MainActivity, name) }
                course = CourseStore.get(this@MainActivity)
                refreshRoutes()
            }
            hiddenRoutes = hiddenRoutes - name
        }
    }

    private fun deleteRun(run: RunSummary) {
        hiddenRuns = hiddenRuns + run.parts
        lifecycleScope.launch {
            if (deleteStands(run.title)) {
                withContext(Dispatchers.IO) { run.parts.forEach { RunLibrary.delete(this@MainActivity, it) } }
                refreshHistory()
            }
            hiddenRuns = hiddenRuns - run.parts.toSet()
        }
    }

    private val openCourseLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> if (uri != null) loadCourse(uri) }

    private var offlineMap by mutableStateOf<OfflineMap.Stored?>(null)
    private var offlineTheme by mutableStateOf<OfflineMap.Stored?>(null)
    private var offlineStatus by mutableStateOf<String?>(null)
    private var pistes by mutableStateOf<OfflineMap.Stored?>(null)

    private val openMapLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> if (uri != null) importOffline("map") { OfflineMap.importMap(this, uri) } }

    private val openThemeLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> if (uri != null) importOffline("style") { OfflineMap.importTheme(this, uri) } }

    private val openPistesLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> if (uri != null) importOffline("trail map") { PisteMap.import(this, uri) } }

    // The files come from the user, so a bad one is reported on screen rather than crashing.
    private fun importOffline(what: String, import: () -> Unit) {
        offlineStatus = "Importing $what…"
        lifecycleScope.launch {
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
            refreshOfflineNames()
        }
    }

    private fun refreshOfflineNames() {
        offlineMap = OfflineMap.storedMap(this)
        offlineTheme = OfflineMap.storedTheme(this)
        pistes = PisteMap.stored(this)
    }

    /**
     * Receives the CDM pairing dialog's result. On RESULT_OK the
     * association exists and Android grants the background exemption for our
     * UID. Refresh [paired] so the Home screen updates.
     */
    private var strapName by mutableStateOf<String?>(null)

    private val strapPairingLauncher = registerForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        // Android 13+ delivers the strap through the association callback instead.
        CdmManager.strapFromResult(result.data)?.let { (address, name) -> strapChosen(address, name) }
    }

    private fun strapChosen(address: String, name: String?) {
        StrapStore.save(this, address, name)
        runOnUiThread {
            strapName = StrapStore.name(this)
            settingsChanged()
        }
    }

    /** Tell the service to re-check the mode and strap after a change. */
    private fun settingsChanged() {
        startService(Intent(this, PebbleListenerService::class.java).setAction(PebbleListenerService.ACTION_SETTINGS_CHANGED))
    }

    // Read again every second, as the watch can pick the activity too; first read in onCreate.
    private var settings by mutableStateOf(Settings())

    private fun saveSettings(next: Settings) {
        SettingsStore.save(this, next)
        settings = next
        lifecycleScope.launch { PebbleMessenger.send(this@MainActivity, next.toWatch()) }
        settingsChanged()
    }

    private val pairingLauncher = registerForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        val ok = result.resultCode == RESULT_OK
        Log.d(TAG, "CDM pairing dialog result: ok=$ok")
        paired = CdmManager.isPaired(this)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        settings = SettingsStore.get(this)
        // targetSdk=35 forces edge-to-edge on Android 15+ (no opt-out via
        // setDecorFitsSystemWindows — that's a no-op when enforced). Insets
        // are consumed at the screen level via WindowInsets.safeDrawing in
        // HomeScreen / FirstLaunchScreen.
        enableEdgeToEdge()
        refreshRunState()
        paired = CdmManager.isPaired(this)
        course = CourseStore.get(this)
        strapName = StrapStore.name(this)
        refreshOfflineNames()
        handleCourseIntent(intent)

        setContent {
            AppTheme {
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    AppContent()
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refreshRunState()
        paired = CdmManager.isPaired(this)
        permissionCheck++
        refreshPebbleConnection()
    }

    /**
     * What still needs doing, each asked for only when the user taps it
     * (Android's guidance: request in context, say why). Empty when ready.
     */
    private fun missingSetup(): List<SetupItem> {
        val bluetooth = Build.VERSION.SDK_INT < 31 || isGranted(Manifest.permission.BLUETOOTH_CONNECT)
        val location = isGranted(Manifest.permission.ACCESS_FINE_LOCATION)
        return buildList {
            if (!bluetooth) add(SetupItem(
                "Allow Bluetooth", "Get After It talks to your watch through the Pebble app.", "Allow",
            ) { runtimePermissionLauncher.launch(arrayOf(Manifest.permission.BLUETOOTH_CONNECT)) })
            if (!location) add(SetupItem(
                "Allow location", "Records your run and shows where you are on the watch map.", "Allow",
            ) {
                runtimePermissionLauncher.launch(
                    arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION),
                )
            })
            if (!isGranted(Manifest.permission.ACCESS_BACKGROUND_LOCATION)) add(SetupItem(
                "Allow location all the time",
                "Your phone is usually locked while you use the watch. Choose \"Allow all the time\".",
                "Open setting", enabled = location,
            ) { backgroundLocationLauncher.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION) })
            // GrapheneOS lets the user switch network access off per app.
            if (!isGranted(Manifest.permission.INTERNET)) add(SetupItem(
                "Allow network", "Map tiles are downloaded from the internet. Turn on Network in the app's permissions.",
                "Open app settings",
            ) {
                startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
            })
            if (!paired) add(SetupItem(
                "Pair the watch for background access",
                "Lets the watch start and stop runs while this app is closed.",
                "Pair", enabled = bluetooth,
            ) { requestPairing() })
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleCourseIntent(intent)
    }

    /** A GPX opened or shared from another app. */
    private fun handleCourseIntent(intent: Intent?) {
        val uri = when (intent?.action) {
            Intent.ACTION_VIEW -> intent.data
            Intent.ACTION_SEND -> IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
            else -> null
        } ?: return
        loadCourse(uri)
    }

    // The file comes from the user, so a bad one is reported on screen rather than crashing.
    private fun loadCourse(uri: Uri) {
        try {
            CourseStore.load(this, uri)
            courseError = null
            saveSettings(settings.copy(routeLaps = 1))
        } catch (e: IllegalArgumentException) {
            courseError = e.message
        } catch (e: IOException) {
            courseError = e.message
        } catch (e: SAXException) {
            courseError = "Not a GPX file: ${e.message}"
        }
        course = CourseStore.get(this)
        lifecycleScope.launch { refreshRoutes() }
    }

    private fun isGranted(permission: String): Boolean =
        ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED

    /**
     * Probe [PebbleInfoRetriever.getConnectedWatches] for the current
     * connection state. The retriever returns a [kotlinx.coroutines.flow.Flow];
     * we take the first emission and update [pebbleConnected]. WorkerThread
     * annotation requires us to call from a background dispatcher.
     */
    private fun refreshPebbleConnection() {
        lifecycleScope.launch {
            val watches = try {
                withContext(Dispatchers.IO) {
                    infoRetriever.getConnectedWatches().firstOrNull().orEmpty()
                }
            } catch (e: Exception) {
                Log.d(TAG, "getConnectedWatches failed (Pebble app not reachable?)", e)
                emptyList()
            }
            pebbleConnected = watches.isNotEmpty()
        }
    }

    /** Driven by the Home screen "Pair Pebble for background access" button. */
    private fun requestPairing() {
        val dispatched = CdmManager.requestPairing(this, pairingLauncher)
        if (!dispatched) {
            // The bonded Pebble wasn't found — usually because the user
            // hasn't completed the Pebble Android app's pairing flow yet.
            // The logcat warning from CdmManager carries the cause.
            Log.w(TAG, "CDM pairing not dispatched (Pebble not bonded yet?)")
        }
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    private fun AppContent() {
        val stats by LiveRun.stats.collectAsState()
        val route by LiveRun.route.collectAsState()
        val trail by LiveRun.trail.collectAsState()
        var nowMs by remember { mutableStateOf(System.currentTimeMillis()) }

        // 1 Hz tick to keep [runActive] in sync with [RunSession] while
        // MainActivity is foreground. RunSession is a @Volatile singleton and
        // not Compose-observable on its own; this is the cheapest way to flip
        // between the Start and Recording screens when the watch starts or stops a run.
        LaunchedEffect(Unit) {
            var tick = 0
            while (true) {
                delay(1000)
                nowMs = System.currentTimeMillis()
                refreshRunState()
                settings = SettingsStore.get(this@MainActivity)
                if (++tick % 5 == 0) refreshPebbleConnection()
            }
        }

        permissionCheck  // read so the setup list recomputes when it changes
        val missing = missingSetup()
        val miles = SettingsStore.get(this).miles

        if (showSettings) {
            SettingsScreen(
                initial = SettingsStore.get(this),
                offline = OfflineMapState(
                    map = offlineMap,
                    theme = offlineTheme,
                    status = offlineStatus,
                    onPickMap = { openMapLauncher.launch(arrayOf("*/*")) },
                    onPickTheme = { openThemeLauncher.launch(arrayOf("*/*")) },
                    onClearTheme = {
                        OfflineMap.clearTheme(this)
                        refreshOfflineNames()
                    },
                    onOpenPage = { startActivity(Intent(Intent.ACTION_VIEW, it.toUri())) },
                    pistes = pistes,
                    onPickPistes = { openPistesLauncher.launch(arrayOf("*/*")) },
                    onClearPistes = {
                        PisteMap.clear(this)
                        refreshOfflineNames()
                    },
                ),
                strap = StrapState(
                    name = strapName,
                    onPair = { CdmManager.requestStrapPairing(this, strapPairingLauncher, ::strapChosen) },
                    onForget = {
                        StrapStore.clear(this)
                        strapName = null
                        settingsChanged()
                    },
                ),
                onChange = { saved ->
                    SettingsStore.save(this, saved)
                    settings = saved
                    lifecycleScope.launch { PebbleMessenger.send(this@MainActivity, saved.toWatch()) }
                    settingsChanged()
                },
                onBack = { showSettings = false },
            )
            return
        }
        openRun?.let { run ->
            ActivityScreen(
                run = run,
                miles = miles,
                settings = settings,
                load = { loadDetail(run) },
                onBack = { openRun = null },
                onShare = { shareRun(run) },
                onSaveAsRoute = { saveAsRoute(run) },
                onRename = { title ->
                    lifecycleScope.launch {
                        withContext(Dispatchers.IO) { run.parts.forEach { RunLibrary.rename(this@MainActivity, it, title) } }
                        openRun = run.copy(title = title)
                        refreshHistory()
                    }
                },
                onChangeActivity = { activity ->
                    lifecycleScope.launch {
                        withContext(Dispatchers.IO) { run.parts.forEach { RunLibrary.setActivity(this@MainActivity, it, activity) } }
                        openRun = run.copy(activity = activity)
                        refreshHistory()
                    }
                },
                onDelete = {
                    openRun = null
                    deleteRun(run)
                },
            )
            return
        }
        if (runActive) {
            RecordingScreen(
                stats = stats,
                route = route,
                routeLaps = settings.routeLaps,
                course = course,
                trail = trail,
                nowMs = nowMs,
                miles = miles,
                paused = runPaused,
                activity = settings.current,
                onStop = ::onStopTapped,
                onSettings = { showSettings = true },
            )
            return
        }

        BackHandler(enabled = missing.isEmpty() && tab != Tab.START) { selectTab(Tab.START) }
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text(if (missing.isNotEmpty()) "Set up Get After It" else tab.title) },
                    navigationIcon = {
                        if (missing.isNotEmpty() || tab == Tab.START) {
                            Image(painterResource(R.drawable.ic_logo), null, modifier = Modifier.padding(horizontal = 12.dp).size(36.dp))
                        }
                    },
                    actions = {
                        if (missing.isEmpty() && tab == Tab.ROUTES) {
                            IconButton(onClick = { openCourseLauncher.launch(arrayOf("*/*")) }) {
                                Icon(painterResource(R.drawable.ic_add), "Import GPX")
                            }
                        }
                        if (missing.isEmpty() && tab == Tab.HISTORY) {
                            OverflowMenu("Import", listOf(
                                "Import folder" to { importFolderLauncher.launch(null) },
                                "Import files" to { importRunsLauncher.launch(arrayOf("*/*")) },
                            ))
                        }
                        IconButton(onClick = { showSettings = true }) { Icon(painterResource(R.drawable.ic_settings), "Settings") }
                    },
                )
            },
            bottomBar = {
                if (missing.isEmpty()) NavigationBar {
                    for (t in Tab.entries) {
                        NavigationBarItem(
                            selected = t == tab,
                            onClick = { selectTab(t) },
                            icon = { Icon(painterResource(t.icon), null) },
                            label = { Text(t.title) },
                        )
                    }
                }
            },
            snackbarHost = { SnackbarHost(snackbar) },
        ) { padding ->
            val content = Modifier.padding(padding).consumeWindowInsets(padding)
            if (missing.isNotEmpty()) {
                SetupScreen(missing, content)
                return@Scaffold
            }
            when (tab) {
                Tab.START -> StartScreen(
                    activities = settings.watchActivities,
                    picked = settings.current,
                    onPick = { saveSettings(settings.copy(activity = it.id)) },
                    followRoute = settings.followRoute,
                    routeLaps = settings.routeLaps,
                    onRouteLaps = { saveSettings(settings.copy(routeLaps = it)) },
                    onNoRoute = { saveSettings(settings.copy(followRoute = false)) },
                    watchConnected = pebbleConnected,
                    course = course,
                    courseError = courseError,
                    miles = miles,
                    savedRoutes = { CourseStore.library(this) },
                    onPickRoute = {
                        CourseStore.pick(this, it)
                        course = CourseStore.get(this)
                        courseError = null
                        saveSettings(settings.copy(followRoute = true, routeLaps = 1))
                    },
                    onImportRoute = {
                        saveSettings(settings.copy(followRoute = true))
                        openCourseLauncher.launch(arrayOf("*/*"))
                    },
                    onStart = ::onStartTapped,
                    modifier = content,
                )
                Tab.ROUTES -> RoutesScreen(
                    routes = routes.filter { it.name !in hiddenRoutes },
                    loaded = course?.name,
                    miles = miles,
                    onImport = { openCourseLauncher.launch(arrayOf("*/*")) },
                    onUse = {
                        CourseStore.pick(this, it)
                        course = CourseStore.get(this)
                        courseError = null
                        saveSettings(settings.copy(routeLaps = 1))
                    },
                    onRename = { from, to ->
                        CourseStore.rename(this, from, to)
                        course = CourseStore.get(this)
                        lifecycleScope.launch { refreshRoutes() }
                    },
                    onDelete = ::deleteRoute,
                    modifier = content,
                )
                Tab.HISTORY -> HistoryScreen(
                    runs = skiDays(history.filter { it.file !in hiddenRuns }, settings::isSki, ZoneId.systemDefault()),
                    miles = miles,
                    settings = settings,
                    importProblems = importProblems,
                    onImportFolder = { importFolderLauncher.launch(null) },
                    onShareRun = ::shareRun,
                    onSaveAsRoute = ::saveAsRoute,
                    onDelete = ::deleteRun,
                    onOpen = { openRun = it },
                    modifier = content,
                )
            }
        }
    }

    /** Opens the watchapp and starts the run through the service, as the watch's hold does. */
    private fun onStartTapped() {
        lifecycleScope.launch { PebbleMessenger.startWatchapp(this@MainActivity) }
        startService(Intent(this, PebbleListenerService::class.java)
            .setAction(PebbleListenerService.ACTION_START))
    }

    /** Offers a saved run's GPX (each part's, for a ski day) to other apps (Strava, Files...). */
    private fun shareRun(run: RunSummary) {
        val uris = run.parts.map { FileProvider.getUriForFile(this, "$packageName.files", File(RunLibrary.dir(this), it)) }
        val send = (if (uris.size == 1) Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris.single())
            else Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris)))
            .setType("application/gpx+xml")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        startActivity(Intent.createChooser(send, run.title))
    }

    /** A ski day's parts are analyzed as one track, the time between them a pause. */
    private suspend fun loadDetail(run: RunSummary): ActivityDetail = withContext(Dispatchers.IO) {
        val tracks = run.parts.map { name ->
            val file = File(RunLibrary.dir(this@MainActivity), name)
            var track: Track? = null
            file.inputStream().use { input -> readTracks(file.name, input) { if (track == null) track = it } }
            track!!
        }
        val track = tracks.first().copy(segments = tracks.flatMap { it.segments })
        val settings = SettingsStore.get(this@MainActivity)
        analyze(track, if (settings.miles) METERS_PER_MILE else 1000.0, settings.zoneStarts(LocalDate.now()))
    }

    /** Adds a recorded activity's track to the saved routes, to follow later. */
    private fun saveAsRoute(run: RunSummary) {
        lifecycleScope.launch {
            val message = withContext(Dispatchers.IO) {
                try {
                    val points = run.parts.flatMap { File(RunLibrary.dir(this@MainActivity), it).inputStream().use { input -> parseGpx(input) } }
                    CourseStore.save(this@MainActivity, run.title, points)
                    "Saved ${run.title} to the saved routes."
                } catch (e: IllegalArgumentException) {
                    "Can't save ${run.title} as a route: ${e.message}"
                }
            }
            snackbar.showSnackbar(message)
        }
    }

    /** Stops through the service so it also leaves the foreground and forgets the run. */
    private fun onStopTapped() {
        Log.d(TAG, "Stop Run → PebbleListenerService.ACTION_STOP")
        startService(Intent(this, PebbleListenerService::class.java)
            .setAction(PebbleListenerService.ACTION_STOP))
    }

    private fun refreshRunState() {
        runActive = RunSession.active(this)
        runPaused = RunSession.paused(this)
    }

    private enum class Tab(val title: String, val icon: Int) {
        START("Start", R.drawable.ic_play_circle),
        ROUTES("Routes", R.drawable.ic_route),
        HISTORY("History", R.drawable.ic_history),
    }

    companion object {
        private const val TAG = "MainActivity"
    }
}
