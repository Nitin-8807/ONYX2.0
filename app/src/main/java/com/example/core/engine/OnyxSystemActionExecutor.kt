package com.example.core.engine

import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.provider.AlarmClock
import android.provider.MediaStore
import android.provider.Settings

sealed class OnyxSystemAction(val label: String, val requiresConfirm: Boolean = false) {
    data class OpenSettings(val action: String, val panelName: String) :
        OnyxSystemAction("Open $panelName")
    data class ToggleTorch(val enable: Boolean) :
        OnyxSystemAction(if (enable) "Turn Torch On" else "Turn Torch Off")
    data class AdjustVolume(val direction: Int, val displayLabel: String) :
        OnyxSystemAction(displayLabel)
    data class SetTimer(val seconds: Int, val message: String) :
        OnyxSystemAction("Set ${formatDuration(seconds)} Timer")
    data class SetAlarm(val hour: Int, val minute: Int, val message: String) :
        OnyxSystemAction("Set Alarm %02d:%02d".format(hour, minute))
    data class OpenCamera(val note: String = "Open Camera") :
        OnyxSystemAction(note)
    data class WebSearch(val query: String) :
        OnyxSystemAction("Search \"$query\"")
    data class OpenMaps(val query: String) :
        OnyxSystemAction("Navigate to $query")
    data class OpenDialer(val number: String) :
        OnyxSystemAction("Open Dialer", requiresConfirm = true)
    data class ComposeSms(val body: String, val recipient: String = "") :
        OnyxSystemAction(if (recipient.isNotBlank()) "Draft SMS to $recipient" else "Draft SMS", requiresConfirm = true)
}

data class ActionExecutionResult(
    val success: Boolean,
    val message: String,
    val newTorchState: Boolean? = null,
)

private fun formatDuration(seconds: Int): String {
    return when {
        seconds >= 3600 -> "${seconds / 3600}h ${(seconds % 3600) / 60}m".replace(" 0m", "")
        seconds >= 60 -> "${seconds / 60}m"
        else -> "${seconds}s"
    }
}

/**
 * Executes real Android intents and safe device controls without bypassing user approval.
 */
object OnyxSystemActionExecutor {

    private val allowedSettingsActions = setOf(
        Settings.ACTION_SETTINGS,
        Settings.ACTION_WIFI_SETTINGS,
        Settings.ACTION_BLUETOOTH_SETTINGS,
        Settings.ACTION_BATTERY_SAVER_SETTINGS,
        Settings.ACTION_DISPLAY_SETTINGS,
        Settings.ACTION_SOUND_SETTINGS,
        Settings.ACTION_INTERNAL_STORAGE_SETTINGS,
        Settings.ACTION_APPLICATION_SETTINGS,
        Settings.ACTION_ACCESSIBILITY_SETTINGS,
        Settings.ACTION_LOCATION_SOURCE_SETTINGS,
        Settings.ACTION_NFC_SETTINGS,
    )

    private fun sanitizePayload(raw: String, maxLen: Int = 240): String =
        raw.replace(Regex("[\\p{Cntrl}]"), " ").trim().take(maxLen)

    fun execute(context: Context, action: OnyxSystemAction): ActionExecutionResult {
        return when (action) {
            is OnyxSystemAction.OpenSettings -> {
                if (action.action !in allowedSettingsActions) {
                    return ActionExecutionResult(false, "Blocked unsupported settings action.")
                }
                launchIntent(
                    context = context,
                    intent = Intent(action.action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    successMsg = "Opened ${action.panelName}.",
                    failMsg = "${action.panelName} panel is unavailable on this device.",
                )
            }

            is OnyxSystemAction.ToggleTorch -> toggleTorch(context, action.enable)

            is OnyxSystemAction.AdjustVolume -> {
                val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                    ?: return ActionExecutionResult(false, "Audio service unavailable.")
                val flag = AudioManager.FLAG_SHOW_UI
                when {
                    action.direction > 0 -> {
                        am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, flag)
                        ActionExecutionResult(true, "Raised media volume.")
                    }
                    action.direction < 0 -> {
                        am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, flag)
                        ActionExecutionResult(true, "Lowered media volume.")
                    }
                    else -> {
                        am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_TOGGLE_MUTE, flag)
                        ActionExecutionResult(true, "Toggled media mute.")
                    }
                }
            }

            is OnyxSystemAction.SetTimer -> launchIntent(
                context = context,
                intent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
                    putExtra(AlarmClock.EXTRA_LENGTH, action.seconds.coerceIn(1, 86400))
                    putExtra(AlarmClock.EXTRA_MESSAGE, sanitizePayload(action.message, 80))
                    putExtra(AlarmClock.EXTRA_SKIP_UI, false)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                },
                successMsg = "Timer ready for ${formatDuration(action.seconds.coerceIn(1, 86400))}.",
                failMsg = "No clock app available to start a timer.",
            )

            is OnyxSystemAction.SetAlarm -> launchIntent(
                context = context,
                intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
                    putExtra(AlarmClock.EXTRA_HOUR, action.hour.coerceIn(0, 23))
                    putExtra(AlarmClock.EXTRA_MINUTES, action.minute.coerceIn(0, 59))
                    putExtra(AlarmClock.EXTRA_MESSAGE, sanitizePayload(action.message, 80))
                    putExtra(AlarmClock.EXTRA_SKIP_UI, false)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                },
                successMsg = "Alarm staged for %02d:%02d.".format(action.hour.coerceIn(0, 23), action.minute.coerceIn(0, 59)),
                failMsg = "No clock app available to set an alarm.",
            )

            is OnyxSystemAction.OpenCamera -> launchIntent(
                context = context,
                intent = Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                successMsg = "Camera launched.",
                failMsg = "Camera app unavailable on this device.",
            )

            is OnyxSystemAction.WebSearch -> {
                val safeQuery = sanitizePayload(action.query, 200)
                if (safeQuery.isEmpty()) return ActionExecutionResult(false, "Empty search query.")
                val encoded = Uri.encode(safeQuery)
                launchIntent(
                    context = context,
                    intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=$encoded"))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    successMsg = "Opened web search for \"$safeQuery\".",
                    failMsg = "No browser app available.",
                )
            }

            is OnyxSystemAction.OpenMaps -> {
                val safeQuery = sanitizePayload(action.query, 160)
                if (safeQuery.isEmpty()) return ActionExecutionResult(false, "Empty maps destination.")
                val encoded = Uri.encode(safeQuery)
                launchIntent(
                    context = context,
                    intent = Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=$encoded"))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    successMsg = "Opened Maps for \"$safeQuery\".",
                    failMsg = "No Maps app installed.",
                )
            }

            is OnyxSystemAction.OpenDialer -> {
                val safeDigits = action.number.filter { it in '0'..'9' || it == '+' || it == '*' || it == '#' }.take(20)
                launchIntent(
                    context = context,
                    intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:$safeDigits"))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    successMsg = "Opened dialer with ${safeDigits.ifBlank { "keypad" }}.",
                    failMsg = "Dialer app unavailable.",
                )
            }

            is OnyxSystemAction.ComposeSms -> {
                val safeDigits = action.recipient.filter { it in '0'..'9' || it == '+' }.take(20)
                val safeBody = sanitizePayload(action.body, 300)
                launchIntent(
                    context = context,
                    intent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:$safeDigits")).apply {
                        if (safeBody.isNotBlank()) putExtra("sms_body", safeBody)
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    },
                    successMsg = if (safeDigits.isNotBlank()) {
                        "Opened SMS composer for $safeDigits for your approval."
                    } else {
                        "Opened SMS composer for your approval."
                    },
                    failMsg = "Messaging app unavailable.",
                )
            }
        }
    }

    private fun toggleTorch(context: Context, enable: Boolean): ActionExecutionResult {
        val cm = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
            ?: return ActionExecutionResult(false, "Camera hardware service unavailable.")
        val camId = OnyxTelemetryProvider.findTorchCameraId(context)
            ?: return ActionExecutionResult(false, "No rear flash hardware detected on this device.", newTorchState = false)
        return runCatching {
            cm.setTorchMode(camId, enable)
            ActionExecutionResult(
                success = true,
                message = if (enable) "Flashlight turned ON." else "Flashlight turned OFF.",
                newTorchState = enable,
            )
        }.getOrElse { err ->
            ActionExecutionResult(false, "Could not toggle flashlight: ${err.localizedMessage ?: "hardware busy"}.")
        }
    }

    private fun launchIntent(
        context: Context,
        intent: Intent,
        successMsg: String,
        failMsg: String,
    ): ActionExecutionResult {
        return runCatching {
            context.startActivity(intent)
            ActionExecutionResult(true, successMsg)
        }.getOrElse {
            // Fallback to main Settings for settings actions
            if (intent.action?.startsWith("android.settings.") == true) {
                val fallback = runCatching {
                    context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
                if (fallback.isSuccess) {
                    return ActionExecutionResult(true, "Opened main Settings panel.")
                }
            }
            ActionExecutionResult(false, failMsg)
        }
    }
}
