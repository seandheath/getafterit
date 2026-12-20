package org.luckyobserver.getafterit.course

import nl.adaptivity.xmlutil.EventType
import nl.adaptivity.xmlutil.xmlStreaming
import org.luckyobserver.getafterit.metrics.CLIMB_STEP_M
import org.luckyobserver.getafterit.metrics.attributes
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

private const val OFF_COURSE_M = 50.0
// Matching is limited to a window around the last position on the course so an
// out-and-back course is not matched to the wrong leg.
private const val SEARCH_BACK_M = 50.0
private const val SEARCH_AHEAD_M = 1000.0
private const val CLOSED_M = 100.0
private const val TIE_M = 10.0

/**
 * Reads the track, or the route when there is no track. Planners such as
 * OsmAnd save both: the routed track and the few points the user placed;
 * joining them would draw straight lines between the placed points.
 * Throws on a file with fewer than 2 points.
 */
fun parseGpx(xml: String): Course {
    val track = mutableListOf<Pair<LatLon, Double?>>()
    val route = mutableListOf<Pair<LatLon, Double?>>()
    var into: MutableList<Pair<LatLon, Double?>>? = null  // the list of the point being read
    val path = ArrayDeque<String>()
    var readingEle = false
    val eleText = StringBuilder()
    val reader = xmlStreaming.newGenericReader(xml)
    while (reader.hasNext()) {
        when (reader.next()) {
            EventType.START_ELEMENT -> {
                val parent = path.lastOrNull()
                val name = reader.localName
                when {
                    name == "trkpt" || name == "rtept" -> {
                        into = if (name == "trkpt") track else route
                        val attrs = reader.attributes()
                        val lat = attrs["lat"]?.toDoubleOrNull()?.takeIf { it.isFinite() }
                        val lon = attrs["lon"]?.toDoubleOrNull()?.takeIf { it.isFinite() }
                        require(lat != null && lon != null) { "GPX point has invalid lat/lon: $name" }
                        into += LatLon(lat, lon) to null
                    }
                    name == "ele" && into != null && (parent == "trkpt" || parent == "rtept") -> {
                        readingEle = true
                        eleText.clear()
                    }
                }
                path.addLast(name)
            }
            EventType.TEXT, EventType.CDSECT, EventType.ENTITY_REF -> if (readingEle) eleText.append(reader.text)
            EventType.END_ELEMENT -> {
                val name = reader.localName
                path.removeLastOrNull()
                if (readingEle && name == "ele") {
                    readingEle = false
                    val raw = eleText.toString().trim()
                    val ele = raw.toDoubleOrNull()?.takeIf { it.isFinite() }
                        ?: throw IllegalArgumentException("GPX point has invalid ele: $raw")
                    into!![into.lastIndex] = into.last().first to ele
                } else if (name == "trkpt" || name == "rtept") {
                    into = null
                }
            }
            else -> {}
        }
    }
    val points = if (track.size >= 2) track else route
    require(points.size >= 2) { "GPX has fewer than 2 track or route points" }
    return Course(points.map { it.first }, points.map { it.second }.takeIf { null !in it }?.map { it!! })
}

/**
 * Where the runner is on a route followed for [Course.progress]'s laps: [remainingM] to the end of the
 * last lap (null when repeating without end), [lap] from 1, and [lapRemainingM] to the end of that lap.
 */
data class Progress(val remainingM: Double?, val lap: Int, val lapRemainingM: Double, val offCourse: Boolean, val climbRemainingM: Double? = null)

/** A route: its [points] and, when every point has one, their elevations [eleM]. */
class Course(val points: List<LatLon>, val eleM: List<Double>? = null) {
    private val cum = DoubleArray(points.size).also {
        for (i in 1 until points.size) it[i] = it[i - 1] + haversine(points[i - 1], points[i])
    }
    // The climb from the start to each point, counted in steps as a recorded track's is.
    private val climbCum = eleM?.let { ele ->
        var from = ele.first()
        DoubleArray(ele.size).also {
            for (i in 1 until ele.size) {
                it[i] = it[i - 1]
                if (ele[i] - from >= CLIMB_STEP_M) it[i] += ele[i] - from
                if (abs(ele[i] - from) >= CLIMB_STEP_M) from = ele[i]
            }
        }
    }
    /** One lap. */
    val totalM: Double = cum.last()
    /** Ends where it starts, so it can be followed for laps. */
    val closed = haversine(points.first(), points.last()) <= CLOSED_M
    // Along the route repeated lap after lap.
    private var along = 0.0

    init {
        require(totalM > 0) { "GPX route has no length" }
    }

    private class Hit(val off: Double, val along: Double)

    // Projects p onto segment i in a local flat frame centred on p.
    private fun project(i: Int, p: LatLon): Hit {
        val a = points[i]
        val b = points[i + 1]
        val ky = EARTH_RADIUS_M * PI / 180
        val kx = ky * cos(rad(p.lat))
        val ax = (a.lon - p.lon) * kx
        val ay = (a.lat - p.lat) * ky
        val dx = (b.lon - a.lon) * kx
        val dy = (b.lat - a.lat) * ky
        val len2 = dx * dx + dy * dy
        val t = if (len2 > 0) (-(ax * dx + ay * dy) / len2).coerceIn(0.0, 1.0) else 0.0
        val cx = ax + t * dx
        val cy = ay + t * dy
        return Hit(sqrt(cx * cx + cy * cy), cum[i] + t * (cum[i + 1] - cum[i]))
    }

    // Searches each lap's copy of the route that overlaps minAlong..maxAlong. Where legs overlap, as on an
    // out-and-back or at a lap's line, the nearest within TIE_M are equally likely, and the runner is on the
    // first of them (or the latest when backtracking): they get to the later ones by running.
    private fun nearest(p: LatLon, minAlong: Double, maxAlong: Double, preferLatest: Boolean = false): Hit? {
        if (maxAlong <= minAlong) return null
        val hits = mutableListOf<Hit>()
        for (lap in floor(max(0.0, minAlong) / totalM).toInt() until ceil(maxAlong / totalM).toInt()) {
            val start = lap * totalM
            for (i in 0 until points.size - 1) {
                if (start + cum[i + 1] < minAlong || start + cum[i] > maxAlong) continue
                val r = project(i, p)
                // A segment can reach past the window: at the line, the end of one lap is the start of the next.
                if (start + r.along in minAlong..maxAlong) hits += Hit(r.off, start + r.along)
            }
        }
        val off = hits.minOfOrNull { it.off } ?: return null
        val tied = hits.filter { it.off <= off + TIE_M }
        return if (preferLatest) tied.maxBy { it.along } else tied.minBy { it.along }
    }

    /** Starts again from the route's start, for a new run. */
    fun reset() {
        along = 0.0
    }

    /**
     * Advances along the route, followed for [laps] laps or, when null, repeated without end, to [p].
     * While off course, the position along it stays put.
     */
    fun progress(p: LatLon, laps: Int?): Progress {
        val end = laps?.let { it * totalM } ?: Double.MAX_VALUE
        val lapStart = min(floor(along / totalM).toInt(), (laps ?: Int.MAX_VALUE) - 1) * totalM
        val back = max(0.0, along - SEARCH_BACK_M)
        fun onCourse(hit: Hit?) = hit?.takeIf { it.off <= OFF_COURSE_M }
        // Nearby first; then on through this lap; then back along it, to where a detour rejoined, so the same
        // place on the next lap doesn't skip one; and only then into the next lap, kept even off course.
        val best = onCourse(nearest(p, back, min(end, along + SEARCH_AHEAD_M)))
            ?: onCourse(nearest(p, back, min(end, lapStart + totalM)))
            ?: onCourse(nearest(p, lapStart, along, preferLatest = true))
            ?: nearest(p, back, min(end, lapStart + 2 * totalM))
        val offCourse = best == null || best.off > OFF_COURSE_M
        if (!offCourse) along = best.along
        val lap = min(floor(along / totalM).toInt() + 1, laps ?: Int.MAX_VALUE)
        val climbRemaining = climbCum?.let { climb ->
            laps?.let {
                val inLap = along - (lap - 1) * totalM
                val i = (cum.indexOfLast { it <= inLap }).coerceIn(0, climb.lastIndex)
                climb.last() * (it - lap) + climb.last() - climb[i]
            }
        }
        return Progress(laps?.let { end - along }, lap, lap * totalM - along, offCourse, climbRemaining)
    }
}
