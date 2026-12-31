package com.orbitai.app

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent

/**
 * First-stage integration.
 * Records only the foreground app package and event timestamp.
 * Does not inspect screen content or perform taps/swipes.
 */
class OrbitAccessibilityService : AccessibilityService() {
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val packageName = event?.packageName?.toString() ?: return
        getSharedPreferences("orbit_ai_profiles", MODE_PRIVATE)
            .edit()
            .putString("last_foreground_package", packageName)
            .putLong("last_accessibility_event_time", System.currentTimeMillis())
            .apply()
    }

    override fun onInterrupt() = Unit
}
