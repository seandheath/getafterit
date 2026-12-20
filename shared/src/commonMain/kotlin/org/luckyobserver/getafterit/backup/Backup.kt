package org.luckyobserver.getafterit.backup

import org.luckyobserver.getafterit.list
import org.luckyobserver.getafterit.isDirectory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.IO
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.luckyobserver.getafterit.Alerts
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.format
import kotlinx.datetime.format.char
import kotlinx.datetime.toLocalDateTime
import kotlinx.io.IOException
import kotlinx.io.Buffer
import kotlinx.io.RawSource
import kotlinx.io.Sink
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.readString
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.luckyobserver.getafterit.course.CourseStore
import org.luckyobserver.getafterit.course.Course
import org.luckyobserver.getafterit.course.parseGpx
import org.luckyobserver.getafterit.delete
import org.luckyobserver.getafterit.deleteRecursively
import org.luckyobserver.getafterit.exists
import org.luckyobserver.getafterit.map.PisteMap
import org.luckyobserver.getafterit.metrics.RunLibrary
import org.luckyobserver.getafterit.metrics.RunRecorder
import org.luckyobserver.getafterit.mkdirs
import org.luckyobserver.getafterit.readText
import org.luckyobserver.getafterit.sha256
import org.luckyobserver.getafterit.settings.SettingsStore
import org.luckyobserver.getafterit.synchronized
import org.luckyobserver.getafterit.walkFiles
import org.luckyobserver.getafterit.writeTextAtomically
import kotlin.time.Clock

private const val ACTIVITIES = "activities"
private const val ROUTES = "routes"
private const val SETTINGS = "settings.json"
private const val MAPS = "maps"
private const val ARCHIVE = "archive"
/** The app's folders of offline map and style, and of the ski trail maps. */
const val OFFLINE_MAPS = "offline"
const val TRAIL_MAP = "pistes"
private val ARCHIVE_TIME = LocalDateTime.Format {
    year(); char('-'); monthNumber(); char('-'); day(); char(' ')
    hour(); char('.'); minute(); char('.'); second()
}

/** The backup folder can't be reached any more, say because its permission was taken back. */
class FolderLostException(message: String?) : IOException(message)

/** A folder the user picked to back up to, as the platform reaches it. Paths are relative to it, '/'-separated. */
interface BackupFolder {
    /** The string [BackupPlatform.open] was given for it. */
    val id: String
    /** The folder's name, as the file manager shows it. */
    val name: String
    /** What's directly in folder [dir] ("" for the top) by name, with each file's size, null for a folder; empty when [dir] isn't there. */
    fun list(dir: String): Map<String, Long?>
    fun source(path: String): RawSource
    /** Writes [path] with [body], making it and its folders when they aren't there; the SHA-256 of what was written, in hex. */
    fun write(path: String, body: (Sink) -> Unit): String
    /** The SHA-256 of the file at [path], in hex. */
    fun sha256(path: String): String
    /** Deletes the file or folder at [path]. */
    fun delete(path: String)
    /** How many entries listing has left out, as the folder's provider gave them without an id or name. */
    val skipped: Int
}

private fun skippedProblem(n: Int) = "left out $n file${if (n == 1) "" else "s"} that the backup folder's provider listed without a name"


/** How the platform reaches folders, named by the strings its folder picker gives. */
interface BackupPlatform {
    /** Keeps access to [folder] across restarts. */
    fun keep(folder: String)
    fun release(folder: String)
    fun open(folder: String): BackupFolder
    /** [folder]'s name without reaching it, for when it can't be. */
    fun label(folder: String): String
}

/**
 * The folder backed up to, why the last write to it failed (null when it worked), and the SHA-256 of each file written,
 * by path. [leftOut] marks an [error] that files were left out, which stays until a full backup has none or it's dismissed.
 */
@Serializable
data class BackupState(val folder: String? = null, val error: String? = null, val written: Map<String, String> = emptyMap(), val leftOut: Boolean = false)

/**
 * Keeps a copy of the activities, routes and settings in a folder the user picked, outside the app's
 * storage, so they survive an uninstall: activities/ holds each activity's GPX, routes/ each route as
 * GPX, and settings.json the settings; with [org.luckyobserver.getafterit.settings.Settings.backupMaps],
 * maps/ holds the app's offline map and style as offline.tar and its ski trail maps as they are; archive/ holds files kept
 * rather than overwritten (see [keepUnlessVerified]) and deleted activities and routes. Each change is written in
 * the background, in order; one that fails, say because the folder's permission was lost, is kept as
 * [BackupState.error] until a write succeeds. The state is kept in [stateFile]; [filesDir] holds the maps.
 */
class Backup(
    private val platform: BackupPlatform,
    private val stateFile: Path,
    private val filesDir: Path,
    private val settings: SettingsStore,
    private val runs: RunLibrary,
    private val courses: CourseStore,
    private val pistes: PisteMap,
    private val onOfflineMapRestored: () -> Unit,
) {
    @OptIn(ExperimentalCoroutinesApi::class)
    private val writer = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1) + Alerts.handler)
    private val queued = MutableStateFlow(0)

    /** How many writes are waiting or running; 0 once the folder has every change. */
    val pending: StateFlow<Int> = queued.asStateFlow()

    private var bulkCount = 0
    private val _keepRunning = MutableStateFlow(false)
    /** True while a bulk or map backup is waiting or running and should keep the process in the foreground. */
    val keepRunning: StateFlow<Boolean> = _keepRunning.asStateFlow()

    private val _progress = MutableStateFlow<Pair<Long, Long>?>(null)
    /** Bytes copied of the files the running write copies, and their total; null when it copies none. */
    val progress: StateFlow<Pair<Long, Long>?> = _progress.asStateFlow()

    private val _state = MutableStateFlow(if (stateFile.exists()) Json.decodeFromString<BackupState>(stateFile.readText()) else BackupState())
    val state: StateFlow<BackupState> = _state.asStateFlow()

    private fun update(change: (BackupState) -> BackupState) = synchronized(this) {
        val next = change(_state.value)
        stateFile.writeTextAtomically(Json.encodeToString(next))
        _state.value = next
    }

    /** Updates state only if [folder] is still the active backup folder, so a retiring write never pollutes a new one. */
    private fun updateIf(folder: String, change: (BackupState) -> BackupState) = synchronized(this) {
        if (_state.value.folder != folder) return@synchronized
        val next = change(_state.value)
        stateFile.writeTextAtomically(Json.encodeToString(next))
        _state.value = next
    }

    /** The name of [folder], as the file manager shows it. */
    fun folderName(folder: String) = platform.open(folder).name

    /** [folder]'s name without reaching it, for when it can't be. */
    fun label(folder: String) = platform.label(folder)

    /** Backs up to [folder] from now on, keeping access to it across restarts; null stops backing up. */
    fun setFolder(folder: String?) {
        if (folder != null) platform.keep(folder)
        val old = synchronized(this) {
            val prev = _state.value.folder
            update { BackupState(folder, null, if (folder == prev) it.written else emptyMap()) }
            prev
        }
        if (old != null && old != folder) {
            // Released on the serial writer so any in-flight write to the old folder finishes first.
            writer.launch {
                val release = synchronized(this@Backup) { _state.value.folder != old }
                if (release) platform.release(old)
            }
        }
    }

    fun saveActivity(file: String) = write { f ->
        val src = Path(runs.dir, file)
        putFile(f, "$ACTIVITIES/$file", src)
    }

    fun deleteActivity(file: String) = write { f -> remove(f, "$ACTIVITIES/$file") }

    fun saveRoute(name: String, course: Course) = write { f ->
        put(f, "$ROUTES/${routeFile(name)}") { it.write(routeGpx(name, course)) }
    }

    fun deleteRoute(name: String) = write { f -> remove(f, "$ROUTES/${routeFile(name)}") }

    fun saveSettings() = write { f -> put(f, SETTINGS) { it.write(settings.json().encodeToByteArray()) } }

    /** Replaces the backup of the offline map and style with them as they are now, if maps are backed up. */
    fun saveOfflineMap() {
        // Checked now so the app doesn't go to the foreground for nothing, and again when the write runs,
        // in case map backup was turned off while it waited.
        if (!settings.get().backupMaps) return
        write(keepRunning = true) { f ->
            if (!settings.get().backupMaps) return@write
            copying(offlineBytes())
            copyMaps(f)
        }
    }

    /** Backs up the trail map [file], if maps are backed up. */
    fun saveTrailMap(file: Path) {
        if (!settings.get().backupMaps) return
        write(keepRunning = true) { f ->
            if (!settings.get().backupMaps) return@write
            copying(bytes(listOf(file)))
            putFile(f, "$MAPS/$TRAIL_MAP/${file.name}", file)
        }
    }

    /** Removes the trail map [file] from the backup, archived only if it isn't as this app wrote it. */
    fun deleteTrailMap(file: String) = write { f -> remove(f, "$MAPS/$TRAIL_MAP/$file", always = false) }

    /** Backs up the offline map and every trail map, as when map backup is turned on. */
    fun saveAllMaps() = write(keepRunning = true) { f ->
        copying(mapBytes())
        putMaps(f)
    }

    /** Writes every activity and route on the phone, and the settings, as when the folder is first picked. */
    fun saveAll() = write(keepRunning = true, full = true) { f ->
        val have = f.list(ACTIVITIES)
        runs.dir.mkdirs()
        val gpx = runs.dir.list().filter { it.name.endsWith(".gpx") }
        // Each activity's attachments, in a folder named after it; .part is an attach still being copied.
        val attachments = runs.dir.list().filter { it.isDirectory() }
            .flatMap { it.list().filter { a -> !a.name.endsWith(".part") } }
        copying(bytes(gpx + attachments) + if (settings.get().backupMaps) mapBytes() else 0)
        for (file in gpx) putFile(f, "$ACTIVITIES/${file.name}", file, exists = file.name in have)
        for (file in attachments) putFile(f, "$ACTIVITIES/${file.parent!!.name}/${file.name}", file)
        val haveRoutes = f.list(ROUTES)
        for (r in courses.library()) {
            val name = routeFile(r.name)
            put(f, "$ROUTES/$name", exists = name in haveRoutes) { it.write(routeGpx(r.name, r.course)) }
        }
        put(f, SETTINGS) { it.write(settings.json().encodeToByteArray()) }
        if (settings.get().backupMaps) putMaps(f)
    }

    private fun putMaps(f: BackupFolder) {
        copyMaps(f)
        val have = f.list("$MAPS/$TRAIL_MAP")
        for (m in pistes.all()) putFile(f, "$MAPS/$TRAIL_MAP/${m.file.name}", m.file, exists = m.file.name in have)
    }

    /** Starts [progress] over for copying [total] bytes. */
    private fun copying(total: Long) {
        _progress.value = 0L to total
    }

    private fun bytes(files: List<Path>) = files.sumOf { SystemFileSystem.metadataOrNull(it)!!.size }

    /** Copies [file] to [path], streamed, as a map can be gigabytes, counting it in [progress]. */
    private fun putFile(f: BackupFolder, path: String, file: Path, exists: Boolean? = null) {
        val there = exists ?: (path.substringAfterLast('/') in f.list(parent(path)))
        // Already there as this app wrote it. Writing it again would, through a remote provider such as Nextcloud,
        // download it to check it, archive it and upload it again.
        if (there && _state.value.written[path] == file.sha256()) {
            _progress.update { it?.let { (done, total) -> done + SystemFileSystem.metadataOrNull(file)!!.size to total } }
            return
        }
        put(f, path, there) { out ->
            SystemFileSystem.source(file).use { source ->
                val chunk = Buffer()
                while (true) {
                    val n = source.readAtMostTo(chunk, 1L shl 20)
                    if (n == -1L) break
                    out.write(chunk, n)
                    _progress.update { it?.let { (done, total) -> done + n to total } }
                }
            }
        }
    }

    // A .part is an import still being written. Sorted, so the same files always make the same tar.
    private fun offlineFiles(): List<Path> {
        val src = Path(filesDir, OFFLINE_MAPS)
        return if (src.exists()) src.walkFiles().filter { !it.name.endsWith(".part") }.sortedBy { it.toString() } else emptyList()
    }

    private fun offlineBytes() = offlineFiles().let { files -> if (files.isEmpty()) 0 else tarSize(files.map { bytes(listOf(it)) }) }

    private fun mapBytes() = offlineBytes() + bytes(pistes.all().map { it.file })

    /** Sends the offline map and its style as one tar: each of their hundreds of small files would cost a remote provider a round trip. */
    private fun copyMaps(f: BackupFolder) {
        val path = "$MAPS/$OFFLINE_MAPS.tar"
        val local = offlineFiles()
        if (local.isEmpty()) {
            remove(f, path, always = false)
        } else {
            val tar = Path(filesDir, "$OFFLINE_MAPS.tar")
            try {
                SystemFileSystem.sink(tar).buffered().use { writeTar(Path(filesDir, OFFLINE_MAPS), local, it) }
                putFile(f, path, tar)
            } finally {
                tar.delete()
            }
        }
        // The folder the offline map went up as before the tar, which holds the same files.
        if (OFFLINE_MAPS in f.list(MAPS)) {
            f.delete("$MAPS/$OFFLINE_MAPS")
            updateIf(f.id) { s -> s.copy(written = s.written.filterKeys { !it.startsWith("$MAPS/$OFFLINE_MAPS/") }) }
        }
    }

    /** Every file under the backup folder's [dir], by its path inside it. */
    private fun files(f: BackupFolder, dir: String): List<String> = f.list(dir).flatMap { (name, size) ->
        if (size == null) files(f, "$dir/$name").map { "$name/$it" } else listOf(name)
    }

    /** Copies the backup folder's [dir] into the app's folder [dest], writing each file aside first. */
    private fun copyIn(f: BackupFolder, dir: String, dest: Path) {
        for (p in files(f, dir)) {
            val file = Path(dest, p)
            file.parent!!.mkdirs()
            val part = Path("$file.part")
            try {
                SystemFileSystem.sink(part).buffered().use { out -> f.source("$dir/$p").buffered().use { it.transferTo(out) } }
                SystemFileSystem.atomicMove(part, file)
            } finally {
                part.delete()
            }
        }
    }

    /** The bytes in the backup folder in all, and in its archive/. */
    fun size(folder: String): Pair<Long, Long> {
        val f = platform.open(folder)
        fun sum(dir: String): Long = f.list(dir).entries.sumOf { (name, size) -> size ?: sum(if (dir.isEmpty()) name else "$dir/$name") }
        var total = 0L
        var archived = 0L
        for ((name, size) in f.list("")) {
            val bytes = size ?: sum(name)
            total += bytes
            if (name == ARCHIVE) archived = bytes
        }
        return total to archived
    }

    /** Whether [folder] holds a backup to restore: its settings. */
    fun hasBackup(folder: String): Boolean = SETTINGS in platform.open(folder).list("")

    /**
     * Copies [folder]'s activities and routes onto the phone, keeping an activity already here under the same
     * file name, and its maps when it has them, then replaces the settings with its. Runs on the caller's
     * thread; a bad file throws. Gives what was left out, if anything.
     */
    fun restore(folder: String): String? {
        val f = platform.open(folder)
        val top = f.list("")
        check(SETTINGS in top) { "${f.name} holds no settings to restore" }
        // Activities, and in a folder named after each, its attachments.
        for (name in files(f, ACTIVITIES).filter { it.endsWith(".gpx") || '/' in it }) {
            f.source("$ACTIVITIES/$name").use { runs.restore(name, it) }
        }
        for (name in f.list(ROUTES).keys.filter { it.endsWith(".gpx") }) {
            val xml = f.source("$ROUTES/$name").buffered().use { it.readString() }
            courses.restore(name.removeSuffix(".gpx"), parseGpx(xml))
        }
        if (MAPS in top) {
            val have = f.list(MAPS)
            if ("$OFFLINE_MAPS.tar" in have) {
                val target = Path(filesDir, OFFLINE_MAPS)
                val staging = Path(filesDir, "$OFFLINE_MAPS.restore")
                val old = Path(filesDir, "$OFFLINE_MAPS.old")
                staging.deleteRecursively()
                old.deleteRecursively()
                try {
                    f.source("$MAPS/$OFFLINE_MAPS.tar").buffered().use { readTar(it, staging) }
                    if (target.exists()) SystemFileSystem.atomicMove(target, old)
                    SystemFileSystem.atomicMove(staging, target)
                    old.deleteRecursively()
                } catch (e: Throwable) {
                    if (!target.exists() && old.exists()) SystemFileSystem.atomicMove(old, target)
                    throw e
                } finally {
                    staging.deleteRecursively()
                }
            }
            // Trail maps join the phone's, replacing one of the same file name.
            if (TRAIL_MAP in have) copyIn(f, "$MAPS/$TRAIL_MAP", Path(filesDir, TRAIL_MAP))
            onOfflineMapRestored()
            pistes.restored()
        }
        settings.restore(f.source(SETTINGS).buffered().use { it.readString() })
        return if (f.skipped > 0) skippedProblem(f.skipped) else null
    }

    /** Runs [op] on the folder, if there is one, after the writes before it; remembers how it failed, or that it worked. */
    private fun write(keepRunning: Boolean = false, full: Boolean = false, op: (BackupFolder) -> Unit) {
        // Not counted without a folder: a count keeps the app running in the foreground, which can't be ended at once.
        if (_state.value.folder == null) return
        queued.update { it + 1 }
        if (keepRunning) synchronized(this) { if (++bulkCount == 1) _keepRunning.value = true }
        writer.launch {
            try {
                writeNow(full, op)
            } finally {
                if (keepRunning) synchronized(this@Backup) { if (--bulkCount == 0) _keepRunning.value = false }
                queued.update { it - 1 }
            }
        }
    }

    private fun writeNow(full: Boolean, op: (BackupFolder) -> Unit) {
        val folder = _state.value.folder ?: return
        var leftOut = false
        val failure = try {
            val f = platform.open(folder)
            op(f)
            leftOut = f.skipped > 0
            if (leftOut) "Backed up, except: ${skippedProblem(f.skipped)}." else null
        } catch (e: FolderLostException) {
            "Can't reach the backup folder any more; pick it again. (${e.message})"
        } catch (e: IOException) {
            "Couldn't write to the backup folder: ${e.message}"
        } catch (e: IllegalArgumentException) {
            "Couldn't write to the backup folder: ${e.message}"
        }
        _progress.value = null
        updateIf(folder) {
            // Files left out are still missing after a write that didn't list them, so only a full backup clears that.
            if (failure == null && it.leftOut && !full) it else it.copy(error = failure, leftOut = leftOut)
        }
    }

    /** Clears an error that files were left out; other errors stay until a write works. */
    fun dismissLeftOut() {
        val folder = _state.value.folder ?: return
        updateIf(folder) { if (it.leftOut) it.copy(error = null, leftOut = false) else it }
    }

    private fun routeFile(name: String) = name.replace('/', '_') + ".gpx"

    private fun routeGpx(name: String, course: Course): ByteArray = buildString {
        append("""<?xml version="1.0" encoding="UTF-8"?>""").append('\n')
        append("""<gpx version="1.1" creator="${RunRecorder.CREATOR}" xmlns="http://www.topografix.com/GPX/1/1">""").append('\n')
        append("<trk><name>${RunRecorder.escape(name)}</name><trkseg>\n")
        course.points.forEachIndexed { i, p ->
            append("""<trkpt lat="${p.lat}" lon="${p.lon}">""")
            course.eleM?.let { append("<ele>${it[i]}</ele>") }
            append("</trkpt>\n")
        }
        append("</trkseg></trk></gpx>\n")
    }.encodeToByteArray()

    /** Writes [body] at [path]; [exists] says whether something is there already, looked up when not given. */
    private fun put(f: BackupFolder, path: String, exists: Boolean? = null, body: (Sink) -> Unit) {
        if (exists ?: (path.substringAfterLast('/') in f.list(parent(path)))) keepUnlessVerified(f, path)
        val hash = f.write(path, body)
        updateIf(f.id) { it.copy(written = it.written + (path to hash)) }
    }

    /** Deletes [path], archiving it first if it's [always] archived or isn't as this app wrote it. */
    private fun remove(f: BackupFolder, path: String, always: Boolean = true) {
        if (path.substringAfterLast('/') !in f.list(parent(path))) return
        // A deleted activity or route is archived even when verified: it's small, and the delete may be the mistake.
        if (always && settings.get().protectBackup) archive(f, path) else keepUnlessVerified(f, path)
        f.delete(path)
        updateIf(f.id) { it.copy(written = it.written - path) }
    }

    /**
     * With [org.luckyobserver.getafterit.settings.Settings.protectBackup], copies [path] to
     * archive/<now>/[path] before it's replaced, unless it's still as this app last wrote it:
     * the folder's earlier backup, a write that failed part way, or a file changed by someone else.
     */
    private fun keepUnlessVerified(f: BackupFolder, path: String) {
        if (!settings.get().protectBackup) return
        val expected = _state.value.written[path]
        if (expected == null || expected != f.sha256(path)) archive(f, path)
    }

    private fun archive(f: BackupFolder, path: String) {
        val now = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).format(ARCHIVE_TIME)
        f.write("$ARCHIVE/$now/$path") { out -> f.source(path).buffered().use { it.transferTo(out) } }
    }

    private fun parent(path: String) = if ('/' in path) path.substringBeforeLast('/') else ""
}
