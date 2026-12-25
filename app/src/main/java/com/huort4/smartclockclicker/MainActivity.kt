package com.huort4.smartclockclicker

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
import android.view.accessibility.AccessibilityManager
import android.widget.Button
import android.widget.EditText
import android.widget.RadioButton
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.google.android.material.switchmaterial.SwitchMaterial
import com.huort4.smartclockclicker.engine.ClickEngine
import com.huort4.smartclockclicker.service.ClockAccessibilityService
import com.huort4.smartclockclicker.service.ScreenCaptureService
import com.huort4.smartclockclicker.ui.OverlayController

class MainActivity : AppCompatActivity() {

    private lateinit var swEnabled: SwitchMaterial
    private lateinit var swAutoStart: SwitchMaterial
    private lateinit var swMarkers: SwitchMaterial
    private lateinit var etRegionX: EditText
    private lateinit var etRegionY: EditText
    private lateinit var etRegionW: EditText
    private lateinit var etRegionH: EditText
    private lateinit var etCenterX: EditText
    private lateinit var etCenterY: EditText
    private lateinit var etRadius: EditText
    private lateinit var rbWhite: RadioButton
    private lateinit var rbBlack: RadioButton
    private lateinit var etStopX: EditText
    private lateinit var etStopY: EditText
    private lateinit var etStartX: EditText
    private lateinit var etStartY: EditText
    private lateinit var etLeadMs: EditText
    private lateinit var tvStatus: TextView
    private lateinit var tvFeedback: TextView
    private lateinit var tvLog: TextView
    private lateinit var btnCapture: Button
    private lateinit var btnOverlayTest: Button
    private lateinit var btnOverlayPermission: Button
    private lateinit var btnAppSettings: Button
    private lateinit var btnPowerOff: Button
    private lateinit var btnPowerOn: Button

    private val statusHandler = Handler(Looper.getMainLooper())
    private val statusTick = object : Runnable {
        override fun run() {
            refreshStatus()
            statusHandler.postDelayed(this, 700L)
        }
    }

    private val captureLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            Diagnostics.captureError = null
            Diagnostics.log("App", "screen capture allowed by user")
            val intent = Intent(this, ScreenCaptureService::class.java).apply {
                action = ScreenCaptureService.ACTION_START
                putExtra(ScreenCaptureService.EXTRA_RESULT_CODE, result.resultCode)
                putExtra(ScreenCaptureService.EXTRA_RESULT_DATA, result.data)
            }
            try {
                ContextCompat.startForegroundService(this, intent)
                Toast.makeText(this, "ضبط صفحه فعال شد", Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                Diagnostics.captureError = "${e.javaClass.simpleName}: ${e.message}"
                Diagnostics.error("App", "start capture service failed", e)
                Toast.makeText(this, "سرویس ضبط صفحه شروع نشد", Toast.LENGTH_LONG).show()
            }
        } else {
            Diagnostics.log("App", "screen capture dialog cancelled")
            Toast.makeText(this, "ضبط صفحه لغو شد", Toast.LENGTH_SHORT).show()
        }
        refreshStatus()
    }

    private val notificationPermissionLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) { _ ->
        requestCapture()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        swEnabled = findViewById(R.id.swEnabled)
        swAutoStart = findViewById(R.id.swAutoStart)
        swMarkers = findViewById(R.id.swMarkers)
        etRegionX = findViewById(R.id.etRegionX)
        etRegionY = findViewById(R.id.etRegionY)
        etRegionW = findViewById(R.id.etRegionW)
        etRegionH = findViewById(R.id.etRegionH)
        etCenterX = findViewById(R.id.etCenterX)
        etCenterY = findViewById(R.id.etCenterY)
        etRadius = findViewById(R.id.etRadius)
        rbWhite = findViewById(R.id.rbWhite)
        rbBlack = findViewById(R.id.rbBlack)
        etStopX = findViewById(R.id.etStopX)
        etStopY = findViewById(R.id.etStopY)
        etStartX = findViewById(R.id.etStartX)
        etStartY = findViewById(R.id.etStartY)
        etLeadMs = findViewById(R.id.etLeadMs)
        tvStatus = findViewById(R.id.tvStatus)
        tvFeedback = findViewById(R.id.tvFeedback)
        tvFeedback.text = "نتیجه هر دکمه اینجا نوشته می‌شود"
        tvLog = findViewById(R.id.tvLog)
        btnCapture = findViewById(R.id.btnCapture)
        btnOverlayTest = findViewById(R.id.btnOverlayTest)
        btnOverlayPermission = findViewById(R.id.btnOverlayPermission)
        btnAppSettings = findViewById(R.id.btnAppSettings)
        btnPowerOff = findViewById(R.id.btnPowerOff)
        btnPowerOn = findViewById(R.id.btnPowerOn)

        val loaded = SettingsStore.load(this)
        ClickEngine.settings = loaded
        fillFields(loaded)

        swMarkers.setOnCheckedChangeListener { _, _ -> saveSettings(showToast = false) }
        rbWhite.setOnCheckedChangeListener { _, _ -> saveSettings(showToast = false) }
        rbBlack.setOnCheckedChangeListener { _, _ -> saveSettings(showToast = false) }

        findViewById<Button>(R.id.btnSave).setOnClickListener {
            saveSettings(showToast = true)
        }

        findViewById<Button>(R.id.btnAccessibility).setOnClickListener {
            doAction("دسترسی دسترس‌پذیری") {
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                ActionFeedback.ok("Smart Clock Clicker را در فهرست پیدا کنید و روشن کنید")
            }
        }

        btnCapture.setOnClickListener {
            doAction("ضبط صفحه") {
                if (ScreenCaptureService.isRunning) {
                    ActionFeedback.ok("ضبط صفحه از قبل فعال است")
                } else {
                    startCaptureFlow()
                    ActionFeedback.ok("پنجره اجازه ضبط صفحه باز شد")
                }
            }
        }

        btnPowerOff.setOnClickListener {
            doAction("خاموش کردن") {
                Power.shutdown(this)
                powerOffFeedback()
            }
        }

        btnPowerOn.setOnClickListener {
            doAction("روشن کردن") {
                Power.turnOn()
                if (!ScreenCaptureService.isRunning) {
                    startCaptureFlow()
                }
                val connected = Diagnostics.accessibilityConnected && ClockAccessibilityService.instance != null
                powerOnFeedback(connected)
            }
        }

        btnOverlayTest.setOnClickListener {
            doAction("تست دکمه شناور") {
                val permitted = Settings.canDrawOverlays(this)
                if (!permitted) {
                    openOverlaySettings()
                    overlayTestFeedback(permissionGranted = false, shown = false, error = null)
                } else {
                    val ok = OverlayController.showTest(this)
                    overlayTestFeedback(permissionGranted = true, shown = ok, error = Diagnostics.overlayError)
                }
            }
        }

        btnOverlayPermission.setOnClickListener {
            doAction("اجازه نمایش") {
                if (Settings.canDrawOverlays(this)) {
                    ActionFeedback.ok("اجازه نمایش روی برنامه‌های دیگر از قبل داده شده ✓")
                } else {
                    openOverlaySettings()
                    ActionFeedback.ok("صفحه اجازه نمایش باز شد — کلید را روشن کنید")
                }
            }
        }

        btnAppSettings.setOnClickListener {
            try {
                startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
            } catch (e: Exception) {
                Toast.makeText(this, "صفحه تنظیمات برنامه باز نشد", Toast.LENGTH_SHORT).show()
            }
        }
    }

    /**
     * Runs a button action. Every press gives visible feedback: a Toast, the status line on this
     * screen, and an entry in the event log. Errors also go to «آخرین خطا».
     */
    private fun doAction(action: String, block: () -> ActionFeedback) {
        val fb = try {
            block()
        } catch (e: Exception) {
            failureFeedback(action, e)
        }
        try {
            recordFeedback(action, fb)
        } catch (e: Exception) {
            // Diagnostics must never block the feedback.
        }
        tvFeedback.text = "آخرین دکمه («$action»): ${fb.text}"
        try {
            Toast.makeText(this, fb.text, if (fb.isError) Toast.LENGTH_LONG else Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            // The status line above still shows the result.
        }
        try {
            refreshStatus()
        } catch (e: Exception) {
            Diagnostics.error("App", "status refresh failed", e)
        }
    }

    private fun startCaptureFlow() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            requestCapture()
        }
    }

    private fun requestCapture() {
        val manager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        try {
            captureLauncher.launch(manager.createScreenCaptureIntent())
        } catch (e: Exception) {
            Diagnostics.captureError = "${e.javaClass.simpleName}: ${e.message}"
            Diagnostics.error("App", "screen capture dialog failed", e)
            Toast.makeText(this, "ضبط صفحه باز نشد", Toast.LENGTH_SHORT).show()
        }
    }

    private fun openOverlaySettings() {
        try {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
        } catch (e: Exception) {
            try {
                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION))
            } catch (e2: Exception) {
                Toast.makeText(this, "صفحه اجازه نمایش باز نشد", Toast.LENGTH_SHORT).show()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refreshStatus()
        statusHandler.removeCallbacks(statusTick)
        statusHandler.postDelayed(statusTick, 700L)
    }

    override fun onPause() {
        super.onPause()
        statusHandler.removeCallbacks(statusTick)
    }

    /** True when the accessibility service is switched on in Android settings. */
    private fun isAccessibilityEnabledInSettings(): Boolean {
        return try {
            val am = getSystemService(Context.ACCESSIBILITY_SERVICE) as AccessibilityManager
            val list = am.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
            list.any { it.resolveInfo?.serviceInfo?.packageName == packageName }
        } catch (e: Exception) {
            false
        }
    }

    private fun refreshStatus() {
        val connected = Diagnostics.accessibilityConnected && ClockAccessibilityService.instance != null
        val inSettings = isAccessibilityEnabledInSettings()
        val accLine = when {
            connected -> "دسترسی دسترس‌پذیری: وصل است ✓"
            inSettings -> "دسترسی دسترس‌پذیری: در تنظیمات روشن است ولی وصل نشده ✗ — آن را خاموش و دوباره روشن کنید و به برنامه برگردید"
            else -> "دسترسی دسترس‌پذیری: وصل نیست ✗ — دکمه «۱) فعال کردن دسترسی دسترس‌پذیری» را بزنید"
        }

        val overlayPerm = Settings.canDrawOverlays(this)
        val permLine = "اجازه «نمایش روی برنامه‌های دیگر»: " + if (overlayPerm) "مجاز ✓" else "نیست (اختیاری، ولی برای تست و پشتیبان لازم است)"

        val cap = ScreenCaptureService.isRunning
        val capLine = if (cap) {
            "ضبط صفحه: فعال ✓ (${Diagnostics.framesSeen} تصویر گرفته شد)"
        } else {
            "ضبط صفحه: نیست ✗" + (Diagnostics.captureError?.let { " — خطا: $it" } ?: " — دکمه «۲) فعال کردن ضبط صفحه» را بزنید")
        }

        val floatLine = "دکمه شناور ▶: " + when {
            !ClickEngine.powered -> "پنهان است چون کلیکر خاموش است — «روشن کردن» را بزنید"
            !connected -> "دیده نمی‌شود چون سرویس دسترس‌پذیری وصل نیست"
            Diagnostics.overlayError == null -> "روی صفحه نمایش داده شد ✓"
            else -> "خطا: ${Diagnostics.overlayError}"
        }

        val powered = ClickEngine.powered
        val powerLine = if (powered) {
            "کلیکر: روشن است ✓"
        } else {
            "کلیکر: خاموش است ✗ — هیچ کاری انجام نمی‌دهد"
        }
        val errLine = Diagnostics.lastError?.let { "\nآخرین خطا: $it" } ?: ""
        tvStatus.text = "$powerLine\n$accLine\n$permLine\n$capLine\n$floatLine$errLine"
        btnPowerOff.isEnabled = powered
        btnPowerOn.isEnabled = !powered
        tvLog.text = Diagnostics.recentLog().ifEmpty { "هنوز رویدادی ثبت نشده" }

        btnCapture.text = if (cap) "۲) ضبط صفحه فعال است ✓" else "۲) فعال کردن ضبط صفحه"
        btnOverlayPermission.text =
            if (overlayPerm) "اجازه نمایش روی برنامه‌های دیگر: مجاز ✓"
            else "۳) اجازه نمایش روی برنامه‌های دیگر (توصیه می‌شود)"
    }

    private fun fillFields(s: ClickerSettings) {
        swEnabled.isChecked = s.enabled
        swAutoStart.isChecked = s.autoStart
        swMarkers.isChecked = s.showMarkers
        etRegionX.setText(s.regionX.toString())
        etRegionY.setText(s.regionY.toString())
        etRegionW.setText(s.regionW.toString())
        etRegionH.setText(s.regionH.toString())
        etCenterX.setText(s.centerX.toString())
        etCenterY.setText(s.centerY.toString())
        etRadius.setText(s.radius.toString())
        rbWhite.isChecked = !s.darkHand
        rbBlack.isChecked = s.darkHand
        etStopX.setText(s.stopX.toString())
        etStopY.setText(s.stopY.toString())
        etStartX.setText(s.startX.toString())
        etStartY.setText(s.startY.toString())
        etLeadMs.setText(s.leadMs.toString())
    }

    private fun readInt(et: EditText, fallback: Int): Int =
        et.text.toString().trim().toIntOrNull()?.coerceAtLeast(0) ?: fallback

    private fun saveSettings(showToast: Boolean) {
        val old = ClickEngine.settings
        val s = ClickerSettings(
            enabled = swEnabled.isChecked,
            autoStart = swAutoStart.isChecked,
            regionX = readInt(etRegionX, old.regionX),
            regionY = readInt(etRegionY, old.regionY),
            regionW = readInt(etRegionW, old.regionW),
            regionH = readInt(etRegionH, old.regionH),
            centerX = readInt(etCenterX, old.centerX),
            centerY = readInt(etCenterY, old.centerY),
            radius = readInt(etRadius, old.radius),
            darkHand = rbBlack.isChecked,
            stopX = readInt(etStopX, old.stopX),
            stopY = readInt(etStopY, old.stopY),
            startX = readInt(etStartX, old.startX),
            startY = readInt(etStartY, old.startY),
            leadMs = readInt(etLeadMs, old.leadMs).coerceIn(0, 500),
            showMarkers = swMarkers.isChecked
        )
        SettingsStore.save(this, s)
        ClickEngine.settings = s
        try {
            OverlayController.refreshService()
        } catch (e: Exception) {
            Diagnostics.error("App", "overlay refresh failed", e)
        }
        if (showToast) {
            Toast.makeText(this, "ذخیره شد", Toast.LENGTH_SHORT).show()
            fillFields(s)
        }
    }
}
