package org.luckyobserver.getafterit.pebble

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import org.luckyobserver.getafterit.course.LatLon
import org.luckyobserver.getafterit.peripheral.Fix
import org.luckyobserver.getafterit.peripheral.MapView
import org.luckyobserver.getafterit.peripheral.PeripheralHost
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeSource

/**
 * The watch's map while the watchapp is open: the [host]'s map, sent as 16-colour images in [CHUNK]-byte pieces.
 * Between images only the marker moves. Each of the [host]'s fixes also sends the watch its place on the route.
 */
class WatchMap(
    private val host: PeripheralHost,
    private val scope: CoroutineScope,
    private val send: suspend (Message) -> Boolean,
) {

    private class View(val map: MapView, val zoom: Int, val scrollX: Int, val scrollY: Int)

    // Every field below is touched only on this single-threaded dispatcher.
    @OptIn(ExperimentalCoroutinesApi::class)
    private val serial = Dispatchers.Default.limitedParallelism(1)

    private var zoom = 16
    // How far the user dragged the watch map from their position, in screen
    // pixels; while scrolled the map holds still and keeps [scrollHeading].
    private var scrollX = 0
    private var scrollY = 0
    private var scrollHeading: Double? = null
    // As the watch last said: its map's orientation, and whether its activity has a map screen.
    private var forwardsUp = false
    private var wantsMap = false
    private var view: View? = null
    private var composing = false
    private var dirty = false
    private var retryAt: TimeSource.Monotonic.ValueTimeMark? = null  // before which a failed image isn't retried

    private val heading get() = host.fix.value?.headingDeg
    private val lastFix get() = host.fix.value?.at

    /** The watchapp opened: its first state message draws a fresh map. */
    fun opened() {
        scope.launch(serial) {
            view = null
            wantsMap = false
            dirty = false
        }
    }

    /**
     * The watch's view: zoom, scroll, orientation and whether it shows a map. Redraws only when they change (the
     * watch repeats them), from where the phone last was when the GPS has no fix yet (seconds when it's cold).
     */
    fun setView(z: Int, x: Int, y: Int, up: Boolean, map: Boolean) {
        scope.launch(serial) {
            if (z == zoom && x == scrollX && y == scrollY && up == forwardsUp && map == wantsMap) return@launch
            forwardsUp = up
            wantsMap = map
            val scrolled = x != 0 || y != 0
            scrollHeading = if (!scrolled) null else scrollHeading ?: view?.map?.headingDeg ?: mapHeading()
            zoom = z
            scrollX = x
            scrollY = y
            if (!wantsMap) {
                dirty = false
                return@launch
            }
            if (composing) {
                dirty = true
                return@launch
            }
            val at = lastFix ?: host.lastPlace() ?: return@launch
            compose(at)
        }
    }

    /** A fix from the [host], while the watchapp is open. */
    fun onFix(f: Fix) = scope.launch(serial) {
        val fix = f.at
        val msg = mutableMapOf<UInt, Value>(Keys.FIX to Value.UInt8(1))
        f.elevationM?.let { msg[Keys.ELEV] = Value.Int32(it.roundToInt()) }
        val laps = host.settings.value.routeLaps
        val p = f.route
        msg[Keys.REMAIN] = Value.Int32(p?.remainingM?.roundToInt() ?: -1)
        p?.let {
            msg[Keys.ROUTE_LAPS] = Value.UInt16(laps ?: 0)
            msg[Keys.LAP_REMAIN] = Value.Int32(it.lapRemainingM.roundToInt())
            it.climbRemainingM?.let { m -> msg[Keys.CLIMB_TO_GO] = Value.UInt32(m.roundToLong()) }
        }
        msg[Keys.OFF_COURSE] = Value.UInt8(if (p?.offCourse == true) 1 else 0)
        view?.let { msg.putAll(marker(it, fix)) }
        send(msg)
        if (!wantsMap) {
            view = null  // so switching back to Trail draws a fresh map
            return@launch
        }
        if (!composing && retryAt?.hasPassedNow() != false && needsNewImage(fix)) compose(fix)
    }

    private fun mapHeading(): Double = scrollHeading ?: if (forwardsUp) heading ?: 0.0 else 0.0

    private fun needsNewImage(fix: LatLon): Boolean {
        val v = view ?: return true
        if (v.zoom != zoom || v.map.stale()) return true
        if (v.scrollX != scrollX || v.scrollY != scrollY) return true
        // Scrolled away: the map stays put while the runner moves.
        if (scrollX != 0 || scrollY != 0) return false
        if (forwardsUp && angleDiff(mapHeading(), v.map.headingDeg) > HEADING_STEP) return true
        val s = v.map.place(fix)
        return abs(s.u - W / 2.0) > RECENTER_PX || abs(s.v - H / 2.0) > RECENTER_PX
    }

    private fun marker(v: View, fix: LatLon): Map<UInt, Value> {
        val s = v.map.place(fix)
        val dir = heading?.let { ((it - v.map.headingDeg + 360) % 360).roundToInt() } ?: -1
        return mapOf(
            Keys.MARKER_X to Value.Int32(s.u.roundToInt()),
            Keys.MARKER_Y to Value.Int32(s.v.roundToInt()),
            Keys.MARKER_DIR to Value.Int32(dir),
        )
    }

    private suspend fun compose(fix: LatLon) {
        composing = true
        try {
            var target: LatLon? = fix
            while (target != null && wantsMap) {
                dirty = false
                val z = zoom
                val x = scrollX
                val y = scrollY
                val map = host.mapView(target, z, mapHeading(), x, y, W, H)
                if (!wantsMap) return
                if (map == null) {
                    // Usually no signal; don't hit the network again on every fix.
                    retryAt = TimeSource.Monotonic.markNow() + RETRY_MS.milliseconds
                    send(mapOf(Keys.ERROR to Value.Text("No map tiles (offline?)")))
                    return
                }
                val (palette, img) = toPalette16(map.rgb, W, H)
                val v = View(map, z, x, y)
                var off = 0
                while (off < img.size) {
                    val end = minOf(off + CHUNK, img.size)
                    val msg = mutableMapOf<UInt, Value>(
                        Keys.IMG_OFFSET to Value.Int32(off),
                        Keys.IMG_DATA to Value.Bytes(img.copyOfRange(off, end)),
                    )
                    if (off == 0) msg[Keys.IMG_PALETTE] = Value.Bytes(palette)
                    if (end == img.size) msg.putAll(marker(v, lastFix ?: target))
                    if (!send(msg)) {
                        // A lost chunk leaves a stale strip; send a fresh image next fix.
                        view = null
                        return
                    }
                    off = end
                }
                view = if (wantsMap) v else null
                target = if (dirty && wantsMap) lastFix ?: host.lastPlace() ?: target else null
            }
        } finally {
            composing = false
        }
    }

    companion object {
        const val W = 200
        const val H = 228
        // Larger chunks were slower and overflowed the watch's inbox (task 15), which now holds 4400 bytes.
        private const val CHUNK = 4000
        private const val HEADING_STEP = 20.0
        // Recentre before the marker can slide under the corner overlays.
        private const val RECENTER_PX = 40.0
        private const val RETRY_MS = 30_000L

        private fun angleDiff(a: Double, b: Double): Double {
            val d = abs(a - b) % 360
            return if (d > 180) 360 - d else d
        }
    }
}

private val BAYER = intArrayOf(0, 8, 2, 10, 12, 4, 14, 6, 3, 11, 1, 9, 15, 7, 13, 5)

/** 0xRRGGBB → the nearest Pebble GColor8 (0b11RRGGBB). */
private fun gColor8(rgb: Int): Int {
    var c = 0xC0
    for (ch in 0 until 3) {
        val value = (rgb shr (16 - ch * 8)) and 0xFF
        c = c or ((value / 85.0).roundToInt().coerceIn(0, 3) shl (4 - ch * 2))
    }
    return c
}

/**
 * 0xRRGGBB → the watch's 16-colour image: a palette of the 16 GColor8 colours most of the image is nearest, and
 * each pixel's index into it with 4x4 ordered dithering, two pixels a byte, the left one in the high bits.
 */
internal fun toPalette16(rgb: IntArray, w: Int, h: Int): Pair<ByteArray, ByteArray> {
    val counts = IntArray(256)
    for (c in rgb) counts[gColor8(c)]++
    val palette = (0 until 256).sortedByDescending { counts[it] }.take(16)
    val out = ByteArray(w * h / 2)
    for (y in 0 until h) {
        for (x in 0 until w) {
            val offset = (BAYER[(y and 3) * 4 + (x and 3)] / 16.0 - 0.5) * 85
            val c = rgb[y * w + x]
            val want = IntArray(3) { ((c shr (16 - it * 8)) and 0xFF) + offset.toInt() }
            val index = palette.indices.minBy { i ->
                (0 until 3).sumOf { ch -> ((palette[i] shr (4 - ch * 2)) and 3).let { q -> (q * 85 - want[ch]).let { d -> d * d } } }
            }
            val b = (y * w + x) / 2
            out[b] = (out[b].toInt() or (index shl if (x % 2 == 0) 4 else 0)).toByte()
        }
    }
    return palette.map { it.toByte() }.toByteArray() to out
}
