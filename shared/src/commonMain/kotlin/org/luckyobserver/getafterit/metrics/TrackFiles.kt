package org.luckyobserver.getafterit.metrics

import nl.adaptivity.xmlutil.EventType
import nl.adaptivity.xmlutil.XmlReader
import nl.adaptivity.xmlutil.xmlStreaming
import org.luckyobserver.getafterit.course.LatLon
import org.luckyobserver.getafterit.course.haversine
import org.luckyobserver.getafterit.settings.TimerMode
import org.luckyobserver.getafterit.settings.WorkoutTimer
import kotlin.time.Instant

/** Reads every track in a GPX or KML file (by [fileName]'s extension), passing each to [onTrack] as it's parsed. */
fun readTracks(fileName: String, xml: String, onTrack: (Track) -> Unit) {
    when (fileName.substringAfterLast('.').lowercase()) {
        "gpx" -> parse(xml, GpxHandler(onTrack))
        "kml" -> parse(xml, KmlHandler(onTrack))
        else -> throw IllegalArgumentException("$fileName isn't a GPX or KML file")
    }
}

/** The current element's attributes, by local name. */
internal fun XmlReader.attributes(): Map<String, String> =
    (0 until attributeCount).associate { getAttributeLocalName(it) to getAttributeValue(it) }

private const val GAI_NS = "urn:getafterit"

private fun parse(xml: String, handler: TextHandler) {
    val reader = xmlStreaming.newGenericReader(xml)
    while (reader.hasNext()) {
        when (reader.next()) {
            EventType.START_ELEMENT -> handler.startElement(reader.localName, reader.namespaceURI, reader.attributes())
            EventType.END_ELEMENT -> handler.endElement(reader.localName, reader.namespaceURI)
            EventType.TEXT, EventType.CDSECT, EventType.ENTITY_REF -> handler.characters(reader.text)
            else -> {}
        }
    }
}

private fun parseTime(text: String): Long = Instant.parse(text.trim()).toEpochMilliseconds()

private fun finiteDouble(text: String): Double? = text.toDoubleOrNull()?.takeIf { it.isFinite() }

/** One point as read; [speedMps] is the file's speed, or null when it has none. */
private class RawPoint(val timeMs: Long, val lat: Double?, val lon: Double?, val speedMps: Double?, val eleM: Double?, val hr: Int?, val raw: RawFix? = null)

/**
 * Turns raw points into [TrackPoint]s, whose speed is null when stopped. Files
 * without speed get it from the distance to the previous point. A [recorded] file is
 * Get After It's own, whose speed is 0 exactly where its activity's auto-pause counted you stopped.
 */
private fun withMovement(raw: List<RawPoint>, recorded: Boolean = false): List<TrackPoint> = raw.mapIndexed { i, p ->
    val speed = p.speedMps ?: raw.getOrNull(i - 1)?.let { prev ->
        val dt = (p.timeMs - prev.timeMs) / 1000.0
        val from = prev.lat?.let { LatLon(it, prev.lon!!) }
        val to = p.lat?.let { LatLon(it, p.lon!!) }
        if (dt <= 0 || from == null || to == null) null else haversine(from, to) / dt
    }
    val moving = if (recorded && p.speedMps != null) p.speedMps > 0 else speed != null && speed >= PaceFilter.STOPPED_MPS
    TrackPoint(p.timeMs, p.lat, p.lon, speed?.takeIf { moving }, p.eleM, p.hr, p.raw)
}

/** Collects element text, which the reader may deliver in pieces, as around an entity. */
private abstract class TextHandler {
    protected val text = StringBuilder()
    protected val path = ArrayDeque<String>()

    fun startElement(name: String, ns: String, attrs: Map<String, String>) {
        text.clear()
        start(name, ns, attrs)
        path.addLast(name)
    }

    fun endElement(name: String, ns: String) {
        path.removeLast()
        end(name, ns, text.toString().trim())
        text.clear()
    }

    fun characters(s: String) {
        text.append(s)
    }

    protected val parent get() = path.lastOrNull()
    protected val grandparent get() = path.getOrNull(path.size - 2)
    abstract fun start(name: String, ns: String, attrs: Map<String, String>)
    abstract fun end(name: String, ns: String, text: String)
}

/**
 * GPX 1.0/1.1, with heart rate, speed and course from Garmin's TrackPointExtension. The standard fields are the
 * raw readings; Get After It's own files add gai: fields: the elevation and speed it derived, which it reads in
 * their place, and the raw readings GPX has no field for.
 */
private class GpxHandler(private val onTrack: (Track) -> Unit) : TextHandler() {
    private var name = ""
    private var activity = ""
    private var notes = ""
    private var rpe: Int? = null
    private val segments = mutableListOf<List<TrackPoint>>()
    private val points = mutableListOf<RawPoint>()
    private var lat: Double? = null
    private var lon: Double? = null
    private var time: Long? = null
    private var ele: Double? = null
    private var hr: Int? = null
    private var speed: Double? = null
    private var course: Double? = null
    private var derivedEle: Double? = null
    private var derivedSpeed: Double? = null
    private var accuracy: Double? = null
    private var verticalAccuracy: Double? = null
    private var baro: Double? = null
    private var reason: String? = null
    private val unused = mutableListOf<UnusedReading>()
    private val laps = mutableListOf<Long>()
    private var wptTime: Long? = null
    private var wptName = ""
    private var wptDesc = ""
    private val bookmarks = mutableListOf<Bookmark>()
    private val tracks = mutableListOf<Track>()
    private var recorded = false
    private var timerSetup: WorkoutTimer? = null
    private var timer: TimerRecord? = null
    private var distanceM: Double? = null

    override fun start(name: String, ns: String, attrs: Map<String, String>) {
        when {
            name == "gpx" -> recorded = attrs["creator"] == RunRecorder.CREATOR
            name == "wpt" -> {
                wptTime = null
                wptName = ""
                wptDesc = ""
            }
            name == "trk" -> {
                this.name = ""
                activity = ""
                notes = ""
                rpe = null
                timerSetup = null
                timer = null
                distanceM = null
                segments.clear()
                unused.clear()
            }
            name == "timer" && ns == GAI_NS && parent == "extensions" && grandparent == "trk" -> {
                fun number(key: String) = attrs[key]?.let { it.toIntOrNull() ?: throw IllegalArgumentException("GPX timer with a bad $key: $it") }
                fun needed(key: String) = number(key) ?: throw IllegalArgumentException("GPX timer without its $key")
                val mode = TimerMode.entries.find { it.name == attrs["mode"] } ?: throw IllegalArgumentException("GPX timer with a bad mode: ${attrs["mode"]}")
                timerSetup = WorkoutTimer(mode, needed("rounds"), needed("work"), needed("rest"), number("cap"))
            }
            name == "trkseg" -> points.clear()
            name == "trkpt" && (parent == "trkseg" || (ns == GAI_NS && parent == "unused")) -> {
                // A workout recorded on the watch alone has no position; one of lat and lon alone is a bad file.
                lat = attrs["lat"]?.let { finiteDouble(it) ?: throw IllegalArgumentException("GPX point with a bad lat: $it") }
                lon = attrs["lon"]?.let { finiteDouble(it) ?: throw IllegalArgumentException("GPX point with a bad lon: $it") }
                if ((lat == null) != (lon == null)) throw IllegalArgumentException("GPX point with only one of lat and lon")
                reason = attrs["reason"]
                time = null
                ele = null
                hr = null
                speed = null
                course = null
                derivedEle = null
                derivedSpeed = null
                accuracy = null
                verticalAccuracy = null
                baro = null
            }
        }
    }

    private fun number(name: String, text: String) =
        finiteDouble(text) ?: throw IllegalArgumentException("GPX point with a bad $name: $text")

    override fun end(name: String, ns: String, text: String) {
        val isGai = ns == GAI_NS
        val inTrkExt = isGai && parent == "extensions" && grandparent == "trk"
        val inTrkPtExt = isGai && parent == "extensions" && grandparent == "trkpt"
        when {
            name == "name" && parent == "trk" -> this.name = text
            name == "name" && parent == "wpt" -> wptName = text
            name == "time" && parent == "wpt" -> wptTime = parseTime(text)
            name == "desc" && parent == "wpt" -> wptDesc = text
            name == "wpt" && wptName.startsWith("Lap ") -> laps += wptTime ?: throw IllegalArgumentException("GPX lap without a time")
            name == "wpt" && wptName == BOOKMARK ->
                bookmarks += Bookmark(wptTime ?: throw IllegalArgumentException("GPX bookmark without a time"), wptDesc)
            name == "type" && parent == "trk" -> activity = text
            name == "desc" && parent == "trk" -> notes = text
            name == "rpe" && inTrkExt -> rpe = text.toIntOrNull()?.takeIf { it in 1..10 } ?: throw IllegalArgumentException("GPX effort rating not 1-10: $text")
            name == "distance" && inTrkExt -> distanceM = finiteDouble(text)?.takeIf { it > 0 } ?: throw IllegalArgumentException("GPX distance not a positive number: $text")
            name == "timer" && inTrkExt -> timer = TimerRecord(timerSetup!!, text.split(" ").filter { it.isNotEmpty() }.map {
                it.toLongOrNull() ?: throw IllegalArgumentException("GPX timer with a bad round: $it")
            })
            name == "time" && parent == "trkpt" -> time = parseTime(text)
            name == "ele" && parent == "trkpt" -> ele = finiteDouble(text)
            name == "hr" && "trkpt" in path -> hr = finiteDouble(text)?.toInt()?.takeIf { it > 0 }
            // GPX 1.0 has speed and course in the point itself.
            name == "speed" && parent != "extensions" && "trkpt" in path -> speed = finiteDouble(text)
            name == "course" && parent != "extensions" && "trkpt" in path -> course = finiteDouble(text)
            name == "ele" && inTrkPtExt -> derivedEle = number(name, text)
            name == "speed" && inTrkPtExt -> derivedSpeed = number(name, text)
            name == "accuracy" && inTrkPtExt -> accuracy = number(name, text)
            name == "vaccuracy" && inTrkPtExt -> verticalAccuracy = number(name, text)
            name == "baro" && inTrkPtExt -> baro = number(name, text)
            name == "trkpt" && isGai && parent == "unused" -> unused += UnusedReading(
                TrackPoint(time ?: throw IllegalArgumentException("GPX unused reading without a time"), lat, lon, null, null, hr,
                    RawFix(speed, accuracy, course, ele, verticalAccuracy, baro)),
                reason ?: throw IllegalArgumentException("GPX unused reading without a reason"),
            )
            name == "trkpt" && parent == "trkseg" -> {
                val t = time ?: throw IllegalArgumentException("GPX track point without a time")
                val raw = RawFix(speed, accuracy, course, ele, verticalAccuracy, baro)
                points += RawPoint(t, lat, lon, derivedSpeed ?: speed, derivedEle ?: ele, hr,
                    raw.takeUnless { it == RawFix(null, null, null, null, null, null) })
            }
            name == "trkseg" -> if (points.isNotEmpty()) segments += withMovement(points.toList(), recorded)
            name == "trk" -> if (segments.isNotEmpty()) tracks += Track(this.name, activity, segments.toList(), emptyList(), emptyList(), notes, rpe, timer, distanceM, unused.toList())
            name == "gpx" -> emitTracks()
        }
    }

    private fun emitTracks() {
        if (tracks.size == 1) {
            onTrack(tracks[0].copy(laps = laps.sorted(), bookmarks = bookmarks.sortedBy { it.timeMs }))
            return
        }
        for (track in tracks) {
            val startMs = track.segments.first().first().timeMs
            val endMs = track.segments.last().last().timeMs
            onTrack(track.copy(
                laps = laps.filter { it in startMs..endMs }.sorted(),
                bookmarks = bookmarks.filter { it.timeMs in startMs..endMs }.sortedBy { it.timeMs },
            ))
        }
    }
}

/**
 * KML 2.2 (gx:Track) and 2.3 (Track), as OpenTracks writes them: one Placemark
 * per activity, one Track per segment, sensor values in SimpleArrayData.
 */
private class KmlHandler(private val onTrack: (Track) -> Unit) : TextHandler() {
    private var name = ""
    private var activity = ""
    private var dataName: String? = null
    private val segments = mutableListOf<List<TrackPoint>>()
    private val whens = mutableListOf<String>()
    private val coords = mutableListOf<String>()
    private val arrays = mutableMapOf<String, MutableList<String>>()
    private var array: String? = null

    override fun start(name: String, ns: String, attrs: Map<String, String>) {
        when (name) {
            "Placemark" -> {
                this.name = ""
                activity = ""
                segments.clear()
            }
            "Data" -> dataName = attrs["name"]
            "Track" -> {
                whens.clear()
                coords.clear()
                arrays.clear()
            }
            "SimpleArrayData" -> array = attrs["name"]?.also { arrays[it] = mutableListOf() }
        }
    }

    override fun end(name: String, ns: String, text: String) {
        when {
            name == "name" && parent == "Placemark" -> this.name = text
            name == "value" && parent == "Data" && dataName == "activityType" -> activity = text
            name == "when" -> whens += text
            name == "coord" -> coords += text
            name == "value" && parent == "SimpleArrayData" -> array?.let { arrays.getValue(it) += text }
            name == "SimpleArrayData" -> array = null
            name == "Track" -> track()
            name == "Placemark" -> if (segments.isNotEmpty()) onTrack(Track(this.name, activity, segments.toList()))
        }
    }

    private fun track() {
        require(whens.size == coords.size) { "KML track has ${whens.size} times but ${coords.size} positions" }
        fun value(name: String, i: Int) = arrays[name]?.getOrNull(i)?.let(::finiteDouble)
        val points = mutableListOf<RawPoint>()
        for (i in whens.indices) {
            // Sensor-only points (no fix yet) have an empty position.
            val c = coords[i].split(' ').filter { it.isNotEmpty() }
            if (c.size < 2) continue
            val lat = finiteDouble(c[1]) ?: throw IllegalArgumentException("KML point with a bad lat: ${c[1]}")
            val lon = finiteDouble(c[0]) ?: throw IllegalArgumentException("KML point with a bad lon: ${c[0]}")
            val speed = value("speed", i)
            val ele = c.getOrNull(2)?.let(::finiteDouble)
            val hr = (value("heartrate", i) ?: value("heart_rate", i))?.toInt()?.takeIf { it > 0 }
            val raw = RawFix(speed, null, null, ele, null, null).takeUnless { it == RawFix(null, null, null, null, null, null) }
            points += RawPoint(parseTime(whens[i]), lat, lon, speed, ele, hr, raw)
        }
        if (points.isNotEmpty()) segments += withMovement(points)
    }
}
