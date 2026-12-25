package com.microtec.tvlauncher.apps

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.tv.TvContract
import android.media.tv.TvInputManager
import android.net.Uri

data class AppInfo(val packageName: String, val label: String, val isTvApp: Boolean)
data class InputInfo(val inputId: String, val label: String, val typeLabel: String)

object AppRepository {
    /** Leanback apps first, then regular launchable (incl. sideloaded) apps. Deduped by package. */
    fun loadApps(context: Context): List<AppInfo> {
        val pm = context.packageManager
        val byPackage = LinkedHashMap<String, AppInfo>()
        fun query(category: String, isTv: Boolean) {
            val intent = Intent(Intent.ACTION_MAIN).addCategory(category)
            val resolved = try { pm.queryIntentActivities(intent, PackageManager.MATCH_ALL) } catch (e: Exception) { emptyList() }
            for (ri in resolved) {
                val pkg = ri.activityInfo.packageName ?: continue
                if (pkg == context.packageName) continue
                if (!byPackage.containsKey(pkg)) {
                    val label = ri.loadLabel(pm)?.toString()?.trim().orEmpty().ifEmpty { pkg }
                    byPackage[pkg] = AppInfo(pkg, label, isTv)
                }
            }
        }
        query(Intent.CATEGORY_LEANBACK_LAUNCHER, true)
        query(Intent.CATEGORY_LAUNCHER, false)
        return byPackage.values.sortedWith(compareByDescending<AppInfo> { it.isTvApp }.thenBy { it.label.lowercase() })
    }

    fun launchApp(context: Context, packageName: String): Boolean {
        val pm = context.packageManager
        val intent = pm.getLeanbackLaunchIntentForPackage(packageName) ?: pm.getLaunchIntentForPackage(packageName) ?: return false
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        return try { context.startActivity(intent); true } catch (e: Exception) { false }
    }

    fun loadInputs(context: Context): List<InputInfo> {
        val manager = context.getSystemService(Context.TV_INPUT_SERVICE) as? TvInputManager ?: return emptyList()
        return try {
            manager.tvInputList.map { info ->
                val type = when (info.type) {
                    android.media.tv.TvInputInfo.TYPE_HDMI -> "HDMI"
                    android.media.tv.TvInputInfo.TYPE_COMPONENT -> "Component"
                    android.media.tv.TvInputInfo.TYPE_COMPOSITE -> "AV"
                    android.media.tv.TvInputInfo.TYPE_SVIDEO -> "S-Video"
                    android.media.tv.TvInputInfo.TYPE_TUNER -> "Tuner"
                    else -> "Input"
                }
                val label = try { info.loadLabel(context)?.toString() } catch (e: Exception) { null }
                InputInfo(info.id, label?.takeIf { it.isNotBlank() } ?: type, type)
            }
        } catch (e: Exception) { emptyList() }
    }

    fun launchInput(context: Context, inputId: String): Boolean {
        val uri: Uri = TvContract.buildChannelUriForPassthroughInput(inputId)
        val intent = Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try { context.startActivity(intent); true } catch (e: Exception) { false }
    }
}
