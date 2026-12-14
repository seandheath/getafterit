package org.luckyobserver.getafterit.debug

import org.luckyobserver.getafterit.course.LatLon
import org.luckyobserver.getafterit.recording.Device
import org.luckyobserver.getafterit.recording.GpsFix
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ScriptedDeviceTest {
    /** A device whose GPS is a callback the test calls. */
    private class FakeDevice : Device {
        var gps: ((GpsFix) -> Unit)? = null
        override fun elapsedMs() = 1000L
        override val canLocate = true
        override val canRecord = true
        override val canUseBluetooth = true
        override fun startGps(onFix: (GpsFix) -> Unit) { gps = onFix }
        override fun stopGps() { gps = null }
        override fun lastPlace(): LatLon? = null
        override fun locate(onPlace: (LatLon?) -> Unit) = onPlace(null)
        override val hasBarometer = false
        override fun startBarometer(onAltitudeM: (Double) -> Unit) {}
        override fun stopBarometer() {}
        override fun startStrap(onBpm: (Int) -> Unit) {}
        override fun stopStrap() {}
        override fun startForeground() {}
        override fun stopForeground() {}
        override fun buzz() {}
    }

    private val real = FakeDevice()
    private val device = ScriptedDevice(real)
    private val fixes = mutableListOf<GpsFix>()
    private fun realFix(lat: Double) = GpsFix(0, 0, LatLon(lat, 0.0), 5f, 1f, null, null)

    @Test fun realFixesPassUntilOneIsInjectedThenOnlyInjectedOnes() {
        assertFalse(device.inject(LatLon(1.0, 0.0), 3f, null, null, 5f), "nothing to inject into with the GPS off")
        device.startGps { fixes += it }
        real.gps!!(realFix(2.0))
        assertEquals(listOf(2.0), fixes.map { it.at.lat }, "an injection that went nowhere changes nothing")
    }

    @Test fun injectedFixesCarryTheirSpeedAndTheDevicesClock() {
        device.startGps { fixes += it }
        real.gps!!(realFix(1.0))
        assertTrue(device.inject(LatLon(2.0, 0.0), 3f, 30.0, 90f, 4f))
        real.gps!!(realFix(3.0))
        assertEquals(listOf(1.0, 2.0), fixes.map { it.at.lat })
        val injected = fixes.last()
        assertEquals(3f, injected.speedMps)
        assertEquals(1000L, injected.elapsedMs)
        assertEquals(4f, injected.accuracyM)
    }
}
