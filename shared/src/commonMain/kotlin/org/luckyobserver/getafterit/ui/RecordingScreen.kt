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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.VerticalDivider
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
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
import org.luckyobserver.getafterit.resources.ic_downhill_skiing
import org.luckyobserver.getafterit.resources.ic_favorite
import org.luckyobserver.getafterit.resources.ic_flag
import org.luckyobserver.getafterit.resources.ic_landscape
import org.luckyobserver.getafterit.resources.ic_route
import org.luckyobserver.getafterit.resources.ic_schedule
import org.luckyobserver.getafterit.resources.ic_settings
import org.luckyobserver.getafterit.resources.ic_speed
import org.luckyobserver.getafterit.resources.ic_timer
import org.luckyobserver.getafterit.resources.ic_trending_down
import org.luckyobserver.getafterit.resources.ic_trending_up
import org.luckyobserver.getafterit.resources.ic_wb_sunny
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.luckyobserver.getafterit.course.CourseStore
import org.luckyobserver.getafterit.course.LatLon
import org.luckyobserver.getafterit.peripheral.Stats
import org.luckyobserver.getafterit.peripheral.TimerStats
import org.luckyobserver.getafterit.recording.Phase
import org.luckyobserver.getafterit.recording.TimerProgress
import org.luckyobserver.getafterit.recording.stats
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
import org.luckyobserver.getafterit.Alerts

/** Same as holding Up on the watch's paused screen. */

/** During an activity: the map behind a panel of large numbers, and hold to stop. The screen stays on. */
@Composable
fun RecordingScreen(
    /** Set up and waiting for [onStart], before anything is recorded; [onCancel] goes back to setting up. */
    ready: Boolean,
    onStart: () -> Unit,
    onCancel: () -> Unit,
    stats: Stats?,
    gps: Gps?,
    route: Progress?,
    /** Laps of the route, null when repeating it. */
    routeLaps: Int?,
    course: CourseStore.Saved?,
    trail: List<LatLon>,
    miles: Boolean,
    /** The clock stat in 24-hour time. */
    clock24h: Boolean,
    paused: Boolean,
    activity: Activity,
    /** Seconds the bookmark note dialog waits before adding the bookmark without a note; 0 waits. */
    bookmarkNoteS: Int,
    /** Milliseconds Stop must be held. */
    stopHoldMs: Int,
    /** Milliseconds Lap or Bookmark must be held to undo the last one. */
    undoHoldMs: Int,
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
    /** Undoes the last bookmark; false when there was none. */
    onDeleteBookmark: suspend () -> Boolean,
    onSettings: () -> Unit,
    map: MapSlot,
) {
    // Ticks on each whole second while recording, so timers go up by one second without recomposing the root app.
    var nowMs by remember { mutableStateOf(Clock.System.now().toEpochMilliseconds()) }
    LaunchedEffect(Unit) {
        while (true) {
            val next = (Clock.System.now().toEpochMilliseconds() / 1000 + 1) * 1000
            delay(next - Clock.System.now().toEpochMilliseconds())
            nowMs = next
        }
    }
    var popup by remember { mutableStateOf<Pair<String, Long>?>(null) }  // what was pressed, and when, so a repeat shows again
    fun pop(text: String) { popup = text to Clock.System.now().toEpochMilliseconds() }
    val scope = rememberCoroutineScope { Alerts.handler }
    LaunchedEffect(popup) {
        delay(2000)
        popup = null
    }
    var marking by remember { mutableStateOf<Long?>(null) }  // when Bookmark was tapped, while its note is written
    marking?.let { timeMs ->
        BookmarkDialog(bookmarkNoteS, onDismiss = { marking = null }) {
            onBookmark(timeMs, it)
            marking = null
            pop("Bookmark added")
        }
    }
    val workout = activity.kind == Kind.WORKOUT
    val screens = activity.screens.filter { it.show.shows(course != null) }
    val pager = rememberPagerState { screens.size }
    // Without a map, the stats fill the screen.
    // Once a swipe settles, not as it passes halfway, so the layout changes once.
    val fill = workout || screens[pager.settledPage].statsOnly

    // The map takes only the space above the stats, so its centre, where the marker is, stays in view.
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
            if (!fill) map(course, trail, Modifier.weight(1f).fillMaxWidth())

            Surface(
                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                tonalElevation = 2.dp,
                shadowElevation = 8.dp,
                modifier = if (fill) Modifier.weight(1f).fillMaxWidth() else Modifier.fillMaxWidth(),
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = (if (fill) Modifier.statusBarsPadding() else Modifier).navigationBarsPadding().padding(horizontal = 20.dp, vertical = 16.dp),
                ) {
                    // The stats come every few seconds; the timers count on each second between them.
                    val live = stats?.at(nowMs)
                    // Ready shows the timer as it will start.
                    (if (ready) timer?.stats(TimerProgress(), 0) else live?.timer)?.let { TimerPanel(it) }
                    fun value(stat: PhoneStat) = statValue(stat, live, route, routeLaps, miles, nowMs, clock24h)
                    // The activity, settings and GPS stay put beside the hero number as the screens swipe under them.
                    Box(if (fill) Modifier.weight(1f) else Modifier) {
                        HorizontalPager(pager, verticalAlignment = Alignment.Top) { page ->
                            // Laid out as the screen showing is, which the pager's height follows, even for one swiped in.
                            StatGrid(screens[page].stats, ::value, fill, if (fill) Modifier.fillMaxHeight() else Modifier)
                        }
                        Surface(
                            shape = CircleShape,
                            color = if (paused) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier.align(Alignment.TopStart),
                        ) {
                            val state = when (stats?.skiState?.takeIf { activity.kind == Kind.SKI }) {
                                SkiState.RUN -> " · on a run"
                                SkiState.LIFT -> " · on a lift"
                                else -> ""
                            }
                            Text(if (ready) "${activity.name} · ready" else if (paused) "Paused" else activity.name + state, style = MaterialTheme.typography.titleSmall,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp))
                        }
                        Column(Modifier.align(Alignment.TopEnd), horizontalAlignment = Alignment.CenterHorizontally) {
                            FilledTonalIconButton(onClick = onSettings) { Icon(painterResource(Res.drawable.ic_settings), "Settings") }
                            if (!workout) GpsStatus(gps, miles)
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
                    if (ready) {
                        Button(onClick = onStart, modifier = Modifier.fillMaxWidth().height(88.dp), shape = MaterialTheme.shapes.large) {
                            Text("Start", style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold))
                        }
                        TextButton(onClick = onCancel, modifier = Modifier.fillMaxWidth()) { Text("Change setup") }
                        return@Column
                    }
                    if (stats == null) Text("Starting…", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Button(onClick = { onPause(!paused) }, modifier = Modifier.weight(1f).height(88.dp), shape = MaterialTheme.shapes.large,
                            contentPadding = PaddingValues(horizontal = 8.dp)) {
                            Text(if (paused) "Resume" else "Pause", style = MaterialTheme.typography.titleLarge, maxLines = 1)
                        }
                        when (timer?.mode) {
                            null -> "Lap"
                            TimerMode.COUNTER, TimerMode.COUNTDOWN -> "Round done"
                            TimerMode.WINDOW -> "Work done"
                            TimerMode.INTERVALS -> null  // the timer switches by itself
                        }?.let {
                            // A timer takes Lap only while working.
                            val working = timer == null || stats?.timer?.phase == Phase.WORK
                            TapOrHold(it, "Undo lap", undoHoldMs, !paused && working, timer == null, Modifier.weight(1f),
                                onTap = {
                                    onLap()
                                    pop(if (timer != null) it else "Lap ${stats?.lap ?: 1} done · ${statValue(PhoneStat.LAP_TIME, stats?.at(nowMs), route, routeLaps, miles, nowMs, clock24h)}")
                                },
                                onHold = {
                                    if ((stats?.lap ?: 0) > 1) {
                                        onDeleteLap()
                                        pop("Lap undone")
                                    } else pop("No laps to undo")
                                })
                        }
                        TapOrHold("Bookmark", "Undo bookmark", undoHoldMs, true, true, Modifier.weight(1f),
                            onTap = { marking = Clock.System.now().toEpochMilliseconds() },
                            onHold = { scope.launch { pop(if (onDeleteBookmark()) "Bookmark undone" else "No bookmarks to undo") } })
                    }
                    HoldToStop("Hold to stop ${activity.name.lowercase()}", stopHoldMs, onStop)
                }
            }
        }
        // Confirms a press for 2 s, since a glance mid-run can't tell a tap that landed from one that didn't.
        popup?.let { (text, _) ->
            Surface(
                shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.inverseSurface, shadowElevation = 8.dp,
                modifier = Modifier.align(Alignment.Center).padding(24.dp),
            ) {
                Text(text, style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(horizontal = 32.dp, vertical = 24.dp))
            }
        }
    }
}

/**
 * The round and phase, in the phase's colour: the time left in it (or into the round, when nothing ends it), how far
 * through it the workout is, and the work so far.
 */
@Composable
private fun TimerPanel(t: TimerStats) {
    val colors = MaterialTheme.colorScheme
    val left = t.leftMs?.let { (it + 999) / 1000 }
    val phase = when (t.phase) {
        Phase.WORK -> "Work"
        Phase.REST -> "Rest"
        Phase.DONE -> "Done"
    }
    val round = if (t.rounds > 0) "${t.round}/${t.rounds}" else "${t.round}"
    val time = formatDuration(when {
        t.phase == Phase.DONE -> t.workMs / 1000
        left != null -> left
        else -> t.roundMs / 1000
    })
    val timeLabel = when {
        t.phase == Phase.DONE -> "Work done"
        left != null -> "$phase left"
        else -> "This round"
    }
    // How long the phase under way lasts, when something ends it.
    val spanMs = t.timer?.let {
        when (it.mode) {
            TimerMode.INTERVALS -> (if (t.phase == Phase.REST) it.restS else it.workS) * 1000L
            TimerMode.WINDOW -> it.workS * 1000L
            TimerMode.COUNTER, TimerMode.COUNTDOWN -> it.capS?.times(1000L)
        }
    }
    val through = if (spanMs != null && spanMs > 0 && t.leftMs != null && t.phase != Phase.DONE) 1f - t.leftMs.toFloat() / spanMs else null
    val (fill, ink) = when (t.phase) {
        Phase.WORK -> colors.primary to colors.onPrimary
        Phase.REST -> colors.tertiary to colors.onTertiary
        Phase.DONE -> colors.secondary to colors.onSecondary
    }
    val bold = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
    Surface(
        color = fill, contentColor = ink, shape = MaterialTheme.shapes.large,
        modifier = Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = "Round $round, $phase, $timeLabel $time" },
    ) {
        Column(Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(Modifier.fillMaxWidth()) {
                Text("Round $round", style = bold)
                Spacer(Modifier.weight(1f))
                Text(phase.uppercase(), style = bold)
            }
            val big = MaterialTheme.typography.displayLarge
            Text(time, style = big.tabular().copy(fontWeight = FontWeight.Bold, fontSize = big.fontSize * 1.3f), maxLines = 1)
            through?.let {
                Box(Modifier.fillMaxWidth().height(8.dp).clip(CircleShape).background(ink.copy(alpha = 0.3f))) {
                    Box(Modifier.fillMaxHeight().fillMaxWidth(it).clip(CircleShape).background(ink))
                }
            }
            Text(if (t.phase == Phase.DONE) timeLabel else "$timeLabel · work so far ${formatDuration(t.workMs / 1000)}",
                style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp))
        }
    }
}

// As wide as most numbers get: a time under an hour, a pace, a heart rate, a distance.
private const val SAMPLE_NUMBER = "88:88"

/** [value] split into its number and its unit, when its last word has no digits. */
internal fun splitUnit(value: String): Pair<String, String?> {
    val unit = value.substringAfterLast(' ', "").takeIf { it.isNotEmpty() && it.none(Char::isDigit) }
    return (if (unit == null) value else value.dropLast(unit.length + 1)) to unit
}

/**
 * The first stat big and centred, the rest in a ruled grid of two columns, units in the labels so the numbers line up.
 * With [fill], each number grows to the largest size its share of the space holds.
 */
@Composable
private fun StatGrid(stats: List<PhoneStat>, value: (PhoneStat) -> String, fill: Boolean, modifier: Modifier) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val bold = MaterialTheme.typography.displaySmall.tabular().copy(fontWeight = FontWeight.Bold)
    // An empty slot keeps its space, so the screens line up as they're swiped.
    @Composable fun Cell(stat: PhoneStat, numberStyle: TextStyle, labelStyle: TextStyle, modifier: Modifier) {
        val (number, unit) = splitUnit(value(stat))
        val label = if (stat == PhoneStat.EMPTY) "" else if (unit == null) stat.label else "${stat.label} ($unit)"
        Column(modifier.clearAndSetSemantics { contentDescription = "$label ${value(stat)}" }, horizontalAlignment = Alignment.CenterHorizontally) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                statIcon(stat)?.let {
                    Icon(painterResource(it), null, tint = muted,
                        modifier = Modifier.padding(end = 6.dp).size(with(LocalDensity.current) { labelStyle.fontSize.toDp() * 1.2f }))
                }
                Text(label, style = labelStyle, color = muted)
            }
            // Filling the screen, as big as a sample number fits its share of the space, so the size holds still as the
            // values come and change; either way, a longer number shrinks to fit.
            var space by remember { mutableStateOf(IntSize.Zero) }
            val measurer = rememberTextMeasurer()
            val max = if (!fill || space == IntSize.Zero) numberStyle.fontSize else remember(space, numberStyle) {
                fun fits(sp: Int) = measurer.measure(SAMPLE_NUMBER, numberStyle.copy(fontSize = sp.sp)).size
                    .let { it.width <= space.width && it.height <= space.height }
                var lo = 8
                var hi = 400
                while (lo < hi) {
                    val mid = (lo + hi + 1) / 2
                    if (fits(mid)) lo = mid else hi = mid - 1
                }
                lo.sp
            }
            Box((if (fill) Modifier.weight(1f) else Modifier).fillMaxWidth().padding(horizontal = 8.dp).onSizeChanged { space = it },
                contentAlignment = Alignment.Center) {
                Text(number, style = numberStyle, maxLines = 1, autoSize = TextAutoSize.StepBased(maxFontSize = max))
            }
        }
    }
    Column(modifier.fillMaxWidth()) {
        val big = MaterialTheme.typography.displayLarge
        Cell(stats.first(), big.tabular().copy(fontWeight = FontWeight.Bold, fontSize = big.fontSize * 1.4f), MaterialTheme.typography.titleMedium,
            Modifier.fillMaxWidth().then(if (fill) Modifier.weight(1.5f) else Modifier).padding(start = 56.dp, end = 56.dp, bottom = 12.dp))
        for (pair in stats.drop(1).chunked(2)) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Row((if (fill) Modifier.weight(1f) else Modifier).height(IntrinsicSize.Min)) {
                pair.forEachIndexed { i, stat ->
                    if (i == 1) VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Cell(stat, bold, MaterialTheme.typography.labelLarge, Modifier.weight(1f).fillMaxHeight().padding(vertical = 10.dp))
                }
            }
        }
    }
}

private fun statIcon(stat: PhoneStat) = when (stat) {
    PhoneStat.TIME, PhoneStat.ELAPSED, PhoneStat.MOVING_TIME, PhoneStat.LAP_TIME, PhoneStat.LAST_LAP_TIME, PhoneStat.SPLIT_TIME,
    PhoneStat.LAST_SPLIT_TIME, PhoneStat.LAST_RUN_TIME, PhoneStat.ON_RUNS, PhoneStat.ON_LIFTS -> Res.drawable.ic_timer
    PhoneStat.CLOCK, PhoneStat.LAP_ETA -> Res.drawable.ic_schedule
    PhoneStat.DISTANCE, PhoneStat.LAP_DISTANCE, PhoneStat.LAST_RUN_DISTANCE, PhoneStat.LONGEST_RUN -> Res.drawable.ic_route
    PhoneStat.PACE, PhoneStat.AVG_PACE, PhoneStat.AVG_SPEED, PhoneStat.SPEED, PhoneStat.LAP_PACE, PhoneStat.LAP_SPEED, PhoneStat.LAST_LAP_PACE,
    PhoneStat.LAST_LAP_SPEED, PhoneStat.SPLIT_PACE, PhoneStat.LAST_SPLIT_PACE, PhoneStat.TOP_SPEED, PhoneStat.MAX_SPEED,
    PhoneStat.LAST_RUN_TOP_SPEED, PhoneStat.LAST_RUN_SPEED -> Res.drawable.ic_speed
    PhoneStat.CLIMB, PhoneStat.CLIMB_TO_GO, PhoneStat.ABOVE_BASE -> Res.drawable.ic_trending_up
    PhoneStat.DESCENT, PhoneStat.DOWNHILL, PhoneStat.VERTICAL, PhoneStat.LAST_RUN_VERTICAL, PhoneStat.AVG_VERTICAL, PhoneStat.TALLEST_RUN -> Res.drawable.ic_trending_down
    PhoneStat.HEART_RATE, PhoneStat.AVG_HR, PhoneStat.ZONE_NOW, PhoneStat.ZONE_2_UP, PhoneStat.ZONE_3_UP, PhoneStat.ZONE_4_UP, PhoneStat.ZONE_5 -> Res.drawable.ic_favorite
    PhoneStat.LAP, PhoneStat.TO_GO, PhoneStat.LAP_TO_GO -> Res.drawable.ic_flag
    PhoneStat.RUNS -> Res.drawable.ic_downhill_skiing
    PhoneStat.PEAK_ALTITUDE -> Res.drawable.ic_landscape
    PhoneStat.DAYLIGHT -> Res.drawable.ic_wb_sunny
    PhoneStat.EMPTY -> null
}

// Tabular figures keep the digits from shifting as they tick.
private fun TextStyle.tabular() = copy(fontFeatureSettings = "tnum")

/** What [stat] reads now; "--" until it's known, as before the first stats or without a route. */
private fun statValue(
    stat: PhoneStat, stats: Stats?, route: Progress?, routeLaps: Int?, miles: Boolean, nowMs: Long, clock24h: Boolean,
): String = when (stat) {
    PhoneStat.EMPTY -> ""
    PhoneStat.CLOCK -> formatClock(nowMs, clock24h)
    PhoneStat.TIME -> stats?.let { formatDuration(it.timeMs / 1000) }
    PhoneStat.ELAPSED -> stats?.let { formatDuration(it.elapsedMs / 1000) }
    PhoneStat.MOVING_TIME -> stats?.let { formatDuration(it.movingMs / 1000) }
    PhoneStat.DISTANCE -> stats?.let { formatDistance(it.distM.toDouble(), miles) }
    PhoneStat.PACE -> formatPace(stats?.paceSKm, miles)
    PhoneStat.AVG_PACE -> formatPace(stats?.takeIf { it.distM > 0 }?.let { (it.movingMs / it.distM).toInt() }, miles)
    PhoneStat.AVG_SPEED -> formatSpeed(stats?.takeIf { it.distM > 0 }?.let { (it.movingMs / it.distM).toInt() }, miles)
    PhoneStat.SPEED -> formatSpeed(stats?.paceSKm, miles)
    PhoneStat.CLIMB -> stats?.let { "+" + formatElevation(it.gainM, miles) }
    PhoneStat.DESCENT -> stats?.let { "-" + formatElevation(it.lossM, miles) }
    PhoneStat.HEART_RATE -> stats?.hr?.toString()
    PhoneStat.AVG_HR -> stats?.avgHr?.toString()
    PhoneStat.TO_GO -> route?.remainingM?.let { formatDistance(it, miles) }
    PhoneStat.LAP -> stats?.let { s -> s.lap.toString() + (routeLaps?.takeIf { route != null && it > 1 }?.let { " of $it" } ?: "") }
    PhoneStat.LAP_TIME -> stats?.let { formatDuration((it.timeMs - it.lapStartMs) / 1000) }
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

/** Fills while held and stops once full, so a brush or a pocket tap can't end the activity. */
@Composable
private fun HoldToStop(label: String, holdMs: Int, onStop: () -> Unit) {
    val stop by rememberUpdatedState(onStop)
    val currentHoldMs by rememberUpdatedState(holdMs)
    val progress = remember { Animatable(0f) }
    val scope = rememberCoroutineScope { Alerts.handler }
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
                        progress.animateTo(1f, tween(currentHoldMs, easing = LinearEasing))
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

/** A button that does [onTap] when tapped and, held, fills over [holdMs] showing [holdText] and then does [onHold]. */
@Composable
private fun TapOrHold(text: String, holdText: String, holdMs: Int, tapEnabled: Boolean, holdEnabled: Boolean, modifier: Modifier, onTap: () -> Unit, onHold: () -> Unit) {
    val tap by rememberUpdatedState(onTap)
    val hold by rememberUpdatedState(onHold)
    val currentHoldMs by rememberUpdatedState(holdMs)
    val canTap by rememberUpdatedState(tapEnabled)
    val canHold by rememberUpdatedState(holdEnabled)
    val progress = remember { Animatable(0f) }
    var holding by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope { Alerts.handler }
    val colors = MaterialTheme.colorScheme
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .height(88.dp)
            .clip(MaterialTheme.shapes.large)
            .background(if (tapEnabled) colors.primary else colors.onSurface.copy(alpha = 0.12f))
            .pointerInput(Unit) {
                detectTapGestures(onPress = {
                    val filling = scope.launch {
                        delay(viewConfiguration.longPressTimeoutMillis)
                        if (!canHold) return@launch
                        holding = true
                        progress.animateTo(1f, tween(currentHoldMs, easing = LinearEasing))
                        hold()
                    }
                    val released = tryAwaitRelease()
                    filling.cancel()
                    if (!holding && released && canTap) tap()
                    holding = false
                    progress.snapTo(0f)
                })
            }
            .semantics {
                contentDescription = text
                if (tapEnabled) onClick(text) { tap(); true }
                if (holdEnabled) onLongClick(holdText) { hold(); true }
            },
    ) {
        Box(Modifier.align(Alignment.CenterStart).fillMaxHeight().fillMaxWidth(progress.value).background(colors.error))
        Text(if (holding) holdText else text, style = MaterialTheme.typography.titleLarge, maxLines = 1,
            color = when {
                holding -> colors.onError
                tapEnabled -> colors.onPrimary
                else -> colors.onSurface.copy(alpha = 0.38f)
            })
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
