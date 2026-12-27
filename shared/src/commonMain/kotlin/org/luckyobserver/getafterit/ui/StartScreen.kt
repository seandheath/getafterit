package org.luckyobserver.getafterit.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.IntrinsicSize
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
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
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
    /** Opens the recording screen, set up and waiting for Start. */
    onReady: () -> Unit,
    map: MapSlot,
    modifier: Modifier = Modifier,
) {
    val usesGps = picked.kind != Kind.WORKOUT
    val followsRoutes = picked.kind == Kind.GPS
    var picking by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<String?>(null) }
    var choosingLaps by remember { mutableStateOf(false) }
    var choosingTimer by remember { mutableStateOf(false) }
    val color = Color(picked.color)

    Column(modifier.fillMaxSize()) {
        Column(
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.weight(1f).padding(16.dp),
        ) {
            if (peripherals.isNotEmpty() || usesGps) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                // The same green and red as an activity map's start and finish dots.
                for (p in peripherals) StatusPill(Res.drawable.ic_watch, p.headline, if (p.working) Status.WORKING.color else Status.BROKEN.color, searching = false)
                if (usesGps) gpsShown(gps, miles).let { StatusPill(Res.drawable.ic_gps, listOfNotNull(it.headline, it.detail).joinToString(" · "), it.color, it.searching) }
            }
            // What to do about a peripheral that isn't working is too long for its pill.
            for (p in peripherals) if (!p.working && p.detail != null) {
                val action = p.onAction
                if (action != null) ListItem(
                    headlineContent = { Text(p.headline) },
                    supportingContent = { Text(p.detail) },
                    leadingContent = { Icon(painterResource(Res.drawable.ic_watch), null) },
                    colors = ListItemDefaults.colors(
                        containerColor = Color(0xFFC62828),
                        headlineColor = Color.White,
                        supportingColor = Color.White,
                        leadingIconColor = Color.White,
                    ),
                    modifier = Modifier.clip(MaterialTheme.shapes.large).clickable(onClick = action),
                ) else Text(p.detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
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
            val route = course?.takeIf { followRoute && followsRoutes }
            // Tinted with the activity's colour, the text the theme's own, so any colour reads; a bar of the full colour down its side.
            Box {
                Row(
                    Modifier.fillMaxWidth().height(IntrinsicSize.Min).clip(MaterialTheme.shapes.extraLarge)
                        .background(color.copy(alpha = 0.14f)).clickable { choosing = true },
                ) {
                    Box(Modifier.width(10.dp).fillMaxHeight().background(color))
                    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(picked.name, style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.Bold), modifier = Modifier.weight(1f))
                            Text("Change", style = MaterialTheme.typography.labelLarge)
                            Icon(painterResource(Res.drawable.ic_chevron_right), null)
                        }
                        if (followsRoutes) {
                            CardSetting(Res.drawable.ic_route, route?.let { "${it.name} · ${lapsText(it.course.totalM, routeLaps, miles)}" } ?: "No route · records your trail") { picking = true }
                            if (route != null && route.course.closed) CardSetting(
                                Res.drawable.ic_repeat, when (routeLaps) { null -> "Repeat until you stop"; 1 -> "Once"; else -> "$routeLaps laps" },
                            ) { choosingLaps = true }
                        }
                        if (!usesGps) CardSetting(Res.drawable.ic_timer, timer?.let(::timerText) ?: "No timer · records heart rate and where you start") { choosingTimer = true }
                    }
                }
                DropdownMenu(expanded = choosing, onDismissRequest = { choosing = false }) {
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
            if (followsRoutes) courseError?.let { Text(it, color = MaterialTheme.colorScheme.error) }

            if (!usesGps) {
                timer?.let { TimerPreview(it, color, Modifier.padding(top = 8.dp)) }
            } else {
                // The map takes the room the rest leaves, so the screen fits any phone without scrolling.
                Box(Modifier.weight(1f)) {
                    map(route, emptyList(), Modifier.fillMaxSize().clip(MaterialTheme.shapes.large))
                    if (route != null && route.course.closed && routeLaps != 1) {
                        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.secondaryContainer, modifier = Modifier.padding(12.dp)) {
                            Text(routeLaps?.let { "× $it" } ?: "Repeat", style = MaterialTheme.typography.labelLarge,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp))
                        }
                    }
                }
            }
        }

        Button(
            onClick = onReady,
            // Black or white, whichever contrasts more: at relative luminance 0.179 both give the same WCAG ratio.
            colors = ButtonDefaults.buttonColors(containerColor = color, contentColor = if (color.luminance() > 0.179f) Color.Black else Color.White),
            modifier = Modifier.padding(16.dp).fillMaxWidth().height(64.dp),
        ) {
            Text("Get ready", style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold, letterSpacing = 1.sp))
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

/** Seconds from hours, minutes and seconds as typed, blanks counting as 0; null when minutes or seconds pass 59, or for none. */
internal fun durationS(hms: List<String>): Int? {
    val (h, m, s) = hms.map { it.toIntOrNull() ?: 0 }
    if (m > 59 || s > 59) return null
    return (h * 3600 + m * 60 + s).takeIf { it > 0 }
}

/** [seconds] as hours, minutes and seconds to type over, leaving zeros blank. */
private fun hms(seconds: Int?): List<String> {
    val s = seconds ?: 0
    return listOf(s / 3600, s / 60 % 60, s % 60).map { if (it == 0) "" else "$it" }
}

/** A duration in separate hours, minutes and seconds boxes, as many Android number keyboards have no colon for "1:30". */
@Composable
private fun DurationFields(label: String, value: List<String>, hint: String?, onChange: (List<String>) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
        Text(label, style = MaterialTheme.typography.labelLarge)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("h", "min", "s").forEachIndexed { i, unit ->
                OutlinedTextField(
                    value = value[i],
                    onValueChange = { typed -> onChange(value.toMutableList().apply { set(i, typed.filter(Char::isDigit).take(2)) }) },
                    label = { Text(unit) },
                    isError = i > 0 && (value[i].toIntOrNull() ?: 0) > 59,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        hint?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
    }
}

/** No timer, or one of the [TimerMode]s with its numbers. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TimerSheet(timer: WorkoutTimer?, onDismiss: () -> Unit, onPick: (WorkoutTimer?) -> Unit) {
    var mode by remember { mutableStateOf(timer?.mode) }
    var rounds by remember { mutableStateOf(timer?.rounds?.takeIf { it > 0 }?.toString() ?: "") }
    var work by remember { mutableStateOf(hms(timer?.workS)) }
    var rest by remember { mutableStateOf(hms(timer?.restS)) }
    var cap by remember { mutableStateOf(hms(timer?.capS)) }
    val roundCount = rounds.toIntOrNull()?.takeIf { it > 0 }
    val picked = when (mode) {
        null -> null
        TimerMode.COUNTER -> if (cap.all(String::isEmpty)) WorkoutTimer(TimerMode.COUNTER) else durationS(cap)?.let { WorkoutTimer(TimerMode.COUNTER, capS = it) }
        TimerMode.COUNTDOWN -> roundCount?.let { WorkoutTimer(TimerMode.COUNTDOWN, it) }
        TimerMode.INTERVALS -> roundCount?.let { n ->
            durationS(work)?.let { w -> durationS(rest)?.let { r -> WorkoutTimer(TimerMode.INTERVALS, n, w, r) } }
        }
        TimerMode.WINDOW -> roundCount?.let { n -> durationS(work)?.let { w -> WorkoutTimer(TimerMode.WINDOW, n, w) } }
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
                DurationFields(if (mode == TimerMode.WINDOW) "Round time" else "Work", work, null) { work = it }
            }
            if (mode == TimerMode.INTERVALS) DurationFields("Rest", rest, null) { rest = it }
            if (mode == TimerMode.COUNTER) DurationFields("Time cap", cap, "Blank for none") { cap = it }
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

/** A status as a dot in its color, which pulses while [searching], with its icon and text. */
@Composable
private fun StatusPill(icon: DrawableResource, text: String, color: Color, searching: Boolean) {
    Row(
        Modifier.clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(Modifier.size(8.dp).pulsing(searching).clip(CircleShape).background(color))
        Icon(painterResource(icon), null, Modifier.size(18.dp))
        Text(text, style = MaterialTheme.typography.labelLarge)
    }
}

/** A setting of the activity, on its card. */
@Composable
private fun CardSetting(icon: DrawableResource, text: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large).background(MaterialTheme.colorScheme.surface).clickable(onClick = onClick).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(painterResource(icon), null)
        Text(text, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Icon(painterResource(Res.drawable.ic_chevron_right), null)
    }
}

/**
 * The workout [timer] at a glance, in [color]: how long it takes, or its rounds or cap, and its rounds as blocks, an
 * interval's work and rest to scale.
 */
@Composable
private fun TimerPreview(timer: WorkoutTimer, color: Color, modifier: Modifier) {
    val (big, small) = when (timer.mode) {
        TimerMode.INTERVALS -> formatDuration((timer.rounds * timer.workS + (timer.rounds - 1) * timer.restS).toLong()) to "total"
        TimerMode.WINDOW -> formatDuration((timer.rounds * timer.workS).toLong()) to "total"
        TimerMode.COUNTDOWN -> "${timer.rounds}" to "rounds"
        TimerMode.COUNTER -> (timer.capS ?: return).let { formatDuration(it.toLong()) to "cap" }
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(big, style = MaterialTheme.typography.displayMedium.copy(fontWeight = FontWeight.Bold))
            Text("  $small", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 8.dp))
        }
        if (timer.mode != TimerMode.COUNTER) Row(Modifier.fillMaxWidth().height(40.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            val workW = if (timer.mode == TimerMode.INTERVALS) timer.workS.toFloat() else 1f
            repeat(timer.rounds) { i ->
                Box(Modifier.weight(workW).fillMaxHeight().clip(MaterialTheme.shapes.extraSmall).background(color))
                if (timer.mode == TimerMode.INTERVALS && timer.restS > 0 && i < timer.rounds - 1) {
                    Box(Modifier.weight(timer.restS.toFloat()).fillMaxHeight().clip(MaterialTheme.shapes.extraSmall).background(color.copy(alpha = 0.25f)))
                }
            }
        }
    }
}
