package com.microtec.tvlauncher.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.microtec.tvlauncher.MainActivity
import com.microtec.tvlauncher.apps.AppRepository
import com.microtec.tvlauncher.data.SettingsStore
import com.microtec.tvlauncher.wallpaper.WallpaperEngine

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != Intent.ACTION_BOOT_COMPLETED &&
            intent?.action != "android.intent.action.QUICKBOOT_POWERON") return
        WallpaperEngine.scheduleNext(context)
        val settings = SettingsStore.load(context)
        if (!settings.autostart) return
        // Android 10+ restricts background activity starts; many Android TVs exempt
        // the default Home app / BOOT_COMPLETED receivers, but OEM behaviour varies.
        // If the chosen app cannot start, fall back to the launcher itself.
        val launched = settings.bootPackage.isNotBlank() &&
            AppRepository.launchApp(context, settings.bootPackage)
        if (!launched) {
            try {
                context.startActivity(Intent(context, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (e: Exception) { /* OEM blocked background start; user opens via Home. */ }
        }
    }
}
