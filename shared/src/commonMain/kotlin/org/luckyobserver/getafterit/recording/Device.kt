package org.luckyobserver.getafterit.recording

import org.luckyobserver.getafterit.course.LatLon

/**
 * A GPS reading: [timeMs] on the wall clock and [elapsedMs] on [Device.elapsedMs]'s; each other field
 * is null when the GPS didn't give it.
 */
class GpsFix(
    val timeMs: Long,
    val elapsedMs: Long,
    val at: LatLon,
    val accuracyM: Float?,
    val speedMps: Float?,
    val altitudeM: Double?,
    val bearingDeg: Float?,
    val verticalAccuracyM: Float? = null,
)

/** What the [Tracker] needs from the phone it runs on. Callbacks may come on any thread. */
interface Device {
    /** A clock that doesn't jump when the wall clock is set, in ms; the one [GpsFix.elapsedMs] is on. */
    fun elapsedMs(): Long

    // Permissions the user can take back at any time; what needs a missing one isn't done.
    /** Whether the app may use location, for the GPS. */
    val canLocate: Boolean
    /**
     * Whether recording can run in the background: location all the time, Location turned on, and background usage
     * allowed. Recording needs it: a location foreground service, it may start with the app in the background
     * (from a peripheral, or resuming after the system stopped the app).
     */
    val canRecord: Boolean
    /** Whether the app may connect to Bluetooth devices, for the strap. */
    val canUseBluetooth: Boolean

    fun startGps(onFix: (GpsFix) -> Unit)
    fun stopGps()
    /** Where the phone last was; null when it has never had a fix. */
    fun lastPlace(): LatLon?
    /** A fresh fix, else the last place, or null when there's neither, for a workout's place. */
    fun locate(onPlace: (LatLon?) -> Unit)

    /** Whether there's a barometer, for climb finer than GPS altitude. */
    val hasBarometer: Boolean
    /** Barometric altitude in metres, a few times a second. */
    fun startBarometer(onAltitudeM: (Double) -> Unit)
    fun stopBarometer()

    /** Connects to the paired chest strap, if there is one, and passes on each heart rate. */
    fun startStrap(onBpm: (Int) -> Unit)
    fun stopStrap()

    /** A short vibration, as a workout timer moves to a new round or phase. */
    fun buzz()

    /** Keeps the app running in the foreground while recording. */
    fun startForeground()
    fun stopForeground()
}
