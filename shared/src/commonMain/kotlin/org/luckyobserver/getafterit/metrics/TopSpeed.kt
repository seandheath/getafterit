package org.luckyobserver.getafterit.metrics

import org.luckyobserver.getafterit.course.haversine

/**
 * The fastest of [points] whose speed the ground covered bears out, or null when none has a speed.
 * GPS speed comes from the Doppler shift and can glitch for several fixes in a row, so a reading counts
 * only when the path travelled in the [CHECK_MS] either side of it is at least [AGREE] of it. The path,
 * not the straight line, so a skier's turns don't count against them.
 */
fun topSpeed(points: List<TrackPoint>): TrackPoint? {
    var best: TrackPoint? = null
    points.forEachIndexed { i, p ->
        val speed = p.speedMps ?: return@forEachIndexed
        if (speed > (best?.speedMps ?: 0.0) && borneOut(points, i, speed)) best = p
    }
    return best
}

private fun borneOut(points: List<TrackPoint>, i: Int, speed: Double): Boolean {
    val t = points[i].timeMs
    var from = i
    while (from > 0 && t - points[from - 1].timeMs <= CHECK_MS) from--
    var to = i
    while (to < points.lastIndex && points[to + 1].timeMs - t <= CHECK_MS) to++
    val ms = points[to].timeMs - points[from].timeMs
    if (ms < MIN_CHECK_MS) return false
    val pathM = (from until to).sumOf { j ->
        val a = points[j].position
        val b = points[j + 1].position
        if (a == null || b == null) 0.0 else haversine(a, b)
    }
    return pathM / (ms / 1000.0) >= AGREE * speed
}

private const val CHECK_MS = 3_000L
private const val MIN_CHECK_MS = 2_000L
private const val AGREE = 0.75
