package org.luckyobserver.getafterit.metrics

import kotlinx.io.RawSource
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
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

private const val INDEX = "index.json"
// In an activity's attachment folder, the name of the photo shown in place of the map.
private const val COVER = ".cover"
// Raised when RunSummary gains a field or files are read differently, so every saved activity is summarized again.
private const val INDEX_VERSION = 14
// Absent fields are null, and nulls are left out, as the index has always been written.
private val JSON = Json { explicitNulls = false }

/**
 * Every recorded and imported activity, as GPX files in [dir] plus an index of
 * their summaries so the history screens needn't parse every file. A file the
 * index doesn't know (a run just recorded) is summarized on the next [all].
 * [zoneStarts] gives the heart rate zones now, and [stoppedMps] an activity's auto-pause speed: a summary made with
 * others is made again.
 * [onSaved] and [onDeleted] get the name of each file written or removed, to back it up.
 */
class RunLibrary(
    val dir: Path, private val zoneStarts: () -> List<Int>, private val stoppedMps: (activity: String) -> Double,
    private val onSaved: (String) -> Unit, private val onDeleted: (String) -> Unit,
) {

    private fun path(file: String) = Path(dir, file)

    /** Every saved activity, newest first. */
    fun all(): List<RunSummary> = synchronized(this) {
        dir.mkdirs()
        val indexed = readIndex().associateBy { it.file }
        val zones = zoneStarts()
        val runs = dir.list().filter { it.name.endsWith(".gpx") }.map { indexed[it.name]?.takeIf { s -> s.zoneStarts == zones && s.stoppedMps == stoppedMps(s.activity) } ?: summarizeFile(it) }
        if (runs.toSet() != indexed.values.toSet()) writeIndex(runs)
        runs.sortedByDescending { it.startMs }
    }

    /** Retitles the activity saved as [file], in the GPX and the index. */
    fun rename(file: String, title: String) = synchronized(this) {
        val gpx = path(file)
        val name = Regex.escapeReplacement("<trk><name>${RunRecorder.escape(title)}</name>")
        gpx.writeText(gpx.readText().replaceFirst(Regex("<trk><name>.*?</name>"), name))
        writeIndex(all().map { if (it.file == file) it.copy(title = title) else it })
        onSaved(file)
    }

    /** Records [file] as an activity of [activity] (an activity name, the GPX `<type>`). */
    fun setActivity(file: String, activity: String) = synchronized(this) {
        val gpx = path(file)
        val text = gpx.readText()
        val type = Regex("(<trk><name>.*?</name>(?:<desc>[^<]*</desc>)?)<type>.*?</type>")
        check(type.containsMatchIn(text)) { "$file has no track type to change" }
        gpx.writeText(text.replaceFirst(type, "$1" + Regex.escapeReplacement("<type>${RunRecorder.escape(activity)}</type>")))
        writeIndex(all().map { if (it.file == file) it.copy(activity = activity) else it })
        onSaved(file)
    }

    /** Backs up [file], which the recorder saved into [dir]. */
    fun recorded(file: String) = onSaved(file)

    /** The first track saved in [file]. */
    fun track(file: String): Track {
        var track: Track? = null
        readTracks(file, path(file).readText()) { if (track == null) track = it }
        return track ?: throw IllegalStateException("$file has no track")
    }

    /** Sets the note of the bookmark at [timeMs] in [file], if it has one there. */
    fun setBookmarkNote(file: String, timeMs: Long, note: String) = synchronized(this) {
        val t = track(file)
        if (t.bookmarks.none { it.timeMs == timeMs }) return@synchronized
        path(file).writeText(RunRecorder.toGpx(t.copy(bookmarks = t.bookmarks.map { if (it.timeMs == timeMs) it.copy(note = note) else it })))
        onSaved(file)
    }

    /** Rates how hard the activity saved as [file] felt, 1 to 10, or clears it. */
    fun setRpe(file: String, rpe: Int?) = synchronized(this) {
        path(file).writeText(RunRecorder.toGpx(track(file).copy(rpe = rpe)))
        writeIndex(all().map { if (it.file == file) it.copy(rpe = rpe) else it })
        onSaved(file)
    }

    /** Sets when each lap after the first of the activity saved as [file] started. */
    fun setLaps(file: String, laps: List<Long>) = synchronized(this) {
        path(file).writeText(RunRecorder.toGpx(track(file).copy(laps = laps.sorted())))
        onSaved(file)
    }

    /** Sets the notes of the activity saved as [file]. */
    fun setNotes(file: String, notes: String) = synchronized(this) {
        path(file).writeText(RunRecorder.toGpx(track(file).copy(notes = notes)))
        writeIndex(all().map { if (it.file == file) it.copy(notes = notes) else it })
        onSaved(file)
    }

    /** Sets the distance entered for the workout saved as [file], in m; null takes it away. */
    fun setDistance(file: String, m: Double?) = synchronized(this) {
        val track = track(file).copy(distanceM = m)
        path(file).writeText(RunRecorder.toGpx(track))
        writeIndex(all().map { if (it.file == file) summary(file, track) else it })
        onSaved(file)
    }

    /** Changes each saved activity whose type is a key of [renames] to the type it maps to. */
    fun retype(renames: Map<String, String>) = synchronized(this) {
        for (run in all()) renames[run.activity]?.let { setActivity(run.file, it) }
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
        val target = newAttachment(file, name)
        val part = Path("$target.part")
        try {
            SystemFileSystem.sink(part).buffered().use { it.transferFrom(source) }
            SystemFileSystem.atomicMove(part, target)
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
        val stem = name.substringBeforeLast('.')
        val ext = name.removePrefix(stem)
        generateSequence(1) { it + 1 }.map { n -> Path(folder, if (n == 1) name else "$stem ($n)$ext") }.first { !it.exists() }
    }

    /** Backs up [path], written by someone else (the camera) at a [newAttachment] of the activity saved as [file]. */
    fun attached(file: String, path: Path) = onSaved("${attachmentDir(file).name}/${path.name}")

    /** The attached photo shown in place of the map on the activity saved as [file], if one is chosen and still there. */
    fun cover(file: String): Path? = synchronized(this) {
        val choice = Path(attachmentDir(file), COVER)
        if (!choice.exists()) return@synchronized null
        Path(attachmentDir(file), choice.readText()).takeIf { it.exists() }
    }

    /** Shows the attachment [name] in place of the map on the activity saved as [file], or the map when null. */
    fun setCover(file: String, name: String?) = synchronized(this) {
        val choice = Path(attachmentDir(file), COVER)
        if (name == null) {
            choice.delete()
            onDeleted("${attachmentDir(file).name}/$COVER")
        } else {
            choice.writeText(name)
            onSaved("${attachmentDir(file).name}/$COVER")
        }
    }

    /** Removes the attachment [name] from the activity saved as [file]. */
    fun detach(file: String, name: String) = synchronized(this) {
        Path(attachmentDir(file), name).delete()
        onDeleted("${attachmentDir(file).name}/$name")
    }

    /** Adds the backed-up activity [file] with [bytes] unless one of that name is here; the index takes it on the next [all]. */
    fun restore(file: String, bytes: ByteArray) = synchronized(this) {
        val f = path(file)
        f.parent!!.mkdirs()
        if (!f.exists()) SystemFileSystem.sink(f).buffered().use { it.write(bytes) }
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
        file.writeText(RunRecorder.toGpx(track))
        onSaved(file.name)
        return summary(file.name, track)
    }

    /**
     * Fills the saved activity of [activity] that [watch] overlaps with its heart rate, and trims it to the
     * watch's stop if [stopped] (see [HeartRateLog.fillGaps]). The watch never makes an activity of its own:
     * with none saved (deleted since), there's nothing to fill.
     */
    fun fillWatchHeartRate(activity: String, watch: HeartRateLog, stopped: Boolean) = synchronized(this) {
        val runs = all()
        val same = runs.firstOrNull { it.activity == activity && it.startMs <= watch.endMs && watch.startMs <= it.startMs + it.elapsedMs }
            ?: return@synchronized
        val saved = track(same.file)
        val filled = saved.copy(segments = watch.fillGaps(saved.segments, stopped))
        // A stop before the saved run's first point (a clock out of step) would leave nothing; the file stays.
        if (filled.segments.isEmpty()) return@synchronized
        path(same.file).writeText(RunRecorder.toGpx(filled))
        onSaved(same.file)
        writeIndex(runs.map { if (it.file == same.file) summary(same.file, filled) else it })
    }

    private fun uniqueFile(name: String): Path =
        generateSequence(1) { it + 1 }
            .map { n -> path(if (n == 1) "$name.gpx" else "$name ($n).gpx") }
            .first { !it.exists() }

    private fun summarizeFile(file: Path): RunSummary = summary(file.name, track(file.name))

    private fun summary(file: String, track: Track) = summarize(file, track, zoneStarts(), stoppedMps(track.activity))

    private fun readIndex(): List<RunSummary> {
        val file = path(INDEX)
        if (!file.exists()) return emptyList()
        // Version 1 was a bare array.
        val index = JSON.parseToJsonElement(file.readText()) as? JsonObject ?: return emptyList()
        if (index.getValue("version").jsonPrimitive.int != INDEX_VERSION) return emptyList()
        return JSON.decodeFromJsonElement(index.getValue("runs"))
    }

    private fun writeIndex(runs: List<RunSummary>) = path(INDEX).writeTextAtomically(
        buildJsonObject {
            put("version", INDEX_VERSION)
            put("runs", JSON.encodeToJsonElement(runs))
        }.toString()
    )
}
