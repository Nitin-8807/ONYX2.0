package com.example.core.accessibility

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.Settings

object AccessibilityHelper {
    fun isSettingEnabledInSystem(context: Context): Boolean {
        val expected = ComponentName(context, OnyxScreenControlService::class.java).flattenToString()
        val shortExpected = ComponentName(context, OnyxScreenControlService::class.java).flattenToShortString()
        val enabled = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
        ) ?: return false
        return enabled.split(':').any {
            it.equals(expected, ignoreCase = true) || it.equals(shortExpected, ignoreCase = true)
        }
    }

    fun isEnabled(context: Context): Boolean {
        if (OnyxScreenControlService.isConnected.value) return true
        return isSettingEnabledInSystem(context)
    }

    /**
     * True when the user toggled Accessibility ON, but Android/OEM battery saver killed or unbound the service.
     */
    fun isSettingEnabledButStopped(context: Context): Boolean {
        return isSettingEnabledInSystem(context) && !OnyxScreenControlService.isConnected.value
    }

    fun openAccessibilitySettings(context: Context): Boolean {
        val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }
}
