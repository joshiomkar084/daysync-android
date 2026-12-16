package com.daysync.timetable

import android.app.KeyguardManager
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.Build
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.Gravity
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

class AlarmRingActivity : AppCompatActivity() {

    private var mediaPlayer: MediaPlayer? = null
    private var vibrator: Vibrator? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
            val km = getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
            km.requestDismissKeyguard(this, null)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON or
                    WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
            )
        }

        val slotId = intent.getIntExtra("slot_id", 1)
        val title = intent.getStringExtra("slot_title") ?: "Timetable Block"
        val timeRange = intent.getStringExtra("slot_time") ?: ""
        val category = intent.getStringExtra("slot_category") ?: "Schedule"

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.parseColor("#FFF5EE"))
            setPadding(56, 64, 56, 64)
        }

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(48, 64, 48, 64)
            background = GradientDrawable().apply {
                setColor(Color.WHITE)
                cornerRadius = 48f
                setStroke(4, Color.parseColor("#FFD8B8"))
            }
        }

        val badge = TextView(this).apply {
            text = "DAYSYNC ALARM • ${category.uppercase()}"
            setTextColor(Color.parseColor("#FF6A00"))
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding(28, 12, 28, 12)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#FFF0E5"))
                cornerRadius = 999f
            }
        }

        val titleView = TextView(this).apply {
            text = title
            setTextColor(Color.parseColor("#1F2937"))
            textSize = 28f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding(0, 32, 0, 12)
        }

        val timeView = TextView(this).apply {
            text = timeRange
            setTextColor(Color.parseColor("#6B7280"))
            textSize = 17f
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, 48)
        }

        val dismissBtn = Button(this).apply {
            text = "DISMISS & START BLOCK"
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
            textSize = 14f
            setPadding(48, 32, 48, 32)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#FF6A00"))
                cornerRadius = 28f
            }
            setOnClickListener {
                stopAlarmAudio()
                finish()
            }
        }

        val snoozeBtn = Button(this).apply {
            text = "SNOOZE 5 MINUTES"
            setTextColor(Color.parseColor("#C2410C"))
            typeface = Typeface.DEFAULT_BOLD
            textSize = 13f
            setPadding(40, 26, 40, 26)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#FFEDD5"))
                cornerRadius = 28f
            }
            setOnClickListener {
                stopAlarmAudio()
                val cal = java.util.Calendar.getInstance().apply {
                    add(java.util.Calendar.MINUTE, 5)
                }
                TimetableScheduler.scheduleSingleAlarm(
                    this@AlarmRingActivity,
                    900 + slotId,
                    cal.get(java.util.Calendar.HOUR_OF_DAY),
                    cal.get(java.util.Calendar.MINUTE),
                    "$title (Snoozed)",
                    timeRange,
                    category
                )
                finish()
            }
        }

        val spacer = TextView(this).apply { height = 24 }

        card.addView(badge)
        card.addView(titleView)
        card.addView(timeView)
        card.addView(dismissBtn)
        card.addView(spacer)
        card.addView(snoozeBtn)
        root.addView(card)
        setContentView(root)

        startAlarmAudio()
    }

    private fun startAlarmAudio() {
        try {
            val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            mediaPlayer = MediaPlayer().apply {
                setDataSource(this@AlarmRingActivity, uri)
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                isLooping = true
                prepare()
                start()
            }
        } catch (_: Exception) {}

        try {
            val pattern = longArrayOf(0, 600, 300, 600)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
                vibrator = vm.defaultVibrator
                vibrator?.vibrate(VibrationEffect.createWaveform(pattern, 0))
            } else {
                @Suppress("DEPRECATION")
                vibrator = getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    vibrator?.vibrate(VibrationEffect.createWaveform(pattern, 0))
                } else {
                    @Suppress("DEPRECATION")
                    vibrator?.vibrate(pattern, 0)
                }
            }
        } catch (_: Exception) {}
    }

    private fun stopAlarmAudio() {
        try {
            mediaPlayer?.stop()
            mediaPlayer?.release()
            mediaPlayer = null
        } catch (_: Exception) {}
        try { vibrator?.cancel() } catch (_: Exception) {}
    }

    override fun onDestroy() {
        stopAlarmAudio()
        super.onDestroy()
    }
}
