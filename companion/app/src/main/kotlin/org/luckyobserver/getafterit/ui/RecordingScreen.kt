package org.luckyobserver.getafterit.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.luckyobserver.getafterit.R
import org.luckyobserver.getafterit.course.CourseStore
import org.luckyobserver.getafterit.course.LatLon
import org.luckyobserver.getafterit.pebble.LiveRun
import org.luckyobserver.getafterit.course.Progress
import org.luckyobserver.getafterit.settings.Activity
import org.luckyobserver.getafterit.metrics.SkiState
import org.luckyobserver.getafterit.settings.Kind

/** Same as holding Up on the watch's paused screen. */
private const val STOP_HOLD_MS = 2000

/** During an activity: the map behind a panel of large numbers, and hold to stop. The screen stays on. */
@Composable
fun RecordingScreen(
    stats: LiveRun.Stats?,
    route: Progress?,
    /** Laps of the route, null when repeating it. */
    routeLaps: Int?,
    course: CourseStore.Saved?,
    trail: List<LatLon>,
    nowMs: Long,
    miles: Boolean,
    paused: Boolean,
    activity: Activity,
    onStop: () -> Unit,
    onSettings: () -> Unit,
) {
    val view = LocalView.current
    DisposableEffect(view) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }
    val workout = activity.kind == Kind.WORKOUT

    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
        if (!workout) PhoneMap(course, trail, Modifier.fillMaxSize())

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
            FilledTonalIconButton(onClick = onSettings) { Icon(painterResource(R.drawable.ic_settings), "Settings") }
        }

        Surface(
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            tonalElevation = 2.dp,
            shadowElevation = 8.dp,
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth(),
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.navigationBarsPadding().padding(horizontal = 20.dp, vertical = 16.dp),
            ) {
                if (workout) {
                    Stat("Time", stats?.let { formatDuration(it.elapsedS) } ?: "--", MaterialTheme.typography.displayLarge)
                    StatRow(
                        "Heart rate" to (stats?.hr?.toString() ?: "--"),
                        "Average HR" to (stats?.avgHr?.toString() ?: "--"),
                    )
                } else if (activity.kind == Kind.SKI) {
                    Stat("Speed", formatSpeed(stats?.paceSKm, miles), MaterialTheme.typography.displayLarge)
                    StatRow(
                        "Runs" to (stats?.skiRuns?.toString() ?: "--"),
                        "Vertical" to (stats?.let { "-" + formatElevation(it.descentM, miles) } ?: "--"),
                    )
                    StatRow(
                        "Top speed" to (stats?.let { formatSpeedMps(it.topMps, miles) } ?: "--"),
                        "Downhill" to (stats?.let { formatDistance(it.downhillM.toDouble(), miles) } ?: "--"),
                    )
                } else {
                    Stat("Moving time", stats?.let { formatDuration(it.movingS) } ?: "--", MaterialTheme.typography.displayLarge)
                    StatRow(
                        "Distance" to (stats?.let { formatDistance(it.distM.toDouble(), miles) } ?: "--"),
                        if (activity.speed) "Speed" to formatSpeed(stats?.paceSKm, miles) else "Pace" to formatPace(stats?.paceSKm, miles),
                    )
                    StatRow(
                        "Climb" to (stats?.let { "+" + formatElevation(it.gainM, miles) } ?: "--"),
                        if (route?.remainingM != null) "To go" to formatDistance(route.remainingM, miles)
                        else "Heart rate" to (stats?.hr?.toString() ?: "--"),
                    )
                }
                if (route != null && routeLaps != 1) {
                    val of = routeLaps?.let { " of $it" } ?: ""
                    Text("Lap ${route.lap}$of · ${formatDistance(route.lapRemainingM, miles)} to go",
                        style = MaterialTheme.typography.titleMedium)
                }
                Text(
                    stats?.let { "Updated ${(nowMs - it.atMs).coerceAtLeast(0) / 1000} s ago" } ?: "Starting…",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                HoldToStop("Hold to stop ${activity.name.lowercase()}", onStop)
            }
        }
    }
}

// Tabular figures keep the digits from shifting as they tick.
private fun TextStyle.tabular() = copy(fontFeatureSettings = "tnum")

@Composable
private fun Stat(label: String, value: String, style: TextStyle, modifier: Modifier = Modifier) {
    Column(modifier.clearAndSetSemantics { contentDescription = "$label $value" }) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = style.tabular(), maxLines = 1)
    }
}

@Composable
private fun StatRow(left: Pair<String, String>, right: Pair<String, String>) {
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Stat(left.first, left.second, MaterialTheme.typography.headlineLarge, Modifier.weight(1f))
        Stat(right.first, right.second, MaterialTheme.typography.headlineLarge, Modifier.weight(1f))
    }
}

/** Fills while held and stops once full, so a brush or a pocket tap can't end the activity. */
@Composable
private fun HoldToStop(label: String, onStop: () -> Unit) {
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
                        progress.animateTo(1f, tween(STOP_HOLD_MS, easing = LinearEasing))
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
