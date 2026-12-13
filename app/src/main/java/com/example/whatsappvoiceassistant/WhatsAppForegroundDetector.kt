
package com.example.whatsappvoiceassistant

import android.app.AppOpsManager
import android.app.usage.UsageStatsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageEvents.Event
import android.content.Context
import android.os.Build
import android.os.PowerManager
import android.app.KeyguardManager
import android.os.Process

class WhatsAppForegroundDetector(
    private val context: Context
) {

    companion object {
        private const val WHATSAPP_PACKAGE = "com.whatsapp"
        private const val LOOKBACK_TIME = 24 * 60 * 60 * 1000L
    }

    fun hasUsageAccess(): Boolean {

        val appOpsManager =
            context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager

        val mode = appOpsManager.checkOpNoThrow(
            AppOpsManager.OPSTR_GET_USAGE_STATS,
            Process.myUid(),
            context.packageName
        )

        return mode == AppOpsManager.MODE_ALLOWED
    }

    fun isWhatsAppForeground(): Boolean {

        if (!hasUsageAccess()) return false

        val powerManager =
            context.getSystemService(Context.POWER_SERVICE) as PowerManager

        if (!powerManager.isInteractive) return false

        val keyguardManager =
            context.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager

        if (keyguardManager.isKeyguardLocked) return false

        val usageStatsManager =
            context.getSystemService(Context.USAGE_STATS_SERVICE)
                    as UsageStatsManager

        val endTime = System.currentTimeMillis()
        val startTime = endTime - LOOKBACK_TIME

        val events = usageStatsManager.queryEvents(startTime, endTime)
        val event = UsageEvents.Event()

        var foregroundPackage: String? = null

        while (events.hasNextEvent()) {

            events.getNextEvent(event)

            val packageName = event.packageName ?: continue

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {

                when (event.eventType) {

                    Event.ACTIVITY_RESUMED -> {
                        foregroundPackage = packageName
                    }

                    Event.ACTIVITY_PAUSED -> {
                        if (foregroundPackage == packageName) {
                            foregroundPackage = null
                        }
                    }
                }

            } else {

                when (event.eventType) {

                    Event.MOVE_TO_FOREGROUND -> {
                        foregroundPackage = packageName
                    }

                    Event.MOVE_TO_BACKGROUND -> {
                        if (foregroundPackage == packageName) {
                            foregroundPackage = null
                        }
                    }
                }
            }
        }

        return foregroundPackage == WHATSAPP_PACKAGE
    }

    fun testForegroundStatus(): String {
        return if (isWhatsAppForeground()) {
            "WhatsApp is in foreground"
        } else {
            "WhatsApp is not in foreground"
        }
    }
}
