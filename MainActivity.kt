package com.microtec.tvlauncher

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Bitmap
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.microtec.tvlauncher.apps.AppInfo
import com.microtec.tvlauncher.apps.AppRepository
import com.microtec.tvlauncher.data.CategoryEntity
import com.microtec.tvlauncher.data.LauncherDb
import com.microtec.tvlauncher.data.LauncherSettings
import com.microtec.tvlauncher.data.PlacementEntity
import com.microtec.tvlauncher.data.SettingsStore
import com.microtec.tvlauncher.prayer.PrayerCalculator
import com.microtec.tvlauncher.ui.LauncherItem
import com.microtec.tvlauncher.ui.LauncherRow
import com.microtec.tvlauncher.ui.RowsAdapter
import com.microtec.tvlauncher.util.IconCache
import com.microtec.tvlauncher.wallpaper.WallpaperEngine
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.Executors

class MainActivity : Activity() {
    private val executor = Executors.newSingleThreadExecutor()
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var rowsView: RecyclerView
    private lateinit var wallpaperView: ImageView
    private lateinit var dimScrim: View
    private lateinit var adapter: RowsAdapter
    private var settings: LauncherSettings = LauncherSettings()
    private var wallpaperBitmap: Bitmap? = null
    private var allApps: List<AppInfo> = emptyList()
    private var categories: List<CategoryEntity> = emptyList()
    private val clockFormat = SimpleDateFormat("EEE d MMM  HH:mm", Locale.getDefault())

    private val ticker = object : Runnable {
        override fun run() {
            updateClockAndPrayer()
            // Foreground-only 30s tick for clock/countdown. Removed in onStop:
            // no background polling, no worker, no audio.
            handler.postDelayed(this, 30_000L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        settings = SettingsStore.load(this)
        wallpaperView = findViewById(R.id.wallpaper)
        dimScrim = findViewById(R.id.dimScrim)
        rowsView = findViewById(R.id.rows)
        rowsView.layoutManager = LinearLayoutManager(this, LinearLayoutManager.VERTICAL, false)
        rowsView.setHasFixedSize(false)
        rowsView.itemAnimator = null
        adapter = RowsAdapter({ settings }, ::onItemClick, ::onItemLongClick)
        rowsView.adapter = adapter

        findViewById<ImageButton>(R.id.btnSettings).setOnClickListener {
            startActivity(Intent(this, SettingsActivity::class.java))
        }
        findViewById<ImageButton>(R.id.btnRefresh).setOnClickListener { refreshWallpaper(manual = true) }
        findViewById<ImageButton>(R.id.btnInputs).setOnClickListener { showInputs() }
        findViewById<ImageButton>(R.id.btnSearch).setOnClickListener { showAppPicker() }
        WallpaperEngine.scheduleNext(this)
    }

    override fun onResume() {
        super.onResume()
        settings = SettingsStore.load(this)
        applyScrim()
        loadWallpaperFromCache()
        if (WallpaperEngine.isDue(this)) refreshWallpaper(manual = false)
        reloadRows()
        handler.removeCallbacks(ticker)
        handler.post(ticker)
    }

    override fun onStop() {
        handler.removeCallbacks(ticker)
        IconCache.trim()
        super.onStop()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        adapter.clear()
        rowsView.adapter = null
        wallpaperView.setImageDrawable(null)
        wallpaperBitmap?.recycle(); wallpaperBitmap = null
        IconCache.clear()
        executor.shutdownNow()
        super.onDestroy()
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        // MENU on a focused card opens the same options as long-press (remote friendly).
        if (keyCode == KeyEvent.KEYCODE_MENU) {
            currentFocus?.performLongClick()
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    private fun applyScrim() {
        dimScrim.alpha = settings.scrimAlpha.coerceIn(0f, 0.9f)
        wallpaperView.visibility = if (settings.wallpaperIntervalHours == -1) View.GONE else View.VISIBLE
    }

    private fun loadWallpaperFromCache() {
        if (settings.wallpaperIntervalHours == -1) return
        executor.execute {
            val bmp = WallpaperEngine.decodeCached(this)
            runOnUiThread {
                if (isFinishing || isDestroyed) { bmp?.recycle(); return@runOnUiThread }
                val old = wallpaperBitmap
                wallpaperBitmap = bmp
                wallpaperView.setImageBitmap(bmp)
                if (old != null && old !== bmp) old.recycle()
            }
        }
    }

    private fun refreshWallpaper(manual: Boolean) {
        if (settings.wallpaperIntervalHours == -1) {
            if (manual) Toast.makeText(this, "Wallpaper is set to static dark background", Toast.LENGTH_SHORT).show()
            return
        }
        if (manual) Toast.makeText(this, "Refreshing wallpaper…", Toast.LENGTH_SHORT).show()
        executor.execute {
            val ok = WallpaperEngine.fetchAndCache(this)
            WallpaperEngine.scheduleNext(this)
            runOnUiThread {
                if (ok) loadWallpaperFromCache()
                else if (manual) Toast.makeText(this, "Offline / rate-limited: keeping cached wallpaper", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun reloadRows() {
        executor.execute {
            LauncherDb.seedIfNeeded(this)
            val dao = LauncherDb.get(this).dao()
            val cats = dao.categories()
            val placements = dao.placements()
            val apps = AppRepository.loadApps(this)
            val inputs = AppRepository.loadInputs(this)
            val appByPackage = apps.associateBy { it.packageName }
            val hiddenPackages = placements.filter { it.categoryId == -1L && it.hidden }.map { it.packageName }.toSet()
            val rows = mutableListOf<LauncherRow>()
            for (cat in cats) {
                if (cat.hidden) continue
                val items: List<LauncherItem> = when (cat.systemKey) {
                    "favorites" -> placements.filter { it.categoryId == cat.id && !it.hidden }
                        .sortedBy { it.sortOrder }
                        .mapNotNull { p -> appByPackage[p.packageName]?.let { LauncherItem(it.packageName, it.label, it.packageName) } }
                    "all" -> {
                        val order = placements.filter { it.categoryId == cat.id }.associate { it.packageName to it.sortOrder }
                        apps.filter { it.packageName !in hiddenPackages }
                            .sortedWith(compareBy<AppInfo> { order[it.packageName] ?: Int.MAX_VALUE }.thenBy { it.label.lowercase() })
                            .map { LauncherItem(it.packageName, it.label, it.packageName) }
                    }
                    "inputs" -> inputs.map { LauncherItem("input:${it.inputId}", "${it.typeLabel} · ${it.label}", inputId = it.inputId, inputType = it.typeLabel) }
                    else -> placements.filter { it.categoryId == cat.id && !it.hidden }
                        .sortedBy { it.sortOrder }
                        .mapNotNull { p -> appByPackage[p.packageName]?.let { LauncherItem(it.packageName, it.label, it.packageName) } }
                }
                val limited = if (settings.maxAppsPerRow > 0) items.take(settings.maxAppsPerRow) else items
                // Keep the home screen clean: empty Favorites/custom/Inputs rows are not rendered.
                if (limited.isNotEmpty() || cat.systemKey == "all") rows.add(LauncherRow(cat, limited))
            }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                allApps = apps; categories = cats
                adapter.submit(rows)
                if (currentFocus == null) rowsView.post { rowsView.findViewHolderForAdapterPosition(0)?.itemView?.requestFocus() }
            }
        }
    }

    private fun onItemClick(item: LauncherItem) {
        val ok = when {
            item.packageName != null -> AppRepository.launchApp(this, item.packageName)
            item.inputId != null -> AppRepository.launchInput(this, item.inputId)
            else -> false
        }
        if (!ok) Toast.makeText(this, "Could not open ${item.label}", Toast.LENGTH_SHORT).show()
    }

    private fun onItemLongClick(row: LauncherRow, item: LauncherItem) {
        val pkg = item.packageName ?: return
        val customCats = categories.filter { it.systemKey == null }
        val options = mutableListOf("Add to Favorites", "Hide app", "Move left", "Move right", "Remove from this row")
        customCats.forEach { options.add("Add to ${it.name}") }
        AlertDialog.Builder(this).setTitle(item.label).setItems(options.toTypedArray()) { _, which ->
            executor.execute {
                val dao = LauncherDb.get(this).dao()
                when {
                    which == 0 -> dao.upsertPlacement(PlacementEntity(pkg, 1L, dao.maxPlacementOrder(1L) + 1))
                    which == 1 -> dao.upsertPlacement(PlacementEntity(pkg, -1L, 0, hidden = true))
                    which == 2 || which == 3 -> moveInRow(row, item, if (which == 2) -1 else 1)
                    which == 4 -> dao.deletePlacement(pkg, row.category.id)
                    else -> {
                        val cat = customCats[which - 5]
                        dao.upsertPlacement(PlacementEntity(pkg, cat.id, dao.maxPlacementOrder(cat.id) + 1))
                    }
                }
                runOnUiThread { reloadRows() }
            }
        }.show()
    }

    /** Persists explicit order for every app in the row, then swaps neighbours. Background thread only. */
    private fun moveInRow(row: LauncherRow, item: LauncherItem, delta: Int) {
        val dao = LauncherDb.get(this).dao()
        val packages = row.items.mapNotNull { it.packageName }.toMutableList()
        val index = packages.indexOf(item.packageName)
        val target = index + delta
        if (index < 0 || target !in packages.indices) return
        val tmp = packages[index]; packages[index] = packages[target]; packages[target] = tmp
        packages.forEachIndexed { i, pkg -> dao.upsertPlacement(PlacementEntity(pkg, row.category.id, i)) }
    }

    private fun showInputs() {
        executor.execute {
            val inputs = AppRepository.loadInputs(this)
            runOnUiThread {
                if (inputs.isEmpty()) {
                    Toast.makeText(this, "No HDMI/AV inputs reported by this TV", Toast.LENGTH_SHORT).show()
                } else {
                    AlertDialog.Builder(this).setTitle("Inputs")
                        .setItems(inputs.map { "${it.typeLabel} · ${it.label}" }.toTypedArray()) { _, i ->
                            AppRepository.launchInput(this, inputs[i].inputId)
                        }.show()
                }
            }
        }
    }

    private fun showAppPicker() {
        if (allApps.isEmpty()) { reloadRows(); return }
        AlertDialog.Builder(this).setTitle("Apps")
            .setItems(allApps.map { it.label }.toTypedArray()) { _, i -> AppRepository.launchApp(this, allApps[i].packageName) }
            .show()
    }

    private fun updateClockAndPrayer() {
        findViewById<TextView>(R.id.clock).text = clockFormat.format(Calendar.getInstance().time)
        val tz = TimeZone.getTimeZone(settings.prayerTimeZone)
        val now = Calendar.getInstance(tz)
        val times = PrayerCalculator.cachedOrCalculate(this, settings.prayerLat, settings.prayerLon, settings.prayerTimeZone, now)
        findViewById<TextView>(R.id.prayerTitle).text = settings.prayerCity
        val nowMinutes = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE)
        val ordered = times.ordered()
        val next = ordered.firstOrNull { it.second > nowMinutes }
        val (nextName, remaining) = if (next != null) next.first to (next.second - nowMinutes)
            else "Fajr" to (1440 - nowMinutes + times.fajr)
        findViewById<TextView>(R.id.prayerCountdown).text =
            "Next: $nextName in ${remaining / 60}h ${"%02d".format(remaining % 60)}m"

        val container = findViewById<LinearLayout>(R.id.prayerTimes)
        if (container.childCount != ordered.size) {
            container.removeAllViews()
            for ((name, _) in ordered) {
                val column = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    setPadding(14, 0, 14, 0)
                }
                column.addView(TextView(this).apply {
                    text = name; setTextColor(0xFF9FB3C8.toInt()); textSize = 13f; gravity = Gravity.CENTER
                })
                column.addView(TextView(this).apply {
                    setTextColor(0xFFFFFFFF.toInt()); textSize = 17f; gravity = Gravity.CENTER
                    setTypeface(typeface, android.graphics.Typeface.BOLD)
                })
                container.addView(column)
            }
        }
        ordered.forEachIndexed { index, (name, minutes) ->
            val column = container.getChildAt(index) as LinearLayout
            (column.getChildAt(1) as TextView).text = PrayerCalculator.format(minutes)
            val isNext = name == nextName && (next != null || name == "Fajr")
            (column.getChildAt(1) as TextView).setTextColor(if (isNext) 0xFF8FD0FF.toInt() else 0xFFFFFFFF.toInt())
        }
    }
}
