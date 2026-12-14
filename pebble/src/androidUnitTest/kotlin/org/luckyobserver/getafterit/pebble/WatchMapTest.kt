package org.luckyobserver.getafterit.pebble

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlin.test.AfterTest
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.Test
import org.luckyobserver.getafterit.course.LatLon
import org.luckyobserver.getafterit.map.worldPixel
import org.luckyobserver.getafterit.peripheral.Fix
import org.luckyobserver.getafterit.peripheral.MapView

class WatchMapTest {

    @Test fun toGColor8KeepsPureColoursExact() {
        val rgb = intArrayOf(0xFFFFFF, 0x000000, 0xFF00FF, 0x0055AA)
        assertContentEquals(
            byteArrayOf(0xFF.toByte(), 0xC0.toByte(), 0xF3.toByte(), 0xC6.toByte()),
            toGColor8(rgb, 4, 1),
        )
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
}
