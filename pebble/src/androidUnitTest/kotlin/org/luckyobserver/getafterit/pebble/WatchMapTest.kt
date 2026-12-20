package org.luckyobserver.getafterit.pebble

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlin.test.AfterTest
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.Test
import org.luckyobserver.getafterit.course.LatLon
import org.luckyobserver.getafterit.map.worldPixel
import org.luckyobserver.getafterit.peripheral.Fix
import org.luckyobserver.getafterit.peripheral.MapView

class WatchMapTest {

    @Test fun aFewPureColoursAreKeptExactTwoPixelsAByte() {
        val rgb = intArrayOf(0xFFFFFF, 0x000000, 0xFF00FF, 0x0055AA, 0xFFFFFF, 0xFFFFFF)
        val (palette, pixels) = toPalette16(rgb, 6, 1)
        val shown = (0 until 6).map { x -> palette[(pixels[x / 2].toInt() shr if (x % 2 == 0) 4 else 0) and 0xF] }
        assertEquals(listOf(0xFF, 0xC0, 0xF3, 0xC6, 0xFF, 0xFF).map { it.toByte() }, shown)
        assertEquals(0xFF.toByte(), palette[0], "the commonest colour first")
    }

    // Past 16 colours, the rare ones go to the nearest of the common ones.
    @Test fun aRareColourTakesTheNearestOfThePalette() {
        val common = (0 until 16).map { (it / 4 * 0x55 shl 16) or (it % 4 * 0x55) }
        val rgb = (common.flatMap { c -> List(4) { c } } + 0x0055FF + 0x0055FF).toIntArray()
        val (palette, pixels) = toPalette16(rgb, rgb.size, 1)
        val last = rgb.size - 1
        assertEquals(0xC3.toByte(), palette[(pixels[last / 2].toInt() shr if (last % 2 == 0) 4 else 0) and 0xF])
    }

    /** The headings of the maps drawn. */
    private val drawn = mutableListOf<Double>()
    private val host = object : FakeHost() {
        override suspend fun mapView(at: LatLon, zoom: Int, headingDeg: Double, scrollX: Int, scrollY: Int, width: Int, height: Int): MapView {
            drawn += headingDeg
            return MapView(IntArray(width * height), width, height, headingDeg, worldPixel(at.lat, at.lon, zoom), zoom) { true }
        }
    }
    private val scope = CoroutineScope(SupervisorJob())
    private val map = WatchMap(host, scope) { true }

    @AfterTest fun tearDown() = scope.cancel()

    /** Runs north a few metres a fix, heading [headingDeg], and waits for the watch map to be done with it. */
    private var lat = 46.0
    private fun moveOn(headingDeg: Double) = runBlocking {
        lat += 0.00003
        val f = Fix(LatLon(lat, 7.0), null, headingDeg, null)
        host.fix.value = f
        map.onFix(f).join()
    }

    private fun open(forwardsUp: Boolean) {
        moveOn(0.0)
        map.setView(16, 0, 0, forwardsUp, true)
        // The view is set on the map's own dispatcher; the same fix again, queued behind it, waits for it.
        runBlocking { map.onFix(host.fix.value!!).join() }
    }

    @Test fun forwardsUpTurnsTheMapOnceTheHeadingHasChangedEnough() {
        open(forwardsUp = true)
        moveOn(10.0)
        moveOn(15.0)
        moveOn(90.0)
        moveOn(95.0)
        assertEquals(listOf(0.0, 90.0), drawn)
    }

    @Test fun northUpStaysNorthUpWhileTurning() {
        open(forwardsUp = false)
        moveOn(90.0)
        moveOn(180.0)
        assertEquals(listOf(0.0), drawn)
    }

    @Test fun viewChangeDuringComposeTriggersRedraw() = runBlocking {
        val zooms = mutableListOf<Int>()
        val firstStarted = CompletableDeferred<Unit>()
        val releaseFirst = CompletableDeferred<Unit>()
        val secondDone = CompletableDeferred<Unit>()
        val slowHost = object : FakeHost() {
            override suspend fun mapView(at: LatLon, zoom: Int, headingDeg: Double, scrollX: Int, scrollY: Int, width: Int, height: Int): MapView {
                zooms += zoom
                if (zooms.size == 1) {
                    firstStarted.complete(Unit)
                    releaseFirst.await()
                }
                return MapView(IntArray(width * height), width, height, headingDeg, worldPixel(at.lat, at.lon, zoom), zoom) { true }
            }
        }
        val slowScope = CoroutineScope(SupervisorJob())
        try {
            val wm = WatchMap(slowHost, slowScope) { msg ->
                if (Keys.MARKER_X in msg && zooms.size == 2) secondDone.complete(Unit)
                true
            }
            val f = Fix(LatLon(46.0, 7.0), null, 0.0, null)
            slowHost.fix.value = f
            wm.setView(16, 0, 0, false, true)
            firstStarted.await()
            wm.setView(17, 0, 0, false, true)
            releaseFirst.complete(Unit)
            secondDone.await()
            assertEquals(listOf(16, 17), zooms)
        } finally {
            slowScope.cancel()
        }
    }

    @Test fun failedChunkDoesNotPublishViewForSubsequentFixes() = runBlocking {
        val sent = mutableListOf<Message>()
        var failNextChunk = true
        val h = object : FakeHost() {
            override suspend fun mapView(at: LatLon, zoom: Int, headingDeg: Double, scrollX: Int, scrollY: Int, width: Int, height: Int): MapView =
                MapView(IntArray(width * height), width, height, headingDeg, worldPixel(at.lat, at.lon, zoom), zoom) { true }
        }
        val s = CoroutineScope(SupervisorJob())
        try {
            val wm = WatchMap(h, s) { msg ->
                sent += msg
                if (Keys.IMG_OFFSET in msg && (msg[Keys.IMG_OFFSET] as Value.Int32).value > 0 && failNextChunk) {
                    failNextChunk = false
                    false
                } else {
                    true
                }
            }
            val f1 = Fix(LatLon(46.0, 7.0), null, 0.0, null)
            h.fix.value = f1
            wm.setView(16, 0, 0, false, true)
            wm.onFix(f1).join()
            // The fix message sent right after the failed image transfer must not carry stale marker coordinates.
            val firstFixMsg = sent.first { Keys.FIX in it }
            assertFalse(Keys.MARKER_X in firstFixMsg)
        } finally {
            s.cancel()
        }
    }
}
