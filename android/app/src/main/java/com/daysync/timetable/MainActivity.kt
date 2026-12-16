package com.daysync.timetable

import android.Manifest
import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.AppOpsManager
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Process
import android.provider.Settings
import android.webkit.GeolocationPermissions
import android.webkit.JavascriptInterface
import android.webkit.PermissionRequest
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : AppCompatActivity(), SensorEventListener, LocationListener {

    private lateinit var webView: WebView
    private var sensorManager: SensorManager? = null
    private var stepSensor: Sensor? = null
    private var locationManager: LocationManager? = null
    private var todayHardwareSteps: Int = 0
    private var filePathCallback: ValueCallback<Array<Uri>>? = null

    private val fileChooserLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val callback = filePathCallback
        filePathCallback = null
        if (callback == null) return@registerForActivityResult
        val data = result.data
        val uris = WebChromeClient.FileChooserParams.parseResult(result.resultCode, data)
        callback.onReceiveValue(uris)
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        webView = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.databaseEnabled = true
            settings.setGeolocationEnabled(true)
            settings.mediaPlaybackRequiresUserGesture = false
            settings.allowFileAccess = true
            settings.cacheMode = WebSettings.LOAD_DEFAULT

            webViewClient = WebViewClient()
            webChromeClient = object : WebChromeClient() {
                override fun onGeolocationPermissionsShowPrompt(
                    origin: String?,
                    callback: GeolocationPermissions.Callback?
                ) {
                    callback?.invoke(origin, true, false)
                }

                override fun onPermissionRequest(request: PermissionRequest?) {
                    request?.grant(request.resources)
                }

                override fun onShowFileChooser(
                    webView: WebView?,
                    filePathCallback: ValueCallback<Array<Uri>>?,
                    fileChooserParams: FileChooserParams?
                ): Boolean {
                    this@MainActivity.filePathCallback?.onReceiveValue(null)
                    this@MainActivity.filePathCallback = filePathCallback
                    return try {
                        val intent = fileChooserParams?.createIntent() ?: Intent(Intent.ACTION_GET_CONTENT).apply {
                            type = "image/*"
                        }
                        fileChooserLauncher.launch(intent)
                        true
                    } catch (_: Exception) {
                        this@MainActivity.filePathCallback = null
                        false
                    }
                }
            }
            addJavascriptInterface(DaySyncNativeBridge(), "DaySyncNative")
        }

        setContentView(webView)
        webView.loadUrl("file:///android_asset/www/index.html")

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (webView.canGoBack()) webView.goBack() else finish()
            }
        })

        TimetableScheduler.scheduleSavedTimetable(this)
        setupHardwareStepSensor()
        setupNativeLocationUpdates()
        startFocusShieldService()
    }

    override fun onResume() {
        super.onResume()
        setupNativeLocationUpdates()
        setupHardwareStepSensor()
    }

    private fun requestRuntimePermissions() {
        val needed = mutableListOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION,
            Manifest.permission.READ_CALENDAR,
            Manifest.permission.WRITE_CALENDAR
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            needed.add(Manifest.permission.ACTIVITY_RECOGNITION)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            needed.add(Manifest.permission.POST_NOTIFICATIONS)
        }

        val missing = needed.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isNotEmpty()) {
            ActivityCompat.requestPermissions(this, missing.toTypedArray(), 101)
        } else {
            TimetableScheduler.syncToPhoneCalendar(this)
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 101) {
            TimetableScheduler.syncToPhoneCalendar(this, forceResync = true)
            setupHardwareStepSensor()
            setupNativeLocationUpdates()
        }
    }

    @SuppressLint("MissingPermission")
    private fun setupNativeLocationUpdates() {
        val hasFine = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val hasCoarse = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (!hasFine && !hasCoarse) return

        try {
            locationManager = getSystemService(Context.LOCATION_SERVICE) as LocationManager
            val providers = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
            for (p in providers) {
                if (locationManager?.isProviderEnabled(p) == true) {
                    locationManager?.requestLocationUpdates(p, 1000L, 1f, this)
                    locationManager?.getLastKnownLocation(p)?.let { onLocationChanged(it) }
                }
            }
        } catch (_: Exception) {}
    }

    override fun onLocationChanged(location: Location) {
        val lat = location.latitude
        val lon = location.longitude
        val acc = location.accuracy
        webView.post {
            webView.evaluateJavascript(
                "if(window.onNativeLocationUpdate){window.onNativeLocationUpdate($lat, $lon, $acc);}",
                null
            )
        }
    }

    private fun setupHardwareStepSensor() {
        sensorManager = getSystemService(Context.SENSOR_SERVICE) as SensorManager
        stepSensor = sensorManager?.getDefaultSensor(Sensor.TYPE_STEP_COUNTER)
        stepSensor?.let {
            sensorManager?.registerListener(this, it, SensorManager.SENSOR_DELAY_UI)
        }
    }

    private fun startFocusShieldService() {
        val intent = Intent(this, StudyBlockerService::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(intent)
        } else {
            startService(intent)
        }
    }

    override fun onSensorChanged(event: SensorEvent?) {
        if (event?.sensor?.type == Sensor.TYPE_STEP_COUNTER) {
            val totalSinceBoot = event.values[0]
            val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
            val prefs = getSharedPreferences("daysync_steps_prefs", Context.MODE_PRIVATE)
            val savedDate = prefs.getString("step_date", "")
            var baseline = prefs.getFloat("step_baseline", -1f)

            if (savedDate != today || baseline < 0f || totalSinceBoot < baseline) {
                baseline = totalSinceBoot
                prefs.edit()
                    .putString("step_date", today)
                    .putFloat("step_baseline", baseline)
                    .apply()
            }

            todayHardwareSteps = (totalSinceBoot - baseline).toInt().coerceAtLeast(0)
            webView.post {
                webView.evaluateJavascript(
                    "if(window.onNativeStepUpdate){window.onNativeStepUpdate($todayHardwareSteps);}",
                    null
                )
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

    override fun onDestroy() {
        sensorManager?.unregisterListener(this)
        try { locationManager?.removeUpdates(this) } catch (_: Exception) {}
        super.onDestroy()
    }

    inner class DaySyncNativeBridge {
        @JavascriptInterface
        fun isNativeApp(): Boolean = true

        @JavascriptInterface
        fun syncAllAlarms(slotsJson: String): Int {
            return TimetableScheduler.scheduleFromJson(this@MainActivity, slotsJson)
        }

        @JavascriptInterface
        fun syncToClockAppNow(slotsJson: String): Int {
            return TimetableScheduler.setSystemClockAppAlarms(this@MainActivity, slotsJson)
        }

        @JavascriptInterface
        fun syncCalendarNow(slotsJson: String): Int {
            return TimetableScheduler.syncToPhoneCalendar(this@MainActivity, slotsJson, forceResync = true)
        }

        @JavascriptInterface
        fun requestAllMobilePermissions() {
            runOnUiThread {
                requestRuntimePermissions()
                setupNativeLocationUpdates()
                setupHardwareStepSensor()
            }
        }

        @JavascriptInterface
        fun openExactAlarmSettings() {
            runOnUiThread {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    try {
                        startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
                            data = Uri.parse("package:$packageName")
                        })
                    } catch (_: Exception) {}
                }
            }
        }

        @JavascriptInterface
        fun openUsageAccessSettings() {
            runOnUiThread {
                startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
            }
        }

        @JavascriptInterface
        fun openOverlaySettings() {
            runOnUiThread {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
                }
            }
        }

        @JavascriptInterface
        fun openDndSettings() {
            runOnUiThread {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
                }
            }
        }

        @JavascriptInterface
        fun testBlocker60Sec() {
            val svc = Intent(this@MainActivity, StudyBlockerService::class.java).apply {
                action = "TEST_BLOCK_60SEC"
            }
            startService(svc)
        }

        @JavascriptInterface
        fun setStudyDndEnabled(enabled: Boolean) {
            getSharedPreferences("daysync_prefs", Context.MODE_PRIVATE)
                .edit()
                .putBoolean("dnd_shield_enabled", enabled)
                .apply()
        }

        @JavascriptInterface
        fun setBlockYoutubeStrict(strict: Boolean) {
            getSharedPreferences("daysync_prefs", Context.MODE_PRIVATE)
                .edit()
                .putBoolean("block_youtube_strict", strict)
                .apply()
        }

        @JavascriptInterface
        fun getTodayHardwareSteps(): Int = todayHardwareSteps

        @JavascriptInterface
        fun getPermissionStatusJson(): String {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val am = getSystemService(Context.ALARM_SERVICE) as AlarmManager
            val dnd = Build.VERSION.SDK_INT < Build.VERSION_CODES.M || nm.isNotificationPolicyAccessGranted
            val overlay = Build.VERSION.SDK_INT < Build.VERSION_CODES.M || Settings.canDrawOverlays(this@MainActivity)
            val usage = hasUsageStatsPermission()
            val gps = ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
            val cal = ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.WRITE_CALENDAR) == PackageManager.PERMISSION_GRANTED
            val notif = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
            val activity = Build.VERSION.SDK_INT < Build.VERSION_CODES.Q ||
                ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.ACTIVITY_RECOGNITION) == PackageManager.PERMISSION_GRANTED
            val exactAlarm = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms()

            return JSONObject().apply {
                put("dnd", dnd)
                put("overlay", overlay)
                put("usage", usage)
                put("gps", gps)
                put("calendar", cal)
                put("notif", notif)
                put("activity", activity)
                put("exactAlarm", exactAlarm)
            }.toString()
        }

        private fun hasUsageStatsPermission(): Boolean {
            val appOps = getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
            val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                appOps.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), packageName)
            } else {
                @Suppress("DEPRECATION")
                appOps.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), packageName)
            }
            return mode == AppOpsManager.MODE_ALLOWED
        }
    }
}
