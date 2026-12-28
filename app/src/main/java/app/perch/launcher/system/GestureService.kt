package app.perch.launcher.system

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.view.accessibility.AccessibilityEvent

/** Exists only to perform system actions that apps cannot trigger themselves. Listens to no events. */
class GestureService : AccessibilityService() {
    override fun onServiceConnected() { running = this }
    override fun onUnbind(intent: Intent?): Boolean {
        running = null
        return super.onUnbind(intent)
    }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit
    override fun onInterrupt() = Unit

    companion object {
        private var running: GestureService? = null
        val isEnabled get() = running != null

        /** Returns false when the user has not turned the service on. */
        fun perform(action: Int) = running?.performGlobalAction(action) ?: false
    }
}
