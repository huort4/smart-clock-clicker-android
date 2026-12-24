package com.huort4.smartclockclicker

import android.content.Context

/** All user settings. Coordinates are in screen pixels. */
data class ClickerSettings(
    val enabled: Boolean = true,
    val autoStart: Boolean = true,
    val regionX: Int = 90,
    val regionY: Int = 650,
    val regionW: Int = 900,
    val regionH: Int = 900,
    val centerX: Int = 540,
    val centerY: Int = 1100,
    val radius: Int = 360,
    /** false = white hand on dark face, true = black hand on light face. */
    val darkHand: Boolean = false,
    val stopX: Int = 540,
    val stopY: Int = 1950,
    val startX: Int = 540,
    val startY: Int = 1950,
    /** Gesture delay compensation in ms (same idea as the click lead in the desktop clicker). */
    val leadMs: Int = 80,
    val showMarkers: Boolean = false
)

object SettingsStore {
    private const val PREFS = "clicker_settings"

    fun load(context: Context): ClickerSettings {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val d = ClickerSettings()
        return ClickerSettings(
            enabled = p.getBoolean("enabled", d.enabled),
            autoStart = p.getBoolean("autoStart", d.autoStart),
            regionX = p.getInt("regionX", d.regionX),
            regionY = p.getInt("regionY", d.regionY),
            regionW = p.getInt("regionW", d.regionW),
            regionH = p.getInt("regionH", d.regionH),
            centerX = p.getInt("centerX", d.centerX),
            centerY = p.getInt("centerY", d.centerY),
            radius = p.getInt("radius", d.radius),
            darkHand = p.getBoolean("darkHand", d.darkHand),
            stopX = p.getInt("stopX", d.stopX),
            stopY = p.getInt("stopY", d.stopY),
            startX = p.getInt("startX", d.startX),
            startY = p.getInt("startY", d.startY),
            leadMs = p.getInt("leadMs", d.leadMs),
            showMarkers = p.getBoolean("showMarkers", d.showMarkers)
        )
    }

    fun save(context: Context, s: ClickerSettings) {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        p.edit()
            .putBoolean("enabled", s.enabled)
            .putBoolean("autoStart", s.autoStart)
            .putInt("regionX", s.regionX)
            .putInt("regionY", s.regionY)
            .putInt("regionW", s.regionW)
            .putInt("regionH", s.regionH)
            .putInt("centerX", s.centerX)
            .putInt("centerY", s.centerY)
            .putInt("radius", s.radius)
            .putBoolean("darkHand", s.darkHand)
            .putInt("stopX", s.stopX)
            .putInt("stopY", s.stopY)
            .putInt("startX", s.startX)
            .putInt("startY", s.startY)
            .putInt("leadMs", s.leadMs)
            .putBoolean("showMarkers", s.showMarkers)
            .apply()
    }
}
