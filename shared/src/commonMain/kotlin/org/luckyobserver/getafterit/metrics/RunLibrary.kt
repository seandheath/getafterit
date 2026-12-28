package org.luckyobserver.getafterit.metrics

import kotlinx.io.RawSource
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.luckyobserver.getafterit.delete
import org.luckyobserver.getafterit.exists
import org.luckyobserver.getafterit.list
import org.luckyobserver.getafterit.mkdirs
import org.luckyobserver.getafterit.readText
import org.luckyobserver.getafterit.synchronized
import org.luckyobserver.getafterit.writeText
import org.luckyobserver.getafterit.writeTextAtomically
import org.luckyobserver.getafterit.recording.advance
import org.luckyobserver.getafterit.recording.replay
import org.luckyobserver.getafterit.recording.roundStarts
import org.luckyobserver.getafterit.recording.roundsWorked
import org.luckyobserver.getafterit.settings.TimerMode
import kotlin.math.abs

private const val INDEX = "index.json"
// In an activity's attachment folder, the name of the photo shown in place of the map.
private const val COVER = ".cover"
private const val MAP_PICTURE = ".map"
// Raised when RunSummary gains a field or files are read differently, so every saved activity is summarized again.
private const val INDEX_VERSION = 18
// Absent fields are null, and nulls are left out, as the index has always been written.
private val JSON = Json { explicitNulls = false }

/**
 * Every recorded and imported activity, as GPX files in [dir] plus an index of
 * their summaries so the history screens needn't parse every file. A file the
 * index doesn't know (a run just recorded) is summarized on the next [all].
 * [zoneStarts] gives the heart rate zones now, [stoppedMps] an activity's auto-pause speed and [efforts] the best
 * efforts to look for: a summary made with others is made again.
 * [onSaved] and [onDeleted] get the name of each file written or removed, to back it up.
 */
class RunLibrary(
    val dir: Path, private val zoneStarts: () -> List<Int>, private val stoppedMps: (activity: String) -> Double,
    private val efforts: () -> Efforts,
    private val onSaved: (String) -> Unit, private val onDeleted: (String) -> Unit,
) {

    private fun path(file: String) = Path(dir, file)

    /** Every saved activity, newest first. */
    fun all(): List<RunSummary> = synchronized(this) {
        dir.mkdirs()
        val indexed = readIndex().associateBy { it.file }
        val zones = zoneStarts()
        val looking = efforts()
        val runs = dir.list().filter { it.name.endsWith(".gpx") }.map {
            indexed[it.name]?.takeIf { s -> s.zoneStarts == zones && s.stoppedMps == stoppedMps(s.activity) && s.efforts == looking }
                ?: summarizeFile(it)
        }
        if (runs.toSet() != indexed.values.toSet()) writeIndex(runs)
        runs.sortedByDescending { it.startMs }
    }

    /** Retitles the activity saved as [file], in the GPX and the index. */
    fun rename(file: String, title: String) = synchronized(this) {
        path(file).writeTextAtomically(RunRecorder.toGpx(track(file).copy(name = title)))
        val shown = title.ifEmpty { file.removeSuffix(".gpx") }
        writeIndex(all().map { if (it.file == file) it.copy(title = shown) else it })
        onSaved(file)
    }

    /** Records [file] as an activity of [activity] (an activity name, the GPX `<type>`). */
    fun setActivity(file: String, activity: String) = synchronized(this) {
        path(file).writeTextAtomically(RunRecorder.toGpx(track(file).copy(activity = activity)))
        writeIndex(all().map { if (it.file == file) it.copy(activity = activity) else it })
        onSaved(file)
    }

    /** Backs up [file], which the recorder saved into [dir]. */
    fun recorded(file: String) = onSaved(file)

    /** The first track saved in [file]. */
    fun track(file: String): Track = synchronized(this) {
        var track: Track? = null
        readTracks(file, path(file).readText()) { if (track == null) track = it }
        track ?: throw IllegalStateException("$file has no track")
    }

    /** Replaces the bookmarks of the activity saved as [file]. */
    fun setBookmarks(file: String, marks: List<Bookmark>) = synchronized(this) {
        path(file).writeTextAtomically(RunRecorder.toGpx(track(file).copy(bookmarks = marks.sortedBy { it.timeMs })))
        onSaved(file)
    }

    /** Rates how hard the activity saved as [file] felt, 1 to 10, or clears it. */
    fun setRpe(file: String, rpe: Int?) = synchronized(this) {
        path(file).writeTextAtomically(RunRecorder.toGpx(track(file).copy(rpe = rpe)))
        writeIndex(all().map { if (it.file == file) it.copy(rpe = rpe) else it })
        onSaved(file)
    }

    /** Sets when each lap after the first of the activity saved as [file] started. */
    fun setLaps(file: String, laps: List<Long>) = synchronized(this) {
        path(file).writeTextAtomically(RunRecorder.toGpx(track(file).copy(laps = laps.sorted())))
        onSaved(file)
    }

    /** Sets the notes of the activity saved as [file]. */
    fun setNotes(file: String, notes: String) = synchronized(this) {
        path(file).writeTextAtomically(RunRecorder.toGpx(track(file).copy(notes = notes)))
        writeIndex(all().map { if (it.file == file) it.copy(notes = notes) else it })
        onSaved(file)
    }

    /** Sets the distance entered for the workout saved as [file], in m; null takes it away. */
    fun setDistance(file: String, m: Double?) = synchronized(this) {
        val track = track(file).copy(distanceM = m)
        path(file).writeTextAtomically(RunRecorder.toGpx(track))
        writeIndex(all().map { if (it.file == file) summary(file, track) else it })
        onSaved(file)
    }

    /** Changes each saved activity whose type is a key of [renames] to the type it maps to. */
    fun retype(renames: Map<String, String>) = synchronized(this) {
        val runs = all()
        var changed = false
        val updated = runs.map { run ->
            val next = renames[run.activity] ?: return@map run
            path(run.file).writeTextAtomically(RunRecorder.toGpx(track(run.file).copy(activity = next)))
            onSaved(run.file)
            changed = true
            run.copy(activity = next)
        }
        if (changed) writeIndex(updated)
    }

    /** Removes the activity saved as [file] and its attachments; the index drops it on the next [all]. */
    fun delete(file: String) = synchronized(this) {
        path(file).delete()
        onDeleted(file)
        val folder = attachmentDir(file)
        if (!folder.exists()) return@synchronized
        for (f in folder.list()) {
            f.delete()
            onDeleted("${folder.name}/${f.name}")
        }
        folder.delete()
    }

    /** An activity's attachments are kept in a folder named after its file, which a rename leaves as it is. */
    private fun attachmentDir(file: String) = path(file.removeSuffix(".gpx"))

    /** The files attached to the activity saved as [file], by name. */
    fun attachments(file: String): List<Path> = synchronized(this) {
        val folder = attachmentDir(file)
        if (!folder.exists()) return@synchronized emptyList()
        // A dot file is the app's own (the cover choice); a .part is an attach still being copied.
        folder.list().filter { !it.name.startsWith(".") && !it.name.endsWith(".part") }.sortedBy { it.name }
    }

    /**
     * Copies [source] in as an attachment of the activity saved as [file], named [name], or "name (2)" and so on
     * when one has that name. It's written aside first, so a failed copy (out of space) leaves nothing behind.
     */
    fun attach(file: String, name: String, source: RawSource): Path {
        val (target, part) = synchronized(this) {
            val t = newAttachment(file, name)
            val p = Path("$t.part")
            p.writeText("")
            t to p
        }
        try {
            SystemFileSystem.sink(part).buffered().use { it.transferFrom(source) }
            synchronized(this) {
                if (!path(file).exists()) throw IllegalStateException("$file was deleted while $name was attached")
                SystemFileSystem.atomicMove(part, target)
            }
        } finally {
            part.delete()
        }
        attached(file, target)
        return target
    }

    /** Where an attachment of the activity saved as [file] named [name] can go, numbered past any of that name. */
    fun newAttachment(file: String, name: String): Path = synchronized(this) {
        val folder = attachmentDir(file)
        folder.mkdirs()
        val safe = name.substringAfterLast('/').ifBlank { "file" }
        val stem = safe.substringBeforeLast('.')
        val ext = safe.removePrefix(stem)
        generateSequence(1) { it + 1 }
            .map { n -> Path(folder, if (n == 1) safe else "$stem ($n)$ext") }
            .first { !it.exists() && !Path("$it.part").exists() }
    }

    /** Backs up [path], written by someone else (the camera) at a [newAttachment] of the activity saved as [file]. */
    fun attached(file: String, path: Path) = onSaved("${attachmentDir(file).name}/${path.name}")

    /**
     * The map picture of the activity saved as [file] with [parts] parts (a ski day's), if one has been saved.
     * It's named by the parts, so a ski day that gains a part has its map drawn again.
     */
    fun mapPicture(file: String, parts: Int): Path? = synchronized(this) {
        Path(attachmentDir(file), mapName(parts)).takeIf { it.exists() }
    }

    /** Keeps [png] as the map picture of the activity saved as [file] with [parts] parts, in place of any earlier one. */
    fun saveMapPicture(file: String, parts: Int, png: ByteArray) = synchronized(this) {
        if (!path(file).exists()) return@synchronized  // deleted while its map was drawn
        val folder = attachmentDir(file)
        folder.mkdirs()
        for (old in folder.list().filter { it.name.startsWith(MAP_PICTURE) }) {
            old.delete()
            onDeleted("${folder.name}/${old.name}")
        }
        val target = Path(folder, mapName(parts))
        val part = Path("$target.part")
        SystemFileSystem.sink(part).buffered().use { it.write(png) }
        SystemFileSystem.atomicMove(part, target)
        onSaved("${folder.name}/${target.name}")
    }

    private fun mapName(parts: Int) = "$MAP_PICTURE-$parts.png"

    /** The attached photo shown in place of the map on the activity saved as [file], if one is chosen and still there. */
    fun cover(file: String): Path? = synchronized(this) {
        val choice = Path(attachmentDir(file), COVER)
        if (!choice.exists()) return@synchronized null
        Path(attachmentDir(file), choice.readText()).takeIf { it.exists() }
    }

    /** Shows the attachment [name] in place of the map on the activity saved as [file], or the map when null. */
    fun setCover(file: String, name: String?) = synchronized(this) {
        val folder = attachmentDir(file)
        val choice = Path(folder, COVER)
        if (name == null) {
            choice.delete()
            onDeleted("${folder.name}/$COVER")
        } else {
            folder.mkdirs()
            choice.writeTextAtomically(name)
            onSaved("${folder.name}/$COVER")
        }
    }

    /** Removes the attachment [name] from the activity saved as [file]. */
    fun detach(file: String, name: String) = synchronized(this) {
        val folder = attachmentDir(file)
        Path(folder, name).delete()
        onDeleted("${folder.name}/$name")
        val choice = Path(folder, COVER)
        if (choice.exists() && choice.readText() == name) {
            choice.delete()
            onDeleted("${folder.name}/$COVER")
        }
    }

    /** Adds the backed-up activity [file] from [source] unless one of that name is here; the index takes it on the next [all]. */
    fun restore(file: String, source: RawSource) = synchronized(this) {
        val f = path(file)
        f.parent!!.mkdirs()
        if (f.exists()) return@synchronized
        val part = Path("$f.part")
        try {
            SystemFileSystem.sink(part).buffered().use { it.transferFrom(source) }
            SystemFileSystem.atomicMove(part, f)
        } finally {
            part.delete()
        }
    }

    class ImportResult(val added: Int, val skipped: Int)

    /**
     * Adds every activity in the GPX or KML [xml] of [fileName]. One starting at the
     * same moment as a saved activity is already here and is skipped, so
     * importing a backup again is harmless.
     */
    fun import(fileName: String, xml: String): ImportResult = synchronized(this) {
        val runs = all().toMutableList()
        val starts = runs.map { it.startMs }.toMutableSet()
        var added = 0
        var skipped = 0
        readTracks(fileName, xml) { track ->
            if (!starts.add(track.startMs)) {
                skipped++
                return@readTracks
            }
            runs += add(track)
            added++
        }
        writeIndex(runs)
        ImportResult(added, skipped)
    }

    /** Writes [track] as a new activity file and backs it up; the caller adds its summary to the index. */
    private fun add(track: Track): RunSummary {
        val file = uniqueFile(RunRecorder.fileName(track.startMs))
        file.writeTextAtomically(RunRecorder.toGpx(track))
        onSaved(file.name)
        return summary(file.name, track)
    }

    /**
     * Saves [watch], a workout stopped on the watch that the phone never recorded, as an activity of [activity] with
     * [laps] and the [timer] it ran.
     */
    fun addWatchWorkout(activity: String, watch: HeartRateLog, laps: List<Long>, timer: TimerRecord?) = synchronized(this) {
        val segments = watch.fillGaps(emptyList(), stopped = true)
        if (segments.isEmpty()) return@synchronized
        val track = Track(RunRecorder.fileName(watch.startMs), activity, segments, laps, watch.mergeBookmarks(emptyList()), timer = timer)
        writeIndex(all() + add(track))
    }

    /**
     * Fills the saved activity of [activity] that [watch] overlaps with its heart rate, and trims it to the
     * watch's stop if [stopped] (see [HeartRateLog.fillGaps]). False when none is saved.
     */
    fun fillWatchHeartRate(activity: String, watch: HeartRateLog, stopped: Boolean): Boolean = synchronized(this) {
        val runs = all()
        val same = runs.firstOrNull { it.activity == activity && it.startMs <= watch.endMs && watch.startMs <= it.startMs + it.elapsedMs }
            ?: return@synchronized false
        val saved = track(same.file)
        val segments = watch.fillGaps(saved.segments, stopped)
        // A stop before the saved run's first point (a clock out of step) would leave nothing; the file stays.
        if (segments.isEmpty()) return@synchronized true
        val (laps, timer) = reconcileTimer(saved, watch, segments)
        val filled = saved.copy(
            segments = segments, laps = laps,
            bookmarks = watch.mergeBookmarks(saved.bookmarks), timer = timer,
        )
        path(same.file).writeTextAtomically(RunRecorder.toGpx(filled))
        onSaved(same.file)
        writeIndex(runs.map { if (it.file == same.file) summary(same.file, filled) else it })
        true
    }

    private fun reconcileTimer(saved: Track, watch: HeartRateLog, segments: List<List<TrackPoint>>): Pair<List<Long>, TimerRecord?> {
        val record = saved.timer ?: return watch.mergeLaps(saved.laps) to null
        val timer = record.setup
        fun activeAtOf(segs: List<List<TrackPoint>>): (Long) -> Long {
            val start = segs.first().first().timeMs
            val pauses = segs.zipWithNext { a, b -> a.last().timeMs..b.first().timeMs }
            return { atMs -> atMs - start - pauses.sumOf { maxOf(0L, minOf(it.last, atMs) - maxOf(it.first, start)) } }
        }
        fun wallAtOf(segs: List<List<TrackPoint>>): (Long) -> Long {
            val start = segs.first().first().timeMs
            val pauses = segs.zipWithNext { a, b -> a.last().timeMs..b.first().timeMs }
            return { activeMs ->
                var at = start + activeMs
                for (r in pauses) if (r.first < at) at += r.last - r.first
                at
            }
        }
        val savedWallAt = wallAtOf(saved.segments)
        val savedActiveEnd = activeAtOf(saved.segments)(saved.segments.last().last().timeMs)
        val known = when (timer.mode) {
            TimerMode.COUNTER -> saved.laps
            TimerMode.COUNTDOWN -> if (record.roundWorkMs.size == timer.rounds) saved.laps + savedWallAt(record.roundWorkMs.sum()) else saved.laps
            TimerMode.INTERVALS -> emptyList()
            TimerMode.WINDOW -> {
                val roundLen = timer.workS * 1000L
                record.roundWorkMs.mapIndexedNotNull { i, work ->
                    val at = i * roundLen + work
                    if (work < roundLen && at < savedActiveEnd) savedWallAt(at) else null
                }
            }
        }
        val presses = known + watch.laps.filter { t -> known.none { abs(it - t) <= HeartRateLog.SAME_MS } }
        val activeAt = activeAtOf(segments)
        val wallAt = wallAtOf(segments)
        val activeMs = activeAt(segments.last().last().timeMs)
        val progress = timer.replay(presses, activeAt)
        return timer.roundStarts(timer.advance(progress, activeMs).first, wallAt) to TimerRecord(timer, timer.roundsWorked(progress, activeMs))
    }

    private fun uniqueFile(name: String): Path =
        generateSequence(1) { it + 1 }
            .map { n -> path(if (n == 1) "$name.gpx" else "$name ($n).gpx") }
            .first { !it.exists() }

    private fun summarizeFile(file: Path): RunSummary = summary(file.name, track(file.name))

    private fun summary(file: String, track: Track) = summarize(file, track, zoneStarts(), stoppedMps(track.activity), efforts())

    private fun readIndex(): List<RunSummary> {
        val file = path(INDEX)
        if (!file.exists()) return emptyList()
        return try {
            // Version 1 was a bare array.
            val index = JSON.parseToJsonElement(file.readText()) as? JsonObject ?: return emptyList()
            if (index["version"]?.jsonPrimitive?.int != INDEX_VERSION) return emptyList()
            JSON.decodeFromJsonElement(index.getValue("runs"))
        } catch (_: SerializationException) {
            emptyList()
        } catch (_: IllegalArgumentException) {
            emptyList()
        } catch (_: NoSuchElementException) {
            emptyList()
        }
    }

    private fun writeIndex(runs: List<RunSummary>) = path(INDEX).writeTextAtomically(
        buildJsonObject {
            put("version", INDEX_VERSION)
            put("runs", JSON.encodeToJsonElement(runs))
        }.toString()
    )
}
