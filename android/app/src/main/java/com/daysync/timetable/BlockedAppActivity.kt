package com.daysync.timetable

import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

class BlockedAppActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val blockedPkg = intent.getStringExtra("blocked_pkg") ?: "Social Media"
        val studySlot = intent.getStringExtra("study_slot") ?: "Active Study Block"

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.parseColor("#FFF5EE"))
            setPadding(56, 64, 56, 64)
        }

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(48, 60, 48, 60)
            background = GradientDrawable().apply {
                setColor(Color.WHITE)
                cornerRadius = 48f
                setStroke(4, Color.parseColor("#FFD8B8"))
            }
        }

        val badge = TextView(this).apply {
            text = "STUDY FOCUS SHIELD ACTIVE"
            setTextColor(Color.parseColor("#FF6A00"))
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding(28, 12, 28, 12)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#FFF0E5"))
                cornerRadius = 999f
            }
        }

        val title = TextView(this).apply {
            text = "Stay Locked In"
            setTextColor(Color.parseColor("#1F2937"))
            textSize = 28f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding(0, 28, 0, 14)
        }

        val desc = TextView(this).apply {
            text = "Blocked App: $blockedPkg\n\nCurrent Study Slot:\n$studySlot\n\nSocial apps stay paused until your study block ends."
            setTextColor(Color.parseColor("#4B5563"))
            textSize = 15f
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, 44)
        }

        val backBtn = Button(this).apply {
            text = "RETURN TO DAYSYNC"
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
            textSize = 14f
            setPadding(48, 30, 48, 30)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#FF6A00"))
                cornerRadius = 28f
            }
            setOnClickListener {
                val home = Intent(this@BlockedAppActivity, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                }
                startActivity(home)
                finish()
            }
        }

        val tempBtn = Button(this).apply {
            text = "Emergency 5-Min Unlock"
            setBackgroundColor(Color.TRANSPARENT)
            setTextColor(Color.parseColor("#9A3412"))
            textSize = 12f
            setPadding(24, 30, 24, 10)
            setOnClickListener {
                val svc = Intent(this@BlockedAppActivity, StudyBlockerService::class.java).apply {
                    action = "TEMP_ALLOW_5MIN"
                }
                startService(svc)
                finish()
            }
        }

        card.addView(badge)
        card.addView(title)
        card.addView(desc)
        card.addView(backBtn)
        card.addView(tempBtn)
        root.addView(card)
        setContentView(root)
    }
}
