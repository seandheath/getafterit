package org.luckyobserver.getafterit.debug

import org.luckyobserver.getafterit.course.LatLon
import org.luckyobserver.getafterit.recording.Device
import org.luckyobserver.getafterit.recording.GpsFix
import kotlin.concurrent.Volatile
import kotlin.time.Clock

/**
 * The [real] device, except that GPS fixes can be [inject]ed, as an emulator's can't carry a speed; once one
 * is, the real GPS's are ignored.
 */
class ScriptedDevice(private val real: Device) : Device by real {
    @Volatile private var onFix: ((GpsFix) -> Unit)? = null
    @Volatile private var scripted = false

    override fun startGps(onFix: (GpsFix) -> Unit) {
        this.onFix = onFix
        real.startGps { if (!scripted) onFix(it) }
    }

    override fun stopGps() {
        onFix = null
        real.stopGps()
    }

    /** Hands the Tracker a fix as if from the GPS; false when the GPS isn't on. */
    fun inject(at: LatLon, speedMps: Float, altitudeM: Double?, bearingDeg: Float?, accuracyM: Float): Boolean {
        val onFix = onFix ?: return false
        scripted = true
        onFix(GpsFix(Clock.System.now().toEpochMilliseconds(), elapsedMs(), at, accuracyM, speedMps, altitudeM, bearingDeg))
        return true
    }
}
