package org.luckyobserver.getafterit.ui

import kotlin.time.Clock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import org.jetbrains.compose.resources.painterResource
import org.luckyobserver.getafterit.resources.Res
import org.luckyobserver.getafterit.resources.ic_settings
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.luckyobserver.getafterit.course.CourseStore
import org.luckyobserver.getafterit.course.LatLon
import org.luckyobserver.getafterit.peripheral.Stats
import org.luckyobserver.getafterit.peripheral.TimerStats
import org.luckyobserver.getafterit.recording.Phase
import org.luckyobserver.getafterit.settings.TimerMode
import org.luckyobserver.getafterit.settings.WorkoutTimer
import org.luckyobserver.getafterit.recording.Gps
import org.luckyobserver.getafterit.course.Progress
import org.luckyobserver.getafterit.settings.Activity
import org.luckyobserver.getafterit.metrics.SkiState
import org.luckyobserver.getafterit.settings.Kind
import org.luckyobserver.getafterit.settings.PhoneStat
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import kotlin.math.roundToLong

/** Same as holding Up on the watch's paused screen. */

/** During an activity: the map behind a panel of large numbers, and hold to stop. The screen stays on. */
@Composable
fun RecordingScreen(
    stats: Stats?,
    gps: Gps?,
    route: Progress?,
    /** Laps of the route, null when repeating it. */
    routeLaps: Int?,
    course: CourseStore.Saved?,
    trail: List<LatLon>,
    nowMs: Long,
    miles: Boolean,
    /** The clock stat in 24-hour time. */
    clock24h: Boolean,
    paused: Boolean,
    activity: Activity,
    /** Seconds the bookmark note dialog waits before adding the bookmark without a note; 0 waits. */
    bookmarkNoteS: Int,
    /** Milliseconds Stop must be held. */
    stopHoldMs: Int,
    /** Pause (true) or resume (false). */
    onPause: (Boolean) -> Unit,
    onStop: () -> Unit,
    /** Marks a moment of the activity, with a note that may be empty. */
    onBookmark: (Long, String) -> Unit,
    /** The workout timer running, if any; it decides what Lap does. */
    timer: WorkoutTimer?,
    /** Starts a new lap now, or tells the timer. */
    onLap: () -> Unit,
    /** Undoes the last lap, merging the lap under way into the one before. */
    onDeleteLap: () -> Unit,
    onSettings: () -> Unit,
    map: MapSlot,
) {
    var marking by remember { mutableStateOf<Long?>(null) }  // when Bookmark was tapped, while its note is written
    marking?.let { timeMs ->
        BookmarkDialog(bookmarkNoteS, onDismiss = { marking = null }) {
            onBookmark(timeMs, it)
            marking = null
        }
    }
    val workout = activity.kind == Kind.WORKOUT

    // The map takes only the space above the stats, so its centre, where the marker is, stays in view.
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (!workout) map(course, trail, Modifier.fillMaxSize())

            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().statusBarsPadding().padding(12.dp)) {
                Surface(
                    shape = CircleShape,
                    color = if (paused) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.primaryContainer,
                ) {
                    val skiState = stats?.skiState?.takeIf { activity.kind == Kind.SKI }
                    val state = when (skiState) {
                        SkiState.RUN -> " · on a run"
                        SkiState.LIFT -> " · on a lift"
                        else -> ""
                    }
                    Text(if (paused) "Paused" else activity.name + state, style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
                }
                Spacer(Modifier.weight(1f))
                if (!workout) GpsStatus(gps, miles)
                FilledTonalIconButton(onClick = onSettings) { Icon(painterResource(Res.drawable.ic_settings), "Settings") }
            }
        }

        Surface(
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            tonalElevation = 2.dp,
            shadowElevation = 8.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.navigationBarsPadding().padding(horizontal = 20.dp, vertical = 16.dp),
            ) {
                // The stats come every few seconds; the timers count on each second between them.
                val live = stats?.at(nowMs)
                live?.timer?.let { TimerPanel(it, timer?.mode == TimerMode.COUNTDOWN) }
                val screens = activity.phoneScreens
                val pager = rememberPagerState { screens.size }
                fun value(stat: PhoneStat) = statValue(stat, live, route, routeLaps, miles, nowMs, clock24h)
                HorizontalPager(pager, verticalAlignment = Alignment.Top) { page ->
                    val (big, a, b, c, d) = screens[page]
                    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        Stat(big, value(big), MaterialTheme.typography.displayLarge)
                        StatRow(a to value(a), b to value(b))
                        StatRow(c to value(c), d to value(d))
                    }
                }
                if (screens.size > 1) Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    repeat(screens.size) {
                        val color = if (it == pager.currentPage) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                        Box(Modifier.size(8.dp).clip(CircleShape).background(color))
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stats?.let { "Updated ${(nowMs - it.atMs).coerceAtLeast(0) / 1000} s ago" } ?: "Starting…",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    stats?.lap?.takeIf { it > 1 && timer == null }?.let { lap ->
                        TextButton(onClick = onDeleteLap) { Text("Merge lap $lap into lap ${lap - 1}") }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    FilledTonalButton(onClick = { onPause(!paused) }, modifier = Modifier.weight(1f)) { Text(if (paused) "Resume" else "Pause") }
                    when (timer?.mode) {
                        null -> "Lap"
                        TimerMode.COUNTER, TimerMode.COUNTDOWN -> "Round done"
                        TimerMode.WINDOW -> "Work done"
                        TimerMode.INTERVALS -> null  // the timer switches by itself
                    }?.let {
                        // A timer takes Lap only while working.
                        val working = timer == null || stats?.timer?.phase == Phase.WORK
                        FilledTonalButton(onClick = onLap, enabled = !paused && working, modifier = Modifier.weight(1f)) { Text(it) }
                    }
                    FilledTonalButton(onClick = { marking = Clock.System.now().toEpochMilliseconds() }, modifier = Modifier.weight(1f)) { Text("Bookmark") }
                }
                HoldToStop("Hold to stop ${activity.name.lowercase()}", stopHoldMs, onStop)
            }
        }
    }
}

/** The round and phase, the time left in it (or into the round, when nothing ends it) and the work so far. */
@Composable
private fun TimerPanel(t: TimerStats, countdown: Boolean) {
    val left = t.leftMs?.let { (it + 999) / 1000 }
    val phase = when (t.phase) {
        Phase.WORK -> "Work"
        Phase.REST -> "Rest"
        Phase.DONE -> "Done"
    }
    val color = if (t.phase == Phase.REST) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary
    Column(Modifier.clearAndSetSemantics {
        contentDescription = "Round ${t.round}, $phase, ${left?.let { "${formatDuration(it)} left" } ?: ""}"
    }) {
        Text((if (countdown) "${t.rounds - t.round + 1} rounds left" else "Round ${t.round}" + (if (t.rounds > 0) " of ${t.rounds}" else "")) + " · $phase",
            style = MaterialTheme.typography.titleLarge, color = color)
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(
                when {
                    t.phase == Phase.DONE -> formatDuration(t.workMs / 1000)
                    left != null -> formatDuration(left)
                    else -> formatDuration(t.roundMs / 1000)
                },
                style = MaterialTheme.typography.displayLarge.tabular(), color = color,
            )
            Text(
                when {
                    t.phase == Phase.DONE -> "of work"
                    left != null -> "left"
                    else -> "this round"
                },
                style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(bottom = 12.dp),
            )
        }
        if (t.phase != Phase.DONE) {
            Text("Work so far ${formatDuration(t.workMs / 1000)}", style = MaterialTheme.typography.titleMedium)
        }
    }
}

// Tabular figures keep the digits from shifting as they tick.
private fun TextStyle.tabular() = copy(fontFeatureSettings = "tnum")

/** What [stat] reads now; "--" until it's known, as before the first stats or without a route. */
private fun statValue(
    stat: PhoneStat, stats: Stats?, route: Progress?, routeLaps: Int?, miles: Boolean, nowMs: Long, clock24h: Boolean,
): String = when (stat) {
    PhoneStat.EMPTY -> ""
    PhoneStat.CLOCK -> formatClock(nowMs, clock24h)
    PhoneStat.TIME -> stats?.let { formatDuration(it.elapsedMs / 1000) }
    PhoneStat.MOVING_TIME -> stats?.let { formatDuration(it.movingMs / 1000) }
    PhoneStat.DISTANCE -> stats?.let { formatDistance(it.distM.toDouble(), miles) }
    PhoneStat.PACE -> formatPace(stats?.paceSKm, miles)
    PhoneStat.AVG_PACE -> formatPace(stats?.takeIf { it.distM > 0 }?.let { (it.movingMs / it.distM).toInt() }, miles)
    PhoneStat.SPEED -> formatSpeed(stats?.paceSKm, miles)
    PhoneStat.CLIMB -> stats?.let { "+" + formatElevation(it.gainM, miles) }
    PhoneStat.DESCENT -> stats?.let { "-" + formatElevation(it.lossM, miles) }
    PhoneStat.HEART_RATE -> stats?.hr?.toString()
    PhoneStat.AVG_HR -> stats?.avgHr?.toString()
    PhoneStat.TO_GO -> route?.remainingM?.let { formatDistance(it, miles) }
    PhoneStat.LAP -> stats?.let { s -> s.lap.toString() + (routeLaps?.takeIf { route != null && it > 1 }?.let { " of $it" } ?: "") }
    PhoneStat.LAP_TIME -> stats?.let { formatDuration((it.elapsedMs - it.lapStartMs) / 1000) }
    PhoneStat.LAP_DISTANCE -> stats?.let { formatDistance((it.distM - it.lapStartM).toDouble(), miles) }
    PhoneStat.LAP_PACE -> formatPace(stats?.let { lapPace(it.distM - it.lapStartM, (it.movingMs - it.lapStartMovingMs) / 1000) }, miles)
    PhoneStat.LAP_SPEED -> formatSpeed(stats?.let { lapPace(it.distM - it.lapStartM, (it.movingMs - it.lapStartMovingMs) / 1000) }, miles)
    PhoneStat.LAST_LAP_TIME -> stats?.lastLap?.let { formatDuration(it.s) }
    PhoneStat.LAST_LAP_PACE -> formatPace(stats?.lastLap?.let { lapPace(it.m, it.movingS) }, miles)
    PhoneStat.LAST_LAP_SPEED -> formatSpeed(stats?.lastLap?.let { lapPace(it.m, it.movingS) }, miles)
    PhoneStat.LAP_TO_GO -> route?.let { formatDistance(it.lapRemainingM, miles) }
    // When the lap ends at the lap's pace so far.
    PhoneStat.LAP_ETA -> route?.let { r ->
        stats?.let { lapPace(it.distM - it.lapStartM, (it.movingMs - it.lapStartMovingMs) / 1000) }
            ?.let { formatClock(nowMs + (r.lapRemainingM * it).toLong(), clock24h) }
    }
    PhoneStat.SPLIT_TIME -> stats?.let { formatDuration((it.movingMs - it.splitStartMovingMs) / 1000) }
    PhoneStat.SPLIT_PACE -> formatPace(stats?.let { lapPace((it.distM % splitM(miles)).toLong(), (it.movingMs - it.splitStartMovingMs) / 1000) }, miles)
    PhoneStat.LAST_SPLIT_TIME -> stats?.lastSplitS?.let { formatDuration(it) }
    PhoneStat.LAST_SPLIT_PACE -> formatPace(stats?.lastSplitS?.let { (it * 1000 / splitM(miles)).toInt() }, miles)
    PhoneStat.RUNS -> stats?.skiRuns?.toString()
    PhoneStat.VERTICAL -> stats?.let { "-" + formatElevation(it.descentM, miles) }
    PhoneStat.TOP_SPEED -> stats?.let { formatSpeedMps(it.topMps, miles) }
    PhoneStat.DOWNHILL -> stats?.let { formatDistance(it.downhillM.toDouble(), miles) }
    PhoneStat.ZONE_NOW -> stats?.takeIf { it.hr != null && it.zoneMs.isNotEmpty() }?.let { formatDuration(it.zoneNowMs / 1000) }
    PhoneStat.ZONE_2_UP -> stats?.zoneMs?.takeIf { it.isNotEmpty() }?.let { formatDuration(it.drop(1).sum() / 1000) }
    PhoneStat.ZONE_3_UP -> stats?.zoneMs?.takeIf { it.isNotEmpty() }?.let { formatDuration(it.drop(2).sum() / 1000) }
    PhoneStat.ZONE_4_UP -> stats?.zoneMs?.takeIf { it.isNotEmpty() }?.let { formatDuration(it.drop(3).sum() / 1000) }
    PhoneStat.ZONE_5 -> stats?.zoneMs?.takeIf { it.isNotEmpty() }?.let { formatDuration(it.drop(4).sum() / 1000) }
    PhoneStat.MAX_SPEED -> stats?.let { formatSpeedMps(it.maxSpeedMps, miles) }
    PhoneStat.CLIMB_TO_GO -> route?.climbRemainingM?.let { "+" + formatElevation(it.roundToLong(), miles) }
    // Counted down to the sunset; nothing once it's down.
    PhoneStat.DAYLIGHT -> stats?.sunsetMs?.takeIf { it > nowMs }?.let { formatDuration((it - nowMs) / 1000) }
    PhoneStat.LAST_RUN_VERTICAL -> stats?.lastRun?.let { "-" + formatElevation(it.dropM.roundToLong(), miles) }
    PhoneStat.LAST_RUN_TIME -> stats?.lastRun?.let { formatDuration(it.movingMs / 1000) }
    PhoneStat.LAST_RUN_TOP_SPEED -> stats?.lastRun?.let { formatSpeedMps(it.topMps, miles) }
    PhoneStat.LAST_RUN_SPEED -> stats?.lastRun?.takeIf { it.movingMs > 0 }?.let { formatSpeedMps(it.distM * 1000 / it.movingMs, miles) }
    PhoneStat.LAST_RUN_DISTANCE -> stats?.lastRun?.let { formatDistance(it.distM, miles) }
    PhoneStat.LONGEST_RUN -> stats?.let { formatDistance(it.longestRunM, miles) }
    PhoneStat.TALLEST_RUN -> stats?.let { "-" + formatElevation(it.tallestRunM.roundToLong(), miles) }
    PhoneStat.PEAK_ALTITUDE -> stats?.maxEleM?.let { formatElevation(it.roundToLong(), miles) }
    PhoneStat.AVG_VERTICAL -> stats?.takeIf { it.skiRuns > 0 }?.let { "-" + formatElevation(it.descentM / it.skiRuns, miles) }
    PhoneStat.ON_RUNS -> stats?.let { formatDuration(it.runS) }
    PhoneStat.ON_LIFTS -> stats?.let { formatDuration(it.liftS) }
    PhoneStat.ABOVE_BASE -> stats?.let { s -> s.eleM?.let { e -> s.minEleM?.let { formatElevation((e - it).roundToLong(), miles) } } }
} ?: "--"

/** Seconds per km over [m] metres in [s] seconds, or null over too short a way to say. */
private fun lapPace(m: Long, s: Long): Int? = if (m < 10) null else (s * 1000 / m).toInt()

private fun splitM(miles: Boolean) = if (miles) METERS_PER_MILE else 1000.0

/** An empty slot keeps its space, so the screens line up as they're swiped. */
@Composable
private fun Stat(stat: PhoneStat, value: String, style: TextStyle, modifier: Modifier = Modifier) {
    val label = if (stat == PhoneStat.EMPTY) "" else stat.label
    Column(modifier.clearAndSetSemantics { contentDescription = "$label $value" }) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = style.tabular(), maxLines = 1)
    }
}

@Composable
private fun StatRow(left: Pair<PhoneStat, String>, right: Pair<PhoneStat, String>) {
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Stat(left.first, left.second, MaterialTheme.typography.headlineLarge, Modifier.weight(1f))
        Stat(right.first, right.second, MaterialTheme.typography.headlineLarge, Modifier.weight(1f))
    }
}

/** Fills while held and stops once full, so a brush or a pocket tap can't end the activity. */
@Composable
private fun HoldToStop(label: String, holdMs: Int, onStop: () -> Unit) {
    val stop by rememberUpdatedState(onStop)
    val progress = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxWidth()
            .height(64.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.errorContainer)
            .pointerInput(Unit) {
                detectTapGestures(onPress = {
                    val filling = scope.launch {
                        progress.animateTo(1f, tween(holdMs, easing = LinearEasing))
                        stop()
                    }
                    tryAwaitRelease()
                    if (progress.value < 1f) {
                        filling.cancel()
                        scope.launch { progress.animateTo(0f) }
                    }
                })
            }
            // A screen reader's double tap is already deliberate.
            .semantics {
                contentDescription = label
                onClick(label) { stop(); true }
            },
    ) {
        Box(Modifier.align(Alignment.CenterStart).fillMaxHeight().fillMaxWidth(progress.value).background(MaterialTheme.colorScheme.error))
        val filled = progress.value > 0.5f  // the fill has passed the centred text
        Text(label, style = MaterialTheme.typography.titleMedium,
            color = if (filled) MaterialTheme.colorScheme.onError else MaterialTheme.colorScheme.onErrorContainer)
    }
}

/**
 * The note for a bookmark. Unless [seconds] is 0, the Add button fills over that time and then adds the bookmark
 * without a note, so a glance at the phone mid-run is enough; tapping the note field stops it.
 */
@Composable
private fun BookmarkDialog(seconds: Int, onDismiss: () -> Unit, onAdd: (String) -> Unit) {
    var note by remember { mutableStateOf("") }
    var counting by remember { mutableStateOf(seconds > 0) }
    val progress = remember { Animatable(0f) }
    val add by rememberUpdatedState(onAdd)
    LaunchedEffect(counting) {
        if (!counting) return@LaunchedEffect
        progress.animateTo(1f, tween(seconds * 1000, easing = LinearEasing))
        add("")
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Bookmark") },
        text = {
            OutlinedTextField(
                value = note,
                onValueChange = { note = it },
                label = { Text("Note") },
                modifier = Modifier.onFocusChanged { if (it.isFocused) counting = false },
            )
        },
        confirmButton = {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer)
                    .clickable { add(note.trim()) }.height(40.dp).width(96.dp),
            ) {
                if (counting) {
                    Box(Modifier.align(Alignment.CenterStart).fillMaxHeight().fillMaxWidth(progress.value).background(MaterialTheme.colorScheme.primary))
                }
                val filled = counting && progress.value > 0.5f  // the fill has passed the centred text
                Text("Add", style = MaterialTheme.typography.labelLarge,
                    color = if (filled) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onPrimaryContainer)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
