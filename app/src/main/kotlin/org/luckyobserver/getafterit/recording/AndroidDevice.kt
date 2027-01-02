package org.luckyobserver.getafterit.recording

import android.Manifest
import android.annotation.SuppressLint
import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.CancellationSignal
import android.os.Looper
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.core.content.ContextCompat
import androidx.core.content.PermissionChecker
import androidx.core.location.LocationManagerCompat
import org.luckyobserver.getafterit.course.LatLon
import org.luckyobserver.getafterit.hr.HeartRateStrap
import org.luckyobserver.getafterit.hr.StrapStore

private const val BUZZ_MS = 400L

/** The [Device] the [Tracker] records on: this phone's GPS, barometer, paired strap and map tiles. */
@SuppressLint("MissingPermission")  // the Tracker checks canLocate, canRecord and canUseBluetooth first
class AndroidDevice(private val context: Context) : Device {

    override fun elapsedMs() = SystemClock.elapsedRealtime()

    private val activityManager = context.getSystemService(ActivityManager::class.java)
    private val locationManager = context.getSystemService(LocationManager::class.java)

    private fun granted(permission: String) =
        PermissionChecker.checkSelfPermission(context, permission) == PermissionChecker.PERMISSION_GRANTED

    override val canLocate get() = granted(Manifest.permission.ACCESS_FINE_LOCATION)

    override val canRecord get() = canLocate &&
        granted(Manifest.permission.ACCESS_BACKGROUND_LOCATION) &&
        LocationManagerCompat.isLocationEnabled(locationManager) &&
        (Build.VERSION.SDK_INT < Build.VERSION_CODES.P || !activityManager.isBackgroundRestricted)

    override val canUseBluetooth get() = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || granted(Manifest.permission.BLUETOOTH_CONNECT)

    private var gpsListener: LocationListener? = null

    override fun startGps(onFix: (GpsFix) -> Unit) {
        stopGps()
        val listener = LocationListener { loc ->
            onFix(GpsFix(
                loc.time, loc.elapsedRealtimeNanos / 1_000_000, LatLon(loc.latitude, loc.longitude),
                loc.accuracy.takeIf { loc.hasAccuracy() }, loc.speed.takeIf { loc.hasSpeed() },
                loc.altitude.takeIf { loc.hasAltitude() }, loc.bearing.takeIf { loc.hasBearing() },
                loc.verticalAccuracyMeters.takeIf { loc.hasVerticalAccuracy() },
            ))
        }
        gpsListener = listener
        locationManager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 0f, listener, Looper.getMainLooper())
    }

    override fun stopGps() {
        gpsListener?.let { locationManager.removeUpdates(it) }
        gpsListener = null
    }

    override fun lastPlace(): LatLon? =
        locationManager.getLastKnownLocation(LocationManager.GPS_PROVIDER)?.let { LatLon(it.latitude, it.longitude) }

    override fun locate(onPlace: (LatLon?) -> Unit) {
        LocationManagerCompat.getCurrentLocation(
            locationManager, LocationManager.GPS_PROVIDER, null as CancellationSignal?, ContextCompat.getMainExecutor(context),
        ) { fix: Location? ->
            val loc = fix ?: locationManager.getLastKnownLocation(LocationManager.GPS_PROVIDER)
                ?: locationManager.getLastKnownLocation(LocationManager.PASSIVE_PROVIDER)
            onPlace(loc?.let { LatLon(it.latitude, it.longitude) })
        }
    }

    private val sensors = context.getSystemService(SensorManager::class.java)
    private val barometer = sensors.getDefaultSensor(Sensor.TYPE_PRESSURE)
    private var baroListener: SensorEventListener? = null

    override val hasBarometer = barometer != null

    override fun startBarometer(onAltitudeM: (Double) -> Unit) {
        val sensor = barometer ?: return
        stopBarometer()
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                onAltitudeM(SensorManager.getAltitude(SensorManager.PRESSURE_STANDARD_ATMOSPHERE, event.values[0]).toDouble())
            }
            override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) {}
        }
        baroListener = listener
        sensors.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_NORMAL)
    }

    override fun stopBarometer() {
        baroListener?.let { sensors.unregisterListener(it) }
        baroListener = null
    }

    @Volatile private var onBpm: (Int) -> Unit = {}
    private val strap = HeartRateStrap(context) { onBpm(it) }

    override fun startStrap(onBpm: (Int) -> Unit) {
        this.onBpm = onBpm
        StrapStore.address(context)?.let { strap.start(it) }
    }

    override fun stopStrap() = strap.stop()

    override fun startForeground() {
        context.startForegroundService(Intent(context, RecordingService::class.java))
    }

    override fun buzz() {
        context.getSystemService(Vibrator::class.java)?.vibrate(VibrationEffect.createOneShot(BUZZ_MS, VibrationEffect.DEFAULT_AMPLITUDE))
    }

    override fun stopForeground() {
        context.stopService(Intent(context, RecordingService::class.java))
    }
}
