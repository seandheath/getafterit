package org.luckyobserver.getafterit.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import org.jetbrains.compose.resources.DrawableResource
import org.luckyobserver.getafterit.resources.ic_gps
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.IconButton
import androidx.compose.material3.Switch
import androidx.compose.material3.TextButton
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import org.jetbrains.compose.resources.painterResource
import org.luckyobserver.getafterit.peripheral.PeripheralStatus
import org.luckyobserver.getafterit.recording.Gps
import org.luckyobserver.getafterit.resources.Res
import org.luckyobserver.getafterit.resources.ic_add
import org.luckyobserver.getafterit.resources.ic_chevron_right
import org.luckyobserver.getafterit.resources.ic_info
import org.luckyobserver.getafterit.resources.ic_repeat
import org.luckyobserver.getafterit.resources.ic_route
import org.luckyobserver.getafterit.resources.ic_settings
import org.luckyobserver.getafterit.resources.ic_watch
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import org.luckyobserver.getafterit.course.CourseStore
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.RadioButton
import androidx.compose.ui.semantics.Role
import org.luckyobserver.getafterit.resources.ic_timer
import org.luckyobserver.getafterit.settings.TimerMode
import org.luckyobserver.getafterit.settings.WorkoutTimer
import org.luckyobserver.getafterit.settings.Activity
import org.luckyobserver.getafterit.settings.Kind

/**
 * Before an activity: peripherals' status, which activity (those on the watch), its route when it has GPS, and a big Start.
 * [followRoute] says whether the loaded [course] is followed or the activity just records its trail.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StartScreen(
    activities: List<Activity>,
    picked: Activity,
    onPick: (Activity) -> Unit,
    followRoute: Boolean,
    /** Laps of the route, null to repeat it until stopping. */
    routeLaps: Int?,
    onRouteLaps: (Int?) -> Unit,
    /** The route laps itself at its start line; otherwise only Lap does. */
    routeLapsAuto: Boolean,
    onRouteLapsAuto: (Boolean) -> Unit,
    /** A workout's timer, null for none. */
    timer: WorkoutTimer?,
    onTimer: (WorkoutTimer?) -> Unit,
    onNoRoute: () -> Unit,
    /** Each peripheral's line, such as a watch's. */
    peripherals: List<PeripheralStatus>,
    gps: Gps?,
    /** Why backing up to the folder fails, or null when it works or there's none. */
    backupError: String?,
    onBackupProblem: () -> Unit,
    /** A newer release's tag, and what downloads its APK. */
    update: String?,
    onUpdate: (String) -> Unit,
    course: CourseStore.Saved?,
    courseError: String?,
    miles: Boolean,
    routes: List<CourseStore.Saved>,
    /** Picks a saved route and follows it. */
    onPickRoute: (String) -> Unit,
    onImportRoute: () -> Unit,
    onRenameRoute: (String, String) -> Unit,
    onDeleteRoute: (String) -> Unit,
    onStart: () -> Unit,
    map: MapSlot,
    modifier: Modifier = Modifier,
) {
    val usesGps = picked.kind != Kind.WORKOUT
    val followsRoutes = picked.kind == Kind.GPS
    var picking by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<String?>(null) }
    var choosingLaps by remember { mutableStateOf(false) }
    var choosingTimer by remember { mutableStateOf(false) }

    Column(modifier.fillMaxSize()) {
        Column(
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.weight(1f).padding(16.dp),
        ) {
            // The peripherals' status and the GPS's share a row, half each; either alone fills it.
            if (peripherals.isNotEmpty() || usesGps) Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                for (p in peripherals) StatusBanner(
                    Res.drawable.ic_watch, p.headline, p.detail,
                    // The same green and red as an activity map's start and finish dots.
                    if (p.working) Status.WORKING.color else Status.BROKEN.color, searching = false,
                    Modifier.weight(1f),
                )
                if (usesGps) gpsShown(gps, miles).let { StatusBanner(Res.drawable.ic_gps, it.headline, it.detail, it.color, it.searching, Modifier.weight(1f)) }
            }

            if (backupError != null) ListItem(
                headlineContent = { Text("Backup isn't working") },
                supportingContent = { Text(backupError) },
                leadingContent = { Icon(painterResource(Res.drawable.ic_settings), null) },
                colors = ListItemDefaults.colors(
                    containerColor = Color(0xFFC62828),
                    headlineColor = Color.White,
                    supportingColor = Color.White,
                    leadingIconColor = Color.White,
                ),
                modifier = Modifier.clip(MaterialTheme.shapes.large).clickable(onClick = onBackupProblem),
            )

            if (update != null) ListItem(
                headlineContent = { Text("Update available: $update") },
                supportingContent = { Text("Download it from GitHub and open it to install") },
                leadingContent = { Icon(painterResource(Res.drawable.ic_info), null) },
                colors = ListItemDefaults.colors(
                    containerColor = Status.WORKING.color,
                    headlineColor = Color.White,
                    supportingColor = Color.White,
                    leadingIconColor = Color.White,
                ),
                modifier = Modifier.clip(MaterialTheme.shapes.large).clickable { onUpdate(update) },
            )

            var choosing by remember { mutableStateOf(false) }
            ExposedDropdownMenuBox(expanded = choosing, onExpandedChange = { choosing = it }) {
                OutlinedTextField(
                    value = picked.name,
                    onValueChange = {},
                    readOnly = true,
                    label = { Text("Activity") },
                    leadingIcon = { ColorDot(picked.color) },
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(choosing) },
                    modifier = Modifier.menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable).fillMaxWidth(),
                )
                ExposedDropdownMenu(expanded = choosing, onDismissRequest = { choosing = false }) {
                    activities.forEach { a ->
                        DropdownMenuItem(
                            text = { Text(a.name) },
                            leadingIcon = { ColorDot(a.color) },
                            onClick = {
                                onPick(a)
                                choosing = false
                            },
                        )
                    }
                }
            }

            if (followsRoutes) {
                val route = course?.takeIf { followRoute }
                ListItem(
                    overlineContent = { Text("Route") },
                    headlineContent = { Text(route?.name ?: "No route") },
                    supportingContent = { Text(route?.let { lapsText(it.course.totalM, routeLaps, miles) } ?: "Records your trail") },
                    leadingContent = { Icon(painterResource(Res.drawable.ic_route), null) },
                    trailingContent = { Icon(painterResource(Res.drawable.ic_chevron_right), null) },
                    colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    modifier = Modifier.clip(MaterialTheme.shapes.large).clickable { picking = true },
                )
                if (route != null && route.course.closed) {
                    ListItem(
                        overlineContent = { Text("Laps") },
                        headlineContent = { Text(when (routeLaps) { null -> "Repeat until you stop"; 1 -> "Once"; else -> "$routeLaps laps" }) },
                        leadingContent = { Icon(painterResource(Res.drawable.ic_repeat), null) },
                        trailingContent = { Icon(painterResource(Res.drawable.ic_chevron_right), null) },
                        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                        modifier = Modifier.clip(MaterialTheme.shapes.large).clickable { choosingLaps = true },
                    )
                }
                courseError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }

            if (!usesGps) {
                ListItem(
                    overlineContent = { Text("Timer") },
                    headlineContent = { Text(timer?.let(::timerText) ?: "No timer") },
                    supportingContent = { Text(timer?.mode?.label ?: "Records your heart rate over time and the place you start") },
                    leadingContent = { Icon(painterResource(Res.drawable.ic_timer), null) },
                    trailingContent = { Icon(painterResource(Res.drawable.ic_chevron_right), null) },
                    colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    modifier = Modifier.clip(MaterialTheme.shapes.large).clickable { choosingTimer = true },
                )
            } else {
                // The map takes the room the rest leaves, so the screen fits any phone without scrolling.
                Box(Modifier.weight(1f)) {
                    map(course?.takeIf { followRoute && followsRoutes }, emptyList(), Modifier.fillMaxSize().clip(MaterialTheme.shapes.large))
                    if (followRoute && followsRoutes && course?.course?.closed == true && routeLaps != 1) {
                        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.secondaryContainer, modifier = Modifier.padding(12.dp)) {
                            Text(routeLaps?.let { "× $it" } ?: "Repeat", style = MaterialTheme.typography.labelLarge,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp))
                        }
                    }
                }
            }
        }

        val color = Color(picked.color)
        Button(
            onClick = onStart,
            // Black or white, whichever contrasts more: at relative luminance 0.179 both give the same WCAG ratio.
            colors = ButtonDefaults.buttonColors(containerColor = color, contentColor = if (color.luminance() > 0.179f) Color.Black else Color.White),
            modifier = Modifier.padding(16.dp).fillMaxWidth().height(64.dp),
        ) {
            Text("Start", style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold, letterSpacing = 1.sp))
        }
    }

    if (choosingTimer) {
        TimerSheet(timer, onDismiss = { choosingTimer = false }) {
            onTimer(it)
            choosingTimer = false
        }
    }

    if (choosingLaps) {
        LapsSheet(routeLaps, routeLapsAuto, onRouteLapsAuto, onDismiss = { choosingLaps = false }) {
            onRouteLaps(it)
            choosingLaps = false
        }
    }

    if (picking) {
        ModalBottomSheet(onDismissRequest = { picking = false }) {
            Text("Choose a route", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 16.dp))
            LazyColumn {
                item {
                    ListItem(
                        headlineContent = { Text("No route") },
                        supportingContent = { Text("Records your trail") },
                        modifier = Modifier.clickable {
                            onNoRoute()
                            picking = false
                        },
                    )
                }
                items(routes, key = { it.name }) { route ->
                    ListItem(
                        headlineContent = { Text(route.name) },
                        supportingContent = { Text(formatDistance(route.course.totalM, miles)) },
                        leadingContent = { Icon(painterResource(Res.drawable.ic_route), null) },
                        trailingContent = {
                            OverflowMenu("More for ${route.name}", listOf(
                                "Rename" to { renaming = route.name },
                                "Delete" to { onDeleteRoute(route.name) },
                            ))
                        },
                        modifier = Modifier.clickable {
                            onPickRoute(route.name)
                            picking = false
                        },
                    )
                }
                item {
                    ListItem(
                        headlineContent = { Text("Import GPX") },
                        leadingContent = { Icon(painterResource(Res.drawable.ic_add), null) },
                        modifier = Modifier.clickable {
                            picking = false
                            onImportRoute()
                        },
                    )
                }
            }
        }
    }
    renaming?.let { from ->
        RenameDialog("Rename route", from, taken = routes.map { it.name }, onDismiss = { renaming = null }) { to ->
            onRenameRoute(from, to)
            renaming = null
        }
    }
}

@Composable
private fun ColorDot(color: Int) {
    Box(Modifier.size(12.dp).clip(CircleShape).background(Color(color)))
}

private fun lapsText(lapM: Double, laps: Int?, miles: Boolean) = when (laps) {
    null -> formatDistance(lapM, miles) + " · repeat"
    1 -> formatDistance(lapM, miles)
    else -> "${formatDistance(lapM, miles)} × $laps = ${formatDistance(lapM * laps, miles)}"
}

/** What [timer] runs, in a line. */
fun timerText(timer: WorkoutTimer): String = when (timer.mode) {
    TimerMode.COUNTER -> timer.capS?.let { "As many rounds as you can in ${formatDuration(it.toLong())}" } ?: "Counting rounds"
    TimerMode.COUNTDOWN -> "${timer.rounds} rounds, counted down"
    TimerMode.INTERVALS -> "${timer.rounds} × ${formatDuration(timer.workS.toLong())} work, ${formatDuration(timer.restS.toLong())} rest"
    TimerMode.WINDOW -> "${timer.rounds} rounds of ${formatDuration(timer.workS.toLong())}"
}

/** Seconds from "1:30" or "90"; null for anything else, or none. */
private fun parseDuration(text: String): Int? {
    val parts = text.trim().split(":").map { it.toIntOrNull() ?: return null }
    val s = when (parts.size) {
        1 -> parts[0]
        2 -> if (parts[1] < 60) parts[0] * 60 + parts[1] else return null
        else -> return null
    }
    return s.takeIf { it > 0 }
}

/** No timer, or one of the [TimerMode]s with its numbers. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TimerSheet(timer: WorkoutTimer?, onDismiss: () -> Unit, onPick: (WorkoutTimer?) -> Unit) {
    var mode by remember { mutableStateOf(timer?.mode) }
    fun text(s: Int?) = s?.takeIf { it > 0 }?.let { formatDuration(it.toLong()) } ?: ""
    var rounds by remember { mutableStateOf(timer?.rounds?.takeIf { it > 0 }?.toString() ?: "") }
    var work by remember { mutableStateOf(text(timer?.workS)) }
    var rest by remember { mutableStateOf(text(timer?.restS)) }
    var cap by remember { mutableStateOf(text(timer?.capS)) }
    val roundCount = rounds.toIntOrNull()?.takeIf { it > 0 }
    val picked = when (mode) {
        null -> null
        TimerMode.COUNTER -> if (cap.isBlank()) WorkoutTimer(TimerMode.COUNTER) else parseDuration(cap)?.let { WorkoutTimer(TimerMode.COUNTER, capS = it) }
        TimerMode.COUNTDOWN -> roundCount?.let { WorkoutTimer(TimerMode.COUNTDOWN, it) }
        TimerMode.INTERVALS -> roundCount?.let { n ->
            parseDuration(work)?.let { w -> parseDuration(rest)?.let { r -> WorkoutTimer(TimerMode.INTERVALS, n, w, r) } }
        }
        TimerMode.WINDOW -> roundCount?.let { n -> parseDuration(work)?.let { w -> WorkoutTimer(TimerMode.WINDOW, n, w) } }
    }
    @Composable
    fun field(label: String, value: String, supporting: String, onChange: (String) -> Unit) = OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        supportingText = { Text(supporting) },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        singleLine = true,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
    )
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
            Text("Timer", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 16.dp))
            val choices = listOf(
                null to "Time and heart rate only",
                TimerMode.COUNTER to "Lap ends each round, with an optional time cap",
                TimerMode.COUNTDOWN to "Lap counts down set rounds and the last one stops",
                TimerMode.INTERVALS to "Set rounds of work and rest, switched automatically",
                TimerMode.WINDOW to "Timed rounds where Lap starts the rest",
            )
            for ((m, about) in choices) {
                ListItem(
                    headlineContent = { Text(m?.label ?: "No timer") },
                    supportingContent = { Text(about) },
                    leadingContent = { RadioButton(selected = mode == m, onClick = null) },
                    modifier = Modifier.selectable(selected = mode == m, role = Role.RadioButton) { mode = m },
                )
            }
            if (mode == TimerMode.INTERVALS || mode == TimerMode.WINDOW || mode == TimerMode.COUNTDOWN) {
                field("Rounds", rounds, "1 or more") { rounds = it.filter(Char::isDigit) }
            }
            if (mode == TimerMode.INTERVALS || mode == TimerMode.WINDOW) {
                field(if (mode == TimerMode.WINDOW) "Round time" else "Work", work, "Minutes:seconds, or seconds") { work = it }
            }
            if (mode == TimerMode.INTERVALS) field("Rest", rest, "Minutes:seconds, or seconds") { rest = it }
            if (mode == TimerMode.COUNTER) field("Time cap", cap, "Minutes:seconds, or blank for none") { cap = it }
            Button(
                onClick = { onPick(picked) },
                enabled = mode == null || picked != null,
                modifier = Modifier.align(Alignment.End).padding(16.dp),
            ) { Text("Set") }
        }
    }
}

/** Once, a number of laps, or repeat until stopping. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LapsSheet(laps: Int?, auto: Boolean, onAuto: (Boolean) -> Unit, onDismiss: () -> Unit, onPick: (Int?) -> Unit) {
    var count by remember { mutableStateOf(laps?.takeIf { it > 1 }?.toString() ?: "") }
    val number = count.toIntOrNull()?.takeIf { it >= 2 }
    var explaining by remember { mutableStateOf(false) }
    if (explaining) AlertDialog(
        onDismissRequest = { explaining = false },
        confirmButton = { TextButton(onClick = { explaining = false }) { Text("OK") } },
        title = { Text("Counting laps at the start") },
        text = {
            Text("The phone follows where you are along the route. Once you've gone round it and come back past its " +
                "start, a new lap begins. Pressing Lap still starts one; a press within 30 s of the route's own lap " +
                "replaces it, so one crossing never makes two laps. Turned off, only Lap starts a new lap.")
        },
    )
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Text("Laps", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 16.dp))
        ListItem(
            headlineContent = { Text("Count laps at the start") },
            supportingContent = { Text(if (auto) "A new lap each time you pass the route's start" else "Only when you press Lap") },
            leadingContent = { IconButton(onClick = { explaining = true }) { Icon(painterResource(Res.drawable.ic_info), "How laps are counted") } },
            trailingContent = { Switch(checked = auto, onCheckedChange = onAuto) },
        )
        ListItem(headlineContent = { Text("Once") }, modifier = Modifier.clickable { onPick(1) })
        ListItem(
            headlineContent = {
                OutlinedTextField(
                    value = count,
                    onValueChange = { count = it.filter(Char::isDigit) },
                    label = { Text("Number of laps") },
                    isError = count.isNotEmpty() && number == null,
                    supportingText = { Text("2 or more") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                )
            },
            trailingContent = { Button(onClick = { onPick(number) }, enabled = number != null) { Text("Set") } },
        )
        ListItem(
            headlineContent = { Text("Repeat until you stop") },
            supportingContent = { Text("Counts laps as you go") },
            modifier = Modifier.clickable { onPick(null) }.padding(bottom = 24.dp),
        )
    }
}

/** A status in its color, with an icon that pulses while [searching]; dark text on the GPS's yellow, white on the rest. */
@Composable
private fun StatusBanner(icon: DrawableResource, headline: String, detail: String?, color: Color, searching: Boolean, modifier: Modifier) {
    val text = if (color.luminance() > 0.5f) Color.Black else Color.White
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.fillMaxHeight().clip(MaterialTheme.shapes.large).background(color).padding(12.dp),
    ) {
        Icon(painterResource(icon), null, tint = text, modifier = Modifier.pulsing(searching))
        Spacer(Modifier.width(12.dp))
        Column {
            Text(headline, style = MaterialTheme.typography.titleSmall, color = text)
            detail?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = text) }
        }
    }
}
