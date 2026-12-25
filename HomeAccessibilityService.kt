package com.microtec.tvlauncher.service

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import com.microtec.tvlauncher.MainActivity
import com.microtec.tvlauncher.data.SettingsStore

/**
 * No-root Home override. The user must enable this service once in system
 * Accessibility settings and turn on "Launcher override" in launcher settings.
 * Note: some OEM TVs never deliver KEYCODE_HOME to accessibility services;
 * on those, set this app as the default Home app instead (it declares HOME).
 */
class HomeAccessibilityService : AccessibilityService() {
    override fun onAccessibilityEvent(event: AccessibilityEvent?) { /* No window content is read. */ }
    override fun onInterrupt() { }
    override fun onKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode == KeyEvent.KEYCODE_HOME && event.action == KeyEvent.ACTION_DOWN &&
            SettingsStore.load(this).overrideHome) {
            startActivity(Intent(this, MainActivity::class.java).addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
            return true
        }
        return super.onKeyEvent(event)
    }
}
