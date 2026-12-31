package com.orbitai.app

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Intent
import android.graphics.PixelFormat
import android.graphics.Path
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.widget.TextView

class OrbitAccessibilityService : AccessibilityService() {
    private val handler = Handler(Looper.getMainLooper())
    private var floatingView: TextView? = null
    private var windowManager: WindowManager? = null
    private var runToken = 0
    @Volatile private var running = false

    companion object {
        @Volatile var instance: OrbitAccessibilityService? = null
            private set
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        serviceInfo = serviceInfo.apply {
            flags = flags or AccessibilityServiceInfo.FLAG_REQUEST_ACCESSIBILITY_BUTTON
        }
        showFloatingButton()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val packageName = event?.packageName?.toString() ?: return
        getSharedPreferences("orbit_ai_profiles", MODE_PRIVATE)
            .edit()
            .putString("last_foreground_package", packageName)
            .putLong("last_accessibility_event_time", System.currentTimeMillis())
            .apply()
    }

    fun runActions(actions: List<ProfileAction>): Boolean {
        if (actions.isEmpty()) return false
        stopActions()
        running = true
        val token = runToken
        executeAt(actions, 0, token)
        return true
    }

    fun stopActions() {
        runToken += 1
        running = false
        handler.removeCallbacksAndMessages(null)
    }

    private fun executeAt(actions: List<ProfileAction>, index: Int, token: Int) {
        if (token != runToken || !running) return
        if (index >= actions.size) {
            running = false
            AutomationForegroundService.stop(this)
            return
        }

        val action = actions[index]
        when (action.type) {
            "Wait" -> handler.postDelayed(
                { executeAt(actions, index + 1, token) },
                action.durationMs.coerceIn(80L, 10000L)
            )

            "Back" -> {
                performGlobalAction(GLOBAL_ACTION_BACK)
                handler.postDelayed({ executeAt(actions, index + 1, token) }, 350L)
            }

            "Home" -> {
                performGlobalAction(GLOBAL_ACTION_HOME)
                handler.postDelayed({ executeAt(actions, index + 1, token) }, 500L)
            }

            "Tap", "Swipe" -> {
                val path = Path().apply {
                    moveTo(action.x.toFloat(), action.y.toFloat())
                    if (action.type == "Swipe") {
                        lineTo(action.endX.toFloat(), action.endY.toFloat())
                    }
                }
                val duration = if (action.type == "Tap") {
                    action.durationMs.coerceIn(80L, 1500L)
                } else {
                    action.durationMs.coerceIn(100L, 10000L)
                }
                val gesture = android.accessibilityservice.GestureDescription.Builder()
                    .addStroke(
                        android.accessibilityservice.GestureDescription.StrokeDescription(
                            path, 0L, duration
                        )
                    )
                    .build()

                val accepted = dispatchGesture(
                    gesture,
                    object : GestureResultCallback() {
                        override fun onCompleted(gestureDescription: android.accessibilityservice.GestureDescription?) {
                            executeAt(actions, index + 1, token)
                        }

                        override fun onCancelled(gestureDescription: android.accessibilityservice.GestureDescription?) {
                            if (token == runToken) {
                                running = false
                                AutomationForegroundService.stop(this@OrbitAccessibilityService)
                            }
                        }
                    },
                    handler
                )
                if (!accepted) {
                    running = false
                    AutomationForegroundService.stop(this)
                }
            }

            else -> executeAt(actions, index + 1, token)
        }
    }

    private fun showFloatingButton() {
        if (floatingView != null) return
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        val button = TextView(this).apply {
            text = "Orbit"
            textSize = 14f
            setTextColor(android.graphics.Color.WHITE)
            setPadding(22, 14, 22, 14)
            background = GradientDrawable().apply {
                setColor(android.graphics.Color.rgb(18, 61, 45))
                cornerRadius = 48f
                setStroke(3, android.graphics.Color.rgb(200, 233, 75))
            }
            contentDescription = "Open Orbit AI automation controls"
            setOnClickListener {
                val open = Intent(this@OrbitAccessibilityService, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                startActivity(open)
            }
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            x = 16
            y = 100
        }
        try {
            windowManager?.addView(button, params)
            floatingView = button
        } catch (_: Exception) {
            floatingView = null
        }
    }

    private fun removeFloatingButton() {
        try {
            floatingView?.let { windowManager?.removeView(it) }
        } catch (_: Exception) {
        }
        floatingView = null
    }

    override fun onInterrupt() {
        stopActions()
    }

    override fun onDestroy() {
        stopActions()
        removeFloatingButton()
        if (instance === this) instance = null
        super.onDestroy()
    }
}
