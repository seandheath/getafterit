package org.luckyobserver.getafterit.course

import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.roundToLong
import kotlin.math.sin

/**
 * When the sun sets at [at] on the solar day nearest [nowMs], by the sunrise equation (good to a minute or two);
 * null while it neither rises nor sets.
 */
fun sunsetMs(at: LatLon, nowMs: Long): Long? {
    fun rad(deg: Double) = deg * PI / 180
    val julian = nowMs / 86_400_000.0 + 2440587.5
    val noon = (julian - 2451545.0 + at.lon / 360).roundToLong() - at.lon / 360
    val anomaly = (357.5291 + 0.98560028 * noon) % 360
    val centre = 1.9148 * sin(rad(anomaly)) + 0.02 * sin(rad(2 * anomaly)) + 0.0003 * sin(rad(3 * anomaly))
    val longitude = (anomaly + centre + 180 + 102.9372) % 360
    val transit = 2451545.0 + noon + 0.0053 * sin(rad(anomaly)) - 0.0069 * sin(rad(2 * longitude))
    val declination = asin(sin(rad(longitude)) * sin(rad(23.4397)))
    // The sun's upper edge at the horizon, through the air's refraction.
    val cosHour = (sin(rad(-0.833)) - sin(rad(at.lat)) * sin(declination)) / (cos(rad(at.lat)) * cos(declination))
    if (cosHour !in -1.0..1.0) return null
    val sunset = transit + acos(cosHour) * 180 / PI / 360
    return ((sunset - 2440587.5) * 86_400_000).roundToLong()
}
