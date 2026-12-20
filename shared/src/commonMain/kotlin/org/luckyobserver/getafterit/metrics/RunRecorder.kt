package org.luckyobserver.getafterit.metrics

import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.format
import kotlinx.datetime.format.char
import kotlinx.datetime.toLocalDateTime
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import org.luckyobserver.getafterit.appendText
import org.luckyobserver.getafterit.delete
import org.luckyobserver.getafterit.exists
import org.luckyobserver.getafterit.readLines
import kotlin.math.abs
import org.luckyobserver.getafterit.readText
import org.luckyobserver.getafterit.synchronized
import org.luckyobserver.getafterit.writeTextAtomically
import org.luckyobserver.getafterit.course.LatLon
import org.luckyobserver.getafterit.ui.METERS_PER_MILE
import org.luckyobserver.getafterit.ui.fixed
import kotlin.math.roundToLong
import kotlin.time.Instant

/**
 * Records the run in progress, appending each point to a file so a restarted
 * app picks up where it left off ([resume] replays it), and saves finished
 * runs as GPX. A blank line in the file marks a pause.
 */
class RunRecorder(dir: Path, private val climbStepM: Double) {
    private val current = Path(dir, CURRENT)
    private val laps = Path(dir, LAPS)
    private val bookmarks = Path(dir, BOOKMARKS)
    // The times of laps and bookmarks undone, so the watch sending its own again doesn't bring them back.
    private val undoneLaps = Path(dir, UNDONE_LAPS)
    private val undoneBookmarks = Path(dir, UNDONE_BOOKMARKS)
    private val unused = Path(dir, UNUSED)
    private lateinit var stats: TrackStats
    private var ski = SkiTracker()
    private var lastEle: Double? = null
    private var lastPos: LatLon? = null
    private var baroOffset: Double? = null
    private var blendedAtMs: Long? = null
    private var hrSum = 0L
    private var hrCount = 0
    private val lapStarts = mutableListOf<Mark>()
    // The moving time at each whole km and mile, for splits.
    private val kmSplits = mutableListOf<Long>()
    // The run so far in memory, for the stats worked out over all of it.
    private val points = mutableListOf(mutableListOf<TrackPoint>())
    private val miSplits = mutableListOf<Long>()

    /** Where a lap started: its time, and the distance and moving time by then. */
    data class Mark(val timeMs: Long, val distM: Double, val movingMs: Long)

    /**
     * A snapshot of the totals so far; [avgHr] is null before the first heart rate. The ski figures are as if skiing.
     * [laps] are where each lap after the first started; [kmSplits] and [miSplits] the moving time at each whole km and mile.
     */
    data class Totals(
        val distM: Double, val movingMs: Long, val gainM: Double, val lossM: Double, val avgHr: Int?,
        val skiRuns: Int, val downhillM: Double, val descentM: Double, val topMps: Double, val skiState: SkiState,
        val laps: List<Mark>, val kmSplits: List<Long>, val miSplits: List<Long>,
        /** The last finished ski run, and the time on runs and on lifts. */
        val lastRun: SkiRun?, val runMs: Long, val liftMs: Long,
        /** The longest run's distance and the tallest's drop. */
        val longestRunM: Double, val tallestRunM: Double,
    )

    fun totals(): Totals = synchronized(this) {
        val runs = ski.runs
        Totals(
            stats.distM, stats.movingMs, stats.gainM, stats.lossM, if (hrCount == 0) null else (hrSum / hrCount).toInt(),
            runs.size, runs.sumOf { it.distM }, runs.sumOf { it.dropM }, runs.maxOfOrNull { it.topMps } ?: 0.0, ski.state,
            lapStarts.toList(), kmSplits.toList(), miSplits.toList(),
            ski.finished.lastOrNull(), runs.sumOf { it.movingMs }, ski.lifts.sumOf { it.end.timeMs - it.start.timeMs },
            runs.maxOfOrNull { it.distM } ?: 0.0, runs.maxOfOrNull { it.dropM } ?: 0.0,
        )
    }

    /** The moving time at [nowMs], and whether it is counting on (see [TrackStats.movingMsAt]). */
    fun movingAt(nowMs: Long): Pair<Long, Boolean> = synchronized(this) { stats.movingMsAt(nowMs) to stats.moving }

    /** The run so far, split at pauses. */
    fun segments(): List<List<TrackPoint>> = synchronized(this) { points.map { it.toList() } }

    /** A new run, moving at [stoppedMps] or more (see [TrackStats]). */
    fun start(stoppedMps: Double) = synchronized(this) {
        current.delete()
        laps.delete()
        bookmarks.delete()
        undoneLaps.delete()
        undoneBookmarks.delete()
        unused.delete()
        reset(stoppedMps)
    }

    fun resume(stoppedMps: Double) = synchronized(this) {
        reset(stoppedMps)
        if (!current.exists()) return@synchronized
        val lapTimes = ArrayDeque(lapTimes())
        for (line in current.readLines()) {
            if (line.isEmpty()) {
                stats.newSegment()
                ski.newSegment()
                points += mutableListOf<TrackPoint>()
                continue
            }
            val p = parse(line)
            // As when it was recorded: a lap starts after the points up to its time.
            while (lapTimes.isNotEmpty() && lapTimes.first() < p.timeMs) lapStarts += mark(lapTimes.removeFirst())
            count(p)
            lastEle = p.eleM ?: lastEle
            lastPos = p.position ?: lastPos
        }
        lapTimes.forEach { lapStarts += mark(it) }
    }

    private fun lapTimes(): List<Long> = times(laps)

    private fun times(file: Path): List<Long> = if (file.exists()) file.readLines().filter { it.isNotEmpty() }.map(String::toLong) else emptyList()

    private fun undone(file: Path, timeMs: Long) = times(file).any { abs(it - timeMs) <= HeartRateLog.SAME_MS }

    private fun bookmarkList(): List<Bookmark> = if (!bookmarks.exists()) emptyList() else bookmarks.readLines().filter { it.isNotEmpty() }
        .map { Bookmark(it.substringBefore(' ').toLong(), it.substringAfter(' ')) }.sortedBy { it.timeMs }

    private fun mark(timeMs: Long) = Mark(timeMs, stats.distM, stats.movingMs)

    /** Adds [p] to the totals, and notes each whole km and mile it passes. */
    private fun count(p: TrackPoint) {
        val fromM = stats.distM
        val fromMs = stats.movingMs
        stats.add(p)
        ski.add(p)
        points.last() += p
        countHr(p.hr)
        for ((splits, unitM) in listOf(kmSplits to 1000.0, miSplits to METERS_PER_MILE)) {
            while (stats.distM >= (splits.size + 1) * unitM) {
                val at = (splits.size + 1) * unitM
                splits += fromMs + ((at - fromM) / (stats.distM - fromM) * (stats.movingMs - fromMs)).roundToLong()
            }
        }
    }

    /** Where each point of the run so far was recorded. */
    fun positions(): List<LatLon> = synchronized(this) {
        if (!current.exists()) emptyList()
        else current.readLines().filter { it.isNotEmpty() }.mapNotNull { parse(it).position }
    }

    /** Whether the run in progress has recorded a point. */
    fun hasPoints(): Boolean = synchronized(this) { current.exists() && current.readText().isNotBlank() }

    /** Where the last point with a position was recorded, or null before the first. */
    fun lastPosition(): LatLon? = synchronized(this) { lastPos }

    /** Ends the current track segment; the next point starts a new one. */
    fun pause() = synchronized(this) {
        current.appendText("\n")
        stats.newSegment()
        ski.newSegment()
        points += mutableListOf<TrackPoint>()
        // The time paused doesn't count toward following the GPS.
        blendedAtMs = null
    }

    /**
     * Records a fix. Elevation comes from the barometer when the phone has one, levelled to the GPS altitude
     * (or, after a restart, to the last recorded elevation) since standard-atmosphere altitude is off by the
     * weather. As the weather changes the level drifts, so it follows the GPS altitude ([gpsVerticalAccuracyM]
     * weighing each fix) over [BLEND_MS]: the barometer's precision for each step, GPS's for the long run.
     * Returns the elevation recorded. A workout with no location records [at] null.
     */
    fun add(
        timeMs: Long, at: LatLon?, speedMps: Double?, gpsAltM: Double?, gpsVerticalAccuracyM: Float?, baroAltM: Double?, hr: Int?,
        raw: RawFix? = null,
    ): Double? = synchronized(this) {
        val ele = if (baroAltM == null) gpsAltM else {
            val usableGps = gpsAltM.takeIf { gpsVerticalAccuracyM == null || gpsVerticalAccuracyM <= MAX_VERTICAL_ACCURACY_M }
            var offset = baroOffset ?: ((lastEle ?: usableGps ?: baroAltM) - baroAltM)
            if (gpsAltM != null && gpsVerticalAccuracyM != null && gpsVerticalAccuracyM <= MAX_VERTICAL_ACCURACY_M) {
                val since = blendedAtMs
                if (since != null && timeMs > since) {
                    val trust = (TRUSTED_VERTICAL_ACCURACY_M / maxOf(gpsVerticalAccuracyM, TRUSTED_VERTICAL_ACCURACY_M)).let { it * it }
                    offset += minOf(1.0, (timeMs - since).toDouble() / BLEND_MS * trust) * (gpsAltM - baroAltM - offset)
                }
                blendedAtMs = timeMs
            }
            baroOffset = offset
            baroAltM + offset
        }
        val p = TrackPoint(timeMs, at?.lat, at?.lon, speedMps, ele, hr, raw)
        current.appendText(format(p) + "\n")
        count(p)
        lastEle = ele ?: lastEle
        lastPos = at ?: lastPos
        ele
    }

    /** Reconciles the run so far with what the watch kept of it: heart rate (see [HeartRateLog.fillGaps]), laps and bookmarks. */
    fun fillGaps(watch: HeartRateLog, stopped: Boolean) = synchronized(this) {
        val text = if (current.exists()) current.readText() else ""
        val phone = text.split("\n\n").map { seg -> seg.lines().filter { it.isNotEmpty() }.map(::parse) }.filter { it.isNotEmpty() }
        val filled = watch.fillGaps(phone, stopped)
        // A pause in progress stays one, so the next point starts a new segment.
        val pausing = if (text.endsWith("\n\n")) "\n" else ""
        current.writeTextAtomically(filled.joinToString("\n") { seg -> seg.joinToString("") { format(it) + "\n" } } + pausing)
        val phoneLaps = lapTimes()
        val mergedLaps = watch.mergeLaps(phoneLaps).filter { it in phoneLaps || !undone(undoneLaps, it) }
        laps.writeTextAtomically(mergedLaps.joinToString("") { "$it\n" })
        val marks = bookmarkList()
        val mergedMarks = watch.mergeBookmarks(marks).filter { it in marks || !undone(undoneBookmarks, it.timeMs) }
        bookmarks.writeTextAtomically(mergedMarks.joinToString("") { "${it.timeMs} ${it.note}\n" })
        resume(stats.stoppedMps)
    }

    /** A new lap started at [timeMs]. */
    fun lap(timeMs: Long) = synchronized(this) {
        laps.appendText("$timeMs\n")
        lapStarts += mark(timeMs)
    }

    /** Replaces the laps with ones starting at [times]. */
    fun setLaps(times: List<Long>) = synchronized(this) {
        laps.writeTextAtomically(times.sorted().joinToString("") { "$it\n" })
        resume(stats.stoppedMps)
    }

    /** Undoes the last lap, so the one before runs on; nothing without laps. */
    fun deleteLastLap() = synchronized(this) {
        if (lapStarts.isEmpty()) return@synchronized
        undoneLaps.appendText("${lapStarts.removeLast().timeMs}\n")
        laps.writeTextAtomically(lapStarts.joinToString("") { "${it.timeMs}\n" })
    }

    /** Undoes the last bookmark; false, doing nothing, without bookmarks. */
    fun deleteLastBookmark(): Boolean = synchronized(this) {
        val marks = bookmarkList()
        if (marks.isEmpty()) return@synchronized false
        undoneBookmarks.appendText("${marks.last().timeMs}\n")
        bookmarks.writeTextAtomically(marks.dropLast(1).joinToString("") { "${it.timeMs} ${it.note}\n" })
        true
    }

    /** Marks [timeMs] with [note], which may be empty. */
    fun bookmark(timeMs: Long, note: String) = synchronized(this) {
        // One line each: the time, a space, then the note on the same line.
        bookmarks.appendText("$timeMs ${note.replace('\n', ' ')}\n")
    }

    /** Keeps [p], a reading the run doesn't use, with why (see [UnusedReading]). */
    fun unused(p: TrackPoint, reason: String) = synchronized(this) {
        unused.appendText("$reason,${format(p)}\n")
    }

    /** Saves the run as GPX of [activity] (a GPX `<type>` such as "running") and returns it; null when no point was recorded. */
    fun finish(dir: Path, activity: String, timer: TimerRecord?): Path? = synchronized(this) {
        if (!current.exists()) return@synchronized null
        val segments = current.readText().split("\n\n")
            .map { seg -> seg.lines().filter { it.isNotEmpty() }.map(::parse) }
            .filter { it.isNotEmpty() }
        val lapTimes = lapTimes()
        val marks = bookmarkList()
        val unusedReadings = if (!unused.exists()) emptyList() else unused.readLines().filter { it.isNotEmpty() }
            .map { UnusedReading(parse(it.substringAfter(',')), it.substringBefore(',')) }
        val file = if (segments.isEmpty()) null else {
            val name = fileName(segments.first().first().timeMs)
            SystemFileSystem.createDirectories(dir)
            // A second run started in the same minute gets "-1", then "-2", rather than replacing the first.
            generateSequence(0) { it + 1 }.map { Path(dir, if (it == 0) "$name.gpx" else "$name-$it.gpx") }.first { !it.exists() }
                .apply { writeTextAtomically(toGpx(Track(name, activity, segments, lapTimes, marks, timer = timer, unused = unusedReadings))) }
        }
        current.delete()
        laps.delete()
        bookmarks.delete()
        undoneLaps.delete()
        undoneBookmarks.delete()
        unused.delete()
        file
    }

    private fun countHr(hr: Int?) {
        if (hr == null) return
        hrSum += hr
        hrCount++
    }

    private fun reset(stoppedMps: Double) {
        stats = TrackStats(climbStepM, stoppedMps)
        ski = SkiTracker(stoppedMps)
        lastEle = null
        lastPos = null
        baroOffset = null
        blendedAtMs = null
        hrSum = 0
        hrCount = 0
        lapStarts.clear()
        kmSplits.clear()
        miSplits.clear()
        points.clear()
        points += mutableListOf<TrackPoint>()
    }

    companion object {
        private const val CURRENT = "run.csv"
        private const val LAPS = "run-laps.txt"
        private const val BOOKMARKS = "run-bookmarks.txt"
        private const val UNDONE_LAPS = "run-undone-laps.txt"
        private const val UNDONE_BOOKMARKS = "run-undone-bookmarks.txt"
        private const val UNUSED = "run-unused.csv"
        /** What each field holds, as an XML comment at the top of every GPX written, for anyone reading the file. */
        private val FIELD_NOTES = """
            |<!-- Fields, written by Get After It:
            |  trkpt lat, lon: the GPS position, as read.
            |  ele: the GPS altitude in m, as read.
            |  time: when the reading was taken, UTC.
            |  gpxtpx:hr: heart rate in bpm, as read.
            |  gpxtpx:speed: the GPS's own speed in m/s, as read.
            |  gpxtpx:course: the GPS's bearing in degrees from north, as read.
            |  gai:ele: elevation in m as the app uses it: the barometer, kept to the GPS altitude over 20 minutes.
            |  gai:speed: speed in m/s as the app uses it: the GPS speed filtered; 0 where the activity's auto-pause
            |    counted it stopped, 0.01 where it was still but auto-pause is off.
            |  gai:accuracy: the GPS's horizontal accuracy in m (68% confidence), as read.
            |  gai:vaccuracy: the GPS's vertical accuracy in m (68% confidence), as read.
            |  gai:baro: the barometer's altitude in m, as read.
            |  wpt "Lap N": where and when lap N started. wpt "Bookmark": a moment marked, with its note as desc.
            |  trk desc: notes. gai:rpe: effort, 1 to 10. gai:distance: a workout's distance entered, in m.
            |  gai:timer: the workout timer (mode, rounds, work, rest, cap in s), each round's work in ms as its text.
            |  gai:unused: readings the activity didn't use, each a gai:trkpt with the fields above and why:
            |    accuracy (too inaccurate), paused, or workout (a workout records no track).
            |-->
            |""".trimMargin()
        const val CREATOR = "Get After It"
        /**
         * How long the barometer takes to follow the GPS altitude: long enough to average GPS's wandering
         * away, short enough that a weather front (about 8 m an hour) leaves a few metres at most.
         */
        const val BLEND_MS = 20 * 60_000L
        /** GPS altitude this good is followed at the full rate; worse is followed by the square of the ratio, slower. */
        private const val TRUSTED_VERTICAL_ACCURACY_M = 5f
        private const val MAX_VERTICAL_ACCURACY_M = 25f
        private val NAME_FORMAT = LocalDateTime.Format {
            year(); char('-'); monthNumber(); char('-'); day(); char(' '); hour(); minute()
        }

        /** A recording's name, from when it started on the phone's clock: "2026-11-25 0730". */
        fun fileName(startMs: Long): String =
            Instant.fromEpochMilliseconds(startMs).toLocalDateTime(TimeZone.currentSystemDefault()).format(NAME_FORMAT)

        private fun format(p: TrackPoint) =
            (listOf(p.timeMs, p.lat ?: "", p.lon ?: "", p.speedMps ?: "", p.eleM ?: "", p.hr ?: "") +
                (p.raw?.fields()?.map { it ?: "" } ?: emptyList())).joinToString(",")

        private fun parse(line: String): TrackPoint {
            val f = line.split(',')
            return TrackPoint(
                f[0].toLong(), f[1].toDoubleOrNull(), f[2].toDoubleOrNull(),
                f[3].toDoubleOrNull(), f[4].toDoubleOrNull(), f[5].toIntOrNull(),
                if (f.size > 6) RawFix(f[6].toDoubleOrNull(), f[7].toDoubleOrNull(), f[8].toDoubleOrNull(),
                    f[9].toDoubleOrNull(), f[10].toDoubleOrNull(), f[11].toDoubleOrNull()) else null,
            )
        }

        /**
         * GPX 1.1, one track segment per stretch between pauses. The standard fields are the raw readings, heart rate,
         * speed and course in Garmin's TrackPointExtension, which Strava and others read; gai: fields hold the
         * elevation and speed derived from them and the readings GPX has no field for (see [readTracks]).
         * The derived speed is 0 while stopped, so reading the file back finds the same moving time; with
         * auto-pause off a standstill still counts as moving, so it's written as the smallest speed above 0.
         */
        fun toGpx(track: Track): String = buildString {
            append("""<?xml version="1.0" encoding="UTF-8"?>""").append('\n')
            append("""<gpx version="1.1" creator="$CREATOR" xmlns="http://www.topografix.com/GPX/1/1" """)
            append("""xmlns:gpxtpx="http://www.garmin.com/xmlschemas/TrackPointExtension/v2" xmlns:gai="urn:getafterit">""").append('\n')
            append(FIELD_NOTES)
            // Each lap where it started: the first point recorded from then on. Points without a
            // position (a workout the phone didn't see) are written without lat and lon.
            val points = track.segments.flatten()
            fun at(p: TrackPoint) = if (p.lat == null) "" else """ lat="${p.lat}" lon="${p.lon}""""
            track.laps.forEachIndexed { i, t ->
                val p = points.firstOrNull { it.timeMs >= t } ?: points.last()
                append("""<wpt${at(p)}><time>${Instant.fromEpochMilliseconds(t)}</time><name>Lap ${i + 2}</name></wpt>""").append('\n')
            }
            for (b in track.bookmarks) {
                val p = points.firstOrNull { it.timeMs >= b.timeMs } ?: points.last()
                append("""<wpt${at(p)}><time>${Instant.fromEpochMilliseconds(b.timeMs)}</time><name>$BOOKMARK</name>""")
                if (b.note.isNotEmpty()) append("<desc>${escape(b.note)}</desc>")
                append("</wpt>\n")
            }
            append("<trk><name>${escape(track.name)}</name>")
            if (track.notes.isNotEmpty()) append("<desc>${escape(track.notes)}</desc>")
            append("<type>${escape(track.activity)}</type>\n")
            // A point's raw readings in the standard fields, and with [derived] what was made of them in gai: fields.
            fun point(tag: String, p: TrackPoint, attrs: String, derived: Boolean) {
                append("""<$tag${at(p)}$attrs>""")
                val raw = p.raw
                raw?.altM?.let { append("<ele>$it</ele>") }
                append("<time>${Instant.fromEpochMilliseconds(p.timeMs)}</time>")
                append("<extensions><gpxtpx:TrackPointExtension>")
                p.hr?.let { append("<gpxtpx:hr>$it</gpxtpx:hr>") }
                raw?.speedMps?.let { append("<gpxtpx:speed>$it</gpxtpx:speed>") }
                raw?.bearingDeg?.let { append("<gpxtpx:course>$it</gpxtpx:course>") }
                append("</gpxtpx:TrackPointExtension>")
                if (derived) {
                    p.eleM?.let { append("<gai:ele>${it.fixed(1)}</gai:ele>") }
                    append("<gai:speed>${(p.speedMps?.coerceAtLeast(0.01) ?: 0.0).fixed(2)}</gai:speed>")
                }
                raw?.accuracyM?.let { append("<gai:accuracy>$it</gai:accuracy>") }
                raw?.verticalAccuracyM?.let { append("<gai:vaccuracy>$it</gai:vaccuracy>") }
                raw?.baroAltM?.let { append("<gai:baro>$it</gai:baro>") }
                append("</extensions></$tag>\n")
            }
            if (track.rpe != null || track.timer != null || track.distanceM != null || track.unused.isNotEmpty()) {
                append("<extensions>")
                track.rpe?.let { append("<gai:rpe>$it</gai:rpe>") }
                track.distanceM?.let { append("<gai:distance>$it</gai:distance>") }
                // The setup as attributes, each round's work in ms as the text.
                track.timer?.let { (t, work) ->
                    append("""<gai:timer mode="${t.mode}" rounds="${t.rounds}" work="${t.workS}" rest="${t.restS}"""")
                    t.capS?.let { append(""" cap="$it"""") }
                    append(">${work.joinToString(" ")}</gai:timer>")
                }
                if (track.unused.isNotEmpty()) {
                    append("<gai:unused>\n")
                    for (u in track.unused) point("gai:trkpt", u.point, """ reason="${u.reason}"""", derived = false)
                    append("</gai:unused>")
                }
                append("</extensions>\n")
            }
            for (points in track.segments) {
                append("<trkseg>\n")
                for (p in points) point("trkpt", p, "", derived = true)
                append("</trkseg>\n")
            }
            append("</trk></gpx>\n")
        }

        fun escape(s: String) =
            s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
    }
}

