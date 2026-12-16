package com.daysync.timetable

import android.Manifest
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.AlarmClock
import android.provider.CalendarContract
import androidx.core.content.ContextCompat
import org.json.JSONArray
import java.util.Calendar
import java.util.TimeZone

data class ScheduleSlot(
    val id: Int,
    val start: String,
    val end: String,
    val title: String,
    val category: String
)

object TimetableScheduler {

    private const val PREFS_NAME = "daysync_prefs"
    private const val KEY_CUSTOM_SLOTS = "custom_slots_json"

    val DEFAULT_SLOTS = listOf(
        ScheduleSlot(1, "06:00", "06:30", "Fresh & Meditation", "Wellness"),
        ScheduleSlot(2, "06:30", "08:00", "Morning Walking", "Workout"),
        ScheduleSlot(3, "08:00", "09:00", "Bath & Breakfast", "Personal"),
        ScheduleSlot(4, "09:00", "13:00", "Linux Course & Tutedude", "Study"),
        ScheduleSlot(5, "13:00", "14:00", "Lunch & Break", "Personal"),
        ScheduleSlot(6, "14:00", "17:30", "YouTube Course & Project", "Study"),
        ScheduleSlot(7, "17:30", "18:00", "Coffee Break", "Personal"),
        ScheduleSlot(8, "18:00", "19:00", "Walk and Exercise", "Workout"),
        ScheduleSlot(9, "19:00", "19:30", "Fresh / Relax", "Personal"),
        ScheduleSlot(10, "19:30", "20:30", "Break / Fresh / Outside", "Personal"),
        ScheduleSlot(11, "20:30", "21:00", "Family Time", "Personal"),
        ScheduleSlot(12, "21:00", "21:30", "Dinner / Work", "Personal"),
        ScheduleSlot(13, "21:30", "22:15", "Aptitude Practice", "Study"),
        ScheduleSlot(14, "22:15", "23:00", "English Practice", "Study"),
        ScheduleSlot(15, "23:00", "23:45", "Wrap Up a Day / Time Pass", "Personal"),
        ScheduleSlot(16, "23:45", "06:00", "Sleep", "Sleep")
    )

    fun saveSlotsJson(context: Context, jsonStr: String) {
        if (jsonStr.isBlank()) return
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_CUSTOM_SLOTS, jsonStr)
            .apply()
    }

    fun getSavedSlots(context: Context): List<ScheduleSlot> {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_CUSTOM_SLOTS, null) ?: return DEFAULT_SLOTS
        return parseSlots(raw).ifEmpty { DEFAULT_SLOTS }
    }

    fun parseSlots(jsonStr: String): List<ScheduleSlot> {
        return try {
            val arr = JSONArray(jsonStr)
            val list = mutableListOf<ScheduleSlot>()
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val id = obj.optInt("id", i + 1)
                val start = obj.optString("start", "06:00")
                val end = obj.optString("end", "06:30")
                val title = obj.optString("title", "Block $id")
                val category = obj.optString("category", "Personal")
                if (start.contains(":") && end.contains(":")) {
                    list.add(ScheduleSlot(id, start, end, title, category))
                }
            }
            list
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun scheduleSavedTimetable(context: Context): Int {
        val slots = getSavedSlots(context)
        cancelOldAlarms(context)
        var count = 0
        for ((index, slot) in slots.withIndex()) {
            val parts = slot.start.split(":")
            if (parts.size == 2) {
                val h = parts[0].toIntOrNull() ?: continue
                val m = parts[1].toIntOrNull() ?: continue
                scheduleSingleAlarm(
                    context, index + 1, h, m, slot.title,
                    "${slot.start} - ${slot.end}", slot.category
                )
                count++
            }
        }
        return count
    }

    fun scheduleFromJson(context: Context, jsonStr: String): Int {
        saveSlotsJson(context, jsonStr)
        return scheduleSavedTimetable(context)
    }

    private fun cancelOldAlarms(context: Context) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        for (reqId in 1..60) {
            val pi = PendingIntent.getBroadcast(
                context,
                reqId,
                Intent(context, AlarmReceiver::class.java),
                PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
            )
            if (pi != null) {
                am.cancel(pi)
                pi.cancel()
            }
        }
    }

    fun setSystemClockAppAlarms(context: Context, slotsJson: String? = null): Int {
        if (!slotsJson.isNullOrBlank()) saveSlotsJson(context, slotsJson)
        val slots = getSavedSlots(context)
        val allDays = arrayListOf(
            Calendar.SUNDAY, Calendar.MONDAY, Calendar.TUESDAY,
            Calendar.WEDNESDAY, Calendar.THURSDAY, Calendar.FRIDAY, Calendar.SATURDAY
        )
        var pushed = 0
        for (slot in slots) {
            val parts = slot.start.split(":")
            if (parts.size != 2) continue
            val hour = parts[0].toIntOrNull() ?: continue
            val minute = parts[1].toIntOrNull() ?: continue
            val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
                putExtra(AlarmClock.EXTRA_HOUR, hour)
                putExtra(AlarmClock.EXTRA_MINUTES, minute)
                putExtra(AlarmClock.EXTRA_MESSAGE, "DaySync: ${slot.title}")
                putExtra(AlarmClock.EXTRA_DAYS, allDays)
                putExtra(AlarmClock.EXTRA_SKIP_UI, true)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            try {
                context.startActivity(intent)
                pushed++
                Thread.sleep(130L)
            } catch (_: Exception) {}
        }
        return pushed
    }

    fun scheduleSingleAlarm(
        context: Context,
        slotId: Int,
        hour: Int,
        minute: Int,
        title: String,
        timeRange: String,
        category: String
    ) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(context, AlarmReceiver::class.java).apply {
            putExtra("slot_id", slotId)
            putExtra("slot_title", title)
            putExtra("slot_time", timeRange)
            putExtra("slot_category", category)
            putExtra("hour", hour)
            putExtra("minute", minute)
        }
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            slotId,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (timeInMillis <= System.currentTimeMillis()) {
                add(Calendar.DAY_OF_YEAR, 1)
            }
        }

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !alarmManager.canScheduleExactAlarms()) {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, cal.timeInMillis, pendingIntent)
            } else {
                val showIntent = PendingIntent.getActivity(
                    context, slotId, Intent(context, MainActivity::class.java),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                val info = AlarmManager.AlarmClockInfo(cal.timeInMillis, showIntent)
                alarmManager.setAlarmClock(info, pendingIntent)
            }
        } catch (_: SecurityException) {
            alarmManager.set(AlarmManager.RTC_WAKEUP, cal.timeInMillis, pendingIntent)
        }
    }

    fun syncToPhoneCalendar(context: Context, slotsJson: String? = null, forceResync: Boolean = false): Int {
        if (!slotsJson.isNullOrBlank()) saveSlotsJson(context, slotsJson)
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_CALENDAR)
            != PackageManager.PERMISSION_GRANTED
        ) {
            return -1
        }

        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (!forceResync && prefs.getBoolean("calendar_synced_v3", false)) {
            return getSavedSlots(context).size
        }

        val calId = getWritableCalendarId(context) ?: return 0

        // Remove previous DaySync events to avoid duplicates on timetable update
        try {
            context.contentResolver.delete(
                CalendarContract.Events.CONTENT_URI,
                "${CalendarContract.Events.CALENDAR_ID} = ? AND ${CalendarContract.Events.TITLE} LIKE ?",
                arrayOf(calId.toString(), "DaySync:%")
            )
        } catch (_: Exception) {}

        val slots = getSavedSlots(context)
        val tz = TimeZone.getDefault().id
        var inserted = 0

        for (slot in slots) {
            val sParts = slot.start.split(":")
            val eParts = slot.end.split(":")
            if (sParts.size != 2 || eParts.size != 2) continue
            val sh = sParts[0].toIntOrNull() ?: continue
            val sm = sParts[1].toIntOrNull() ?: continue
            val eh = eParts[0].toIntOrNull() ?: continue
            val em = eParts[1].toIntOrNull() ?: continue

            val startCal = Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, sh)
                set(Calendar.MINUTE, sm)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            val endCal = Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, eh)
                set(Calendar.MINUTE, em)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
                if (timeInMillis <= startCal.timeInMillis) {
                    add(Calendar.DAY_OF_YEAR, 1)
                }
            }

            val values = ContentValues().apply {
                put(CalendarContract.Events.DTSTART, startCal.timeInMillis)
                put(CalendarContract.Events.DTEND, endCal.timeInMillis)
                put(CalendarContract.Events.TITLE, "DaySync: ${slot.title}")
                put(CalendarContract.Events.DESCRIPTION, "Category: ${slot.category} | Synced by DaySync")
                put(CalendarContract.Events.CALENDAR_ID, calId)
                put(CalendarContract.Events.EVENT_TIMEZONE, tz)
                put(CalendarContract.Events.RRULE, "FREQ=DAILY")
            }

            val uri = context.contentResolver.insert(CalendarContract.Events.CONTENT_URI, values)
            val eventId = uri?.lastPathSegment?.toLongOrNull()
            if (eventId != null) {
                val reminder = ContentValues().apply {
                    put(CalendarContract.Reminders.MINUTES, 0)
                    put(CalendarContract.Reminders.EVENT_ID, eventId)
                    put(CalendarContract.Reminders.METHOD, CalendarContract.Reminders.METHOD_ALERT)
                }
                context.contentResolver.insert(CalendarContract.Reminders.CONTENT_URI, reminder)
                inserted++
            }
        }

        if (inserted > 0) {
            prefs.edit().putBoolean("calendar_synced_v3", true).apply()
        }
        return inserted
    }

    private fun getWritableCalendarId(context: Context): Long? {
        val projection = arrayOf(
            CalendarContract.Calendars._ID,
            CalendarContract.Calendars.IS_PRIMARY,
            CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL,
            CalendarContract.Calendars.ACCOUNT_TYPE
        )
        context.contentResolver.query(
            CalendarContract.Calendars.CONTENT_URI,
            projection,
            "${CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL} >= ${CalendarContract.Calendars.CAL_ACCESS_CONTRIBUTOR}",
            null,
            null
        )?.use { cursor ->
            var fallbackId: Long? = null
            var googleId: Long? = null
            while (cursor.moveToNext()) {
                val id = cursor.getLong(0)
                val isPrimary = cursor.getInt(1)
                val accType = cursor.getString(3) ?: ""
                if (fallbackId == null) fallbackId = id
                if (accType == "com.google") googleId = id
                if (isPrimary == 1) return id
            }
            return googleId ?: fallbackId
        }
        return null
    }
}
