package com.microtec.tvlauncher

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.provider.Settings
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import com.microtec.tvlauncher.apps.AppRepository
import com.microtec.tvlauncher.data.CategoryEntity
import com.microtec.tvlauncher.data.LauncherDb
import com.microtec.tvlauncher.data.LauncherSettings
import com.microtec.tvlauncher.data.PlacementEntity
import com.microtec.tvlauncher.data.SettingsStore
import com.microtec.tvlauncher.wallpaper.WallpaperEngine
import java.util.concurrent.Executors

/**
 * Projectivy-style granular settings, built with plain XML-hosted Views.
 * Every control saves immediately; returning Home re-reads settings in onResume.
 */
class SettingsActivity : Activity() {
    private val executor = Executors.newSingleThreadExecutor()
    private lateinit var container: LinearLayout
    private var s: LauncherSettings = LauncherSettings()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)
        container = findViewById(R.id.settingsContainer)
        s = SettingsStore.load(this)
        build()
    }
    override fun onDestroy() { executor.shutdownNow(); super.onDestroy() }

    private fun save() { SettingsStore.save(this, s) }
    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun build() {
        container.removeAllViews()
        title("Launcher Settings")

        section("Cards & icons")
        cycleRow("Card size", listOf("Small", "Medium", "Large", "Custom"), s.cardSize) { s = s.copy(cardSize = it); save() }
        seekRow("Custom card scale", ((s.cardScale - 0.70f) / 0.70f * 100).toInt(), 100,
            { "%.2fx".format(0.70f + it / 100f * 0.70f) }) { s = s.copy(cardScale = 0.70f + it / 100f * 0.70f, cardSize = "Custom"); save() }
        seekRow("Corner radius", s.cornerRadiusDp, 32, { "${it}dp" }) { s = s.copy(cornerRadiusDp = it); save() }
        cycleRow("App titles", listOf("Always", "On focus", "Hidden"),
            listOf("Always", "On focus", "Hidden")[s.titleMode.coerceIn(0, 2)]) {
            s = s.copy(titleMode = listOf("Always", "On focus", "Hidden").indexOf(it)); save()
        }
        switchRow("Focused card elevation / glow border", s.focusGlow) { s = s.copy(focusGlow = it); save() }
        seekRow("Card spacing", s.cardSpacingDp, 40, { "${it}dp" }) { s = s.copy(cardSpacingDp = it); save() }
        seekRow("Row spacing", s.rowSpacingDp, 48, { "${it}dp" }) { s = s.copy(rowSpacingDp = it); save() }
        cycleRow("Max apps per row", listOf("Unlimited", "6", "8", "10", "12"),
            if (s.maxAppsPerRow == 0) "Unlimited" else s.maxAppsPerRow.toString()) {
            s = s.copy(maxAppsPerRow = if (it == "Unlimited") 0 else it.toInt()); save()
        }

        section("Wallpaper & theme")
        cycleRow("Wallpaper rotation", listOf("6 hours", "12 hours", "24 hours", "Manual only", "Static dark"),
            when (s.wallpaperIntervalHours) { 6 -> "6 hours"; 24 -> "24 hours"; 0 -> "Manual only"; -1 -> "Static dark"; else -> "12 hours" }) {
            s = s.copy(wallpaperIntervalHours = when (it) { "6 hours" -> 6; "24 hours" -> 24; "Manual only" -> 0; "Static dark" -> -1; else -> 12 })
            save(); WallpaperEngine.scheduleNext(this)
        }
        cycleRow("Wallpaper source", listOf("Auto", "Wikimedia", "Unsplash", "Pexels"), s.wallpaperSource) {
            s = s.copy(wallpaperSource = it); save()
        }
        buttonRow("Unsplash / Pexels API keys (optional)") { editApiKeys() }
        seekRow("Dark scrim / dimming", (s.scrimAlpha * 100).toInt(), 90, { "$it%" }) {
            s = s.copy(scrimAlpha = it / 100f); save()
        }
        buttonRow("Refresh wallpaper now") {
            executor.execute {
                val ok = WallpaperEngine.fetchAndCache(this)
                runOnUiThread { toast(if (ok) "Wallpaper updated" else "Offline / rate-limited: kept cached wallpaper") }
            }
        }

        section("System & power")
        switchRow("Launcher override (Home button, no root)", s.overrideHome) { s = s.copy(overrideHome = it); save() }
        buttonRow("Open system Accessibility settings (enable Home override service)") {
            try { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
            catch (e: Exception) { toast("Accessibility settings not available on this TV") }
        }
        buttonRow("Choose default Home app (system settings)") {
            try { startActivity(Intent(Settings.ACTION_HOME_SETTINGS)) }
            catch (e: Exception) {
                try { startActivity(Intent(Settings.ACTION_SETTINGS)) } catch (e2: Exception) { toast("Settings not available") }
            }
        }
        switchRow("Autostart on boot", s.autostart) { s = s.copy(autostart = it); save() }
        buttonRow("App to launch on boot: ${s.bootPackage.ifBlank { "This launcher" }}") { pickBootApp() }

        section("Prayer widget (silent — no audio, no adhan)")
        buttonRow("Location: ${s.prayerCity} (${s.prayerLat}, ${s.prayerLon})") { editPrayerLocation() }

        section("Rows & categories")
        buttonRow("Create custom category") { createCategory() }
        buttonRow("Hide / show apps") { hideShowApps() }
        note("Tip: long-press (or press MENU on) any app card on Home to add it to Favorites or a custom category, hide it, or move it left/right inside its row. Sideloaded launchable APKs appear automatically in All Apps.")
        val categoriesBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        container.addView(categoriesBox)
        loadCategories(categoriesBox)
    }

    private fun loadCategories(box: LinearLayout) {
        executor.execute {
            LauncherDb.seedIfNeeded(this)
            val cats = LauncherDb.get(this).dao().categories()
            runOnUiThread {
                box.removeAllViews()
                for (cat in cats) box.addView(categoryRow(cat, cats))
            }
        }
    }

    private fun categoryRow(cat: CategoryEntity, all: List<CategoryEntity>): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            setPadding(0, dp(6), 0, dp(6))
        }
        row.addView(TextView(this).apply {
            text = cat.name + if (cat.hidden) " (hidden)" else ""
            setTextColor(Color.WHITE); textSize = 17f
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        fun small(label: String, action: () -> Unit) = Button(this).apply {
            text = label; setOnClickListener { action() }
        }
        row.addView(small("↑") { moveCategory(cat, all, -1) })
        row.addView(small("↓") { moveCategory(cat, all, 1) })
        row.addView(small(if (cat.hidden) "Show" else "Hide") {
            executor.execute { LauncherDb.get(this).dao().updateCategory(cat.copy(hidden = !cat.hidden)); runOnUiThread { build() } }
        })
        row.addView(small("Rename") { renameCategory(cat) })
        if (cat.systemKey == null) row.addView(small("Delete") {
            AlertDialog.Builder(this).setTitle("Delete '${cat.name}'?")
                .setPositiveButton("Delete") { _, _ ->
                    executor.execute {
                        val dao = LauncherDb.get(this).dao()
                        dao.deletePlacementsForCategory(cat.id); dao.deleteCategory(cat)
                        runOnUiThread { build() }
                    }
                }.setNegativeButton("Cancel", null).show()
        })
        return row
    }

    private fun moveCategory(cat: CategoryEntity, all: List<CategoryEntity>, delta: Int) {
        val sorted = all.sortedBy { it.sortOrder }.toMutableList()
        val index = sorted.indexOfFirst { it.id == cat.id }
        val target = index + delta
        if (index < 0 || target !in sorted.indices) return
        val tmp = sorted[index]; sorted[index] = sorted[target]; sorted[target] = tmp
        executor.execute {
            val dao = LauncherDb.get(this).dao()
            sorted.forEachIndexed { i, c -> dao.updateCategory(c.copy(sortOrder = i)) }
            runOnUiThread { build() }
        }
    }

    private fun createCategory() {
        val input = EditText(this).apply { hint = "Category name" }
        AlertDialog.Builder(this).setTitle("Create category").setView(input)
            .setPositiveButton("Create") { _, _ ->
                val name = input.text.toString().trim()
                if (name.isEmpty()) return@setPositiveButton
                executor.execute {
                    val dao = LauncherDb.get(this).dao()
                    val next = (dao.categories().maxOfOrNull { it.sortOrder } ?: 0) + 1
                    dao.insertCategory(CategoryEntity(name = name, sortOrder = next))
                    runOnUiThread { build() }
                }
            }.setNegativeButton("Cancel", null).show()
    }

    private fun renameCategory(cat: CategoryEntity) {
        val input = EditText(this).apply { setText(cat.name) }
        AlertDialog.Builder(this).setTitle("Rename row").setView(input)
            .setPositiveButton("Save") { _, _ ->
                val name = input.text.toString().trim()
                if (name.isEmpty()) return@setPositiveButton
                executor.execute { LauncherDb.get(this).dao().updateCategory(cat.copy(name = name)); runOnUiThread { build() } }
            }.setNegativeButton("Cancel", null).show()
    }

    private fun hideShowApps() {
        executor.execute {
            val apps = AppRepository.loadApps(this)
            val hidden = LauncherDb.get(this).dao().placements()
                .filter { it.categoryId == -1L && it.hidden }.map { it.packageName }.toMutableSet()
            runOnUiThread {
                val checked = apps.map { it.packageName in hidden }.toBooleanArray()
                AlertDialog.Builder(this).setTitle("Hidden apps")
                    .setMultiChoiceItems(apps.map { it.label }.toTypedArray(), checked) { _, i, isChecked ->
                        if (isChecked) hidden.add(apps[i].packageName) else hidden.remove(apps[i].packageName)
                    }
                    .setPositiveButton("Save") { _, _ ->
                        executor.execute {
                            val dao = LauncherDb.get(this).dao()
                            for (app in apps) {
                                if (app.packageName in hidden) dao.upsertPlacement(PlacementEntity(app.packageName, -1L, 0, hidden = true))
                                else dao.deletePlacement(app.packageName, -1L)
                            }
                            runOnUiThread { toast("Saved") }
                        }
                    }.setNegativeButton("Cancel", null).show()
            }
        }
    }

    private fun pickBootApp() {
        executor.execute {
            val apps = AppRepository.loadApps(this)
            runOnUiThread {
                val labels = listOf("This launcher") + apps.map { it.label }
                AlertDialog.Builder(this).setTitle("Launch on boot")
                    .setItems(labels.toTypedArray()) { _, i ->
                        s = s.copy(bootPackage = if (i == 0) "" else apps[i - 1].packageName, autostart = true)
                        save(); build()
                    }.show()
            }
        }
    }

    private fun editPrayerLocation() {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(8), dp(20), 0) }
        val city = EditText(this).apply { hint = "City label"; setText(s.prayerCity) }
        val lat = EditText(this).apply { hint = "Latitude"; setText(s.prayerLat.toString()) }
        val lon = EditText(this).apply { hint = "Longitude"; setText(s.prayerLon.toString()) }
        val tz = EditText(this).apply { hint = "Time zone (e.g. Asia/Riyadh)"; setText(s.prayerTimeZone) }
        listOf(city, lat, lon, tz).forEach { box.addView(it) }
        AlertDialog.Builder(this).setTitle("Prayer location").setView(box)
            .setPositiveButton("Save") { _, _ ->
                val la = lat.text.toString().toDoubleOrNull(); val lo = lon.text.toString().toDoubleOrNull()
                if (la == null || lo == null || la !in -90.0..90.0 || lo !in -180.0..180.0) { toast("Invalid coordinates"); return@setPositiveButton }
                s = s.copy(prayerCity = city.text.toString().ifBlank { "Custom" }, prayerLat = la, prayerLon = lo,
                    prayerTimeZone = tz.text.toString().ifBlank { "Asia/Riyadh" })
                save(); build()
            }.setNegativeButton("Cancel", null).show()
    }

    private fun editApiKeys() {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(8), dp(20), 0) }
        val unsplash = EditText(this).apply { hint = "Unsplash Access Key (optional)"; setText(s.unsplashKey) }
        val pexels = EditText(this).apply { hint = "Pexels API Key (optional)"; setText(s.pexelsKey) }
        box.addView(unsplash); box.addView(pexels)
        AlertDialog.Builder(this).setTitle("Wallpaper API keys").setView(box)
            .setMessage("Wikimedia Commons works without a key. Unsplash/Pexels require your own free API key; failures fall back to Wikimedia, then to the cached image.")
            .setPositiveButton("Save") { _, _ ->
                s = s.copy(unsplashKey = unsplash.text.toString().trim(), pexelsKey = pexels.text.toString().trim()); save()
            }.setNegativeButton("Cancel", null).show()
    }

    // ---- small D-pad friendly control builders ----
    private fun title(text: String) = container.addView(TextView(this).apply {
        this.text = text; setTextColor(Color.WHITE); textSize = 28f
        setTypeface(typeface, android.graphics.Typeface.BOLD); setPadding(0, 0, 0, dp(12))
    })
    private fun section(text: String) = container.addView(TextView(this).apply {
        this.text = text; setTextColor(0xFF8FD0FF.toInt()); textSize = 20f
        setTypeface(typeface, android.graphics.Typeface.BOLD); setPadding(0, dp(26), 0, dp(10))
    })
    private fun note(text: String) = container.addView(TextView(this).apply {
        this.text = text; setTextColor(0xFF9FB3C8.toInt()); textSize = 14f; setPadding(0, dp(8), 0, dp(8))
    })
    private fun rowLayout(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        setPadding(0, dp(7), 0, dp(7))
    }
    private fun label(text: String): TextView = TextView(this).apply {
        this.text = text; setTextColor(Color.WHITE); textSize = 17f
        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
    }
    private fun switchRow(text: String, value: Boolean, onChange: (Boolean) -> Unit) {
        val row = rowLayout(); row.addView(label(text))
        row.addView(Switch(this).apply { isChecked = value; setOnCheckedChangeListener { _, v -> onChange(v) } })
        container.addView(row)
    }
    private fun cycleRow(text: String, options: List<String>, current: String, onChange: (String) -> Unit) {
        val row = rowLayout(); row.addView(label(text))
        var index = options.indexOf(current).coerceAtLeast(0)
        val button = Button(this).apply { text = options[index] }
        button.setOnClickListener {
            index = (index + 1) % options.size
            button.text = options[index]
            onChange(options[index])
        }
        row.addView(button); container.addView(row)
    }
    private fun seekRow(text: String, value: Int, max: Int, format: (Int) -> String, onChange: (Int) -> Unit) {
        val row = rowLayout(); row.addView(label(text))
        val valueView = TextView(this).apply { setTextColor(Color.WHITE); textSize = 16f; text = format(value) }
        row.addView(SeekBar(this).apply {
            this.max = max; progress = value.coerceIn(0, max)
            layoutParams = LinearLayout.LayoutParams(dp(320), ViewGroup.LayoutParams.WRAP_CONTENT)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar?, progress: Int, fromUser: Boolean) {
                    valueView.text = format(progress)
                    if (fromUser) onChange(progress)
                }
                override fun onStartTrackingTouch(bar: SeekBar?) {}
                override fun onStopTrackingTouch(bar: SeekBar?) {}
            })
        })
        row.addView(valueView); container.addView(row)
    }
    private fun buttonRow(text: String, action: () -> Unit) {
        container.addView(Button(this).apply {
            this.text = text; gravity = android.view.Gravity.START or android.view.Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = dp(4); bottomMargin = dp(4) }
            setOnClickListener { action() }
        })
    }
    private fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
}
