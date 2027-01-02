package com.example.core.overlay

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.util.Log
import com.example.data.local.PreferencesRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Auto-resumes Onyx's floating hologram orb & proactive device monitor after reboot
 * or app update ONLY if the user previously enabled the overlay and permission is granted.
 */
class OnyxBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_MY_PACKAGE_REPLACED) {
            return
        }
        val appContext = context.applicationContext
        if (!Settings.canDrawOverlays(appContext)) return

        val pendingResult = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val prefs = PreferencesRepository(appContext).preferences.first()
                if (prefs.systemOverlayAutoStart) {
                    SystemOverlayHelper.startOverlay(appContext)
                    Log.i(TAG, "Auto-started Onyx floating orb on $action")
                }
            } catch (e: Exception) {
                Log.w(TAG, "Could not auto-start Onyx floating orb on $action", e)
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        private const val TAG = "OnyxBootReceiver"
    }
}
