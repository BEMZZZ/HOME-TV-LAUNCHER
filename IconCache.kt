package com.microtec.tvlauncher.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.util.LruCache

/** Tiny 3 MB icon cache. Icons are rasterised once at card size, never at source size. */
object IconCache {
    private val cache = object : LruCache<String, Bitmap>(3 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }
    fun get(context: Context, packageName: String, widthPx: Int, heightPx: Int): Bitmap? {
        cache.get(packageName)?.let { return it }
        return try {
            val drawable = context.packageManager.getApplicationIcon(packageName)
            val bmp = if (drawable is BitmapDrawable && drawable.bitmap != null) {
                Bitmap.createScaledBitmap(drawable.bitmap, widthPx, heightPx, true)
            } else {
                val b = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(b)
                drawable.setBounds(0, 0, widthPx, heightPx)
                drawable.draw(canvas)
                b
            }
            cache.put(packageName, bmp)
            bmp
        } catch (e: Exception) { null }
    }
    fun trim() { cache.trimToSize(512 * 1024) }
    fun clear() { cache.evictAll() }
}
