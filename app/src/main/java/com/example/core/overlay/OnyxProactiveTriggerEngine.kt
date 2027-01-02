package com.example.core.overlay

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.BatteryManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Lightweight background trigger engine inspired by Ultron-Vision:
 * - Monitors charger connect/disconnect & low battery (<15%) transitions
 * - Monitors live network online/offline transitions
 * Zero polling, zero wake locks, minimal RAM overhead for 1–2 GB devices.
 */
class OnyxProactiveTriggerEngine(
    private val context: Context,
    private val onAlert: (message: String, shouldSpeak: Boolean) -> Unit,
) {
    private var batteryReceiver: BroadcastReceiver? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    private var lastChargingState: Boolean? = null
    private var lastLowBatteryAlerted = false

    fun start() {
        registerBatteryMonitor()
        registerNetworkMonitor()
    }

    fun stop() {
        batteryReceiver?.let { receiver ->
            runCatching { context.unregisterReceiver(receiver) }
        }
        batteryReceiver = null
        networkCallback?.let { cb ->
            runCatching {
                context.getSystemService(ConnectivityManager::class.java)
                    ?.unregisterNetworkCallback(cb)
            }
        }
        networkCallback = null
    }

    private fun registerBatteryMonitor() {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                intent ?: return
                val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
                val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
                val pct = if (level >= 0 && scale > 0) (level * 100) / scale else return
                val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
                val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                    status == BatteryManager.BATTERY_STATUS_FULL

                if (lastChargingState != null && lastChargingState != charging) {
                    val msg = if (charging) "Charger connected ($pct%)." else "Charger disconnected ($pct%)."
                    _latestAlert.value = msg
                    onAlert(msg, false)
                }
                lastChargingState = charging

                if (pct in 1..14 && !charging && !lastLowBatteryAlerted) {
                    lastLowBatteryAlerted = true
                    val alert = "Battery low alert: only $pct% left."
                    _latestAlert.value = alert
                    onAlert(alert, true)
                } else if (pct >= 25 || charging) {
                    lastLowBatteryAlerted = false
                }
            }
        }
        batteryReceiver = receiver
        runCatching {
            context.registerReceiver(receiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }
    }

    private fun registerNetworkMonitor() {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return
        val initialOnline = cm.getNetworkCapabilities(cm.activeNetwork)
            ?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
        _isOnline.value = initialOnline

        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                if (!_isOnline.value) {
                    _isOnline.value = true
                    val msg = "Network online — Cloud Gemini ready."
                    _latestAlert.value = msg
                    onAlert(msg, false)
                }
            }

            override fun onLost(network: Network) {
                val stillOnline = cm.getNetworkCapabilities(cm.activeNetwork)
                    ?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
                if (_isOnline.value && !stillOnline) {
                    _isOnline.value = false
                    val msg = "Network offline — switched to Local Brain."
                    _latestAlert.value = msg
                    onAlert(msg, false)
                }
            }
        }
        networkCallback = callback
        runCatching { cm.registerDefaultNetworkCallback(callback) }
    }

    companion object {
        private val _latestAlert = MutableStateFlow<String?>(null)
        val latestAlert: StateFlow<String?> = _latestAlert.asStateFlow()

        private val _isOnline = MutableStateFlow(true)
        val isOnline: StateFlow<Boolean> = _isOnline.asStateFlow()

        fun clearAlert() {
            _latestAlert.value = null
        }
    }
}
