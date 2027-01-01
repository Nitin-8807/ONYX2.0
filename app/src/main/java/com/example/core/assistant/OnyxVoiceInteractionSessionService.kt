package com.example.core.assistant

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.service.voice.VoiceInteractionSession
import android.service.voice.VoiceInteractionSessionService
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import com.example.MainActivity

/**
 * System-level VoiceInteractionSessionService triggered when the user invokes
 * Onyx via the Android default assistant gesture or power-button shortcut.
 * Renders a lightweight native overlay card over any app without requiring
 * SYSTEM_ALERT_WINDOW, and launches Onyx in Awake-Until-Sleep + Floating 3D mode.
 */
class OnyxVoiceInteractionSessionService : VoiceInteractionSessionService() {
    override fun onNewSession(args: Bundle?): VoiceInteractionSession {
        return OnyxVoiceInteractionSession(this)
    }
}

private class OnyxVoiceInteractionSession(
    context: Context,
) : VoiceInteractionSession(context) {

    override fun onCreateContentView(): View {
        val density = context.resources.displayMetrics.density
        fun dp(v: Int): Int = (v * density).toInt()

        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.BOTTOM
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            )
            setPadding(dp(16), dp(12), dp(16), dp(24))
        }

        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#EE0B1426"))
                cornerRadius = dp(24).toFloat()
                setStroke(dp(1), Color.parseColor("#8000E5FF"))
            }
            setPadding(dp(20), dp(18), dp(20), dp(18))
        }

        val title = TextView(context).apply {
            text = "ONYX • Awake"
            setTextColor(Color.parseColor("#00E5FF"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
        }

        val subtitle = TextView(context).apply {
            text = "Open the Floating 3D Onyx Chat Box to speak hands-free until you say \"sleep\"."
            setTextColor(Color.parseColor("#D8E4F5"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setPadding(0, dp(6), 0, dp(14))
        }

        val actions = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
        }

        val dismissBtn = Button(context).apply {
            text = "Sleep"
            setTextColor(Color.parseColor("#A8B9D1"))
            setBackgroundColor(Color.TRANSPARENT)
            setOnClickListener { hide() }
        }

        val openBtn = Button(context).apply {
            text = "Open 3D Onyx"
            setTextColor(Color.parseColor("#04101D"))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#00E5FF"))
                cornerRadius = dp(18).toFloat()
            }
            setPadding(dp(18), dp(8), dp(18), dp(8))
            setOnClickListener {
                val launch = Intent(context, MainActivity::class.java).apply {
                    action = Intent.ACTION_ASSIST
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    putExtra(EXTRA_START_AWAKE, true)
                }
                context.startActivity(launch)
                hide()
            }
        }

        actions.addView(dismissBtn)
        actions.addView(openBtn)
        card.addView(title)
        card.addView(subtitle)
        card.addView(actions)
        root.addView(card)
        return root
    }

    companion object {
        const val EXTRA_START_AWAKE = "extra_onyx_start_awake"
    }
}
