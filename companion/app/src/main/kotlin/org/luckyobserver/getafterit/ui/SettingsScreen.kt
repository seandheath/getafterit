package org.luckyobserver.getafterit.ui

import androidx.activity.compose.BackHandler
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
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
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
import androidx.compose.ui.res.painterResource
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
import org.luckyobserver.getafterit.settings.ZoneMethod
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import android.text.format.Formatter
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.ui.platform.LocalContext
import org.luckyobserver.getafterit.map.OfflineMap
import java.time.Instant
import java.time.ZoneId
import org.luckyobserver.getafterit.R
import org.luckyobserver.getafterit.settings.ACTIVITY_PALETTE
import org.luckyobserver.getafterit.settings.Activity
import org.luckyobserver.getafterit.settings.Kind
import org.luckyobserver.getafterit.settings.MAX_WATCH_ACTIVITIES
import org.luckyobserver.getafterit.settings.activityId
import org.luckyobserver.getafterit.settings.MAP_SCREENS
import org.luckyobserver.getafterit.settings.MAP_SLOTS
import org.luckyobserver.getafterit.settings.OVERLAY_NAMES
import org.luckyobserver.getafterit.settings.STATS_SCREENS
import org.luckyobserver.getafterit.settings.STAT_NAMES
import org.luckyobserver.getafterit.settings.STAT_SLOTS
import org.luckyobserver.getafterit.settings.Settings
import org.luckyobserver.getafterit.settings.TILES_CUSTOM
import org.luckyobserver.getafterit.settings.TILES_OFFLINE
import org.luckyobserver.getafterit.settings.TILE_SOURCE_NAMES

private const val OVERLAY_BAR = 1
private val MEDIUM_DATE = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
private const val DAY_MS = 86_400_000L
// The watch's zone arc colors in src/c/main.c: VividCerulean, IslamicGreen, ChromeYellow, Orange, Red.
private val ZONE_COLORS = listOf(0xFF00AAFF, 0xFF00AA00, 0xFFFFAA00, 0xFFFF5500, 0xFFFF0000).map { it.toInt() }
private const val OVERLAY_CORNERS = 2

/** The paired chest strap and the actions that change it. */
class StrapState(val name: String?, val onPair: () -> Unit, val onForget: () -> Unit)

/** The imported offline map and style, and the actions that change them. */
class OfflineMapState(
    val map: OfflineMap.Stored?,
    val theme: OfflineMap.Stored?,
    val status: String?,
    val onPickMap: () -> Unit,
    val onPickTheme: () -> Unit,
    val onClearTheme: () -> Unit,
    val onOpenPage: (String) -> Unit,
    /** The imported ski trail map, drawn on ski activities' maps. */
    val pistes: OfflineMap.Stored?,
    val onPickPistes: () -> Unit,
    val onClearPistes: () -> Unit,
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
    strap: StrapState,
    onChange: (Settings) -> Unit,
    onBack: () -> Unit,
) {
    var s by remember { mutableStateOf(initial) }
    var page by rememberSaveable { mutableStateOf<String?>(null) }  // the id of the activity whose page is open
    var unsaved by rememberSaveable { mutableStateOf<String?>(null) }  // a just-added activity, until Save or Discard
    var discarding by remember { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val problem = s.problem() ?: "Pick an offline map file first.".takeIf { s.tileSource == TILES_OFFLINE && offline.map == null }
    LaunchedEffect(s, problem) { if (problem == null && s != initial) onChange(s) }

    val back = {
        when {
            page != null && page == unsaved -> discarding = true
            page != null -> page = null
            else -> onBack()
        }
    }
    val save: () -> Unit = {
        val name = s.activities.first { it.id == unsaved }.name
        unsaved = null
        page = null
        scope.launch { snackbar.showSnackbar("$name added") }
    }
    // Each activity page opens at its top; the main list keeps its place for coming back.
    val listScroll = rememberScrollState()
    val pageScroll = rememberSaveable(page, saver = ScrollState.Saver) { ScrollState(0) }
    BackHandler(onBack = back)
    Scaffold(
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text(page?.let { id -> s.activities.first { it.id == id }.name } ?: "Settings") },
                navigationIcon = { IconButton(onClick = back) { Icon(painterResource(R.drawable.ic_arrow_back), "Back") } },
                actions = { if (page != null && page == unsaved) TextButton(onClick = save) { Text("Save") } },
            )
        },
    ) { padding ->
        Column(Modifier.padding(padding).verticalScroll(if (page == null) listScroll else pageScroll).padding(bottom = 16.dp)) {
            problem?.let {
                Text(
                    it,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)
                        .clip(MaterialTheme.shapes.medium).background(MaterialTheme.colorScheme.errorContainer).padding(16.dp),
                )
            }
            when (val id = page) {
                null -> Overview(s, offline, strap, onEdit = { s = it }, onOpenActivity = { page = it }, onAdded = { page = it; unsaved = it })
                else -> ActivityPage(
                    s.activities.first { it.id == id },
                    s.overlay,
                    canDelete = s.watchActivities.any { it.id != id },
                    onEdit = { a -> s = s.withActivity(a) },
                    onDelete = {
                        page = null
                        unsaved = null
                        s = s.copy(activities = s.activities.filter { it.id != id }).pickOnWatch()
                    },
                )
            }
            if (page != null && page == unsaved) {
                Button(onClick = save, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) { Text("Save") }
            }
        }
    }
    if (discarding) {
        val id = unsaved!!
        AlertDialog(
            onDismissRequest = { discarding = false },
            title = { Text("Discard new activity?") },
            text = { Text("${s.activities.first { it.id == id }.name} won't be added.") },
            confirmButton = {
                TextButton(onClick = {
                    discarding = false
                    unsaved = null
                    page = null
                    s = s.copy(activities = s.activities.filter { it.id != id }).pickOnWatch()
                }) { Text("Discard") }
            },
            dismissButton = { TextButton(onClick = { discarding = false }) { Text("Keep editing") } },
        )
    }
}

@Composable
private fun Overview(
    s: Settings, offline: OfflineMapState, strap: StrapState, onEdit: (Settings) -> Unit, onOpenActivity: (String) -> Unit, onAdded: (String) -> Unit,
) {
    Group("General", "${if (s.miles) "Miles" else "Kilometres"} · backlight ${if (s.backlight) "always on" else "normal"}") {
        ChoiceRow("Units", listOf("Kilometres", "Miles"), if (s.miles) 1 else 0) { onEdit(s.copy(miles = it == 1)) }
        SwitchRow("Keep watch backlight on", null, s.backlight) { onEdit(s.copy(backlight = it)) }
    }

    HeartRateZones(s, onEdit)

    val onWatch = s.watchActivities.size
    Group("Activities", "$onWatch of ${s.activities.size} on the watch", attention = onWatch !in 1..MAX_WATCH_ACTIVITIES) {
        Activities(s, onEdit, onOpenActivity, onAdded)
    }

    val strapStatus = when {
        !s.strapHr -> "Off · heart rate from the watch"
        strap.name == null -> "On, but no strap paired"
        else -> "On · ${strap.name}"
    }
    Group("Heart rate strap", strapStatus, attention = s.strapHr && strap.name == null) {
        SwitchRow("Use a chest strap", "Read heart rate from a Bluetooth strap instead of the watch", s.strapHr) {
            onEdit(s.copy(strapHr = it))
        }
        if (s.strapHr) {
            ListItem(
                headlineContent = { Text(strap.name ?: "No strap paired") },
                supportingContent = { Text(if (strap.name == null) "Wear the strap so it's awake, then tap to pair" else "Tap to pair a different strap") },
                trailingContent = strap.name?.let { { TextButton(onClick = strap.onForget) { Text("Forget") } } },
                modifier = Modifier.clickable(onClick = strap.onPair),
            )
        }
    }

    val tiles = when {
        s.tileSource != TILES_OFFLINE -> "${TILE_SOURCE_NAMES[s.tileSource]} tiles"
        offline.map == null -> "Offline tiles, but no map file"
        else -> "Offline · ${offline.map.name}"
    }
    Group("Map", "$tiles · ${if (s.forwardsUp) "forwards up" else "north up"}", attention = s.tileSource == TILES_OFFLINE && offline.map == null) {
        ChoiceRow("Orientation", listOf("North up", "Forwards up"), if (s.forwardsUp) 1 else 0) { onEdit(s.copy(forwardsUp = it == 1)) }
        ChoiceRow("Fields on the map", OVERLAY_NAMES, s.overlay) { onEdit(s.copy(overlay = it)) }
        SwitchRow("Off-route warning", "Vibrate when 50 m from the route", s.offCourseAlert) { onEdit(s.copy(offCourseAlert = it)) }
        ChoiceRow("Map tiles", TILE_SOURCE_NAMES, s.tileSource) { onEdit(s.copy(tileSource = it)) }
        when (s.tileSource) {
            TILES_OFFLINE -> OfflineDownloads(offline)
            TILES_CUSTOM -> OutlinedTextField(
                value = s.customTileUrl,
                onValueChange = { onEdit(s.copy(customTileUrl = it.trim())) },
                label = { Text("Tile URL") },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            )
            else -> Hint(
                "Tiles download as you go, using mobile data, and stay cached for areas you've seen. " +
                    "For no-signal areas use an offline map file.",
            )
        }
        OfflineFiles(offline, inUse = s.tileSource == TILES_OFFLINE)
        SkiTrailMap(offline)
    }
}

@Composable
private fun SkiTrailMap(o: OfflineMapState) {
    SubHeading("Ski trail map")
    Hint("Ski activities' maps show runs and lifts. Without a trail map they come from OpenSnowMap online; " +
        "for no signal, export your resort's runs and lifts as GeoJSON (from openskimap.org or an Overpass query) and pick it here.")
    ListItem(
        headlineContent = { Text(o.pistes?.name ?: "OpenSnowMap (online)") },
        supportingContent = {
            Text(o.pistes?.let { "Trail map · imported ${MEDIUM_DATE.format(Instant.ofEpochMilli(it.importedMs).atZone(ZoneId.systemDefault()))}" }
                ?: "Tap to pick a .geojson file")
        },
        leadingContent = { StatusDot(set = o.pistes != null) },
        trailingContent = {
            if (o.pistes == null) TextButton(onClick = o.onPickPistes) { Text("Pick") }
            else TextButton(onClick = o.onClearPistes) { Text("Use online") }
        },
        modifier = Modifier.clickable(onClick = o.onPickPistes),
    )
}

/** The activities in order, each with its color, summary and on-watch switch; drag to reorder, tap to open. */
@Composable
private fun Activities(s: Settings, onEdit: (Settings) -> Unit, onOpenActivity: (String) -> Unit, onAdded: (String) -> Unit) {
    Hint(
        "The watch and the Start screen list the activities switched on here, at most $MAX_WATCH_ACTIVITIES, in this order; " +
            "the top one is picked until you pick another. Drag the handle to reorder.",
    )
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
                    else if (a.kind == Kind.SKI) listOf("Ski", if (a.map) "map" else "stats only").joinToString(" · ")
                    else listOfNotNull("GPS", if (a.map) "map" else "stats only", if (a.speed) "speed" else "pace",
                        "low stop line".takeIf { a.lowStop }).joinToString(" · "),
                )
            },
            leadingContent = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        painterResource(R.drawable.ic_drag_handle), "Drag to reorder ${a.name}",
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
            trailingContent = { Switch(checked = a.onWatch, onCheckedChange = { on -> onEdit(s.withActivity(a.copy(onWatch = on))) }) },
            modifier = Modifier
                .onSizeChanged { rowPx = it.height }
                .zIndex(if (dragging == a.id) 1f else 0f)
                .graphicsLayer { translationY = if (dragging == a.id) dragY else 0f; shadowElevation = if (dragging == a.id) 8f else 0f }
                .clickable { onOpenActivity(a.id) },
        )
    } }
    var adding by remember { mutableStateOf(false) }
    ListItem(
        headlineContent = { Text("Add activity") },
        leadingContent = { Icon(painterResource(R.drawable.ic_add), null) },
        modifier = Modifier.clickable { adding = true },
    )
    if (adding) {
        RenameDialog("New activity", "", taken = s.activities.map { it.name }, onDismiss = { adding = false }, action = "Add") { name ->
            // The id is the GPX type, so it must be unique; a name sharing another's id gets a number.
            val base = activityId(name).ifEmpty { "activity" }
            val id = generateSequence(1) { it + 1 }.map { if (it == 1) base else "${base}_$it" }.first { c -> s.activities.none { it.id == c } }
            onEdit(s.copy(activities = s.activities + Activity(id, name, ACTIVITY_PALETTE[s.activities.size % ACTIVITY_PALETTE.size])))
            adding = false
            onAdded(id)
        }
    }
}

@Composable
private fun OfflineDownloads(o: OfflineMapState) {
    Hint("OpenAndroMaps maps work with no signal. Download your region, and optionally the Elevate style for trails and contours, then pick the files below.")
    ListItem(
        headlineContent = { Text("Download maps") },
        supportingContent = { Text("openandromaps.org") },
        modifier = Modifier.clickable { o.onOpenPage("https://www.openandromaps.org/en/downloads") },
    )
    ListItem(
        headlineContent = { Text("Download the Elevate style") },
        supportingContent = { Text("openandromaps.org") },
        modifier = Modifier.clickable { o.onOpenPage("https://www.openandromaps.org/en/legend/elevate-mountain-hike-theme") },
    )
}

/** The offline map and style stored on the phone; shown whenever there are any, so they're never forgotten. */
@Composable
private fun OfflineFiles(o: OfflineMapState, inUse: Boolean) {
    if (!inUse && o.map == null && o.theme == null) return
    val context = LocalContext.current
    fun describe(kind: String, f: OfflineMap.Stored) =
        "$kind · ${Formatter.formatShortFileSize(context, f.bytes)} · imported ${MEDIUM_DATE.format(Instant.ofEpochMilli(f.importedMs).atZone(ZoneId.systemDefault()))}"
    SubHeading("Offline files on this phone")
    if (!inUse) Hint("Stored but not in use: pick Offline map under Map tiles to use them.")
    ListItem(
        headlineContent = { Text(o.map?.name ?: "No map file") },
        supportingContent = { Text(o.map?.let { describe("Map", it) } ?: "Tap to pick a .map or .zip") },
        leadingContent = { StatusDot(set = o.map != null) },
        trailingContent = { TextButton(onClick = o.onPickMap) { Text(if (o.map == null) "Pick" else "Replace") } },
        modifier = Modifier.clickable(onClick = o.onPickMap),
    )
    ListItem(
        headlineContent = { Text(o.theme?.name ?: "Built-in style") },
        supportingContent = { Text(o.theme?.let { describe("Style", it) } ?: "No contours · tap to pick a style .zip") },
        leadingContent = { StatusDot(set = o.theme != null) },
        trailingContent = {
            if (o.theme == null) TextButton(onClick = o.onPickTheme) { Text("Pick") }
            else TextButton(onClick = o.onClearTheme) { Text("Use built-in") }
        },
        modifier = Modifier.clickable(onClick = o.onPickTheme),
    )
    o.status?.let { Hint(it) }
}

/** [a] replacing the activity with its id, with the picked activity kept on the watch. */
private fun Settings.withActivity(a: Activity) = copy(activities = activities.map { if (it.id == a.id) a else it }).pickOnWatch()

/** An activity taken off the watch (or deleted) can't stay picked; the top one on the watch is used instead. */
private fun Settings.pickOnWatch() = if (activities.any { it.id == activity && it.onWatch }) this else copy(activity = null)

/** One activity: its name, base, color and options, then its watch screens. */
@Composable
private fun ActivityPage(a: Activity, overlay: Int, canDelete: Boolean, onEdit: (Activity) -> Unit, onDelete: () -> Unit) {
    val summary = if (a.kind == Kind.WORKOUT) "Workout" else listOf(if (a.kind == Kind.SKI) "Ski" else "GPS", if (a.map) "map" else "stats only", if (a.speed) "speed" else "pace").joinToString(" · ")
    Group("Activity", "$summary · ${if (a.onWatch) "on the watch" else "phone only"}") { ActivityOptions(a, onEdit) }
    if (a.kind != Kind.WORKOUT) {
        Group("Watch screens", if (a.map) "$MAP_SCREENS map screens and a stats page" else "$STATS_SCREENS stats screens") {
            if (a.map) {
                MapActivityScreens(a.mapSlots, a.statSlots.take(STAT_SLOTS), overlay) { map, stats ->
                    onEdit(a.copy(mapSlots = map, statSlots = stats + a.statSlots.drop(STAT_SLOTS)))
                }
            } else {
                StatsScreens(a.statSlots) { onEdit(a.copy(statSlots = it)) }
            }
        }
    }
    TextButton(
        enabled = canDelete, onClick = onDelete,
        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Text(if (canDelete) "Delete activity" else "Delete activity (the watch needs one)")
    }
}

@Composable
private fun ActivityOptions(a: Activity, onEdit: (Activity) -> Unit) {
    OutlinedTextField(
        value = a.name,
        onValueChange = { onEdit(a.copy(name = it)) },
        label = { Text("Name") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
    )
    Hint("Saved in recordings as \"${a.id}\", so renaming keeps its history together.")
    ChoiceRow("Base", listOf("GPS: records a track", "Workout: heart rate and time", "Ski: a track split into runs and lifts"), a.kind.ordinal) {
        val kind = Kind.entries[it]
        // Skiing is always shown as speed, and standing in a lift line is stopped.
        onEdit(if (kind == Kind.SKI) a.copy(kind = kind, speed = true, lowStop = false) else a.copy(kind = kind))
    }
    ColorRow("Color", a.color) { onEdit(a.copy(color = it)) }
    SwitchRow("On the watch", "Listed on the watch and the Start screen", a.onWatch) { onEdit(a.copy(onWatch = it)) }
    if (a.kind != Kind.WORKOUT) {
        SwitchRow("Map", "Map screens and a stats page; off for stats screens only", a.map) { onEdit(a.copy(map = it)) }
    }
    if (a.kind == Kind.GPS) {
        ChoiceRow("Show", listOf("Pace", "Speed"), if (a.speed) 1 else 0) { onEdit(a.copy(speed = it == 1)) }
        ChoiceRow("Stopped below", listOf("Normal walking pace (run, bike)", "A slow crawl (hike, walk)"), if (a.lowStop) 1 else 0) {
            onEdit(a.copy(lowStop = it == 1))
        }
    }
}

/** A map activity's map screens, then the stats page Select switches to. */
@Composable
private fun MapActivityScreens(map: List<Int>, stats: List<Int>, overlay: Int, onChange: (List<Int>, List<Int>) -> Unit) {
    Hint("Up/Down switch between map screens on the watch; a screen with no fields is skipped. Select switches to the stats page. Tap a field to change it.")
    if (overlay != OVERLAY_BAR && overlay != OVERLAY_CORNERS) Hint("Fields on the map is set to Map only, so map screens show no fields.")
    for (screen in 0 until MAP_SCREENS) {
        SubHeading("Map screen ${screen + 1}")
        val slots = map.subList(screen * MAP_SLOTS, (screen + 1) * MAP_SLOTS)
        MapScreenMock(slots, overlay) { slot, stat ->
            onChange(map.toMutableList().also { it[screen * MAP_SLOTS + slot] = stat }, stats)
        }
    }
    SubHeading("Stats page")
    StatsScreenMock(stats) { slot, stat -> onChange(map, stats.toMutableList().also { it[slot] = stat }) }
}

@Composable
private fun StatsScreens(slots: List<Int>, onChange: (List<Int>) -> Unit) {
    Hint("Up/Down switch between these screens on the watch; a screen with no fields is skipped. Tap a field to change it.")
    for (screen in 0 until STATS_SCREENS) {
        SubHeading("Screen ${screen + 1}")
        StatsScreenMock(slots.subList(screen * STAT_SLOTS, (screen + 1) * STAT_SLOTS)) { slot, stat ->
            onChange(slots.toMutableList().also { it[screen * STAT_SLOTS + slot] = stat })
        }
    }
}

/** The watch's 200x228 screen with a map behind the fields, laid out as [overlay] places them. */
@Composable
private fun MapScreenMock(slots: List<Int>, overlay: Int, onPick: (Int, Int) -> Unit) {
    WatchFrame(MaterialTheme.colorScheme.secondaryContainer) {
        when (overlay) {
            OVERLAY_CORNERS -> {
                Slot(slots[0], "Top left", Modifier.align(Alignment.TopStart)) { onPick(0, it) }
                Slot(slots[4], "Top centre", Modifier.align(Alignment.TopCenter)) { onPick(4, it) }
                Slot(slots[1], "Top right", Modifier.align(Alignment.TopEnd)) { onPick(1, it) }
                Slot(slots[2], "Bottom left", Modifier.align(Alignment.BottomStart)) { onPick(2, it) }
                Slot(slots[3], "Bottom right", Modifier.align(Alignment.BottomEnd)) { onPick(3, it) }
            }
            OVERLAY_BAR -> {
                Slot(slots[0], "Bar left", Modifier.align(Alignment.BottomStart)) { onPick(0, it) }
                Slot(slots[1], "Bar right", Modifier.align(Alignment.BottomEnd)) { onPick(1, it) }
            }
        }
    }
}

@Composable
private fun StatsScreenMock(slots: List<Int>, onPick: (Int, Int) -> Unit) {
    WatchFrame(MaterialTheme.colorScheme.surfaceContainerLowest) {
        Column(verticalArrangement = Arrangement.SpaceEvenly, modifier = Modifier.fillMaxSize()) {
            for (row in 0 until STAT_SLOTS / 2) {
                Row(horizontalArrangement = Arrangement.SpaceEvenly, modifier = Modifier.fillMaxWidth()) {
                    for (col in 0..1) {
                        val i = row * 2 + col
                        Slot(slots[i], "Row ${row + 1} ${if (col == 0) "left" else "right"}") { onPick(i, it) }
                    }
                }
            }
        }
    }
}

@Composable
private fun WatchFrame(background: androidx.compose.ui.graphics.Color, content: @Composable androidx.compose.foundation.layout.BoxScope.() -> Unit) {
    Box(
        modifier = Modifier
            .padding(horizontal = 48.dp, vertical = 8.dp)
            .fillMaxWidth()
            .aspectRatio(200f / 228f)
            .clip(MaterialTheme.shapes.large)
            .background(background)
            .border(6.dp, MaterialTheme.colorScheme.onSurface, MaterialTheme.shapes.large)
            .padding(12.dp),
        content = content,
    )
}

/** One field on a mock watch screen; tapping picks its stat. */
@Composable
private fun Slot(stat: Int, position: String, modifier: Modifier = Modifier, onPick: (Int) -> Unit) {
    var choosing by remember { mutableStateOf(false) }
    Text(
        STAT_NAMES[stat],
        style = MaterialTheme.typography.labelMedium,
        textAlign = TextAlign.Center,
        color = if (stat == 0) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onPrimaryContainer,
        modifier = modifier
            .width(76.dp)
            .clip(MaterialTheme.shapes.small)
            .background(if (stat == 0) MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.primaryContainer)
            .clickable { choosing = true }
            .padding(vertical = 12.dp, horizontal = 4.dp),
    )
    if (choosing) {
        ChoiceDialog(position, STAT_NAMES, stat, onDismiss = { choosing = false }) {
            onPick(it)
            choosing = false
        }
    }
}

/**
 * A card of settings headed by [title] and a line saying what's set; [attention] marks the line
 * when something still needs doing. Rows inside sit on the card's surface color, as ListItem's default.
 */
@Composable
private fun Group(title: String, status: String, attention: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                StatusDot(set = !attention)
                Text(
                    status,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (attention) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
        }
        HorizontalDivider(Modifier.padding(top = 8.dp), color = MaterialTheme.colorScheme.outlineVariant)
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

/** Green-ish (primary) when [set], red when something still needs doing. */
@Composable
private fun StatusDot(set: Boolean) {
    Box(Modifier.size(8.dp).clip(CircleShape)
        .background(if (set) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error))
}

@Composable
private fun Hint(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
}

@Composable
private fun SwitchRow(title: String, summary: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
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
private fun HeartRateZones(s: Settings, onEdit: (Settings) -> Unit) {
    val today = LocalDate.now()
    val needsBirthDate = s.zoneMethod == ZoneMethod.AGE && s.age(today) == null
    val method = listOf("Birthday", "% of max", "Fixed bpm")[s.zoneMethod.ordinal]
    Group("Heart rate zones", if (needsBirthDate) "$method: needs your birth date" else "$method · max ${s.maxHrOn(today)} bpm", needsBirthDate) {
        ZoneRows(s, today, onEdit)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ZoneRows(s: Settings, today: LocalDate, onEdit: (Settings) -> Unit) {
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        val labels = listOf("Birthday", "% of max", "Fixed bpm")
        ZoneMethod.entries.forEachIndexed { i, method ->
            SegmentedButton(
                selected = s.zoneMethod == method,
                onClick = { onEdit(s.copy(zoneMethod = method)) },
                shape = SegmentedButtonDefaults.itemShape(i, labels.size),
            ) { Text(labels[i]) }
        }
    }
    Hint(
        when (s.zoneMethod) {
            ZoneMethod.AGE -> "Max heart rate is 220 − your age, and each zone starts at a percent of it. " +
                "It's a rough guide and can be 10 bpm or more off."
            ZoneMethod.PERCENT -> "Each zone starts at a percent of the max heart rate you set, say from a test or a hard effort."
            ZoneMethod.BPM -> "Each zone starts at the heart rate you set."
        },
    )
    if (s.zoneMethod == ZoneMethod.AGE) {
        var picking by remember { mutableStateOf(false) }
        ListItem(
            headlineContent = { Text("Birth date") },
            supportingContent = { Text(s.birthDate?.let { "${MEDIUM_DATE.format(it)}, age ${s.age(today)}" } ?: "Not set") },
            modifier = Modifier.clickable { picking = true },
        )
        if (picking) {
            // The picker's dates are midnight UTC in millis.
            val state = rememberDatePickerState(s.birthDate?.let { it.toEpochDay() * DAY_MS })
            DatePickerDialog(
                onDismissRequest = { picking = false },
                confirmButton = {
                    TextButton(enabled = state.selectedDateMillis != null, onClick = {
                        onEdit(s.copy(birthDate = LocalDate.ofEpochDay(state.selectedDateMillis!! / DAY_MS)))
                        picking = false
                    }) { Text("OK") }
                },
                dismissButton = { TextButton(onClick = { picking = false }) { Text("Cancel") } },
            ) { DatePicker(state) }
        }
        val age = s.age(today) ?: return
        ListItem(headlineContent = { Text("Max heart rate") }, supportingContent = { Text("220 − $age = ${220 - age} bpm") })
    } else {
        NumberRow("Max heart rate", "${s.maxHr} bpm", s.maxHr, "bpm", 100..250) { onEdit(s.copy(maxHr = it)) }
    }
    val max = s.maxHrOn(today)
    val starts = s.zoneStarts(today)
    for (z in 0 until HR_ZONES) {
        if (s.zoneMethod == ZoneMethod.BPM) {
            NumberRow("Zone ${z + 1} starts at", "${starts[z]} bpm · ${starts[z] * 100 / max}% of max", starts[z], "bpm", 30..249, ZONE_COLORS[z]) { v ->
                onEdit(s.copy(zoneBpm = s.zoneBpm.toMutableList().also { it[z] = v }))
            }
        } else {
            NumberRow("Zone ${z + 1} starts at", "${s.zonePercents[z]}% of max · ${starts[z]} bpm", s.zonePercents[z], "%", 1..99, ZONE_COLORS[z]) { v ->
                onEdit(s.copy(zonePercents = s.zonePercents.toMutableList().also { it[z] = v }))
            }
        }
    }
    Hint("Heart rate below zone 1 counts as zone 1. The common split starts zones at 50, 60, 70, 80 and 90% of max.")
}
