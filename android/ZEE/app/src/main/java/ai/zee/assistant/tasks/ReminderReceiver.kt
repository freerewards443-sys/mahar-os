package ai.zee.assistant.tasks

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import ai.zee.assistant.MainActivity
import ai.zee.assistant.data.ZeeTask

/** Reminder notifications via AlarmManager (inexact — no exact-alarm permission). */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val title = intent.getStringExtra("title") ?: "ZEE Reminder"
        val channelId = "zee_reminders"
        val nm = context.getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(
                NotificationChannel(channelId, "ZEE Reminders", NotificationManager.IMPORTANCE_HIGH)
            )
        }
        val open = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification: Notification =
            (if (Build.VERSION.SDK_INT >= 26) Notification.Builder(context, channelId)
             else Notification.Builder(context))
                .setContentTitle("ZEE Reminder")
                .setContentText(title)
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentIntent(open)
                .setAutoCancel(true)
                .build()
        try {
            nm.notify((System.currentTimeMillis() % 100000).toInt(), notification)
        } catch (e: Exception) { /* notification permission denied */ }
    }

    companion object {
        fun schedule(context: Context, task: ZeeTask) {
            if (task.dueAt <= System.currentTimeMillis()) return
            val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            val intent = Intent(context, ReminderReceiver::class.java)
                .putExtra("title", task.title)
            val pi = PendingIntent.getBroadcast(
                context, (task.id % Int.MAX_VALUE).toInt(), intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            try {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, task.dueAt, pi)
            } catch (e: Exception) { /* alarm unavailable */ }
        }

        fun cancel(context: Context, task: ZeeTask) {
            val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            val intent = Intent(context, ReminderReceiver::class.java)
            val pi = PendingIntent.getBroadcast(
                context, (task.id % Int.MAX_VALUE).toInt(), intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            try { am.cancel(pi) } catch (e: Exception) {}
        }
    }
}
