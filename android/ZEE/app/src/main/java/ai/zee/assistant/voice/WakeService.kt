package ai.zee.assistant.voice

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import ai.zee.assistant.MainActivity

/**
 * Foreground notification for "Hey ZEE" listening mode.
 * HONEST LIMIT: wake-phrase detection runs while the ZEE screen is open
 * (Android restricts unrestricted background mic listening + battery).
 * This service only keeps the mode visible/controllable via notification.
 */
class WakeService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val channelId = "zee_wake"
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(
                NotificationChannel(channelId, "ZEE Listening Mode", NotificationManager.IMPORTANCE_LOW)
            )
        }
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification: Notification =
            (if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this, channelId)
             else Notification.Builder(this))
                .setContentTitle("ZEE listening mode ON")
                .setContentText("\"Hey ZEE\" bolain (ZEE screen open rakhein). Band karne ke liye Settings.")
                .setSmallIcon(android.R.drawable.ic_btn_speak_now)
                .setContentIntent(open)
                .setOngoing(true)
                .build()
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(7, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
            } else {
                startForeground(7, notification)
            }
        } catch (e: Exception) {
            stopSelf()
        }
        return START_STICKY
    }
}
