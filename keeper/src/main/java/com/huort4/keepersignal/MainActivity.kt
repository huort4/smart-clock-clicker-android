package com.huort4.keepersignal

import android.Manifest
import android.accessibilityservice.AccessibilityServiceInfo
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.WindowManager
import android.view.accessibility.AccessibilityManager
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.google.android.material.button.MaterialButton
import com.huort4.keepersignal.engine.KeeperEngine
import com.huort4.keepersignal.service.KeeperAccessibilityService
import com.huort4.keepersignal.service.ScreenCaptureService

class MainActivity : AppCompatActivity() {

    private lateinit var tvStatus: TextView
    private lateinit var tvSignal: TextView
    private lateinit var tvDetect: TextView
    private lateinit var tvLog: TextView
    private lateinit var btnPowerOn: MaterialButton
    private lateinit var btnPowerOff: MaterialButton
    private lateinit var btnStart: MaterialButton
    private lateinit var btnStop: MaterialButton
    private lateinit var btnAccessibility: MaterialButton
    private lateinit var btnOverlay: MaterialButton

    private val handler = Handler(Looper.getMainLooper())
    private val tick = object : Runnable {
        override fun run() {
            refresh()
            handler.postDelayed(this, 700L)
        }
    }

    private val captureLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            Diagnostics.captureError = null
            Diagnostics.log("App", "screen capture allowed")
            val intent = Intent(this, ScreenCaptureService::class.java).apply {
                action = ScreenCaptureService.ACTION_START
                putExtra(ScreenCaptureService.EXTRA_RESULT_CODE, result.resultCode)
                putExtra(ScreenCaptureService.EXTRA_RESULT_DATA, result.data)
            }
            try {
                ContextCompat.startForegroundService(this, intent)
                KeeperEngine.setActive(true)
                toast("ضبط صفحه فعال شد")
            } catch (e: Exception) {
                Diagnostics.captureError = "${e.javaClass.simpleName}: ${e.message}"
                Diagnostics.error("App", "capture service start failed", e)
                toast("سرویس ضبط صفحه شروع نشد")
            }
        } else {
            toast("ضبط صفحه لغو شد")
        }
        refresh()
    }

    private val notificationLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) { _ ->
        requestCapture()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContentView(R.layout.activity_main)

        tvStatus = findViewById(R.id.tvStatus)
        tvSignal = findViewById(R.id.tvSignal)
        tvDetect = findViewById(R.id.tvDetect)
        tvLog = findViewById(R.id.tvLog)
        btnPowerOn = findViewById(R.id.btnPowerOn)
        btnPowerOff = findViewById(R.id.btnPowerOff)
        btnStart = findViewById(R.id.btnStart)
        btnStop = findViewById(R.id.btnStop)
        btnAccessibility = findViewById(R.id.btnAccessibility)
        btnOverlay = findViewById(R.id.btnOverlay)

        btnPowerOn.setOnClickListener {
            if (!Settings.canDrawOverlays(this)) openOverlaySettings()
            if (!isAccessibilityEnabled()) openAccessibilitySettings()
            startCaptureFlow()
        }
        btnPowerOff.setOnClickListener {
            KeeperEngine.setActive(false)
            try {
                stopService(Intent(this, ScreenCaptureService::class.java))
            } catch (e: Exception) {
                Diagnostics.error("App", "stop service failed", e)
            }
            KeeperEngine.reset()
            toast("خاموش شد")
            refresh()
        }
        btnStart.setOnClickListener {
            if (!ScreenCaptureService.isRunning) {
                startCaptureFlow()
            } else {
                KeeperEngine.setActive(true)
                toast("شروع شد")
            }
        }
        btnStop.setOnClickListener {
            KeeperEngine.setActive(false)
            toast("متوقف شد")
            refresh()
        }
        btnAccessibility.setOnClickListener { openAccessibilitySettings() }
        btnOverlay.setOnClickListener { openOverlaySettings() }
        findViewById<MaterialButton>(R.id.btnSettings).setOnClickListener {
            try {
                startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
            } catch (e: Exception) {
                toast("تنظیمات باز نشد")
            }
        }
    }

    private fun startCaptureFlow() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            requestCapture()
        }
    }

    private fun requestCapture() {
        if (ScreenCaptureService.isRunning) {
            KeeperEngine.setActive(true)
            return
        }
        val manager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        try {
            captureLauncher.launch(manager.createScreenCaptureIntent())
        } catch (e: Exception) {
            Diagnostics.captureError = "${e.javaClass.simpleName}: ${e.message}"
            Diagnostics.error("App", "capture dialog failed", e)
            toast("ضبط صفحه باز نشد")
        }
    }

    private fun openAccessibilitySettings() {
        try {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            toast("Keeper Signal را در فهرست روشن کنید")
        } catch (e: Exception) {
            toast("صفحه دسترسی‌پذیری باز نشد")
        }
    }

    private fun openOverlaySettings() {
        try {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            toast("اجازه نمایش را روشن کنید")
        } catch (e: Exception) {
            toast("صفحه اجازه نمایش باز نشد")
        }
    }

    private fun isAccessibilityEnabled(): Boolean {
        return try {
            val am = getSystemService(Context.ACCESSIBILITY_SERVICE) as AccessibilityManager
            am.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
                .any { it.resolveInfo?.serviceInfo?.packageName == packageName }
        } catch (e: Exception) {
            false
        }
    }

    private fun refresh() {
        val accOn = Diagnostics.accessibilityConnected && KeeperAccessibilityService.instance != null
        val capOn = ScreenCaptureService.isRunning
        val overlayOn = Settings.canDrawOverlays(this)
        val running = KeeperEngine.running

        tvStatus.text = buildString {
            append(if (running) "وضعیت: روشن ✓" else "وضعیت: خاموش ✗")
            append("\nضبط صفحه: ").append(if (capOn) "فعال ✓" else "غیرفعال ✗")
            append("\nدسترسی‌پذیری: ").append(if (accOn) "وصل ✓" else "وصل نیست ✗")
            append("\nاجازه نمایش: ").append(if (overlayOn) "دارد ✓" else "ندارد ✗")
            append("\nKeeper: ").append(if (KeeperEngine.keeperVisible) "باز است ✓" else "شناسایی نشد")
            Diagnostics.captureError?.let { append("\nخطای ضبط: ").append(it) }
            Diagnostics.lastError?.let { append("\nآخرین خطا: ").append(it) }
        }

        tvSignal.text = KeeperEngine.signalText
        tvDetect.text = KeeperEngine.statusText +
            (if (KeeperEngine.detailText.isBlank()) "" else " | " + KeeperEngine.detailText) +
            "\nکندل بسته‌شده: ${KeeperEngine.closedCandleCount}"
        tvLog.text = Diagnostics.recentLog().ifEmpty { "هنوز رویدادی ثبت نشده" }

        btnStart.isEnabled = capOn && !running
        btnStop.isEnabled = running
        btnPowerOn.isEnabled = !running
        btnPowerOff.isEnabled = running || capOn
        btnAccessibility.text = if (accOn) "دسترسی‌پذیری: وصل ✓" else "دسترسی‌پذیری را روشن کنید"
        btnOverlay.text = if (overlayOn) "اجازه نمایش: دارد ✓" else "اجازه نمایش روی برنامه‌ها"
    }

    override fun onResume() {
        super.onResume()
        handler.removeCallbacks(tick)
        handler.post(tick)
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(tick)
    }

    private fun toast(text: String) {
        try {
            Toast.makeText(this, text, Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            // ignored
        }
    }
}
