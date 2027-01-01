package com.example.core.engine

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class OnyxTelemetry(
    val batteryPercent: Int = -1,
    val isCharging: Boolean = false,
    val batteryTempC: Float = 0f,
    val storageFreeGb: Double = 0.0,
    val storageTotalGb: Double = 0.0,
    val ramFreeGb: Double = 0.0,
    val ramTotalGb: Double = 0.0,
    val networkType: String = "Offline",
    val mediaVolumePercent: Int = 0,
    val hasTorch: Boolean = false,
    val isTorchOn: Boolean = false,
    val deviceModel: String = "${Build.MANUFACTURER} ${Build.MODEL}",
    val androidVersion: String = "Android ${Build.VERSION.RELEASE}",
    val localTime: String = "",
    val localDate: String = "",
)

/**
 * Reads live Android device telemetry strictly from real platform services.
 */
object OnyxTelemetryProvider {

    fun snapshot(context: Context, isTorchOn: Boolean = false): OnyxTelemetry {
        val batteryIntent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        val batteryPercent = if (level >= 0 && scale > 0) (level * 100 / scale) else -1
        val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL
        val tempTenths = batteryIntent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0
        val tempC = tempTenths / 10f

        val statFs = runCatching { StatFs(Environment.getDataDirectory().path) }.getOrNull()
        val gbDivisor = 1024.0 * 1024.0 * 1024.0
        val storageFreeGb = statFs?.let { (it.availableBytes / gbDivisor) } ?: 0.0
        val storageTotalGb = statFs?.let { (it.totalBytes / gbDivisor) } ?: 0.0

        val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        activityManager?.getMemoryInfo(memInfo)
        val ramFreeGb = memInfo.availMem / gbDivisor
        val ramTotalGb = memInfo.totalMem / gbDivisor

        val networkType = readNetworkType(context)

        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        val mediaVol = audioManager?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: 0
        val mediaMax = audioManager?.getStreamMaxVolume(AudioManager.STREAM_MUSIC)?.coerceAtLeast(1) ?: 1
        val mediaVolumePercent = (mediaVol * 100) / mediaMax

        val hasTorch = findTorchCameraId(context) != null

        val now = Date()
        val timeFmt = SimpleDateFormat("h:mm a", Locale.getDefault())
        val dateFmt = SimpleDateFormat("EEE, MMM d, yyyy", Locale.getDefault())

        return OnyxTelemetry(
            batteryPercent = batteryPercent,
            isCharging = isCharging,
            batteryTempC = tempC,
            storageFreeGb = storageFreeGb,
            storageTotalGb = storageTotalGb,
            ramFreeGb = ramFreeGb,
            ramTotalGb = ramTotalGb,
            networkType = networkType,
            mediaVolumePercent = mediaVolumePercent,
            hasTorch = hasTorch,
            isTorchOn = isTorchOn,
            localTime = timeFmt.format(now),
            localDate = dateFmt.format(now),
        )
    }

    private fun readNetworkType(context: Context): String {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return "Unknown"
        val active = cm.activeNetwork ?: return "Offline"
        val caps = cm.getNetworkCapabilities(active) ?: return "Offline"
        return when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Cellular"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> "VPN"
            else -> "Connected"
        }
    }

    fun findTorchCameraId(context: Context): String? {
        val cm = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager ?: return null
        return runCatching {
            cm.cameraIdList.firstOrNull { id ->
                val chars = cm.getCameraCharacteristics(id)
                val hasFlash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
                val facingBack = chars.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
                hasFlash && facingBack
            }
        }.getOrNull()
    }
}
