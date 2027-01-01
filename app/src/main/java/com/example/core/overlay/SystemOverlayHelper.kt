package com.example.core.overlay

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.ContextCompat

/**
 * Helper to check/request Android's "Display over other apps" permission and
 * start/stop the system-wide floating 3D Onyx orb service.
 */
object SystemOverlayHelper {

    fun canDrawOverlays(context: Context): Boolean {
        return Settings.canDrawOverlays(context)
    }

    fun openOverlayPermissionSettings(context: Context): Boolean {
        val packageIntent = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:${context.packageName}"),
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (runCatching { context.startActivity(packageIntent) }.isSuccess) {
            return true
        }
        val fallback = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching { context.startActivity(fallback) }.isSuccess
    }

    fun startOverlay(context: Context): Boolean {
        if (!canDrawOverlays(context)) return false
        val intent = Intent(context, OnyxFloatingOverlayService::class.java).apply {
            action = OnyxFloatingOverlayService.ACTION_START
        }
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                ContextCompat.startForegroundService(context, intent)
            } else {
                context.startService(intent)
            }
            true
        }.getOrDefault(false)
    }

    fun stopOverlay(context: Context) {
        val intent = Intent(context, OnyxFloatingOverlayService::class.java).apply {
            action = OnyxFloatingOverlayService.ACTION_STOP
        }
        runCatching { context.stopService(intent) }
    }

    /**
     * Checks whether Onyx is exempted from Doze/battery killing so the floating orb
     * and Accessibility screen watcher keep running reliably in the background.
     */
    fun isIgnoringBatteryOptimizations(context: Context): Boolean {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? android.os.PowerManager
            ?: return false
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            runCatching { pm.isIgnoringBatteryOptimizations(context.packageName) }.getOrDefault(false)
        } else {
            true
        }
    }

    /**
     * Opens the system Battery Optimization list (zero restricted permission needed, Play-compliant).
     */
    fun openBatteryOptimizationSettings(context: Context): Boolean {
        val listIntent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (runCatching { context.startActivity(listIntent) }.isSuccess) {
            return true
        }
        val appDetails = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.parse("package:${context.packageName}"),
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching { context.startActivity(appDetails) }.isSuccess
    }
}
