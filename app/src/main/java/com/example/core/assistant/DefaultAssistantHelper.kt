package com.example.core.assistant

import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings

/**
 * Helper to check and open Android's official Default Digital Assistant settings.
 */
object DefaultAssistantHelper {

    fun isDefaultAssistant(context: Context): Boolean {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val roleManager = context.getSystemService(RoleManager::class.java)
                roleManager?.isRoleHeld(RoleManager.ROLE_ASSISTANT) == true
            } else {
                val setting = Settings.Secure.getString(context.contentResolver, "assistant")
                setting?.startsWith(context.packageName) == true
            }
        }.getOrDefault(false)
    }

    fun openAssistantSettings(context: Context): Boolean {
        val candidates = listOf(
            Intent(Settings.ACTION_VOICE_INPUT_SETTINGS),
            Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS),
            Intent(Settings.ACTION_SETTINGS),
        )
        for (intent in candidates) {
            val resolved = intent.apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
            if (runCatching { context.startActivity(resolved) }.isSuccess) {
                return true
            }
        }
        return false
    }
}
