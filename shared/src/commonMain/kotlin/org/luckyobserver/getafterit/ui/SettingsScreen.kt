package org.luckyobserver.getafterit.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import org.jetbrains.compose.resources.painterResource
import org.luckyobserver.getafterit.resources.Res
import org.luckyobserver.getafterit.resources.ic_arrow_back
import org.luckyobserver.getafterit.resources.ic_chevron_right
import org.luckyobserver.getafterit.resources.ic_drag_handle
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.zIndex
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.rememberDatePickerState
import org.luckyobserver.getafterit.settings.HR_ZONES
import org.luckyobserver.getafterit.settings.BOOKMARK_NOTE_S
import org.luckyobserver.getafterit.settings.MAF_ADJUSTMENTS
import org.luckyobserver.getafterit.settings.STOP_HOLD_MS
import org.luckyobserver.getafterit.settings.ZoneMethod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant
import kotlinx.datetime.todayIn
import kotlin.time.Clock
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import org.luckyobserver.getafterit.metrics.Efforts
import org.luckyobserver.getafterit.metrics.STANDARD_EFFORTS
import org.luckyobserver.getafterit.metrics.PaceFilter
import org.luckyobserver.getafterit.settings.ACTIVITY_PALETTE
import org.luckyobserver.getafterit.settings.Activity
import org.luckyobserver.getafterit.settings.PhoneStat
import org.luckyobserver.getafterit.settings.SummaryStat
import org.luckyobserver.getafterit.settings.defaultSummary
import org.luckyobserver.getafterit.settings.defaultPhoneScreens
import org.luckyobserver.getafterit.settings.PhoneScreen
import org.luckyobserver.getafterit.settings.RouteShow
import org.luckyobserver.getafterit.settings.ActivitySection
import org.luckyobserver.getafterit.settings.StatsSection
import org.luckyobserver.getafterit.settings.STARTER_ACTIVITIES
import org.luckyobserver.getafterit.settings.PHONE_SCREEN_STATS
import org.luckyobserver.getafterit.resources.ic_more_vert
import org.luckyobserver.getafterit.resources.ic_favorite
import org.luckyobserver.getafterit.resources.ic_history
import org.luckyobserver.getafterit.resources.ic_landscape
import org.luckyobserver.getafterit.resources.ic_play_circle
import org.luckyobserver.getafterit.resources.ic_settings
import org.luckyobserver.getafterit.resources.ic_stats
import org.luckyobserver.getafterit.resources.ic_watch
import org.jetbrains.compose.resources.DrawableResource
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Surface
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.IconButton
import org.luckyobserver.getafterit.settings.Kind
import org.luckyobserver.getafterit.peripheral.PeripheralView
import org.luckyobserver.getafterit.settings.Settings
import org.luckyobserver.getafterit.settings.TILES_CUSTOM
import org.luckyobserver.getafterit.settings.TILES_OFFLINE
import org.luckyobserver.getafterit.settings.TILE_SOURCE_NAMES
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import org.luckyobserver.getafterit.Alerts


/** An imported file: its name, size and when it was imported. */
class StoredFile(val name: String, val bytes: Long, val importedMs: Long)

private fun importedOn(f: StoredFile) =
    formatDay(Instant.fromEpochMilliseconds(f.importedMs).toLocalDateTime(TimeZone.currentSystemDefault()).date, full = false)
private const val DAY_MS = 86_400_000L
// The watch's zone arc colors in src/c/main.c: VividCerulean, IslamicGreen, ChromeYellow, Orange, Red.
private val ZONE_COLORS = listOf(0xFF00AAFF, 0xFF00AA00, 0xFFFFAA00, 0xFFFF5500, 0xFFFF0000).map { it.toInt() }

/**
 * The backup folder's name, null without one; why writing to it failed; how a pick or restore went.
 */
class BackupState(
    val folder: String?,
    val error: String?,
    /** Changes are still being copied to the folder. */
    val copying: Boolean,
    /** Bytes copied of the files being copied, and their total; null when no files are. */
    val progress: Pair<Long, Long>?,
    /** Bytes in the folder in all, and in its archive; null until counted. */
    val size: Pair<Long, Long>?,
    val status: String?,
    /** A picked folder to confirm: restoring from it if [askRestore], else backing up over the backup it holds. */
    val ask: String?,
    val askRestore: Boolean,
    val onPick: () -> Unit,
    val onStop: () -> Unit,
    /** Picks a folder to restore from. */
    val onRestore: () -> Unit,
    val onAnswer: (Boolean) -> Unit,
    /** Clears the error, when it's one the user may dismiss. */
    val onDismissError: (() -> Unit)?,
)

/** The paired chest strap and the actions that change it. */
class StrapState(val name: String?, val onPair: () -> Unit, val onForget: () -> Unit, val bluetooth: Boolean = true)

/** The imported offline map and style, and the actions that change them. */
class OfflineMapState(
    val map: StoredFile?,
    val theme: StoredFile?,
    val status: String?,
    val onPickMap: () -> Unit,
    val onPickTheme: () -> Unit,
    val onClearTheme: () -> Unit,
    val onOpenPage: (String) -> Unit,
    /** The imported ski trail maps, drawn on ski activities' maps. */
    val pistes: List<StoredFile>,
    val onPickPistes: () -> Unit,
    val pistesDownloading: Boolean,
    /** MB so far, or null while it checks for a new build, of about [pistesTotalMb]. */
    val pistesDoneMb: Long?,
    val pistesTotalMb: Int,
    /** Downloaded, and drawing the trail maps from the files. */
    val pistesBuilding: Boolean,
    val pistesDownloadResult: String?,
    /** Bytes the downloaded OpenSkiMap files take, kept for details the trail maps leave out. */
    val openSkiMapKept: Long,
    val onDownloadPistes: () -> Unit,
    val onCancelPistesDownload: () -> Unit,
    val onRenamePistes: (String, String) -> Unit,
    val onDeletePistes: (String) -> Unit,
)

/**
 * Settings apply as they change: [onChange] gets every edit that passes [Settings.problem].
 * An activity row opens that activity's page.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    initial: Settings,
    offline: OfflineMapState,
    backup: BackupState,
    strap: StrapState,
    peripherals: List<PeripheralView>,
    updateStatus: String,
    snackbar: SnackbarHostState,
    onChange: (Settings) -> Unit,
    onBack: () -> Unit,
) {
    // Keyed on the saved settings so a restore shows; they equal [s] after each edit is saved.
    var s by remember(initial) { mutableStateOf(initial) }
    var topic by rememberSaveable { mutableStateOf<String?>(null) }  // the title of the topic whose page is open
    var page by rememberSaveable { mutableStateOf<String?>(null) }  // the id of the activity whose page is open
    var unsaved by rememberSaveable { mutableStateOf<String?>(null) }  // a just-added activity, until Save or Discard
    var discarding by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope { Alerts.handler }
    val openActivity = page?.let { id -> s.activities.firstOrNull { it.id == id } }
    LaunchedEffect(page, openActivity) {
        if (page != null && openActivity == null) {
            page = null
            unsaved = null
            discarding = false
        }
    }
    val problem = s.problem()
        ?: "Pick an offline map file first.".takeIf { s.tileSource == TILES_OFFLINE && offline.map == null }
        ?: peripherals.firstNotNullOfOrNull { it.problem(s) }
    LaunchedEffect(s, problem) { if (problem == null && s != initial) onChange(s) }

    val back = {
        when {
            openActivity != null && page == unsaved -> discarding = true
            openActivity != null -> page = null
            topic != null -> topic = null
            else -> onBack()
        }
    }
    val save: () -> Unit = {
        val name = s.activities.firstOrNull { it.id == unsaved }?.name
        unsaved = null
        page = null
        if (name != null) scope.launch { snackbar.showSnackbar("$name added") }
    }
    // Each page opens at its top; the topic list keeps its place for coming back.
    val listScroll = rememberScrollState()
    val pageScroll = rememberSaveable(topic, page, saver = ScrollState.Saver) { ScrollState(0) }
    BackHandler(onBack = back)
    Scaffold(
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text(openActivity?.name ?: topic ?: "Settings") },
                navigationIcon = { IconButton(onClick = back) { Icon(painterResource(Res.drawable.ic_arrow_back), "Back") } },
                actions = { if (openActivity != null && page == unsaved) TextButton(onClick = save) { Text("Save") } },
            )
        },
    ) { padding ->
        Column(Modifier.padding(padding).verticalScroll(if (topic == null) listScroll else pageScroll).padding(bottom = 16.dp)) {
            problem?.let {
                Text(
                    it,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)
                        .clip(MaterialTheme.shapes.medium).background(MaterialTheme.colorScheme.errorContainer).padding(16.dp),
                )
            }
            when (openActivity) {
                null -> if (topic == null) Overview(s, offline, backup, strap, peripherals) { topic = it }
                else Topic(
                    topic!!, s, offline, backup, strap, peripherals, updateStatus, onEdit = { s = it },
                    onOpenActivity = { page = it }, onAdded = { page = it; unsaved = it },
                )
                else -> ActivityPage(
                    openActivity,
                    s.miles,
                    canDelete = s.activities.size > 1,
                    onEdit = { a -> s = s.withActivity(a) },
                    onDelete = {
                        page = null
                        unsaved = null
                        s = s.without(openActivity.id)
                    },
                )
            }
            if (openActivity != null && page == unsaved) {
                Button(onClick = save, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) { Text("Save") }
            }
        }
    }
    val pendingDiscard = unsaved?.let { id -> s.activities.firstOrNull { it.id == id } }
    if (discarding && pendingDiscard != null) {
        AlertDialog(
            onDismissRequest = { discarding = false },
            title = { Text("Discard new activity?") },
            text = { Text("${pendingDiscard.name} won't be added.") },
            confirmButton = {
                TextButton(onClick = {
                    discarding = false
                    unsaved = null
                    page = null
                    s = s.without(pendingDiscard.id)
                }) { Text("Discard") }
            },
            dismissButton = { TextButton(onClick = { discarding = false }) { Text("Keep editing") } },
        )
    }
}

/** The bookmark note dialog's countdowns on offer, in seconds; 0 waits. */

private const val GENERAL = "General"
private const val ZONES = "Heart rate zones"
private const val ACTIVITIES = "Activities"
private const val STATS = "Stats sections"
private const val STRAP = "Heart rate strap"
private const val MAP = "Map"
private const val BACKUP = "Backup"

/** A row for each topic saying how it's set, the ones that can stop working with their status; a tap opens its page. */
@Composable
private fun Overview(
    s: Settings, offline: OfflineMapState, backup: BackupState, strap: StrapState, peripherals: List<PeripheralView>, onOpen: (String) -> Unit,
) {
    val accent = MaterialTheme.colorScheme.primary
    val today = Clock.System.todayIn(TimeZone.currentSystemDefault())
    Group {
        val week = formatDate(LocalDate(2026, 12, 6 + (s.weekStart ?: firstDayOfWeek().isoDayNumber)), "EEEE")
        TopicRow(Res.drawable.ic_settings, accent, GENERAL,
            "${if (s.miles) "Miles" else "Kilometres"} · ${if (s.clock24h) "24-hour" else "12-hour"} · weeks from $week", onOpen = onOpen)
        val method = when (s.zoneMethod) {
            ZoneMethod.AGE -> "From age"
            ZoneMethod.PERCENT -> "% of max"
            ZoneMethod.BPM -> "Fixed bpm"
            ZoneMethod.MAF -> "MAF"
        }
        if (s.zonesFromAge && s.birthDate == null) {
            TopicRow(Res.drawable.ic_favorite, Color(ZONE_COLORS[4]), ZONES, "$method · birth date not set", Status.BROKEN, onOpen = onOpen)
        } else {
            val max = s.maxHrOn(today)
            TopicRow(Res.drawable.ic_favorite, Color(ZONE_COLORS[4]), ZONES, "$method · max $max bpm", onOpen = onOpen) {
                ZoneBar(s.zoneStarts(today), max)
            }
        }
        TopicRow(Res.drawable.ic_play_circle, accent, ACTIVITIES, "${s.activities.size} activities", onOpen = onOpen) {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                s.activities.forEach { Box(Modifier.size(12.dp).clip(CircleShape).background(Color(it.color))) }
            }
        }
        val all = StatsSection.entries.size
        TopicRow(Res.drawable.ic_stats, accent, STATS,
            if (s.statsSections.size == all) "All $all shown" else "${s.statsSections.size} of $all shown", onOpen = onOpen)
    }
    Group {
        for (p in peripherals) {
            val status = p.status
            TopicRow(Res.drawable.ic_watch, accent, p.name, status?.headline ?: "Off",
                status?.let { if (it.working) Status.WORKING else Status.BROKEN }, onOpen = onOpen)
        }
        val (strapText, strapStatus) = when {
            !s.strapHr -> "Off" to null
            !strap.bluetooth -> "Allow Bluetooth" to Status.BROKEN
            strap.name == null -> "No strap paired" to Status.BROKEN
            else -> strap.name to Status.WORKING
        }
        TopicRow(Res.drawable.ic_favorite, accent, STRAP, strapText, strapStatus, onOpen = onOpen)
    }
    Group {
        val trails = when (offline.pistes.size) {
            0 -> "no trail maps"
            1 -> "1 trail map"
            else -> "${offline.pistes.size} trail maps"
        }
        val noMap = s.tileSource == TILES_OFFLINE && offline.map == null
        TopicRow(Res.drawable.ic_landscape, accent, MAP,
            if (noMap) "No offline map file" else "${TILE_SOURCE_NAMES[s.tileSource]} · $trails", Status.BROKEN.takeIf { noMap }, onOpen = onOpen)
        val (state, status) = backupStatus(backup)
        TopicRow(Res.drawable.ic_history, accent, BACKUP, backup.folder?.let { "$state · $it" } ?: state, status, onOpen = onOpen)
    }
}

/** How the backup stands, in a few words. */
private fun backupStatus(b: BackupState) = when {
    b.folder == null -> "Not set up" to Status.UNUSED
    b.error != null -> "Not working" to Status.BROKEN
    b.copying -> "Backing up…" to Status.IN_PROGRESS
    else -> "Up to date" to Status.WORKING
}

/** A topic in [Overview]: its icon, [title], and [summary] in its [status] color with a dot, or plain without one. */
@Composable
private fun TopicRow(
    icon: DrawableResource, tint: Color, title: String, summary: String, status: Status? = null,
    onOpen: (String) -> Unit, extra: (@Composable () -> Unit)? = null,
) {
    val color = status?.color ?: tint
    Row(
        Modifier.fillMaxWidth().clickable { onOpen(title) }.padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Box(Modifier.size(40.dp).clip(CircleShape).background(color.copy(alpha = 0.15f)), Alignment.Center) {
            Icon(painterResource(icon), null, Modifier.size(22.dp), tint = color)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                status?.let { StatusDot(it) }
                Text(summary, style = MaterialTheme.typography.bodyMedium, color = status?.color ?: MaterialTheme.colorScheme.onSurfaceVariant)
            }
            extra?.invoke()
        }
        Icon(painterResource(Res.drawable.ic_chevron_right), null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** The zones as a bar, each as wide as its heart rates, from zone 1's start to [max]. */
@Composable
private fun ZoneBar(starts: List<Int>, max: Int) {
    Row(Modifier.fillMaxWidth().height(8.dp).clip(CircleShape)) {
        starts.forEachIndexed { i, z ->
            Box(Modifier.weight(((starts.getOrNull(i + 1) ?: max) - z).coerceAtLeast(1).toFloat()).fillMaxHeight().background(Color(ZONE_COLORS[i])))
        }
    }
}

/** The page of the topic titled [title], as its row in [Overview] names it. */
@Composable
private fun Topic(
    title: String, s: Settings, offline: OfflineMapState, backup: BackupState, strap: StrapState, peripherals: List<PeripheralView>,
    updateStatus: String, onEdit: (Settings) -> Unit, onOpenActivity: (String) -> Unit, onAdded: (String) -> Unit,
) = when (title) {
    GENERAL -> Group {
        ChoiceRow("Units", listOf("Kilometres", "Miles"), if (s.miles) 1 else 0) { onEdit(s.copy(miles = it == 1)) }
        ChoiceRow("Clock", listOf("12-hour", "24-hour"), if (s.clock24h) 1 else 0) { onEdit(s.copy(clock24h = it == 1)) }
        // 2026-12-07 is a Monday, so day n of that week is ISO day n.
        val weekdays = (1..7).map { formatDate(LocalDate(2026, 12, 6 + it), "EEEE") }
        ChoiceRow("Weeks start on", listOf("The phone's first day (${formatDate(LocalDate(2026, 12, 6 + firstDayOfWeek().isoDayNumber), "EEEE")})") + weekdays,
            s.weekStart ?: 0) { onEdit(s.copy(weekStart = it.takeIf { it > 0 })) }
        ChoiceRow("Ski seasons start", (1..12).map { "${formatDate(LocalDate(2026, it, 1), "MMMM")} 1" }, s.skiSeasonMonth - 1) {
            onEdit(s.copy(skiSeasonMonth = it + 1))
        }
        ChoiceRow("Bookmark note", BOOKMARK_NOTE_S.map { if (it == 0) "Waits for you" else "Adds it without one after $it s" },
            BOOKMARK_NOTE_S.indexOf(s.bookmarkNoteS)) { onEdit(s.copy(bookmarkNoteS = BOOKMARK_NOTE_S[it])) }
        NumberRow("Hold to stop", "${s.stopHoldMs} ms", s.stopHoldMs, "ms", STOP_HOLD_MS) {
            onEdit(s.copy(stopHoldMs = it))
        }
        NumberRow("Hold to undo a lap or bookmark", "${s.undoHoldMs} ms", s.undoHoldMs, "ms", STOP_HOLD_MS) {
            onEdit(s.copy(undoHoldMs = it))
        }
        SwitchRow("Check GitHub for updates", updateStatus, s.updateCheck) { onEdit(s.copy(updateCheck = it)) }
    }

    ZONES -> Group { ZoneRows(s, Clock.System.todayIn(TimeZone.currentSystemDefault()), onEdit) }
    ACTIVITIES -> Group { Activities(s, onEdit, onOpenActivity, onAdded) }
    STATS -> Group { SectionRows(StatsSection.entries, s.statsSections, { it.label }) { onEdit(s.copy(statsSections = it)) } }
    STRAP -> Group {
        SwitchRow("Use a chest strap", "Heart rate from a Bluetooth strap", s.strapHr) {
            onEdit(s.copy(strapHr = it))
        }
        if (s.strapHr) {
            if (!strap.bluetooth) {
                ListItem(
                    headlineContent = { Text("Allow Bluetooth") },
                    supportingContent = { Text("Tap to allow Bluetooth for your chest strap", color = Status.BROKEN.color) },
                    leadingContent = { StatusDot(Status.BROKEN) },
                    modifier = Modifier.clickable(onClick = strap.onPair),
                )
            } else {
                ListItem(
                    headlineContent = { Text(strap.name ?: "No strap paired") },
                    supportingContent = {
                        if (strap.name == null) Text("Wear it, then tap to pair", color = Status.BROKEN.color)
                        else Text("Tap to pair another")
                    },
                    leadingContent = { StatusDot(if (strap.name == null) Status.BROKEN else Status.WORKING) },
                    trailingContent = strap.name?.let { { TextButton(onClick = strap.onForget) { Text("Forget") } } },
                    modifier = Modifier.clickable(onClick = strap.onPair),
                )
            }
        }
    }

    MAP -> Group {
        ChoiceRow("Map tiles", TILE_SOURCE_NAMES, s.tileSource) { onEdit(s.copy(tileSource = it)) }
        when (s.tileSource) {
            TILES_OFFLINE -> OfflineDownloads(offline)
            TILES_CUSTOM -> OutlinedTextField(
                value = s.customTileUrl,
                onValueChange = { onEdit(s.copy(customTileUrl = it.trim())) },
                label = { Text("Tile URL") },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            )
            else -> Hint("Downloads as you go and keeps what you've seen")
        }
        OfflineFiles(offline, inUse = s.tileSource == TILES_OFFLINE)
        SkiTrailMaps(offline)
        // How the last map, style or trail map import went, under both as either can be hidden.
        offline.status?.let { Hint(it) }
    }

    BACKUP -> Group {
        BackupRows(backup)
        val mapBytes = (listOfNotNull(offline.map, offline.theme) + offline.pistes).sumOf { it.bytes }
        val mapSize = formatFileSize(mapBytes)
        SwitchRow("Back up offline maps", "Maps, styles and ski maps · $mapSize", s.backupMaps) {
            onEdit(s.copy(backupMaps = it))
        }
        SwitchRow(
            "Protect the backup folder",
            "Archives replaced or deleted files" +
                (backup.size?.let { " · ${formatFileSize(it.second)}" } ?: ""),
            s.protectBackup,
        ) { onEdit(s.copy(protectBackup = it)) }
    }
    else -> Group { peripherals.first { it.name == title }.settingsGroup(s, onEdit) }
}

/** The backup folder with how it stands: not set up, failing, copying or up to date. */
@Composable
private fun BackupRows(b: BackupState) {
    val (word, status) = backupStatus(b)
    val state = when {
        b.folder == null -> "$word: tap to pick a folder"
        b.error != null -> "$word: ${b.error}"
        else -> word
    }
    Hint("Copies activities, routes and settings to a folder")
    ListItem(
        headlineContent = { Text(b.folder ?: "No backup folder") },
        supportingContent = {
            Column {
                Text(state, color = status.color)
                b.onDismissError?.let { TextButton(onClick = it) { Text("Dismiss") } }
                if (b.copying && b.error == null) {
                    val p = b.progress
                    ProgressBar(p?.let { (done, total) -> if (total > 0) done.toFloat() / total else 1f }) {
                        "${formatFileSize(p!!.first)} of ${formatFileSize(p.second)}"
                    }
                }
                b.size?.let { Text("Backup size: ${formatFileSize(it.first)}") }
            }
        },
        leadingContent = { StatusDot(status) },
        trailingContent = { if (b.folder == null) TextButton(onClick = b.onPick) { Text("Pick") } else TextButton(onClick = b.onStop) { Text("Stop") } },
        modifier = Modifier.clickable(onClick = b.onPick),
    )
    ActionRow("Restore from a backup", "Adds its activities and routes, replaces settings", b.onRestore)
    b.status?.let { Hint(it) }
    val folder = b.ask ?: return
    AlertDialog(
        onDismissRequest = { b.onAnswer(false) },
        title = { Text(if (b.askRestore) "Restore from $folder?" else "Back up to $folder?") },
        text = {
            Text(
                if (b.askRestore) "Adds its activities and routes and replaces this phone's settings."
                else "It holds a backup; its settings will be replaced with this phone's.",
            )
        },
        confirmButton = { TextButton(onClick = { b.onAnswer(true) }) { Text(if (b.askRestore) "Restore" else "Back up here") } },
        dismissButton = { TextButton(onClick = { b.onAnswer(false) }) { Text("Cancel") } },
    )
}

/** A bar filled to [fraction] with its percent and [label] on it; without a fraction, one that runs. */
@Composable
private fun ProgressBar(fraction: Float?, label: () -> String) {
    val bar = Modifier.fillMaxWidth().height(28.dp).clip(CircleShape)
    if (fraction == null) {
        LinearProgressIndicator(bar)
        return
    }
    Box(contentAlignment = Alignment.Center) {
        // Light fill and track, so the text reads over both.
        LinearProgressIndicator(
            { fraction }, bar, color = MaterialTheme.colorScheme.primaryContainer,
            trackColor = MaterialTheme.colorScheme.surfaceContainerHighest, gapSize = 0.dp, drawStopIndicator = {},
        )
        Text("${(fraction * 100).toInt()}% · ${label()}",
            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
    }
}

/** The trail maps, each to rename or delete (with Undo) like a route, and a row to add another. */
@Composable
private fun SkiTrailMaps(o: OfflineMapState) {
    var renaming by remember { mutableStateOf<String?>(null) }
    val shown = o.pistes
    SubHeading("Ski trail maps")
    Hint("Runs and lifts for no signal, from OpenSkiMap or a GeoJSON file")
    for (m in shown) {
        ListItem(
            headlineContent = { Text(m.name) },
            supportingContent = {
                Text("${formatFileSize(m.bytes)} · imported ${importedOn(m)}")
            },
            leadingContent = { StatusDot(Status.WORKING) },
            trailingContent = {
                OverflowMenu("More for ${m.name}", listOf("Rename" to { renaming = m.name }, "Delete" to { o.onDeletePistes(m.name) }))
            },
        )
    }
    if (shown.isEmpty()) {
        ListItem(
            headlineContent = { Text("OpenSnowMap (online)") },
            supportingContent = { Text("No trail maps on this phone") },
            leadingContent = { StatusDot(Status.UNUSED) },
        )
    }
    if (o.pistesDownloading) {
        ListItem(
            headlineContent = {
                // The total is the files' approximate size, so the count can pass it a little.
                ProgressBar(o.pistesDoneMb?.let { (it.toFloat() / o.pistesTotalMb).coerceAtMost(1f) }) {
                    "${o.pistesDoneMb} of ${o.pistesTotalMb} MB"
                }
            },
            supportingContent = if (o.pistesBuilding) {
                { Text("Downloaded. Building the trail maps…") }
            } else null,
            trailingContent = { TextButton(onClick = o.onCancelPistesDownload) { Text("Cancel") } },
        )
    } else {
        ActionRow(
            "Download from OpenSkiMap",
            if (o.openSkiMapKept > 0) "Runs, lifts and ski areas worldwide · ${formatFileSize(o.openSkiMapKept)} kept"
            else "Runs, lifts and ski areas worldwide, about ${OPENSKIMAP_FILES.sumOf { it.aboutMb }} MB: best on Wi-Fi",
            o.onDownloadPistes,
        )
        o.pistesDownloadResult?.let { Hint(it) }
    }
    ActionRow("Add a trail map", "A .geojson file", o.onPickPistes)
    renaming?.let { from ->
        RenameDialog("Rename trail map", from, taken = o.pistes.map { it.name }, onDismiss = { renaming = null }) { to ->
            o.onRenamePistes(from, to)
            renaming = null
        }
    }
}

/** The activities in order, each with its color and base; drag to reorder, tap to open. */
@Composable
private fun Activities(s: Settings, onEdit: (Settings) -> Unit, onOpenActivity: (String) -> Unit, onAdded: (String) -> Unit) {
    Hint("Drag to reorder")
    // The drag runs across recompositions as the list reorders, so it reads the latest settings.
    val latest by rememberUpdatedState(s)
    val edit by rememberUpdatedState(onEdit)
    var dragging by remember { mutableStateOf<String?>(null) }
    var dragY by remember { mutableFloatStateOf(0f) }  // the dragged row's offset from its slot
    var rowPx by remember { mutableIntStateOf(1) }
    s.activities.forEach { a -> key(a.id) {
        ListItem(
            headlineContent = { Text(a.name) },
            supportingContent = {
                Text(
                    if (a.kind == Kind.WORKOUT) "Workout · heart rate and time"
                    else if (a.kind == Kind.SKI) "Ski · runs and lifts" else "GPS · track and route",
                )
            },
            leadingContent = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        painterResource(Res.drawable.ic_drag_handle), "Drag to reorder ${a.name}",
                        Modifier.pointerInput(a.id) {
                            detectDragGestures(
                                onDragStart = {
                                    dragging = a.id
                                    dragY = 0f
                                },
                                onDragEnd = { dragging = null },
                                onDragCancel = { dragging = null },
                            ) { change, amount ->
                                change.consume()
                                dragY += amount.y
                                // Past half a row, swap with the neighbour and keep the finger's offset from the new slot.
                                val list = latest.activities
                                val i = list.indexOfFirst { it.id == a.id }
                                val to = when {
                                    dragY > rowPx / 2f && i < list.lastIndex -> i + 1
                                    dragY < -rowPx / 2f && i > 0 -> i - 1
                                    else -> return@detectDragGestures
                                }
                                dragY -= (to - i) * rowPx
                                edit(latest.copy(activities = list.toMutableList().apply { add(to, removeAt(i)) }))
                            }
                        },
                    )
                    Swatch(a.color, selected = false, Modifier.padding(start = 12.dp).size(24.dp))
                }
            },
            modifier = Modifier
                .onSizeChanged { rowPx = it.height }
                .zIndex(if (dragging == a.id) 1f else 0f)
                .graphicsLayer { translationY = if (dragging == a.id) dragY else 0f; shadowElevation = if (dragging == a.id) 8f else 0f }
                .clickable { onOpenActivity(a.id) },
        )
    } }
    // Adding picks the activity to copy, then names the copy.
    var picking by remember { mutableStateOf(false) }
    var copying by remember { mutableStateOf<Activity?>(null) }
    ActionRow("Add activity", "A copy of one you have, to change") { picking = true }
    if (picking) {
        ChoiceDialog("Copy", s.activities.map { it.name }, -1, onDismiss = { picking = false }) {
            picking = false
            copying = s.activities[it]
        }
    }
    copying?.let { from ->
        RenameDialog("New activity", "", taken = s.activities.map { it.name }, onDismiss = { copying = null }, action = "Add") { name ->
            // An activity renamed but not yet saved can still hold this name as its id; a clash gets a number.
            val trimmed = name.trim()
            val id = generateSequence(1) { it + 1 }.map { if (it == 1) trimmed else "$trimmed $it" }.first { c -> s.activities.none { it.id == c } }
            val color = ACTIVITY_PALETTE[s.activities.size % ACTIVITY_PALETTE.size]
            onEdit(s.copy(activities = s.activities + from.copy(id = id, name = name, color = color, copiedFrom = from.name)))
            copying = null
            onAdded(id)
        }
    }
}

@Composable
private fun OfflineDownloads(o: OfflineMapState) {
    Hint("Maps for no signal, from OpenAndroMaps")
    ActionRow("Download maps", "openandromaps.org") { o.onOpenPage("https://www.openandromaps.org/en/downloads") }
    ActionRow("Download the Elevate style", "openandromaps.org") { o.onOpenPage("https://www.openandromaps.org/en/legend/elevate-mountain-hike-theme") }
}

/** The offline map and style stored on the phone; shown whenever there are any, so they're never forgotten. */
@Composable
private fun OfflineFiles(o: OfflineMapState, inUse: Boolean) {
    if (!inUse && o.map == null && o.theme == null) return
    fun describe(kind: String, f: StoredFile) =
        "$kind · ${formatFileSize(f.bytes)} · imported ${importedOn(f)}"
    SubHeading("Offline files on this phone")
    if (!inUse) Hint("Not in use: pick Offline map file under Map tiles")
    ListItem(
        headlineContent = { Text(o.map?.name ?: "No map file") },
        supportingContent = {
            if (o.map != null) Text(describe("Map", o.map))
            else Text("Tap to pick a .map or .zip", color = if (inUse) Status.BROKEN.color else Color.Unspecified)
        },
        leadingContent = {
            StatusDot(if (o.map == null && inUse) Status.BROKEN else if (o.map != null && inUse) Status.WORKING else Status.UNUSED)
        },
        trailingContent = { TextButton(onClick = o.onPickMap) { Text(if (o.map == null) "Pick" else "Replace") } },
        modifier = Modifier.clickable(onClick = o.onPickMap),
    )
    ListItem(
        headlineContent = { Text(o.theme?.name ?: "Built-in style") },
        supportingContent = { Text(o.theme?.let { describe("Style", it) } ?: "No contours · tap to pick a style .zip") },
        leadingContent = { StatusDot(if (o.theme != null && inUse) Status.WORKING else Status.UNUSED) },
        trailingContent = {
            if (o.theme == null) TextButton(onClick = o.onPickTheme) { Text("Pick") }
            else TextButton(onClick = o.onClearTheme) { Text("Use built-in") }
        },
        modifier = Modifier.clickable(onClick = o.onPickTheme),
    )
}

/** [a] replacing the activity with its id. */
private fun Settings.withActivity(a: Activity) = copy(activities = activities.map { if (it.id == a.id) a else it })

/** Without the activity [id]; when it was picked, the top one is used instead. */
private fun Settings.without(id: String) = copy(activities = activities.filter { it.id != id }, activity = activity.takeIf { it != id })

/** One activity: its name, base, color and options. */
@Composable
private fun ActivityPage(a: Activity, miles: Boolean, canDelete: Boolean, onEdit: (Activity) -> Unit, onDelete: () -> Unit) {
    Group("Activity") { ActivityOptions(a, miles, onEdit) }
    Group("Phone screens") { PhoneScreens(a, onEdit) }
    Group("Summary") { SummaryStats(a, onEdit) }
    if (a.kind == Kind.GPS) Group("Best efforts") { BestEffortRows(a, miles, onEdit) }
    Group("Sections") { SectionRows(ActivitySection.entries, a.sections, { it.label }) { onEdit(a.copy(sections = it)) } }
    TextButton(
        enabled = canDelete, onClick = onDelete,
        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Text(if (canDelete) "Delete activity" else "Delete activity (one is needed)")
    }
}

@Composable
private fun ActivityOptions(a: Activity, miles: Boolean, onEdit: (Activity) -> Unit) {
    OutlinedTextField(
        value = a.name,
        onValueChange = { onEdit(a.copy(name = it)) },
        label = { Text("Name") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
    )
    ChoiceRow("Base", listOf("GPS: records a track or follows a route", "Workout: heart rate and time", "Ski: a track split into runs and lifts"), a.kind.ordinal) {
        val kind = Kind.entries[it]
        // The screens start over, since the old ones may show stats the new base doesn't have. Standing in a lift line
        // is stopped; elsewhere auto-pause starts off.
        val pause = if (kind == Kind.SKI) PaceFilter.STOPPED_MPS else PaceFilter.NEVER_STOPPED_MPS
        val base = STARTER_ACTIVITIES.first { it.kind == kind }.id
        onEdit(a.copy(kind = kind, base = base, screens = defaultPhoneScreens(kind), summary = defaultSummary(kind), autoPauseMps = pause))
    }
    ColorRow("Color", a.color) { onEdit(a.copy(color = it)) }
    if (a.kind == Kind.GPS) {
        AutoPauseRow(a.autoPauseMps, miles) { onEdit(a.copy(autoPauseMps = it)) }
        TopSpeedRow(a.topSpeedMps, miles) { onEdit(a.copy(topSpeedMps = it)) }
        StopRows(a, miles, onEdit)
    }
    if (a.kind == Kind.WORKOUT) {
        SwitchRow("Enter distance after the workout", "As on a treadmill or an indoor bike: asked when it stops, for its average pace and speed", a.askDistance) {
            onEdit(a.copy(askDistance = it))
        }
    }
}

/** The [shown] of [all] sections in order, each moved or hidden from its menu; then the hidden, each to show again. */
@Composable
private fun <T> SectionRows(all: List<T>, shown: List<T>, label: (T) -> String, onSet: (List<T>) -> Unit) {
    shown.forEachIndexed { n, section ->
        ListItem(
            headlineContent = { Text(label(section)) },
            trailingContent = {
                var menu by remember { mutableStateOf(false) }
                Box {
                    IconButton(onClick = { menu = true }) { Icon(painterResource(Res.drawable.ic_more_vert), "${label(section)} options") }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        fun swap(other: Int) = shown.toMutableList().also { it[n] = shown[other]; it[other] = section }
                        DropdownMenuItem({ Text("Move up") }, enabled = n > 0, onClick = { menu = false; onSet(swap(n - 1)) })
                        DropdownMenuItem({ Text("Move down") }, enabled = n < shown.lastIndex, onClick = { menu = false; onSet(swap(n + 1)) })
                        DropdownMenuItem({ Text("Hide") }, onClick = { menu = false; onSet(shown - section) })
                    }
                }
            },
        )
    }
    for (section in all - shown.toSet()) {
        ListItem(
            headlineContent = { Text(label(section), color = MaterialTheme.colorScheme.onSurfaceVariant) },
            supportingContent = { Text("Hidden") },
            trailingContent = { TextButton(onClick = { onSet(shown + section) }) { Text("Show") } },
        )
    }
}

/** The distances and climbs Stats ranks this activity's best efforts over: the standard ones and any added. */
@Composable
private fun BestEffortRows(a: Activity, miles: Boolean, onEdit: (Activity) -> Unit) {
    val mine = a.bestEfforts
    val all = STANDARD_EFFORTS + mine
    @Composable
    fun row(label: String, on: Boolean, set: (Boolean) -> Unit) = ListItem(
        headlineContent = { Text(label) },
        trailingContent = { Checkbox(on, onCheckedChange = set) },
        modifier = Modifier.clickable { set(!on) },
    )
    for (m in all.distancesM) {
        row(distanceLabel(m), m in mine.distancesM) { on ->
            onEdit(a.copy(bestEfforts = mine.copy(distancesM = if (on) (mine.distancesM + m).sorted() else mine.distancesM - m)))
        }
    }
    for (m in all.climbsM) {
        row("${formatElevation(m.toLong(), miles)} of climbing", m in mine.climbsM) { on ->
            onEdit(a.copy(bestEfforts = mine.copy(climbsM = if (on) (mine.climbsM + m).sorted() else mine.climbsM - m)))
        }
    }
    var adding by remember { mutableStateOf(false) }
    ActionRow("Add distance", "Any other, such as a local race's") { adding = true }
    if (adding) EffortDistanceDialog(miles, onDismiss = { adding = false }) { m ->
        onEdit(a.copy(bestEfforts = mine + Efforts(listOf(m), emptyList())))
    }
}

/** A distance for best efforts, typed in miles or km and kept in whole metres. */
@Composable
private fun EffortDistanceDialog(miles: Boolean, onDismiss: () -> Unit, onAdd: (Int) -> Unit) {
    val unitM = if (miles) METERS_PER_MILE else 1000.0
    var text by remember { mutableStateOf("") }
    val m = text.toDoubleOrNull()?.let { (it * unitM).roundToInt() }?.takeIf { it in 100..1_000_000 }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add distance") },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                singleLine = true,
                suffix = { Text(if (miles) "mi" else "km") },
                isError = text.isNotEmpty() && m == null,
                supportingText = { if (text.isNotEmpty() && m == null) Text("100 m to 1000 km") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            )
        },
        confirmButton = {
            TextButton(enabled = m != null, onClick = {
                onAdd(m!!)
                onDismiss()
            }) { Text("Add") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** The recording screen's stat screens: each laid out as it shows, a slot tapped to pick its stat. */
@Composable
private fun PhoneScreens(a: Activity, onEdit: (Activity) -> Unit) {
    val screens = a.screens
    fun set(to: List<PhoneScreen>) = onEdit(a.copy(screens = to))
    val choices = PhoneStat.entries.filter { a.kind in it.kinds }
    var choosing by remember { mutableStateOf<Pair<Int, Int>?>(null) }  // screen and slot being picked
    choosing?.let { (screen, slot) ->
        ChoiceDialog("Stat", choices.map { it.label }, choices.indexOf(screens[screen].stats[slot]), onDismiss = { choosing = null }) { i ->
            set(screens.mapIndexed { n, sc -> if (n == screen) sc.copy(stats = sc.stats.mapIndexed { k, st -> if (k == slot) choices[i] else st }) else sc })
            choosing = null
        }
    }
    var showing by remember { mutableStateOf<Int?>(null) }  // the screen whose route setting is being picked
    showing?.let { n ->
        ChoiceDialog("Shows", RouteShow.entries.map { it.label }, screens[n].show.ordinal, onDismiss = { showing = null }) { i ->
            set(screens.mapIndexed { k, sc -> if (k == n) sc.copy(show = RouteShow.entries[i]) else sc })
            showing = null
        }
    }
    screens.forEachIndexed { n, screen ->
        val stats = screen.stats
        OutlinedCard(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 16.dp)) {
                Column(Modifier.weight(1f)) {
                    Text("Screen ${n + 1}", style = MaterialTheme.typography.titleSmall)
                    val notes = listOfNotNull(screen.show.label.takeIf { a.kind == Kind.GPS }, "Stats only".takeIf { screen.statsOnly })
                    if (notes.isNotEmpty()) Text(notes.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                var menu by remember { mutableStateOf(false) }
                Box {
                    IconButton(onClick = { menu = true }) { Icon(painterResource(Res.drawable.ic_more_vert), "Screen ${n + 1} options") }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        fun swap(other: Int) = screens.toMutableList().also { it[n] = screens[other]; it[other] = screens[n] }
                        DropdownMenuItem({ Text("Move up") }, enabled = n > 0, onClick = { menu = false; set(swap(n - 1)) })
                        DropdownMenuItem({ Text("Move down") }, enabled = n < screens.lastIndex, onClick = { menu = false; set(swap(n + 1)) })
                        if (a.kind == Kind.GPS) DropdownMenuItem({ Text("Shows…") }, onClick = { menu = false; showing = n })
                        if (a.kind != Kind.WORKOUT) DropdownMenuItem(
                            { Text(if (screen.statsOnly) "Show the map" else "Stats only, no map") },
                            onClick = { menu = false; set(screens.mapIndexed { k, sc -> if (k == n) sc.copy(statsOnly = !sc.statsOnly) else sc }) },
                        )
                        DropdownMenuItem(
                            { Text(if (screens.size > 1) "Delete" else "Delete (one is needed)") }, enabled = screens.size > 1,
                            onClick = { menu = false; set(screens.filterIndexed { i, _ -> i != n }) },
                        )
                    }
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp)) {
                @Composable
                fun slot(k: Int, modifier: Modifier) = Surface(
                    shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = modifier.clickable { choosing = n to k },
                ) {
                    Text(stats[k].label, style = if (k == 0) MaterialTheme.typography.titleLarge else MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = if (k == 0) 16.dp else 10.dp))
                }
                slot(0, Modifier.fillMaxWidth())
                for (row in 1 until PHONE_SCREEN_STATS step 2) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    slot(row, Modifier.weight(1f))
                    slot(row + 1, Modifier.weight(1f))
                }
            }
        }
    }
    TextButton(onClick = { set(screens + listOf(screens.last())) }, modifier = Modifier.padding(horizontal = 12.dp)) {
        Text("Add screen")
    }
}

/** The finished activity's summary: its stats in order, each tapped to change it, moved or removed from its menu. */
@Composable
private fun SummaryStats(a: Activity, onEdit: (Activity) -> Unit) {
    val stats = a.summary
    fun set(to: List<SummaryStat>) = onEdit(a.copy(summary = to))
    val choices = SummaryStat.entries.filter { a.kind in it.kinds }
    var choosing by remember { mutableStateOf<Int?>(null) }  // the slot being picked; stats.size adds one
    choosing?.let { slot ->
        ChoiceDialog("Stat", choices.map { it.label }, choices.indexOf(stats.getOrNull(slot)), onDismiss = { choosing = null }) { i ->
            set(if (slot == stats.size) stats + choices[i] else stats.mapIndexed { k, st -> if (k == slot) choices[i] else st })
            choosing = null
        }
    }
    stats.forEachIndexed { n, stat ->
        ListItem(
            headlineContent = { Text(stat.label) },
            trailingContent = {
                var menu by remember { mutableStateOf(false) }
                Box {
                    IconButton(onClick = { menu = true }) { Icon(painterResource(Res.drawable.ic_more_vert), "${stat.label} options") }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        fun swap(other: Int) = stats.toMutableList().also { it[n] = stats[other]; it[other] = stat }
                        DropdownMenuItem({ Text("Move up") }, enabled = n > 0, onClick = { menu = false; set(swap(n - 1)) })
                        DropdownMenuItem({ Text("Move down") }, enabled = n < stats.lastIndex, onClick = { menu = false; set(swap(n + 1)) })
                        DropdownMenuItem(
                            { Text(if (stats.size > 1) "Delete" else "Delete (one is needed)") }, enabled = stats.size > 1,
                            onClick = { menu = false; set(stats.filterIndexed { i, _ -> i != n }) },
                        )
                    }
                }
            },
            modifier = Modifier.clickable { choosing = n },
        )
    }
    TextButton(onClick = { choosing = stats.size }, modifier = Modifier.padding(horizontal = 12.dp)) { Text("Add stat") }
}

/** Auto-pause below a recommended speed, one typed in, or never; set in m/s, shown and typed in km/h or mph. */
@Composable
private fun AutoPauseRow(mps: Double, miles: Boolean, onSet: (Double) -> Unit) {
    val presets = listOf(PaceFilter.STOPPED_MPS to "run, bike", PaceFilter.HIKING_STOPPED_MPS to "hike, walk")
    val options = presets.map { (v, use) -> "Below ${formatSpeedMps(v, miles)} ($use)" } + "Custom speed" + "Never"
    val custom = presets.size
    val selected = when {
        mps == PaceFilter.NEVER_STOPPED_MPS -> custom + 1
        presets.any { it.first == mps } -> presets.indexOfFirst { it.first == mps }
        else -> custom
    }
    var choosing by remember { mutableStateOf(false) }
    var typing by remember { mutableStateOf(false) }
    ListItem(
        headlineContent = { Text("Auto-pause") },
        supportingContent = {
            Text(if (mps == PaceFilter.NEVER_STOPPED_MPS) "Never" else "Below ${formatSpeedMps(mps, miles)}", color = MaterialTheme.colorScheme.primary)
        },
        modifier = Modifier.clickable { choosing = true },
    )
    if (choosing) {
        ChoiceDialog("Auto-pause", options, selected, onDismiss = { choosing = false }) {
            choosing = false
            when (it) {
                custom -> typing = true
                custom + 1 -> onSet(PaceFilter.NEVER_STOPPED_MPS)
                else -> onSet(presets[it].first)
            }
        }
    }
    if (typing) SpeedDialog("Auto-pause below", mps, PaceFilter.MAX_SPEED_MPS.toDouble(), miles, onDismiss = { typing = false }, onSet = onSet)
}

/** When live pace shows stopped: under the speed, within the distance, for the time, all at once. */
@Composable
private fun StopRows(a: Activity, miles: Boolean, onEdit: (Activity) -> Unit) {
    var typing by remember { mutableStateOf(false) }
    ListItem(
        headlineContent = { Text("Stopped below") },
        supportingContent = {
            Column {
                Text(formatSpeedMps(a.stopMps, miles), color = MaterialTheme.colorScheme.primary)
                Text("Live pace shows --:-- once the GPS speed stays under this and you move less than the distance below, for the time below")
            }
        },
        modifier = Modifier.clickable { typing = true },
    )
    if (typing) SpeedDialog("Stopped below", a.stopMps, PaceFilter.MAX_SPEED_MPS.toDouble(), miles, onDismiss = { typing = false }) {
        onEdit(a.copy(stopMps = it))
    }
    val perM = if (miles) FEET_PER_METER else 1.0
    NumberRow("Stopped within", formatElevation(a.stopDistM.roundToLong(), miles), (a.stopDistM * perM).roundToInt(),
        if (miles) "ft" else "m", if (miles) 3..150 else 1..50) { onEdit(a.copy(stopDistM = it / perM)) }
    NumberRow("Stopped for", "${a.stopWindowS} s", a.stopWindowS, "s", 2..30) { onEdit(a.copy(stopWindowS = it)) }
}

/** The fastest a GPS fix can imply before it's dropped as a glitch; set in m/s, shown and typed in km/h or mph. */
@Composable
private fun TopSpeedRow(mps: Double, miles: Boolean, onSet: (Double) -> Unit) {
    var typing by remember { mutableStateOf(false) }
    ListItem(
        headlineContent = { Text("Top speed") },
        supportingContent = {
            Column {
                Text(formatSpeedMps(mps, miles), color = MaterialTheme.colorScheme.primary)
                Text("GPS fixes any faster are dropped as glitches")
            }
        },
        modifier = Modifier.clickable { typing = true },
    )
    if (typing) SpeedDialog("Top speed", mps, PaceFilter.SKI_MAX_SPEED_MPS.toDouble(), miles, onDismiss = { typing = false }, onSet = onSet)
}

/** A speed typed in km/h or mph, above 0 and up to [maxMps]; [onSet] gets it in m/s. */
@Composable
private fun SpeedDialog(title: String, mps: Double, maxMps: Double, miles: Boolean, onDismiss: () -> Unit, onSet: (Double) -> Unit) {
    val unitMps = (if (miles) METERS_PER_MILE else 1000.0) / 3600
    var text by remember { mutableStateOf(if (mps > 0) (mps / unitMps).fixed(1) else "") }
    val entered = text.toDoubleOrNull()?.takeIf { it > 0 && it * unitMps <= maxMps }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                singleLine = true,
                suffix = { Text(if (miles) "mph" else "km/h") },
                isError = entered == null,
                supportingText = { if (entered == null) Text("Above 0, up to ${formatSpeedMps(maxMps, miles)}") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            )
        },
        confirmButton = {
            TextButton(enabled = entered != null, onClick = {
                onSet(entered!! * unitMps)
                onDismiss()
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
fun Group(title: String? = null, content: @Composable ColumnScope.() -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        if (title != null) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp))
            HorizontalDivider(Modifier.padding(top = 8.dp), color = MaterialTheme.colorScheme.outlineVariant)
        }
        content()
        Spacer(Modifier.height(8.dp))
    }
}

/** A heading inside a [Group]. */
@Composable
private fun SubHeading(title: String) {
    Text(title.uppercase(), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp))
}

/** A row that does something when tapped rather than holding a setting: in the accent color, with a chevron. */
@Composable
private fun ActionRow(title: String, subtitle: String?, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(title, color = MaterialTheme.colorScheme.primary) },
        supportingContent = subtitle?.let { { Text(it) } },
        trailingContent = { Icon(painterResource(Res.drawable.ic_chevron_right), null, tint = MaterialTheme.colorScheme.primary) },
        modifier = Modifier.clickable(onClick = onClick),
    )
}

/** A row that only shows something worked out from other settings: dimmed, as tapping it does nothing. */
@Composable
private fun ReadOnlyRow(title: String, value: String) {
    ListItem(
        headlineContent = { Text(title, color = MaterialTheme.colorScheme.onSurfaceVariant) },
        supportingContent = { Text(value, color = MaterialTheme.colorScheme.onSurfaceVariant) },
    )
}

/** How a setting stands, for peripherals' groups too, in the one color used for it throughout Settings. */
enum class Status(val color: Color) {
    WORKING(Color(0xFF2E7D32)),
    IN_PROGRESS(Color(0xFF1E88E5)),
    BROKEN(Color(0xFFC62828)),
    UNUSED(Color(0xFFEF6C00)),
}

@Composable
fun StatusDot(status: Status) {
    Box(Modifier.size(8.dp).clip(CircleShape).background(status.color))
}

/** Like [Hint], in red: something here needs fixing. */
@Composable
fun Callout(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = Status.BROKEN.color,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
}

@Composable
private fun Hint(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
}

@Composable
fun SwitchRow(title: String, summary: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = summary?.let { { Text(it) } },
        trailingContent = { Switch(checked = checked, onCheckedChange = null) },
        modifier = Modifier.selectable(selected = checked, role = Role.Switch) { onChange(!checked) },
    )
}

/** A setting with one of [options]; the row shows the current one and opens a dialog to change it. */
@Composable
private fun ChoiceRow(title: String, options: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    var choosing by remember { mutableStateOf(false) }
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = { Text(options[selected], color = MaterialTheme.colorScheme.primary) },
        modifier = Modifier.clickable { choosing = true },
    )
    if (choosing) {
        ChoiceDialog(title, options, selected, onDismiss = { choosing = false }) {
            onSelect(it)
            choosing = false
        }
    }
}

/** A color from [ACTIVITY_PALETTE]; the row shows it and opens a dialog of swatches. */
@Composable
private fun ColorRow(title: String, color: Int, onSelect: (Int) -> Unit) {
    var choosing by remember { mutableStateOf(false) }
    ListItem(
        headlineContent = { Text(title) },
        trailingContent = { Swatch(color, selected = false) },
        modifier = Modifier.clickable { choosing = true },
    )
    if (!choosing) return
    AlertDialog(
        onDismissRequest = { choosing = false },
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                ACTIVITY_PALETTE.chunked(5).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        row.forEach { c ->
                            Swatch(c, selected = c == color, Modifier.clickable {
                                onSelect(c)
                                choosing = false
                            })
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = { choosing = false }) { Text("Cancel") } },
    )
}

@Composable
private fun Swatch(color: Int, selected: Boolean, modifier: Modifier = Modifier) {
    Box(
        modifier.size(40.dp).clip(CircleShape).background(Color(color))
            .then(if (selected) Modifier.border(3.dp, MaterialTheme.colorScheme.onSurface, CircleShape) else Modifier),
    )
}

/** A whole number in [range], shown with [summary] and changed in a dialog. */
@Composable
private fun NumberRow(
    title: String, summary: String, value: Int, unit: String, range: IntRange,
    color: Int? = null, onSet: (Int) -> Unit,
) {
    var editing by remember { mutableStateOf(false) }
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = { Text(summary, color = MaterialTheme.colorScheme.primary) },
        leadingContent = color?.let { { Swatch(it, selected = false, Modifier.size(24.dp)) } },
        modifier = Modifier.clickable { editing = true },
    )
    if (!editing) return
    var text by remember { mutableStateOf(value.toString()) }
    val entered = text.toIntOrNull()?.takeIf { it in range }
    AlertDialog(
        onDismissRequest = { editing = false },
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                singleLine = true,
                suffix = { Text(unit) },
                isError = entered == null,
                supportingText = { if (entered == null) Text("${range.first} to ${range.last}") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            )
        },
        confirmButton = {
            TextButton(enabled = entered != null, onClick = {
                entered?.let(onSet)
                editing = false
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = { editing = false }) { Text("Cancel") } },
    )
}

/**
 * One switch for how zones are set: from the birth date (220 − age), as percents of a max set by hand,
 * or as fixed heart rates; then only what that method uses. Each method keeps its own numbers.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ZoneRows(s: Settings, today: LocalDate, onEdit: (Settings) -> Unit) {
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        val labels = listOf("Birthday", "% of max", "Fixed", "MAF")
        ZoneMethod.entries.forEachIndexed { i, method ->
            SegmentedButton(
                selected = s.zoneMethod == method,
                onClick = { onEdit(s.copy(zoneMethod = method)) },
                shape = SegmentedButtonDefaults.itemShape(i, labels.size),
                // The fill shows which is picked; a check beside it leaves too little room for the labels.
                icon = {},
            ) { Text(labels[i], maxLines = 1) }
        }
    }
    Hint(
        when (s.zoneMethod) {
            ZoneMethod.AGE -> "Max is 220 − age, a rough guide"
            ZoneMethod.PERCENT -> "Zones start at a percent of your max"
            ZoneMethod.BPM -> "Zones start at the heart rates you set"
            ZoneMethod.MAF -> "Maffetone's 180 formula: train aerobically in zone 2, MAF − 10 to MAF"
        },
    )
    if (s.zonesFromAge) {
        var picking by remember { mutableStateOf(false) }
        ListItem(
            headlineContent = { Text("Birth date") },
            supportingContent = {
                val born = s.birthDate
                if (born == null) Text("Not set: tap to enter it", color = Status.BROKEN.color)
                else Text("${formatDay(born, full = false)}, age ${s.age(today)}")
            },
            leadingContent = { StatusDot(if (s.birthDate == null) Status.BROKEN else Status.WORKING) },
            modifier = Modifier.clickable { picking = true },
        )
        if (picking) {
            // The picker's dates are midnight UTC in millis.
            val state = rememberDatePickerState(s.birthDate?.let { it.toEpochDays() * DAY_MS })
            DatePickerDialog(
                onDismissRequest = { picking = false },
                confirmButton = {
                    TextButton(enabled = state.selectedDateMillis != null, onClick = {
                        onEdit(s.copy(birthDate = LocalDate.fromEpochDays(state.selectedDateMillis!! / DAY_MS)))
                        picking = false
                    }) { Text("OK") }
                },
                dismissButton = { TextButton(onClick = { picking = false }) { Text("Cancel") } },
            ) { DatePicker(state) }
        }
        if (s.zoneMethod == ZoneMethod.MAF) {
            ChoiceRow("MAF adjustment", MAF_CHOICES, MAF_ADJUSTMENTS.indexOf(s.mafAdjustment)) {
                onEdit(s.copy(mafAdjustment = MAF_ADJUSTMENTS[it]))
            }
        }
        val age = s.age(today) ?: return
        ReadOnlyRow("Max heart rate", "220 − $age = ${220 - age} bpm")
        if (s.zoneMethod == ZoneMethod.MAF) {
            val adjusted = if (s.mafAdjustment < 0) " − ${-s.mafAdjustment}" else if (s.mafAdjustment > 0) " + ${s.mafAdjustment}" else ""
            ReadOnlyRow("MAF number", "180 − $age$adjusted = ${s.mafOn(today)} bpm")
        }
    } else {
        NumberRow("Max heart rate", "${s.maxHr} bpm", s.maxHr, "bpm", 100..250) { onEdit(s.copy(maxHr = it)) }
    }
    val max = s.maxHrOn(today)
    val starts = s.zoneStarts(today)
    for (z in 0 until HR_ZONES) {
        if (s.zoneMethod == ZoneMethod.MAF) {
            ReadOnlyRow("Zone ${z + 1} starts at", "${starts[z]} bpm · ${starts[z] * 100 / max}% of max" + if (z == 1) " · aerobic" else "")
        } else if (s.zoneMethod == ZoneMethod.BPM) {
            NumberRow("Zone ${z + 1} starts at", "${starts[z]} bpm · ${starts[z] * 100 / max}% of max", starts[z], "bpm", 30..249, ZONE_COLORS[z]) { v ->
                onEdit(s.copy(zoneBpm = s.zoneBpm.toMutableList().also { it[z] = v }))
            }
        } else {
            NumberRow("Zone ${z + 1} starts at", "${s.zonePercents[z]}% of max · ${starts[z]} bpm", s.zonePercents[z], "%", 1..99, ZONE_COLORS[z]) { v ->
                onEdit(s.copy(zonePercents = s.zonePercents.toMutableList().also { it[z] = v }))
            }
        }
    }
    if (s.zoneMethod != ZoneMethod.MAF) Hint("Common split: 50, 60, 70, 80, 90% of max")
}

/** What each of [MAF_ADJUSTMENTS] is for. */
private val MAF_CHOICES = listOf(
    "−10: major illness, recovering from surgery, or regular medication",
    "−5: injured, plateaued or regressing, often ill, or allergies or asthma",
    "0: training consistently for up to two years without those",
    "+5: training over two years without those, and improving",
)
