package com.daysync.timetable

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import androidx.core.app.NotificationCompat

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val slotId = intent.getIntExtra("slot_id", 1)
        val title = intent.getStringExtra("slot_title") ?: "Timetable Block"
        val timeRange = intent.getStringExtra("slot_time") ?: ""
        val category = intent.getStringExtra("slot_category") ?: "Schedule"

        val ringIntent = Intent(context, AlarmRingActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra("slot_id", slotId)
            putExtra("slot_title", title)
            putExtra("slot_time", timeRange)
            putExtra("slot_category", category)
        }

        val fullScreenPi = PendingIntent.getActivity(
            context, slotId, ringIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val channelId = "daysync_loud_alarms_v3"
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val alarmSound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            val channel = NotificationChannel(
                channelId,
                "DaySync Timetable Alarms",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Full-screen ringing schedule alarms"
                enableVibration(true)
                setSound(alarmSound, attrs)
            }
            nm.createNotificationChannel(channel)
        }

        val notification = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("DaySync Alarm • $title")
            .setContentText("$timeRange ($category)")
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setFullScreenIntent(fullScreenPi, true)
            .setAutoCancel(true)
            .setContentIntent(fullScreenPi)
            .build()

        nm.notify(1000 + slotId, notification)

        try { context.startActivity(ringIntent) } catch (_: Exception) {}

        val hour = intent.getIntExtra("hour", -1)
        val minute = intent.getIntExtra("minute", -1)
        if (hour in 0..23 && minute in 0..59 && slotId < 900) {
            TimetableScheduler.scheduleSingleAlarm(context, slotId, hour, minute, title, timeRange, category)
        }
    }
}
