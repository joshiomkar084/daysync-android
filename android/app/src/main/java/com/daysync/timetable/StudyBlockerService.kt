package com.daysync.timetable

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import java.util.Calendar

class StudyBlockerService : Service() {

    private val handler = Handler(Looper.getMainLooper())
    private var lastPromptedPkg = ""
    private var tempAllowUntil = 0L
    private var testForceBlockUntil = 0L

    private val blockedSocialPackages = setOf(
        "com.instagram.android",
        "com.facebook.katana",
        "com.facebook.lite",
        "com.facebook.orca",
        "com.zhiliaoapp.musically",
        "com.ss.android.ugc.trill",
        "com.snapchat.android",
        "com.twitter.android",
        "com.reddit.frontpage",
        "com.whatsapp",
        "com.whatsapp.w4b",
        "org.telegram.messenger"
    )

    private val checkRunnable = object : Runnable {
        override fun run() {
            enforceStudyFocus()
            handler.postDelayed(this, 1000L)
        }
    }

    override fun onCreate() {
        super.onCreate()
        startForegroundNotification()
        handler.post(checkRunnable)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            "TEMP_ALLOW_5MIN" -> tempAllowUntil = System.currentTimeMillis() + 5 * 60 * 1000L
            "TEST_BLOCK_60SEC" -> {
                testForceBlockUntil = System.currentTimeMillis() + 60 * 1000L
                lastPromptedPkg = ""
            }
        }
        return START_STICKY
    }

    private fun startForegroundNotification() {
        val channelId = "daysync_focus_shield_v3"
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(
                channelId,
                "DaySync Study Focus Shield",
                NotificationManager.IMPORTANCE_LOW
            )
            nm.createNotificationChannel(ch)
        }
        val notif = NotificationCompat.Builder(this, channelId)
            .setSmallIcon(android.R.drawable.ic_lock_lock)
            .setContentTitle("DaySync Focus Shield Active")
            .setContentText("Monitoring your study timetable & blocking distractions")
            .setOngoing(true)
            .build()
        startForeground(2001, notif)
    }

    private fun toMins(hhmm: String): Int {
        val parts = hhmm.split(":")
        if (parts.size != 2) return -1
        val h = parts[0].toIntOrNull() ?: return -1
        val m = parts[1].toIntOrNull() ?: return -1
        return h * 60 + m
    }

    private fun currentStudySlotName(): String? {
        if (System.currentTimeMillis() < testForceBlockUntil) {
            return "Test Focus Shield (60-Sec Verification)"
        }
        val cal = Calendar.getInstance()
        val nowMins = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
        val slots = TimetableScheduler.getSavedSlots(this)

        for (slot in slots) {
            if (!slot.category.equals("Study", ignoreCase = true)) continue
            val s = toMins(slot.start)
            val e = toMins(slot.end)
            if (s < 0 || e < 0) continue
            val isActive = if (e > s) (nowMins in s until e) else (nowMins >= s || nowMins < e)
            if (isActive) {
                return "${slot.title} (${slot.start} - ${slot.end})"
            }
        }
        return null
    }

    private fun enforceStudyFocus() {
        val prefs = getSharedPreferences("daysync_prefs", Context.MODE_PRIVATE)
        val enabled = prefs.getBoolean("dnd_shield_enabled", true)
        val blockYoutubeAlways = prefs.getBoolean("block_youtube_strict", false)
        if (!enabled) return

        val studySlot = currentStudySlotName()
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        if (studySlot == null) {
            lastPromptedPkg = ""
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && nm.isNotificationPolicyAccessGranted) {
                if (nm.currentInterruptionFilter != NotificationManager.INTERRUPTION_FILTER_ALL) {
                    nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL)
                }
            }
            return
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && nm.isNotificationPolicyAccessGranted) {
            if (nm.currentInterruptionFilter == NotificationManager.INTERRUPTION_FILTER_ALL) {
                nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY)
            }
        }

        if (System.currentTimeMillis() < tempAllowUntil) return

        val fgPkg = getForegroundPackageName() ?: return
        if (fgPkg == packageName) {
            lastPromptedPkg = ""
            return
        }

        val isYoutubeCourseSlot = studySlot.lowercase().contains("youtube")
        val isYoutubeBlocked = fgPkg == "com.google.android.youtube" && (!isYoutubeCourseSlot || blockYoutubeAlways)
        val isBlocked = fgPkg in blockedSocialPackages || isYoutubeBlocked

        if (isBlocked && fgPkg != lastPromptedPkg) {
            lastPromptedPkg = fgPkg
            val blockIntent = Intent(this, BlockedAppActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                putExtra("blocked_pkg", fgPkg)
                putExtra("study_slot", studySlot)
            }
            try { startActivity(blockIntent) } catch (_: Exception) {}
        }
    }

    private fun getForegroundPackageName(): String? {
        return try {
            val usm = getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
            val end = System.currentTimeMillis()
            val begin = end - 10000L
            val events = usm.queryEvents(begin, end)
            val event = UsageEvents.Event()
            var recentPkg: String? = null
            while (events.hasNextEvent()) {
                events.getNextEvent(event)
                @Suppress("DEPRECATION")
                if (event.eventType == UsageEvents.Event.ACTIVITY_RESUMED ||
                    event.eventType == UsageEvents.Event.MOVE_TO_FOREGROUND
                ) {
                    recentPkg = event.packageName
                }
            }
            recentPkg
        } catch (_: Exception) {
            null
        }
    }

    override fun onDestroy() {
        handler.removeCallbacks(checkRunnable)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
