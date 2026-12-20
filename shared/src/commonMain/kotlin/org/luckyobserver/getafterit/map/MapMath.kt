package org.luckyobserver.getafterit.map

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

const val TILE = 256

data class World(val x: Double, val y: Double)
data class Screen(val u: Double, val v: Double)
data class TileXY(val x: Int, val y: Int)

/** A polyline in world pixels drawn over the map. */
class Line(val points: List<World>, val rgb: Int, val width: Int)

private val MISSING_RGB = 0xC8C8C8

/** Web Mercator pixel coordinates at zoom [z]. */
fun worldPixel(lat: Double, lon: Double, z: Int): World {
    val size = TILE * 2.0.pow(z)
    val s = sin(lat * PI / 180)
    return World((lon + 180) / 360 * size, (0.5 - ln((1 + s) / (1 - s)) / (4 * PI)) * size)
}

/** Screen offset from the view centre → world offset, for a view rotated so [heading] points up. */
fun screenToWorld(du: Double, dv: Double, heading: Double): World {
    val h = heading * PI / 180
    return World(du * cos(h) - dv * sin(h), du * sin(h) + dv * cos(h))
}

fun worldToScreen(dx: Double, dy: Double, heading: Double): Screen {
    val h = heading * PI / 180
    return Screen(dx * cos(h) + dy * sin(h), -dx * sin(h) + dy * cos(h))
}

/** Tiles covering a [w] x [h] view centred on [center]. */
fun viewTiles(center: World, heading: Double, w: Int, h: Int): List<TileXY> {
    var minX = Double.MAX_VALUE; var minY = Double.MAX_VALUE
    var maxX = -Double.MAX_VALUE; var maxY = -Double.MAX_VALUE
    for ((cu, cv) in listOf(-w / 2.0 to -h / 2.0, w / 2.0 to -h / 2.0, -w / 2.0 to h / 2.0, w / 2.0 to h / 2.0)) {
        val p = screenToWorld(cu, cv, heading)
        minX = min(minX, center.x + p.x); maxX = max(maxX, center.x + p.x)
        minY = min(minY, center.y + p.y); maxY = max(maxY, center.y + p.y)
    }
    val tiles = mutableListOf<TileXY>()
    for (ty in floor(minY / TILE).toInt()..floor(maxY / TILE).toInt()) {
        for (tx in floor(minX / TILE).toInt()..floor(maxX / TILE).toInt()) tiles += TileXY(tx, ty)
    }
    return tiles
}

/**
 * Renders the view as 0xRRGGBB pixels. [tiles] holds decoded tiles as 256x256
 * ARGB arrays; missing tiles are grey.
 */
fun composeView(
    center: World, heading: Double, w: Int, h: Int,
    tiles: Map<TileXY, IntArray>, lines: List<Line>,
): IntArray {
    val rgb = IntArray(w * h)
    val rad = heading * PI / 180
    val cosH = cos(rad)
    val sinH = sin(rad)
    val halfW = w / 2.0
    val halfH = h / 2.0

    if (tiles.isEmpty()) {
        rgb.fill(MISSING_RGB)
    } else {
        val minTx = tiles.keys.minOf { it.x }
        val maxTx = tiles.keys.maxOf { it.x }
        val minTy = tiles.keys.minOf { it.y }
        val maxTy = tiles.keys.maxOf { it.y }
        val cols = maxTx - minTx + 1
        val rows = maxTy - minTy + 1
        val grid = arrayOfNulls<IntArray>(cols * rows)
        for ((k, px) in tiles) grid[(k.y - minTy) * cols + (k.x - minTx)] = px

        // Trig hoisted out of the loop and tiles in a flat grid, so no pixel allocates.
        for (v in 0 until h) {
            val dv = v - halfH
            val rowOff = v * w
            val baseX = center.x - dv * sinH
            val baseY = center.y + dv * cosH
            for (u in 0 until w) {
                val du = u - halfW
                val wx = floor(baseX + du * cosH).toInt()
                val wy = floor(baseY + du * sinH).toInt()
                val tx = wx.floorDiv(TILE)
                val ty = wy.floorDiv(TILE)
                val tile = if (tx in minTx..maxTx && ty in minTy..maxTy) grid[(ty - minTy) * cols + (tx - minTx)] else null
                rgb[rowOff + u] = if (tile != null) {
                    tile[wy.mod(TILE) * TILE + wx.mod(TILE)] and 0xFFFFFF
                } else {
                    MISSING_RGB
                }
            }
        }
    }

    for (line in lines) {
        val screen = line.points.map {
            val s = worldToScreen(it.x - center.x, it.y - center.y, heading)
            Screen(s.u + halfW, s.v + halfH)
        }
        for (i in 1 until screen.size) drawSegment(rgb, w, h, screen[i - 1], screen[i], line.rgb, line.width)
    }
    return rgb
}

private fun drawSegment(rgb: IntArray, w: Int, h: Int, a: Screen, b: Screen, color: Int, width: Int) {
    // Clip long segments to the viewport (+ width margin) with Liang-Barsky so off-screen spans never iterate.
    val pad = width.toDouble()
    val minU = -pad; val maxU = w + pad
    val minV = -pad; val maxV = h + pad
    val du = b.u - a.u
    val dv = b.v - a.v
    var t0 = 0.0
    var t1 = 1.0
    fun clip(p: Double, q: Double): Boolean {
        if (p == 0.0) return q >= 0.0
        val r = q / p
        if (p < 0.0) {
            if (r > t1) return false
            if (r > t0) t0 = r
        } else {
            if (r < t0) return false
            if (r < t1) t1 = r
        }
        return true
    }
    if (!clip(-du, a.u - minU) || !clip(du, maxU - a.u) || !clip(-dv, a.v - minV) || !clip(dv, maxV - a.v)) return
    val u0 = a.u + t0 * du
    val v0 = a.v + t0 * dv
    val u1 = a.u + t1 * du
    val v1 = a.v + t1 * dv
    val len = max(abs(u1 - u0), abs(v1 - v0))
    val steps = max(1, ceil(len * 2).toInt())
    val half = width / 2
    for (s in 0..steps) {
        val cu = (u0 + (u1 - u0) * s / steps).roundToInt()
        val cv = (v0 + (v1 - v0) * s / steps).roundToInt()
        for (y in cv - half until cv - half + width) {
            if (y < 0 || y >= h) continue
            for (x in cu - half until cu - half + width) {
                if (x < 0 || x >= w) continue
                rgb[y * w + x] = color
            }
        }
    }
}
