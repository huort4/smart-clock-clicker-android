package com.huort4.smartclockclicker

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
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
    private lateinit var btnCapture: Button

    private val captureLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            val intent = Intent(this, ScreenCaptureService::class.java).apply {
                action = ScreenCaptureService.ACTION_START
                putExtra(ScreenCaptureService.EXTRA_RESULT_CODE, result.resultCode)
                putExtra(ScreenCaptureService.EXTRA_RESULT_DATA, result.data)
            }
            ContextCompat.startForegroundService(this, intent)
            Toast.makeText(this, "ضبط صفحه فعال شد", Toast.LENGTH_SHORT).show()
        } else {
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
        btnCapture = findViewById(R.id.btnCapture)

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
            try {
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                Toast.makeText(this, "Smart Clock Clicker را در فهرست پیدا کنید و روشن کنید", Toast.LENGTH_LONG).show()
            } catch (e: Exception) {
                Toast.makeText(this, "صفحه دسترس‌پذیری باز نشد", Toast.LENGTH_SHORT).show()
            }
        }

        btnCapture.setOnClickListener {
            if (ScreenCaptureService.isRunning) {
                Toast.makeText(this, "ضبط صفحه از قبل فعال است", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                requestCapture()
            }
        }
    }

    private fun requestCapture() {
        val manager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        try {
            captureLauncher.launch(manager.createScreenCaptureIntent())
        } catch (e: Exception) {
            Toast.makeText(this, "ضبط صفحه باز نشد", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onResume() {
        super.onResume()
        refreshStatus()
    }

    private fun refreshStatus() {
        val acc = ClockAccessibilityService.instance != null
        val cap = ScreenCaptureService.isRunning
        val accText = if (acc) "دسترس‌پذیری: فعال" else "دسترس‌پذیری: غیرفعال"
        val capText = if (cap) "ضبط صفحه: فعال" else "ضبط صفحه: غیرفعال"
        tvStatus.text = "وضعیت:  $accText  |  $capText"
        btnCapture.text = if (cap) "۲) ضبط صفحه فعال است ✓" else "۲) فعال کردن ضبط صفحه"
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
        ClockAccessibilityService.instance?.postOverlayRefresh()
        if (showToast) {
            Toast.makeText(this, "ذخیره شد", Toast.LENGTH_SHORT).show()
            fillFields(s)
        }
    }
}
