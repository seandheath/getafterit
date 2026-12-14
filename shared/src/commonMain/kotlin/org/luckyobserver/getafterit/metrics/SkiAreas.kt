package org.luckyobserver.getafterit.metrics

import org.luckyobserver.getafterit.course.LatLon
import org.luckyobserver.getafterit.course.haversine

/** An OpenSkiMap ski area: its [outlines] (none when it's only a point) and a point [at] in it. */
data class SkiArea(val id: String, val name: String, val outlines: List<List<LatLon>>, val at: LatLon)

/** Ski days grouped by place: an OpenSkiMap area, or days near each other. [key] is what a rename is kept under. */
data class AreaDays(val key: String, val name: String, val days: List<RunSummary>)

/** How far a day's middle can be from an area's point and still be its, and from another day's to be the same place. */
private const val NEAR_M = 10_000.0

/**
 * [days] (ski days, with where they were) by area: the area of [areas] whose outline holds the day's middle, or the
 * nearest within [NEAR_M]; days with none group with those near them as "Unnamed area". [names] are the user's
 * names by key, over OpenSkiMap's. Most days first.
 */
fun skiAreaDays(days: List<RunSummary>, areas: List<SkiArea>, names: Map<String, String>): List<AreaDays> {
    val byArea = linkedMapOf<SkiArea, MutableList<RunSummary>>()
    val unplaced = mutableListOf<MutableList<RunSummary>>()
    for (day in days.filter { it.centre != null }.sortedBy { it.startMs }) {
        val at = day.centre!!
        val area = areas.firstOrNull { a -> a.outlines.any { inside(at, it) } }
            ?: areas.minByOrNull { haversine(it.at, at) }?.takeIf { haversine(it.at, at) <= NEAR_M }
        if (area != null) {
            byArea.getOrPut(area) { mutableListOf() } += day
            continue
        }
        unplaced.firstOrNull { group -> group.any { haversine(it.centre!!, at) <= NEAR_M } }?.add(day) ?: unplaced.add(mutableListOf(day))
    }
    // Named after the first day, so a group keeps its key as days join it.
    var unnamed = 0
    val groups = byArea.map { (area, d) -> AreaDays("osm:${area.id}", names["osm:${area.id}"] ?: area.name, d) } +
        unplaced.map { d ->
            val key = "near:${d.first().file}"
            AreaDays(key, names[key] ?: ("Unnamed area" + if (unplaced.size > 1) " ${++unnamed}" else ""), d)
        }
    return groups.sortedByDescending { it.days.size }
}

/** Whether [p] is inside the ring [ring], by the crossings of a line due east of it. */
private fun inside(p: LatLon, ring: List<LatLon>): Boolean {
    var crossings = 0
    for (i in ring.indices) {
        val a = ring[i]
        val b = ring[(i + 1) % ring.size]
        if ((a.lat > p.lat) != (b.lat > p.lat) && p.lon < a.lon + (p.lat - a.lat) / (b.lat - a.lat) * (b.lon - a.lon)) crossings++
    }
    return crossings % 2 == 1
}
