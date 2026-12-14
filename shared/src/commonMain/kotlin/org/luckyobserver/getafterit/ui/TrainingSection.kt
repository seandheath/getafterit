package org.luckyobserver.getafterit.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import org.luckyobserver.getafterit.metrics.Calendar
import org.luckyobserver.getafterit.metrics.Form
import org.luckyobserver.getafterit.metrics.Period
import org.luckyobserver.getafterit.metrics.RunSummary
import org.luckyobserver.getafterit.metrics.efficiency
import org.luckyobserver.getafterit.metrics.fixed
import org.luckyobserver.getafterit.metrics.form
import org.luckyobserver.getafterit.metrics.hrAtPace
import org.luckyobserver.getafterit.metrics.load
import org.luckyobserver.getafterit.settings.Kind
import org.luckyobserver.getafterit.settings.PACE_BAND_SKM
import org.luckyobserver.getafterit.settings.PACE_BAND_WIDTH_S
import org.luckyobserver.getafterit.settings.Settings
import kotlin.math.absoluteValue
import kotlin.math.roundToInt

/**
 * Training load and efficiency from heart rate and effort ratings, collapsed at first: weekly load and zones,
 * fitness and fatigue if turned on, efficiency on steady activities, heart rate drift on long ones, and heart rate at
 * a pace by month. All relative and personal, so they're shown as numbers without verdicts.
 */
@Composable
internal fun TrainingSection(
    runs: List<RunSummary>, settings: Settings, cal: Calendar, today: LocalDate, miles: Boolean,
    onSettings: (Settings) -> Unit, onOpen: (RunSummary) -> Unit,
) {
    var open by rememberSaveable { mutableStateOf(false) }
    ListItem(
        headlineContent = { Text("Training", style = MaterialTheme.typography.titleMedium) },
        supportingContent = { Text("Relative, personal estimates from heart rate and effort ratings") },
        trailingContent = { Text(if (open) "Hide" else "Show", color = MaterialTheme.colorScheme.primary) },
        modifier = Modifier.clickable { open = !open },
    )
    if (!open) return
    val loadOf = { r: RunSummary -> load(r, settings.isWorkout(r.activity)) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(16.dp)) {
        val thisWeek = cal.start(Period.WEEK, today)
        val weeks = (WEEKS - 1 downTo 0).map { thisWeek.minus(it, DateTimeUnit.WEEK) }
        val byWeek = weeks.map { cal.between(runs, it, it.plus(1, DateTimeUnit.WEEK)) }
        val loads = byWeek.map { w -> w.sumOf(loadOf) }
        Label("Load by week")
        Text("${loads.last().roundToInt()} this week · ${loads.takeLast(5).dropLast(1).average().roundToInt()} a week over the 4 before",
            style = MaterialTheme.typography.bodyLarge)
        Bars(weeks.zip(loads) { w, l -> formatDate(w, "d") to l }, null) {}
        Label("Heart rate zones by week")
        ZoneBars(byWeek.map { w -> w.map { it.zoneMs }.reduceOrNull { a, b -> a.zip(b, Long::plus) } ?: emptyList() })

        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Fitness and fatigue", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            Switch(settings.showFitness, { onSettings(settings.copy(showFitness = it)) })
        }
        if (settings.showFitness) Fitness(remember(runs, settings) { cal.form(runs, loadOf, today) })

        val gps = runs.filter { settings.kindOf(it.activity) == Kind.GPS }
        if (gps.isNotEmpty()) {
            Label("Efficiency: metres a minute per heartbeat on steady, easy activities")
            val efficiencies = gps.mapNotNull { r -> efficiency(r)?.let { cal.day(r) to it } }.sortedBy { it.first }
            if (efficiencies.size < 2) {
                Note("This shows once there are two steady, easy activities with heart rate.")
            } else {
                Text("${fixed(efficiencies.last().second, 2)} latest · ${fixed(efficiencies.first().second, 2)} first", style = MaterialTheme.typography.bodyLarge)
                Lines(efficiencies.first().first, today, listOf(MaterialTheme.colorScheme.primary to efficiencies))
            }
            val drifts = gps.filter { it.decouplingPct != null }.sortedByDescending { it.startMs }.take(5)
            if (drifts.isNotEmpty()) {
                Label("Heart rate drift on an hour or more: how far pace per heartbeat fell from the first half to the second")
                drifts.forEach { r ->
                    val pct = r.decouplingPct!!
                    Text("${formatDateTime(r.startMs, full = false)} · ${if (pct >= 0) "drifted" else "improved"} ${fixed(pct.absoluteValue, 1)}%",
                        style = MaterialTheme.typography.bodyMedium, modifier = Modifier.fillMaxWidth().clickable { onOpen(r) }.padding(vertical = 6.dp))
                }
            }
            HrAtPace(gps, settings, cal, miles, onSettings)
        }
    }
}

@Composable
private fun Label(text: String) =
    Text(text, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun Note(text: String) =
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

/** Today's fitness, fatigue and their difference, and the two over the last [FORM_DAYS] days. */
@Composable
private fun Fitness(form: List<Form>) {
    val now = form.lastOrNull()
    if (now == null) {
        Note("This shows once there's an activity with heart rate or an effort rating.")
        return
    }
    Text("Fitness ${now.fitness.roundToInt()} · fatigue ${now.fatigue.roundToInt()} · form ${(now.fitness - now.fatigue).roundToInt()}",
        style = MaterialTheme.typography.bodyLarge)
    Note("Fitness is load over about six weeks, fatigue over about one; form is fitness less fatigue.")
    val recent = form.takeLast(FORM_DAYS)
    val fitness = MaterialTheme.colorScheme.primary
    val fatigue = MaterialTheme.colorScheme.tertiary
    Lines(recent.first().day, recent.last().day, listOf(fitness to recent.map { it.day to it.fitness }, fatigue to recent.map { it.day to it.fatigue }))
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Text("Fitness", color = fitness, style = MaterialTheme.typography.labelMedium)
        Text("Fatigue", color = fatigue, style = MaterialTheme.typography.labelMedium)
    }
}

/** The median heart rate each month in a pace band, moved 15 s at a time. */
@Composable
private fun HrAtPace(runs: List<RunSummary>, settings: Settings, cal: Calendar, miles: Boolean, onSettings: (Settings) -> Unit) {
    val from = settings.paceBandSKm
    val to = from + PACE_BAND_WIDTH_S
    Label("Heart rate at a pace, by month")
    Row(verticalAlignment = Alignment.CenterVertically) {
        TextButton(enabled = from - 15 >= PACE_BAND_SKM.first, onClick = { onSettings(settings.copy(paceBandSKm = from - 15)) }) { Text("Faster") }
        Text("${formatPace(from, miles)} to ${formatPace(to, miles)}", textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
        TextButton(enabled = from + 15 <= PACE_BAND_SKM.last, onClick = { onSettings(settings.copy(paceBandSKm = from + 15)) }) { Text("Slower") }
    }
    val months = cal.hrAtPace(runs, from, to).takeLast(12)
    if (months.isEmpty()) {
        Note("No minute at this pace with heart rate yet.")
        return
    }
    if (months.size > 1) Lines(months.first().first, months.last().first, listOf(MaterialTheme.colorScheme.error to months.map { (m, hr) -> m to hr.toDouble() }))
    Text(months.joinToString(" · ") { (m, hr) -> "${formatDate(m, "MMM")} $hr" }, style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** A stacked bar per week of the time in each zone, zone 1 at the bottom, scaled to the busiest week. */
@Composable
private fun ZoneBars(weeks: List<List<Long>>) {
    val most = weeks.maxOf { it.sum() }.coerceAtLeast(1)
    val zone = MaterialTheme.colorScheme.error
    Canvas(Modifier.fillMaxWidth().height(100.dp)) {
        val slot = size.width / weeks.size
        weeks.forEachIndexed { i, ms ->
            var top = size.height
            ms.forEachIndexed { z, t ->
                val h = t.toFloat() / most * size.height
                top -= h
                drawRect(zone.copy(alpha = 0.3f + 0.15f * z), Offset(i * slot + slot * 0.15f, top), Size(slot * 0.7f, h))
            }
        }
    }
}

/** Lines of values by day, from [first] to [last], each in its color, on one scale from the lowest value to the highest. */
@Composable
private fun Lines(first: LocalDate, last: LocalDate, series: List<Pair<Color, List<Pair<LocalDate, Double>>>>) {
    val days = first.daysUntil(last).coerceAtLeast(1)
    val values = series.flatMap { (_, points) -> points.map { it.second } }
    val bottom = values.min()
    val range = (values.max() - bottom).takeIf { it > 0 } ?: 1.0
    Canvas(Modifier.fillMaxWidth().height(140.dp)) {
        for ((color, points) in series) {
            val path = Path()
            points.forEachIndexed { i, (day, v) ->
                val at = Offset(first.daysUntil(day).toFloat() / days * size.width, size.height - ((v - bottom) / range * size.height).toFloat())
                if (i == 0) path.moveTo(at.x, at.y) else path.lineTo(at.x, at.y)
            }
            drawPath(path, color, style = Stroke(2.dp.toPx()))
        }
    }
}

private const val WEEKS = 12
private const val FORM_DAYS = 90
