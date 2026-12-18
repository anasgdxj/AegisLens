package com.example.accessibility

import android.accessibilityservice.AccessibilityService
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.widget.TextView
import com.example.R

class AegisAppGuardService : AccessibilityService() {
    private var guardView: TextView? = null
    private var guardedPackage: String? = null
    private var visualShieldView: VisualShieldOverlayView? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        activeService = this
    }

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

    private fun renderPatches(patches: List<VisualShieldPatch>) {
        if (patches.isEmpty()) {
            val current = visualShieldView ?: return
            current.clearPatches()
            runCatching { getSystemService(WindowManager::class.java).removeView(current) }
            visualShieldView = null
            return
        }

        val view = visualShieldView ?: VisualShieldOverlayView(this).also { overlay ->
            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT
            ).apply { gravity = Gravity.TOP or Gravity.START }
            runCatching {
                getSystemService(WindowManager::class.java).addView(overlay, params)
                visualShieldView = overlay
            }.onFailure {
                patches.forEach { patch -> if (!patch.bitmap.isRecycled) patch.bitmap.recycle() }
            }
        }
        if (visualShieldView === view) view.submitPatches(patches)
    }

    override fun onInterrupt() {
        removeGuard()
        renderPatches(emptyList())
        stopService(android.content.Intent(this, com.example.vpn.AegisVisualShieldService::class.java))
    }

    override fun onDestroy() {
        removeGuard()
        renderPatches(emptyList())
        if (activeService === this) activeService = null
        stopService(android.content.Intent(this, com.example.vpn.AegisVisualShieldService::class.java))
        super.onDestroy()
    }

    companion object {
        @Volatile private var activeService: AegisAppGuardService? = null
        private val mainHandler = Handler(Looper.getMainLooper())

        fun renderVisualPatches(patches: List<VisualShieldPatch>) {
            mainHandler.post {
                val service = activeService
                if (service == null) {
                    patches.forEach { if (!it.bitmap.isRecycled) it.bitmap.recycle() }
                } else {
                    service.renderPatches(patches)
                }
            }
        }

        const val PREFS = "external_app_guard"
        const val KEY_BLOCKED_PACKAGES = "blocked_packages"
    }
}