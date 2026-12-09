package org.luckyobserver.getafterit.metrics

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.time.Instant
import kotlin.math.roundToInt

/** What the history screens show for one run, worked out once from its points. */
data class RunSummary(
    val file: String,
    val title: String,
    val activity: String,
    val startMs: Long,
    val elapsedMs: Long,
    val movingMs: Long,
    val distM: Double,
    val gainM: Double,
    val lossM: Double,
    val maxEleM: Double?,
    val avgHr: Int?,
    val maxHr: Int?,
    /** As if the activity were skiing: runs, their distance and drop, and the top speed on them. */
    val skiRuns: Int,
    val downhillM: Double,
    val descentM: Double,
    val topSpeedMps: Double,
    /** Moving time on the ski runs, and time on lifts. */
    val downhillMs: Long,
    val liftMs: Long,
    /** The saved files this is made of: more than one for a ski day recorded in parts (see [skiDays]). */
    val parts: List<String> = listOf(file),
)

// Recorded runs' elevation is barometric (see PebbleListenerService).
internal const val CLIMB_STEP_M = 3.0

/** Totals for [track], worked out from its points. */
fun summarize(file: String, track: Track): RunSummary {
    val stats = TrackStats(CLIMB_STEP_M)
    val ski = SkiTracker()
    track.segments.forEachIndexed { i, segment ->
        if (i > 0) {
            stats.newSegment()
            ski.newSegment()
        }
        segment.forEach { stats.add(it); ski.add(it) }
    }
    ski.finish()
    val runs = ski.runs
    val points = track.segments.flatten()
    val hrs = points.mapNotNull { it.hr }
    return RunSummary(
        file = file,
        title = track.name.ifEmpty { file.removeSuffix(".gpx") },
        activity = track.activity,
        startMs = points.first().timeMs,
        elapsedMs = points.last().timeMs - points.first().timeMs,
        movingMs = stats.movingMs,
        distM = stats.distM,
        gainM = stats.gainM,
        lossM = stats.lossM,
        maxEleM = points.mapNotNull { it.eleM }.maxOrNull(),
        avgHr = if (hrs.isEmpty()) null else hrs.average().roundToInt(),
        maxHr = hrs.maxOrNull(),
        skiRuns = runs.size,
        downhillM = runs.sumOf { it.distM },
        descentM = runs.sumOf { it.dropM },
        topSpeedMps = runs.maxOfOrNull { it.topMps } ?: 0.0,
        downhillMs = runs.sumOf { it.movingMs },
        liftMs = ski.lifts.sumOf { it.end.timeMs - it.start.timeMs },
    )
}

/**
 * Every recorded and imported activity, as GPX files in [dir] plus an index of
 * their summaries so the history screens needn't parse every file. A file the
 * index doesn't know (a run just recorded) is summarized on the next [all].
 */
object RunLibrary {
    private const val INDEX = "index.json"
    // Raised when RunSummary gains a field, so every saved activity is summarized again.
    private const val INDEX_VERSION = 2

    fun dir(context: Context) = File(context.filesDir, "runs")

    /** Every saved activity, newest first. */
    @Synchronized fun all(context: Context): List<RunSummary> {
        val dir = dir(context).apply { mkdirs() }
        val indexed = readIndex(dir).associateBy { it.file }
        val runs = dir.listFiles { f -> f.extension == "gpx" }!!.map { indexed[it.name] ?: summarizeFile(it) }
        if (runs.map { it.file }.toSet() != indexed.keys) writeIndex(dir, runs)
        return runs.sortedByDescending { it.startMs }
    }

    /** Retitles the activity saved as [file], in the GPX and the index. */
    @Synchronized fun rename(context: Context, file: String, title: String) {
        val gpx = File(dir(context), file)
        val name = Regex.escapeReplacement("<trk><name>${RunRecorder.escape(title)}</name>")
        gpx.writeText(gpx.readText().replaceFirst(Regex("<trk><name>.*?</name>"), name))
        writeIndex(dir(context), all(context).map { if (it.file == file) it.copy(title = title) else it })
    }

    /** Records [file] as an activity of [activity] (an activity id, the GPX `<type>`). */
    @Synchronized fun setActivity(context: Context, file: String, activity: String) {
        val gpx = File(dir(context), file)
        val text = gpx.readText()
        val type = Regex("(<trk><name>.*?</name>)<type>.*?</type>")
        check(type.containsMatchIn(text)) { "$file has no track type to change" }
        gpx.writeText(text.replaceFirst(type, "$1" + Regex.escapeReplacement("<type>${RunRecorder.escape(activity)}</type>")))
        writeIndex(dir(context), all(context).map { if (it.file == file) it.copy(activity = activity) else it })
    }

    /** Removes the activity saved as [file]; the index drops it on the next [all]. */
    @Synchronized fun delete(context: Context, file: String) {
        File(dir(context), file).delete()
    }

    class ImportResult(val added: Int, val skipped: Int)

    /**
     * Adds every activity in the GPX, KML or KMZ [input]. One starting at the
     * same moment as a saved activity is already here and is skipped, so
     * importing a backup again is harmless.
     */
    @Synchronized fun import(context: Context, fileName: String, input: InputStream): ImportResult {
        val dir = dir(context)
        val runs = all(context).toMutableList()
        val starts = runs.map { it.startMs }.toMutableSet()
        var added = 0
        var skipped = 0
        readTracks(fileName, input) { track ->
            if (!starts.add(track.startMs)) {
                skipped++
                return@readTracks
            }
            val file = uniqueFile(dir, RunRecorder.NAME_FORMAT.format(Instant.ofEpochMilli(track.startMs)))
            file.writeText(RunRecorder.toGpx(track))
            runs += summarize(file.name, track)
            added++
        }
        writeIndex(dir, runs)
        return ImportResult(added, skipped)
    }

    private fun uniqueFile(dir: File, name: String): File =
        generateSequence(1) { it + 1 }
            .map { n -> File(dir, if (n == 1) "$name.gpx" else "$name ($n).gpx") }
            .first { !it.exists() }

    private fun summarizeFile(file: File): RunSummary {
        var summary: RunSummary? = null
        file.inputStream().use { input -> readTracks(file.name, input) { if (summary == null) summary = summarize(file.name, it) } }
        return summary ?: throw IllegalStateException("${file.name} has no track")
    }

    private fun readIndex(dir: File): List<RunSummary> {
        val file = File(dir, INDEX)
        if (!file.exists()) return emptyList()
        val text = file.readText()
        // Version 1 was a bare array.
        if (!text.startsWith("{")) return emptyList()
        val index = JSONObject(text)
        if (index.getInt("version") != INDEX_VERSION) return emptyList()
        val array = index.getJSONArray("runs")
        return List(array.length()) { i ->
            val o = array.getJSONObject(i)
            RunSummary(
                file = o.getString("file"),
                title = o.getString("title"),
                activity = o.getString("activity"),
                startMs = o.getLong("startMs"),
                elapsedMs = o.getLong("elapsedMs"),
                movingMs = o.getLong("movingMs"),
                distM = o.getDouble("distM"),
                gainM = o.getDouble("gainM"),
                lossM = o.getDouble("lossM"),
                maxEleM = if (o.has("maxEleM")) o.getDouble("maxEleM") else null,
                avgHr = if (o.has("avgHr")) o.getInt("avgHr") else null,
                maxHr = if (o.has("maxHr")) o.getInt("maxHr") else null,
                skiRuns = o.getInt("skiRuns"),
                downhillM = o.getDouble("downhillM"),
                descentM = o.getDouble("descentM"),
                topSpeedMps = o.getDouble("topSpeedMps"),
                downhillMs = o.getLong("downhillMs"),
                liftMs = o.getLong("liftMs"),
            )
        }
    }

    private fun writeIndex(dir: File, runs: List<RunSummary>) {
        val array = JSONArray()
        for (r in runs) {
            array.put(JSONObject().apply {
                put("file", r.file)
                put("title", r.title)
                put("activity", r.activity)
                put("startMs", r.startMs)
                put("elapsedMs", r.elapsedMs)
                put("movingMs", r.movingMs)
                put("distM", r.distM)
                put("gainM", r.gainM)
                put("lossM", r.lossM)
                r.maxEleM?.let { put("maxEleM", it) }
                r.avgHr?.let { put("avgHr", it) }
                r.maxHr?.let { put("maxHr", it) }
                put("skiRuns", r.skiRuns)
                put("downhillM", r.downhillM)
                put("descentM", r.descentM)
                put("topSpeedMps", r.topSpeedMps)
                put("downhillMs", r.downhillMs)
                put("liftMs", r.liftMs)
            })
        }
        // Written aside and renamed, so a crash mid-write can't leave half an index.
        val tmp = File(dir, "$INDEX.tmp")
        tmp.writeText(JSONObject().put("version", INDEX_VERSION).put("runs", array).toString())
        check(tmp.renameTo(File(dir, INDEX))) { "couldn't replace the run index" }
    }
}
