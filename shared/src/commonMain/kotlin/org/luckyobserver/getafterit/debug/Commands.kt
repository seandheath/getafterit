package org.luckyobserver.getafterit.debug

import kotlinx.io.IOException
import kotlinx.io.files.Path
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.put
import org.luckyobserver.getafterit.backup.Backup
import org.luckyobserver.getafterit.course.CourseStore
import org.luckyobserver.getafterit.course.LatLon
import org.luckyobserver.getafterit.metrics.RunLibrary
import org.luckyobserver.getafterit.readText
import org.luckyobserver.getafterit.recording.Tracker
import org.luckyobserver.getafterit.settings.Settings
import org.luckyobserver.getafterit.settings.SettingsStore
import kotlin.time.Clock

/**
 * Commands that drive and read the app from outside, for testing on an emulator: debug builds take them over
 * adb. Each answers JSON, {"error": ...} for a bad or missing argument or a file that can't be read. Paths are
 * relative to [dataDir], the app's own folder, which a debug build lets adb write to.
 */
class Commands(
    private val store: SettingsStore,
    private val runs: RunLibrary,
    private val courses: CourseStore,
    private val backup: Backup,
    private val tracker: Tracker,
    private val device: ScriptedDevice,
    private val dataDir: Path,
) {
    private val json = Json { encodeDefaults = true }

    suspend fun run(name: String, args: Map<String, String>): String = try {
        answer(name, args).toString()
    } catch (e: IllegalArgumentException) {
        buildJsonObject { put("error", e.message) }.toString()
    } catch (e: IOException) {
        buildJsonObject { put("error", e.message) }.toString()
    }

    private suspend fun answer(name: String, args: Map<String, String>): JsonElement {
        fun arg(key: String) = requireNotNull(args[key]) { "$name needs $key=" }
        fun number(key: String) = arg(key).toDoubleOrNull() ?: throw IllegalArgumentException("$key=${args[key]} isn't a number")
        return when (name) {
            "state" -> state()
            "settings" -> json.encodeToJsonElement(store.get())
            "set-settings" -> {
                store.save(json.decodeFromString<Settings>(arg("json")))
                tracker.updateSensors()
                json.encodeToJsonElement(store.get())
            }
            "pick" -> {
                val id = arg("id")
                // Saved as given, so an id the settings don't have would crash the app on every start.
                require(store.get().activities.any { it.id == id }) { "no activity $id" }
                tracker.pick(id)
                state()
            }
            "start" -> {
                require(tracker.start()) { "location isn't allowed all the time" }
                state()
            }
            "pause", "resume" -> {
                tracker.setPaused(name == "pause")
                state()
            }
            "bookmark" -> {
                tracker.bookmark(Clock.System.now().toEpochMilliseconds(), args["note"] ?: "")
                state()
            }
            "stop" -> {
                tracker.stop()
                state()
            }
            "fix" -> JsonPrimitive(device.inject(
                LatLon(number("lat"), number("lon")), number("speed").toFloat(), args["alt"]?.let { number("alt") },
                args["bearing"]?.let { number("bearing").toFloat() }, args["accuracy"]?.let { number("accuracy").toFloat() } ?: 5f,
            ))
            "runs" -> json.encodeToJsonElement(runs.all())
            "track" -> runs.track(arg("file")).let { t ->
                buildJsonObject {
                    put("name", t.name)
                    put("activity", t.activity)
                    put("points", t.segments.sumOf { it.size })
                    put("segments", t.segments.size)
                    put("bookmarks", buildJsonArray { t.bookmarks.forEach { add(buildJsonObject { put("timeMs", it.timeMs); put("note", it.note) }) } })
                }
            }
            "rename-run" -> runs.rename(arg("file"), arg("title")).let { done() }
            "retype-run" -> runs.setActivity(arg("file"), arg("activity")).let { done() }
            "note" -> {
                val file = arg("file")
                val time = number("time").toLong()
                runs.setBookmarks(file, runs.track(file).bookmarks.map { if (it.timeMs == time) it.copy(note = arg("note")) else it })
                done()
            }
            "delete-run" -> runs.delete(arg("file")).let { done() }
            "import" -> {
                val path = arg("path")
                runs.import(path.substringAfterLast('/'), Path(dataDir, path).readText()).let {
                    buildJsonObject { put("added", it.added); put("skipped", it.skipped) }
                }
            }
            "routes" -> buildJsonArray {
                courses.library().forEach { add(buildJsonObject { put("name", it.name); put("points", it.course.points.size) }) }
            }
            "load-route" -> courses.load(arg("name"), Path(dataDir, arg("path")).readText()).let { done() }
            "use-route" -> courses.pick(arg("name")).let { done() }
            "rename-route" -> courses.rename(arg("from"), arg("to")).let { done() }
            "delete-route" -> courses.delete(arg("name")).let { done() }
            "backup" -> backupState()
            "backup-all" -> backup.saveAll().let { backupState() }
            "restore" -> backup.restore(arg("folder")).let { done() }
            else -> throw IllegalArgumentException("no command $name")
        }
    }

    private fun done() = JsonPrimitive("done")

    private fun backupState() = buildJsonObject {
        val s = backup.state.value
        put("folder", s.folder)
        put("error", s.error)
        put("pending", backup.pending.value)
        put("written", s.written.size)
    }

    private fun state(): JsonObject = buildJsonObject {
        val settings = store.get()
        put("activity", settings.current.id)
        put("route", if (settings.routeFollowed) courses.get()?.name else null)
        put("recording", tracker.recording.value?.let { buildJsonObject { put("startedAtMs", it.startedAtMs); put("paused", it.paused) } } ?: JsonNull)
        put("stats", tracker.stats.value?.let { s ->
            buildJsonObject {
                put("movingS", s.movingMs / 1000)
                put("elapsedS", s.elapsedMs / 1000)
                put("distM", s.distM)
                put("paceSKm", s.paceSKm)
                put("gainM", s.gainM)
                put("lossM", s.lossM)
                put("hr", s.hr)
                put("skiRuns", s.skiRuns)
            }
        } ?: JsonNull)
        put("fix", tracker.fix.value?.let { f ->
            buildJsonObject {
                put("lat", f.at.lat)
                put("lon", f.at.lon)
                put("elevationM", f.elevationM)
                put("headingDeg", f.headingDeg)
                put("routeRemainingM", f.route?.remainingM)
                put("offRoute", f.route?.offCourse)
            }
        } ?: JsonNull)
        put("trail", tracker.trail.value.size)
        put("runs", runs.all().size)
        put("backup", backupState())
    }
}
