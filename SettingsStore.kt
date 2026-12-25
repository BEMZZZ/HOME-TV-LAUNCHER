package com.microtec.tvlauncher.data

import android.content.Context

/**
 * Scalar settings are mirrored in SharedPreferences so BootReceiver and the
 * AccessibilityService can read them synchronously without starting Room or a
 * coroutine on a key-event / boot path. Rows, categories, placements and
 * hidden apps live in Room (see Db.kt).
 */
data class LauncherSettings(
    val cardSize: String = "Medium",          // Small | Medium | Large | Custom
    val cardScale: Float = 1.0f,              // custom scale 0.70..1.40
    val cornerRadiusDp: Int = 14,
    val titleMode: Int = 0,                   // 0 always, 1 on focus, 2 hidden
    val focusGlow: Boolean = true,
    val scrimAlpha: Float = 0.42f,
    val wallpaperIntervalHours: Int = 12,     // 6 | 12 | 24 | 0 manual | -1 static solid
    val wallpaperSource: String = "Auto",     // Auto | Wikimedia | Unsplash | Pexels
    val unsplashKey: String = "",
    val pexelsKey: String = "",
    val overrideHome: Boolean = false,
    val autostart: Boolean = false,
    val bootPackage: String = "",
    val prayerCity: String = "Al-Thuqbah / Al Khobar",
    val prayerLat: Double = 26.26022,
    val prayerLon: Double = 50.20486,
    val prayerTimeZone: String = "Asia/Riyadh",
    val maxAppsPerRow: Int = 0,               // 0 = unlimited (horizontal scroll)
    val rowSpacingDp: Int = 18,
    val cardSpacingDp: Int = 14
) {
    fun effectiveCardScale(): Float = when (cardSize) {
        "Small" -> 0.82f; "Large" -> 1.22f; "Custom" -> cardScale.coerceIn(0.70f, 1.40f); else -> 1.0f
    }
}

object SettingsStore {
    private const val PREFS = "launcher_settings"
    fun load(context: Context): LauncherSettings {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val d = LauncherSettings()
        return LauncherSettings(
            cardSize = p.getString("cardSize", d.cardSize) ?: d.cardSize,
            cardScale = p.getFloat("cardScale", d.cardScale),
            cornerRadiusDp = p.getInt("cornerRadiusDp", d.cornerRadiusDp),
            titleMode = p.getInt("titleMode", d.titleMode),
            focusGlow = p.getBoolean("focusGlow", d.focusGlow),
            scrimAlpha = p.getFloat("scrimAlpha", d.scrimAlpha),
            wallpaperIntervalHours = p.getInt("wallpaperIntervalHours", d.wallpaperIntervalHours),
            wallpaperSource = p.getString("wallpaperSource", d.wallpaperSource) ?: d.wallpaperSource,
            unsplashKey = p.getString("unsplashKey", "") ?: "",
            pexelsKey = p.getString("pexelsKey", "") ?: "",
            overrideHome = p.getBoolean("overrideHome", false),
            autostart = p.getBoolean("autostart", false),
            bootPackage = p.getString("bootPackage", "") ?: "",
            prayerCity = p.getString("prayerCity", d.prayerCity) ?: d.prayerCity,
            prayerLat = p.getFloat("prayerLat", d.prayerLat.toFloat()).toDouble(),
            prayerLon = p.getFloat("prayerLon", d.prayerLon.toFloat()).toDouble(),
            prayerTimeZone = p.getString("prayerTimeZone", d.prayerTimeZone) ?: d.prayerTimeZone,
            maxAppsPerRow = p.getInt("maxAppsPerRow", 0),
            rowSpacingDp = p.getInt("rowSpacingDp", d.rowSpacingDp),
            cardSpacingDp = p.getInt("cardSpacingDp", d.cardSpacingDp)
        )
    }
    fun save(context: Context, s: LauncherSettings) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("cardSize", s.cardSize).putFloat("cardScale", s.cardScale)
            .putInt("cornerRadiusDp", s.cornerRadiusDp).putInt("titleMode", s.titleMode)
            .putBoolean("focusGlow", s.focusGlow).putFloat("scrimAlpha", s.scrimAlpha)
            .putInt("wallpaperIntervalHours", s.wallpaperIntervalHours)
            .putString("wallpaperSource", s.wallpaperSource)
            .putString("unsplashKey", s.unsplashKey).putString("pexelsKey", s.pexelsKey)
            .putBoolean("overrideHome", s.overrideHome).putBoolean("autostart", s.autostart)
            .putString("bootPackage", s.bootPackage)
            .putString("prayerCity", s.prayerCity)
            .putFloat("prayerLat", s.prayerLat.toFloat()).putFloat("prayerLon", s.prayerLon.toFloat())
            .putString("prayerTimeZone", s.prayerTimeZone)
            .putInt("maxAppsPerRow", s.maxAppsPerRow)
            .putInt("rowSpacingDp", s.rowSpacingDp).putInt("cardSpacingDp", s.cardSpacingDp)
            .apply()
    }
}
