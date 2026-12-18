package com.example.accessibility

import android.accessibilityservice.AccessibilityService
import android.graphics.PixelFormat
import android.view.Gravity
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.widget.TextView
import com.example.R

class AegisAppGuardService : AccessibilityService() {
    private var guardView: TextView? = null
    private var guardedPackage: String? = null

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
            event?.eventType != AccessibilityEvent.TYPE_WINDOWS_CHANGED
        ) return
        val packageName = event.packageName?.toString() ?: return
        if (packageName == this.packageName) {
            removeGuard()
            return
        }
        val blocked = getSharedPreferences(PREFS, MODE_PRIVATE)
            .getStringSet(KEY_BLOCKED_PACKAGES, emptySet()).orEmpty()
        if (packageName in blocked) showGuard() else removeGuard()
    }

    private fun showGuard() {
        if (guardView != null) return
        val view = TextView(this).apply {
            text = getString(R.string.app_guard_blocked_message)
            textSize = 20f
            gravity = Gravity.CENTER
            setTextColor(0xFFFFFFFF.toInt())
            setBackgroundColor(0xFF101820.toInt())
            setPadding(36, 36, 36, 36)
            isClickable = true
            isFocusable = true
            setOnClickListener { performGlobalAction(GLOBAL_ACTION_HOME) }
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_INSET_DECOR,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.CENTER }
        runCatching {
            getSystemService(WindowManager::class.java).addView(view, params)
            guardView = view
        }
    }

    private fun removeGuard() {
        val view = guardView ?: return
        runCatching { getSystemService(WindowManager::class.java).removeView(view) }
        guardView = null
    }

    override fun onInterrupt() = removeGuard()

    override fun onDestroy() {
        removeGuard()
        super.onDestroy()
    }

    companion object {
        const val PREFS = "external_app_guard"
        const val KEY_BLOCKED_PACKAGES = "blocked_packages"
    }
}