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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import org.luckyobserver.getafterit.R
import org.luckyobserver.getafterit.settings.MAP_MODES
import org.luckyobserver.getafterit.settings.MAP_SCREENS
import org.luckyobserver.getafterit.settings.MAP_SLOTS
import org.luckyobserver.getafterit.settings.MODE_HIKE_RECORD
import org.luckyobserver.getafterit.settings.MODE_HIKE_TRACK
import org.luckyobserver.getafterit.settings.MODE_NAMES
import org.luckyobserver.getafterit.settings.MODE_RUN
import org.luckyobserver.getafterit.settings.MODE_RUN_RECORD
import org.luckyobserver.getafterit.settings.MODE_RUN_TRACK
import org.luckyobserver.getafterit.settings.MODE_WORKOUT
import org.luckyobserver.getafterit.settings.OVERLAY_NAMES
import org.luckyobserver.getafterit.settings.STATS_SCREENS
import org.luckyobserver.getafterit.settings.STAT_NAMES
import org.luckyobserver.getafterit.settings.STAT_SLOTS
import org.luckyobserver.getafterit.settings.Settings
import org.luckyobserver.getafterit.settings.TILES_CUSTOM
import org.luckyobserver.getafterit.settings.TILES_OFFLINE
import org.luckyobserver.getafterit.settings.TILE_SOURCE_NAMES

private val MODE_SUMMARIES = mapOf(
    MODE_RUN to "Stats only",
    MODE_RUN_TRACK to "Map, following a route",
    MODE_RUN_RECORD to "Map with your trail",
    MODE_HIKE_TRACK to "Map, following a route",
    MODE_HIKE_RECORD to "Map with your trail",
    MODE_WORKOUT to "Heart rate and time",
)
private const val OVERLAY_BAR = 1
private const val OVERLAY_CORNERS = 2

/** The paired chest strap and the actions that change it. */
class StrapState(val name: String?, val onPair: () -> Unit, val onForget: () -> Unit)

/** The imported offline map and style, and the actions that change them. */
class OfflineMapState(
    val mapName: String?,
    val themeName: String?,
    val status: String?,
    val onPickMap: () -> Unit,
    val onPickTheme: () -> Unit,
    val onClearTheme: () -> Unit,
    val onOpenPage: (String) -> Unit,
)

/**
 * Settings apply as they change: [onChange] gets every edit that passes [Settings.problem].
 * An activity row opens that activity's watch screens.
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
    var page by rememberSaveable { mutableStateOf<Int?>(null) }  // the activity whose screens are open
    val problem = s.problem() ?: "Pick an offline map file first.".takeIf { s.tileSource == TILES_OFFLINE && offline.mapName == null }
    LaunchedEffect(s, problem) { if (problem == null && s != initial) onChange(s) }

    val back = { if (page != null) page = null else onBack() }
    BackHandler(onBack = back)
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(page?.let { "${MODE_NAMES[it]} screens" } ?: "Settings") },
                navigationIcon = { IconButton(onClick = back) { Icon(painterResource(R.drawable.ic_arrow_back), "Back") } },
            )
        },
    ) { padding ->
        Column(Modifier.padding(padding).verticalScroll(rememberScrollState())) {
            problem?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(16.dp)) }
            when (val m = page) {
                null -> Overview(s, offline, strap, onEdit = { s = it }, onOpenScreens = { page = it })
                MODE_RUN -> StatsScreens(s.statsSlots) { s = s.copy(statsSlots = it) }
                else -> {
                    val n = MAP_MODES.indexOf(m)
                    MapActivityScreens(s.mapScreens[n].map, s.mapScreens[n].stats, s.overlay) { map, stats ->
                        s = s.copy(mapScreens = s.mapScreens.toMutableList().also { it[n] = it[n].copy(map = map, stats = stats) })
                    }
                }
            }
        }
    }
}

@Composable
private fun Overview(s: Settings, offline: OfflineMapState, strap: StrapState, onEdit: (Settings) -> Unit, onOpenScreens: (Int) -> Unit) {
    Section("General")
    ChoiceRow("Units", listOf("Kilometres", "Miles"), if (s.miles) 1 else 0) { onEdit(s.copy(miles = it == 1)) }
    MaxHrRow(s.maxHr) { onEdit(s.copy(maxHr = it)) }
    SwitchRow("Keep watch backlight on", null, s.backlight) { onEdit(s.copy(backlight = it)) }

    Section("Heart rate strap")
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

    Section("On the watch")
    Hint("The watch app opens on a list of the activities turned on here.")
    MODE_NAMES.forEachIndexed { m, name ->
        SwitchRow(name, MODE_SUMMARIES.getValue(m), s.modeEnabled(m)) { on ->
            val modes = if (on) s.modes or (1 shl m) else s.modes and (1 shl m).inv()
            // A mode just turned off can't stay picked; fall back to the first one still on.
            val next = s.copy(modes = modes)
            onEdit(next.copy(mode = if (next.modeEnabled(s.mode)) s.mode else MODE_NAMES.indices.firstOrNull { next.modeEnabled(it) } ?: s.mode))
        }
    }

    Section("Watch screens")
    for (m in listOf(MODE_RUN) + MAP_MODES) {
        ListItem(
            headlineContent = { Text(MODE_NAMES[m]) },
            supportingContent = { Text(if (m == MODE_RUN) "3 stats screens" else "3 map screens and a stats page") },
            trailingContent = { Icon(painterResource(R.drawable.ic_chevron_right), null) },
            modifier = Modifier.clickable { onOpenScreens(m) },
        )
    }

    Section("Map")
    ChoiceRow("Orientation", listOf("North up", "Forwards up"), if (s.forwardsUp) 1 else 0) { onEdit(s.copy(forwardsUp = it == 1)) }
    ChoiceRow("Fields on the map", OVERLAY_NAMES, s.overlay) { onEdit(s.copy(overlay = it)) }
    SwitchRow("Off-route warning", "Vibrate when 50 m from the route", s.offCourseAlert) { onEdit(s.copy(offCourseAlert = it)) }
    ChoiceRow("Map tiles", TILE_SOURCE_NAMES, s.tileSource) { onEdit(s.copy(tileSource = it)) }
    when (s.tileSource) {
        TILES_OFFLINE -> OfflineRows(offline)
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
}

@Composable
private fun OfflineRows(o: OfflineMapState) {
    Hint("OpenAndroMaps maps work with no signal. Download your region, and optionally the Elevate style for trails and contours, then pick the files here.")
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
    ListItem(
        headlineContent = { Text("Map file") },
        supportingContent = { Text(o.mapName ?: "None: tap to pick a .map or .zip") },
        modifier = Modifier.clickable(onClick = o.onPickMap),
    )
    ListItem(
        headlineContent = { Text("Style") },
        supportingContent = { Text(o.themeName ?: "Built-in (no contours): tap to pick a style .zip") },
        trailingContent = o.themeName?.let { { TextButton(onClick = o.onClearTheme) { Text("Use built-in") } } },
        modifier = Modifier.clickable(onClick = o.onPickTheme),
    )
    o.status?.let { Hint(it) }
}

/** A map activity's map screens, then the stats page Select switches to. */
@Composable
private fun MapActivityScreens(map: List<Int>, stats: List<Int>, overlay: Int, onChange: (List<Int>, List<Int>) -> Unit) {
    Hint("Up/Down switch between map screens on the watch; a screen with no fields is skipped. Select switches to the stats page. Tap a field to change it.")
    if (overlay != OVERLAY_BAR && overlay != OVERLAY_CORNERS) Hint("Fields on the map is set to Map only, so map screens show no fields.")
    for (screen in 0 until MAP_SCREENS) {
        Section("Map screen ${screen + 1}")
        val slots = map.subList(screen * MAP_SLOTS, (screen + 1) * MAP_SLOTS)
        MapScreenMock(slots, overlay) { slot, stat ->
            onChange(map.toMutableList().also { it[screen * MAP_SLOTS + slot] = stat }, stats)
        }
    }
    Section("Stats page")
    StatsScreenMock(stats) { slot, stat -> onChange(map, stats.toMutableList().also { it[slot] = stat }) }
}

@Composable
private fun StatsScreens(slots: List<Int>, onChange: (List<Int>) -> Unit) {
    Hint("Up/Down switch between these screens on the watch; a screen with no fields is skipped. Tap a field to change it.")
    for (screen in 0 until STATS_SCREENS) {
        Section("Screen ${screen + 1}")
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

@Composable
private fun Section(title: String) {
    HorizontalDivider(Modifier.padding(top = 8.dp))
    Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp))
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
        supportingContent = { Text(options[selected]) },
        modifier = Modifier.clickable { choosing = true },
    )
    if (choosing) {
        ChoiceDialog(title, options, selected, onDismiss = { choosing = false }) {
            onSelect(it)
            choosing = false
        }
    }
}

@Composable
private fun ChoiceDialog(title: String, options: List<String>, selected: Int, onDismiss: () -> Unit, onSelect: (Int) -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            LazyColumn {
                itemsIndexed(options) { i, name ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().selectable(selected = i == selected, role = Role.RadioButton) { onSelect(i) },
                    ) {
                        RadioButton(selected = i == selected, onClick = null, modifier = Modifier.padding(12.dp))
                        Text(name)
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun MaxHrRow(maxHr: Int, onSet: (Int) -> Unit) {
    var editing by remember { mutableStateOf(false) }
    ListItem(
        headlineContent = { Text("Max heart rate") },
        supportingContent = { Text("$maxHr bpm, for heart rate zones") },
        modifier = Modifier.clickable { editing = true },
    )
    if (!editing) return
    var text by remember { mutableStateOf(maxHr.toString()) }
    val value = text.toIntOrNull()?.takeIf { it in 100..250 }
    AlertDialog(
        onDismissRequest = { editing = false },
        title = { Text("Max heart rate") },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                singleLine = true,
                suffix = { Text("bpm") },
                isError = value == null,
                supportingText = { if (value == null) Text("100 to 250") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            )
        },
        confirmButton = {
            TextButton(enabled = value != null, onClick = {
                value?.let(onSet)
                editing = false
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = { editing = false }) { Text("Cancel") } },
    )
}
