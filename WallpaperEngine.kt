package com.microtec.tvlauncher.wallpaper

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.util.DisplayMetrics
import android.view.WindowManager
import com.microtec.tvlauncher.data.SettingsStore
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.math.max

/**
 * Wallpaper rotation without polling or a persistent worker:
 * one inexact one-shot alarm (6/12/24h) + a due-check on launcher resume.
 * Images are downsampled to the exact display size, stored as one JPEG on
 * disk, and decoded as RGB_565 (a 1080p frame is ~4 MB, not ~8 MB).
 * Any network/rate-limit failure keeps the cached image, or the solid dark
 * background if there is no cache yet.
 */
object WallpaperEngine {
    private const val PREFS = "wallpaper_state"
    fun cacheFile(context: Context): File = File(context.filesDir, "wallpaper.jpg")

    fun isDue(context: Context): Boolean {
        val s = SettingsStore.load(context)
        if (s.wallpaperIntervalHours <= 0) return false
        val last = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong("lastFetch", 0L)
        return System.currentTimeMillis() - last >= s.wallpaperIntervalHours * 3_600_000L
    }

    fun scheduleNext(context: Context) {
        val s = SettingsStore.load(context)
        val alarm = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val pending = pendingIntent(context)
        alarm.cancel(pending)
        if (s.wallpaperIntervalHours <= 0) return
        val trigger = System.currentTimeMillis() + s.wallpaperIntervalHours * 3_600_000L
        // Inexact on purpose: no exact-alarm permission, no wakeup storm on 1 GB TVs.
        alarm.setAndAllowWhileIdle(AlarmManager.RTC, trigger, pending)
    }

    private fun pendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, WallpaperReceiver::class.java)
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or
            (if (Build.VERSION.SDK_INT >= 23) PendingIntent.FLAG_IMMUTABLE else 0)
        return PendingIntent.getBroadcast(context, 42, intent, flags)
    }

    /** Blocking; call from a background thread. Returns true if a new image was cached. */
    fun fetchAndCache(context: Context): Boolean {
        val settings = SettingsStore.load(context)
        if (settings.wallpaperIntervalHours == -1) return false
        val (width, height) = displaySize(context)
        val urls = candidateUrls(context, width)
        for (url in urls) {
            try {
                val bitmap = downloadDownsampled(url, width, height) ?: continue
                val tmp = File(context.filesDir, "wallpaper.tmp.jpg")
                FileOutputStream(tmp).use { out -> bitmap.compress(Bitmap.CompressFormat.JPEG, 82, out) }
                bitmap.recycle()
                val target = cacheFile(context)
                if (target.exists()) target.delete()
                if (!tmp.renameTo(target)) { tmp.copyTo(target, overwrite = true); tmp.delete() }
                context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                    .putLong("lastFetch", System.currentTimeMillis()).putString("lastUrl", url).apply()
                return true
            } catch (e: Exception) {
                // Rate limit / offline / bad image: fall through to next source, then to cache.
            }
        }
        return false
    }

    fun decodeCached(context: Context): Bitmap? {
        val file = cacheFile(context)
        if (!file.exists() || file.length() == 0L) return null
        val (width, height) = displaySize(context)
        return decodeFileDownsampled(file, width, height)
    }

    private fun displaySize(context: Context): Pair<Int, Int> {
        val wm = context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
        val metrics = DisplayMetrics()
        @Suppress("DEPRECATION") wm?.defaultDisplay?.getRealMetrics(metrics)
        val w = if (metrics.widthPixels > 0) metrics.widthPixels else 1920
        val h = if (metrics.heightPixels > 0) metrics.heightPixels else 1080
        // Cap decode at 1080p even on 4K panels: the scrim + tiles hide the difference,
        // and a 4K RGB_565 frame alone would blow the RAM budget.
        return minOf(w, 1920) to minOf(h, 1080)
    }

    private fun candidateUrls(context: Context, width: Int): List<String> {
        val s = SettingsStore.load(context)
        val urls = mutableListOf<String>()
        val order = when (s.wallpaperSource) {
            "Unsplash" -> listOf("unsplash", "wikimedia")
            "Pexels" -> listOf("pexels", "wikimedia")
            "Wikimedia" -> listOf("wikimedia")
            else -> listOf("wikimedia", "unsplash", "pexels")
        }
        for (source in order) {
            try {
                when (source) {
                    "wikimedia" -> wikimediaUrl(width)?.let { urls.add(it) }
                    "unsplash" -> if (s.unsplashKey.isNotBlank()) unsplashUrl(s.unsplashKey, width)?.let { urls.add(it) }
                    "pexels" -> if (s.pexelsKey.isNotBlank()) pexelsUrl(s.pexelsKey)?.let { urls.add(it) }
                }
            } catch (e: Exception) { /* next source */ }
        }
        return urls
    }

    /** Keyless open API: random landscape JPEG/PNG from Wikimedia Commons. */
    private fun wikimediaUrl(width: Int): String? {
        repeat(3) {
            val api = "https://commons.wikimedia.org/w/api.php?action=query&format=json" +
                "&generator=random&grnnamespace=6&grnlimit=10" +
                "&prop=imageinfo&iiprop=url%7Csize%7Cmime&iiurlwidth=$width"
            val json = JSONObject(httpGet(api) ?: return null)
            val pages = json.optJSONObject("query")?.optJSONObject("pages") ?: return@repeat
            val keys = pages.keys()
            while (keys.hasNext()) {
                val page = pages.optJSONObject(keys.next()) ?: continue
                val info = page.optJSONArray("imageinfo")?.optJSONObject(0) ?: continue
                val mime = info.optString("mime")
                val w = info.optInt("width"); val h = info.optInt("height")
                if ((mime == "image/jpeg" || mime == "image/png") && w >= 1280 && w > h) {
                    return info.optString("thumburl").ifBlank { info.optString("url") }
                }
            }
        }
        return null
    }

    private fun unsplashUrl(key: String, width: Int): String? {
        val api = "https://api.unsplash.com/photos/random?orientation=landscape&query=" +
            URLEncoder.encode("nature landscape", "UTF-8")
        val json = JSONObject(httpGet(api, mapOf("Authorization" to "Client-ID $key")) ?: return null)
        val raw = json.optJSONObject("urls")?.optString("raw") ?: return null
        return "$raw&w=$width&q=80&fm=jpg&fit=crop"
    }

    private fun pexelsUrl(key: String): String? {
        val page = (1..50).random()
        val api = "https://api.pexels.com/v1/curated?per_page=15&page=$page"
        val json = JSONObject(httpGet(api, mapOf("Authorization" to key)) ?: return null)
        val photos = json.optJSONArray("photos") ?: return null
        for (i in 0 until photos.length()) {
            val photo = photos.optJSONObject(i) ?: continue
            if (photo.optInt("width") > photo.optInt("height")) {
                return photo.optJSONObject("src")?.optString("large2x")
            }
        }
        return null
    }

    private fun httpGet(url: String, headers: Map<String, String> = emptyMap()): String? {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 8000; readTimeout = 12000
            setRequestProperty("User-Agent", "LightTVLauncher/1.0 (Android TV)")
            headers.forEach { (k, v) -> setRequestProperty(k, v) }
        }
        return try {
            if (conn.responseCode !in 200..299) null
            else conn.inputStream.bufferedReader().use { it.readText() }
        } finally { conn.disconnect() }
    }

    private fun downloadDownsampled(url: String, targetW: Int, targetH: Int): Bitmap? {
        val tmp = File.createTempFile("wallpaper-src", ".img")
        try {
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 8000; readTimeout = 20000
                setRequestProperty("User-Agent", "LightTVLauncher/1.0 (Android TV)")
            }
            try {
                if (conn.responseCode !in 200..299) return null
                conn.inputStream.use { input -> FileOutputStream(tmp).use { input.copyTo(it, 64 * 1024) } }
            } finally { conn.disconnect() }
            return decodeFileDownsampled(tmp, targetW, targetH)
        } finally { tmp.delete() }
    }

    private fun decodeFileDownsampled(file: File, targetW: Int, targetH: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= targetW && bounds.outHeight / (sample * 2) >= targetH) sample *= 2
        val opts = BitmapFactory.Options().apply {
            inSampleSize = max(1, sample)
            inPreferredConfig = Bitmap.Config.RGB_565
        }
        val decoded = BitmapFactory.decodeFile(file.absolutePath, opts) ?: return null
        // Center-crop scale to the exact display size so the ImageView never scales at draw time.
        val scale = max(targetW.toFloat() / decoded.width, targetH.toFloat() / decoded.height)
        val scaledW = (decoded.width * scale).toInt().coerceAtLeast(targetW)
        val scaledH = (decoded.height * scale).toInt().coerceAtLeast(targetH)
        val scaled = if (scaledW == decoded.width && scaledH == decoded.height) decoded
            else Bitmap.createScaledBitmap(decoded, scaledW, scaledH, true)
        if (scaled !== decoded) decoded.recycle()
        val x = ((scaled.width - targetW) / 2).coerceAtLeast(0)
        val y = ((scaled.height - targetH) / 2).coerceAtLeast(0)
        val cropped = Bitmap.createBitmap(scaled, x, y, minOf(targetW, scaled.width), minOf(targetH, scaled.height))
        if (cropped !== scaled) scaled.recycle()
        return cropped
    }
}

class WallpaperReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val pending = goAsync()
        Thread {
            try {
                WallpaperEngine.fetchAndCache(context.applicationContext)
                WallpaperEngine.scheduleNext(context.applicationContext)
            } finally { pending.finish() }
        }.start()
    }
}
