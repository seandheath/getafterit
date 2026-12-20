package org.luckyobserver.getafterit.course

import kotlinx.serialization.Serializable
import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

@Serializable
data class LatLon(val lat: Double, val lon: Double)

const val EARTH_RADIUS_M = 6371000.0

fun rad(deg: Double) = deg * PI / 180

fun haversine(a: LatLon, b: LatLon): Double {
    val dLat = rad(b.lat - a.lat)
    val dLon = rad(b.lon - a.lon)
    val h = (sin(dLat / 2) * sin(dLat / 2) +
        cos(rad(a.lat)) * cos(rad(b.lat)) * sin(dLon / 2) * sin(dLon / 2)).coerceIn(0.0, 1.0)
    return 2 * EARTH_RADIUS_M * asin(sqrt(h))
}
