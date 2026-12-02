package ru.proektor.mediahub

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import ru.proektor.mediahub.data.Prefs

class AutostartAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        if (!Prefs(this).autostart) return
        if (SystemClock.elapsedRealtime() > BOOT_WINDOW_MS) return

        Handler(Looper.getMainLooper()).postDelayed({
            startActivity(
                Intent(this, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }, START_DELAY_MS)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    override fun onInterrupt() = Unit

    companion object {
        private const val BOOT_WINDOW_MS = 5 * 60_000L
        private const val START_DELAY_MS = 5_000L

        fun isEnabled(context: Context): Boolean {
            val resolver = context.contentResolver
            val enabled = Settings.Secure.getInt(
                resolver,
                Settings.Secure.ACCESSIBILITY_ENABLED,
                0
            ) == 1
            if (!enabled) return false

            val services = Settings.Secure.getString(
                resolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ).orEmpty()
            val component = ComponentName(context, AutostartAccessibilityService::class.java)
                .flattenToString()

            return services.split(':').any { it.equals(component, ignoreCase = true) }
        }
    }
}
