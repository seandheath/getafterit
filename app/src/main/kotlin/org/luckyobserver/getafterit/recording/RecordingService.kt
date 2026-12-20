package org.luckyobserver.getafterit.recording

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import org.luckyobserver.getafterit.App
import org.luckyobserver.getafterit.MainActivity
import org.luckyobserver.getafterit.R

/**
 * Keeps the process in the foreground while an activity records, so Android doesn't reap it with the phone
 * locked. Started and stopped by [Tracker]. If Android kills the process mid-run, START_STICKY brings the
 * process back, and with it [Tracker], which resumes the run from its file.
 *
 * It also keeps the CPU awake: a workout has the GPS off, and with the screen off the phone would sleep, stalling
 * its samples and the stats the watch listens for.
 */
class RecordingService : Service() {

    private val wakeLock by lazy {
        getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "getafterit:recording")
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        wakeLock.acquire()
    }

    override fun onDestroy() {
        wakeLock.release()
        super.onDestroy()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ServiceCompat.startForeground(this, NOTIF_ID, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
        if ((application as App).tracker.recording.value == null) {
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    private fun notification(): Notification {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, getString(R.string.notification_channel_recording_name), NotificationManager.IMPORTANCE_LOW)
                .apply {
                    description = getString(R.string.notification_channel_recording_description)
                    setShowBadge(false)
                },
        )
        val open = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_directions)
            .setContentTitle(getString(R.string.notification_recording_title))
            .setContentText(getString(R.string.notification_recording_text))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(open)
            .build()
    }

    private companion object {
        const val CHANNEL_ID = "org.luckyobserver.getafterit.recording"
        const val NOTIF_ID = 1001
    }
}
