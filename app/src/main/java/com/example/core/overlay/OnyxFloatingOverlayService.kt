package com.example.core.overlay

import android.Manifest
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.text.InputType
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.WindowManager
import android.view.animation.LinearInterpolator
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.core.accessibility.AccessibilityHelper
import com.example.core.accessibility.OnyxLiveCommandExecutor
import com.example.core.accessibility.OnyxProactiveHint
import com.example.core.accessibility.OnyxScreenControlService
import com.example.core.audio.MicOwner
import com.example.core.audio.OnyxWakeWordManager
import com.example.core.audio.VoiceController
import com.example.core.audio.VoiceMicCoordinator
import com.example.core.engine.OnyxSystemActionExecutor
import com.example.core.engine.OnyxTelemetryProvider
import com.example.core.engine.SafetyFloorAndTaintGuard
import com.example.core.security.SecureKeyStore
import com.example.data.ai.HybridOnyxAiRepository
import com.example.data.local.ConversationLogEntity
import com.example.data.local.JarvisDatabase
import com.example.data.local.LearnedMemoryEntity
import com.example.data.local.PreferencesRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.min

/**
 * System-wide floating 3D Onyx Orb + Expandable Live Chat Box displayed over ANY app.
 *
 * Uses a lightweight custom Canvas 3D orb (tiny RAM footprint for 1–2 GB devices) and
 * toggles FLAG_NOT_FOCUSABLE dynamically so underlying apps keep full touch/keyboard
 * responsiveness while collapsed, and typing works cleanly when the chat box is expanded.
 */
class OnyxFloatingOverlayService : Service() {

    private lateinit var windowManager: WindowManager
    private lateinit var prefsRepo: PreferencesRepository
    private lateinit var database: JarvisDatabase
    private lateinit var aiRepository: HybridOnyxAiRepository

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var streamJob: Job? = null

    private var orbView: View? = null
    private var orbParams: WindowManager.LayoutParams? = null
    private var orbCanvasView: Onyx3DOrbView? = null
    private var miniOrbCanvasView: Onyx3DOrbView? = null

    private var chatPanel: View? = null
    private var chatParams: WindowManager.LayoutParams? = null
    private var messagesContainer: LinearLayout? = null
    private var messagesScroll: ScrollView? = null
    private var inputField: EditText? = null
    private var statusTextView: TextView? = null
    private var activeBubbleView: TextView? = null
    private var micButtonView: Button? = null
    private var proactiveBannerView: LinearLayout? = null
    private var proactiveTextView: TextView? = null
    private var proactiveActionView: TextView? = null
    private var currentProactiveHint: OnyxProactiveHint? = null

    private var wakeWordManager: OnyxWakeWordManager? = null
    private var voiceController: VoiceController? = null
    private var isLiveVoiceOn = false

    private var isExpanded = false
    private var accentColorInt: Int = Color.parseColor("#00E5FF")

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        prefsRepo = PreferencesRepository(this)
        database = JarvisDatabase.getInstance(this)
        aiRepository = HybridOnyxAiRepository(SecureKeyStore(this))

        createNotificationChannel()
        startForeground(NOTIFICATION_ID, buildNotification())
        serviceScope.launch {
            VoiceMicCoordinator.owner.collect { owner ->
                if (owner == MicOwner.MAIN_APP && isLiveVoiceOn) {
                    isLiveVoiceOn = false
                    wakeWordManager?.stopLoop()
                    updateMicButtonVisual(active = false)
                    statusTextView?.text = "Mic moved to Onyx app • Tap 🎤 to resume"
                }
            }
        }
        serviceScope.launch {
            OnyxScreenControlService.isConnected.collect { connected ->
                updateHeaderStatus(connected, OnyxScreenControlService.currentPackage.value)
            }
        }
        serviceScope.launch {
            OnyxScreenControlService.currentPackage.collect { pkg ->
                updateHeaderStatus(OnyxScreenControlService.isConnected.value, pkg)
            }
        }
        serviceScope.launch {
            OnyxScreenControlService.proactiveHint.collect { hint ->
                currentProactiveHint = hint
                updateProactiveBanner(hint)
                orbCanvasView?.setHintPulse(hint != null && !hint.isSafetyNotice)
            }
        }
    }

    private fun updateHeaderStatus(a11yConnected: Boolean, pkg: String) {
        if (isLiveVoiceOn) return
        val enabled = a11yConnected || AccessibilityHelper.isEnabled(applicationContext)
        statusTextView?.apply {
            val appName = pkg.substringAfterLast('.').replaceFirstChar { it.uppercase() }
            text = when {
                enabled && appName.isNotBlank() && pkg != packageName -> "Watching $appName • Safe Mode"
                enabled -> "Live Screen Ctrl ON • Watch Active"
                else -> "Tap here to enable Screen Ctrl"
            }
            setTextColor(Color.parseColor(if (enabled) "#2EE59D" else "#FFB547"))
        }
    }

    private fun updateProactiveBanner(hint: OnyxProactiveHint?) {
        val banner = proactiveBannerView ?: return
        if (hint == null) {
            banner.visibility = View.GONE
            return
        }
        banner.visibility = View.VISIBLE
        proactiveTextView?.text = hint.message
        val accentHex = if (hint.isSafetyNotice) "#FFB547" else "#2EE59D"
        val bgHex = if (hint.isSafetyNotice) "#33FFB547" else "#262EE59D"
        val density = resources.displayMetrics.density
        banner.background = GradientDrawable().apply {
            setColor(Color.parseColor(bgHex))
            cornerRadius = 12f * density
            setStroke((1f * density).toInt(), Color.parseColor(accentHex))
        }
        proactiveTextView?.setTextColor(Color.parseColor(accentHex))
        val actionView = proactiveActionView
        if (!hint.actionLabel.isNullOrBlank() && !hint.command.isNullOrBlank()) {
            actionView?.visibility = View.VISIBLE
            actionView?.text = hint.actionLabel
            actionView?.setOnClickListener {
                val cmd = hint.command
                OnyxScreenControlService.dismissProactiveHint()
                sendOverlayPrompt(cmd)
            }
        } else {
            actionView?.visibility = View.GONE
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_EXPAND -> {
                ensureOrbAttached()
                expandChatBox()
            }
            else -> {
                if (!Settings.canDrawOverlays(this)) {
                    stopSelf()
                    return START_NOT_STICKY
                }
                ensureOrbAttached()
            }
        }
        _isRunning.value = true
        return START_STICKY
    }

    override fun onDestroy() {
        super.onDestroy()
        _isRunning.value = false
        streamJob?.cancel()
        VoiceMicCoordinator.release(MicOwner.FLOATING_OVERLAY)
        wakeWordManager?.release()
        wakeWordManager = null
        voiceController?.release()
        voiceController = null
        orbCanvasView?.stopAnimation()
        miniOrbCanvasView?.stopAnimation()
        removeViewSafely(chatPanel)
        removeViewSafely(orbView)
        chatPanel = null
        orbView = null
        serviceScope.cancel()
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun ensureOrbAttached() {
        if (orbView != null) return

        val density = resources.displayMetrics.density
        fun dp(v: Int): Int = (v * density).toInt()
        // 30% smaller than original 64dp orb
        val orbSize = dp(45)

        val overlayType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val params = WindowManager.LayoutParams(
            orbSize,
            orbSize,
            overlayType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = resources.displayMetrics.widthPixels - orbSize - dp(12)
            y = (resources.displayMetrics.heightPixels * 0.42f).toInt()
        }

        val container = FrameLayout(this)
        val orb = Onyx3DOrbView(this, accentColorInt)
        container.addView(
            orb,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            ),
        )

        val touchSlop = ViewConfiguration.get(this).scaledTouchSlop
        var initialX = 0
        var initialY = 0
        var initialTouchX = 0f
        var initialTouchY = 0f
        var dragged = false

        container.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = params.x
                    initialY = params.y
                    initialTouchX = event.rawX
                    initialTouchY = event.rawY
                    dragged = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - initialTouchX
                    val dy = event.rawY - initialTouchY
                    if (!dragged && (abs(dx) > touchSlop || abs(dy) > touchSlop)) {
                        dragged = true
                    }
                    if (dragged) {
                        val maxX = (resources.displayMetrics.widthPixels - orbSize).coerceAtLeast(0)
                        val maxY = (resources.displayMetrics.heightPixels - orbSize - dp(48)).coerceAtLeast(0)
                        params.x = (initialX + dx.toInt()).coerceIn(0, maxX)
                        params.y = (initialY + dy.toInt()).coerceIn(dp(28), maxY)
                        runCatching { windowManager.updateViewLayout(container, params) }
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!dragged) {
                        if (isExpanded) collapseChatBox() else expandChatBox()
                    } else {
                        // Gently snap orb to nearest left or right edge
                        val screenMid = resources.displayMetrics.widthPixels / 2
                        val maxX = (resources.displayMetrics.widthPixels - orbSize - dp(8)).coerceAtLeast(dp(8))
                        params.x = if (params.x + orbSize / 2 < screenMid) dp(8) else maxX
                        runCatching { windowManager.updateViewLayout(container, params) }
                    }
                    true
                }
                else -> false
            }
        }

        val attached = runCatching {
            windowManager.addView(container, params)
            true
        }.onFailure {
            Log.e(TAG, "Failed to attach floating orb", it)
        }.getOrDefault(false)

        if (attached) {
            orbView = container
            orbParams = params
            orbCanvasView = orb
            orb.startAnimation()
        } else {
            stopSelf()
        }
    }

    private fun expandChatBox() {
        if (isExpanded) return
        isExpanded = true
        orbCanvasView?.setAwakeVisual(true)

        if (chatPanel == null) {
            buildChatPanel()
        }
        val panel = chatPanel ?: return
        val params = chatParams ?: return

        runCatching {
            windowManager.addView(panel, params)
            panel.post {
                inputField?.requestFocus()
            }
        }.onFailure {
            Log.e(TAG, "Failed to attach floating chat box", it)
            isExpanded = false
        }
    }

    private fun collapseChatBox() {
        if (!isExpanded) return
        isExpanded = false
        orbCanvasView?.setAwakeVisual(false)
        inputField?.let { edit ->
            val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            imm.hideSoftInputFromWindow(edit.windowToken, 0)
        }
        removeViewSafely(chatPanel)
    }

    private fun buildChatPanel() {
        val density = resources.displayMetrics.density
        fun dp(v: Int): Int = (v * density).toInt()

        val overlayType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val widthPx = min(resources.displayMetrics.widthPixels - dp(24), dp(360))
        val heightPx = min((resources.displayMetrics.heightPixels * 0.54f).toInt(), dp(460))

        chatParams = WindowManager.LayoutParams(
            widthPx,
            heightPx,
            overlayType,
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            y = dp(76)
            softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#C8081122"))
                cornerRadius = dp(24).toFloat()
                setStroke(dp(1), Color.parseColor("#8800E5FF"))
            }
            elevation = dp(10).toFloat()
        }

        // Header
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(10), dp(10), dp(10))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#33102442"))
                cornerRadii = floatArrayOf(
                    dp(24).toFloat(), dp(24).toFloat(),
                    dp(24).toFloat(), dp(24).toFloat(),
                    0f, 0f, 0f, 0f,
                )
            }
        }

        val miniOrb = Onyx3DOrbView(this, accentColorInt).apply {
            setAwakeVisual(true)
            startAnimation()
        }
        miniOrbCanvasView = miniOrb
        header.addView(miniOrb, LinearLayout.LayoutParams(dp(34), dp(34)))

        val titleCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), 0, dp(6), 0)
        }
        val title = TextView(this).apply {
            text = "ONYX HUD"
            setTextColor(Color.parseColor("#38E8FF"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            letterSpacing = 0.08f
        }
        val a11yOn = AccessibilityHelper.isEnabled(applicationContext)
        val subtitle = TextView(this).apply {
            text = if (a11yOn) "Live Screen Ctrl ON • Vosk Ready" else "Tap here to enable Screen Ctrl"
            setTextColor(Color.parseColor(if (a11yOn) "#2EE59D" else "#FFB547"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            setOnClickListener {
                if (!AccessibilityHelper.isEnabled(applicationContext)) {
                    AccessibilityHelper.openAccessibilitySettings(applicationContext)
                }
            }
        }
        statusTextView = subtitle
        titleCol.addView(title)
        titleCol.addView(subtitle)
        header.addView(titleCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        val openAppBtn = TextView(this).apply {
            text = "Open"
            setTextColor(Color.parseColor("#00E5FF"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setPadding(dp(10), dp(8), dp(10), dp(8))
            setOnClickListener {
                launchMainAppAwake()
                collapseChatBox()
            }
        }
        val closeBtn = TextView(this).apply {
            text = "—"
            setTextColor(Color.parseColor("#D8E4F5"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            setPadding(dp(12), dp(4), dp(12), dp(4))
            setOnClickListener { collapseChatBox() }
        }
        val sleepBtn = TextView(this).apply {
            text = "✕"
            setTextColor(Color.parseColor("#FF7A7A"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setPadding(dp(10), dp(6), dp(10), dp(6))
            setOnClickListener { stopSelf() }
        }
        header.addView(openAppBtn)
        header.addView(closeBtn)
        header.addView(sleepBtn)
        root.addView(header)

        // Messages ScrollView
        val scroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
        }
        val msgContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(10), dp(12), dp(10))
        }
        scroll.addView(msgContainer)
        messagesScroll = scroll
        messagesContainer = msgContainer
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        appendBubble(
            text = "HUD online. Tap 🎤 for silent voice commands, or use quick controls below.",
            isUser = false,
        )

        // Proactive Jarvis Watch suggestion bar (updates live when Accessibility watches screens)
        val proactiveBanner = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            visibility = View.GONE
            setPadding(dp(10), dp(7), dp(8), dp(7))
        }
        val proactiveText = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            setTextColor(Color.parseColor("#2EE59D"))
            maxLines = 2
        }
        val proactiveAction = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.parseColor("#04101D"))
            setPadding(dp(10), dp(5), dp(10), dp(5))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#2EE59D"))
                cornerRadius = dp(10).toFloat()
            }
            visibility = View.GONE
        }
        val proactiveDismiss = TextView(this).apply {
            text = "×"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            setTextColor(Color.parseColor("#9EB4CC"))
            setPadding(dp(8), dp(2), dp(4), dp(2))
            setOnClickListener { OnyxScreenControlService.dismissProactiveHint() }
        }
        proactiveBanner.addView(proactiveText, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        proactiveBanner.addView(
            proactiveAction,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                marginStart = dp(6)
            },
        )
        proactiveBanner.addView(proactiveDismiss)
        proactiveBannerView = proactiveBanner
        proactiveTextView = proactiveText
        proactiveActionView = proactiveAction
        root.addView(
            proactiveBanner,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                setMargins(dp(10), dp(2), dp(10), dp(2))
            },
        )
        updateProactiveBanner(currentProactiveHint)

        // Compact Live Screen Control Bar (#, ↓, ←, ⌂, Read, Form)
        val quickRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10), dp(4), dp(10), dp(6))
        }
        val quickActions = listOf(
            "#" to "toggle_numbers",
            "↓" to "scroll down",
            "←" to "back",
            "⌂" to "home",
            "Read" to "read screen",
            "Form" to "fill form",
        )
        quickActions.forEachIndexed { idx, (label, cmd) ->
            val chip = TextView(this).apply {
                text = label
                gravity = Gravity.CENTER
                setTextColor(Color.parseColor("#38E8FF"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                typeface = Typeface.DEFAULT_BOLD
                setPadding(dp(4), dp(8), dp(4), dp(8))
                background = GradientDrawable().apply {
                    setColor(Color.parseColor("#2438E8FF"))
                    cornerRadius = dp(12).toFloat()
                    setStroke(dp(1), Color.parseColor("#5538E8FF"))
                }
                setOnClickListener {
                    if (cmd == "toggle_numbers") {
                        val next = !OnyxScreenControlService.isNumbersOverlayVisible.value
                        sendOverlayPrompt(if (next) "show numbers" else "hide numbers")
                    } else {
                        sendOverlayPrompt(cmd)
                    }
                }
            }
            val lp = LinearLayout.LayoutParams(0, dp(42), 1f).apply {
                if (idx > 0) marginStart = dp(4)
            }
            quickRow.addView(chip, lp)
        }
        root.addView(quickRow)

        // Input bar
        val inputRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10), dp(8), dp(10), dp(10))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#44101D33"))
                cornerRadii = floatArrayOf(
                    0f, 0f, 0f, 0f,
                    dp(24).toFloat(), dp(24).toFloat(),
                    dp(24).toFloat(), dp(24).toFloat(),
                )
            }
        }

        val micBtn = Button(this).apply {
            text = "🎤"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            setPadding(0, 0, 0, 0)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#2A00E5FF"))
                cornerRadius = dp(18).toFloat()
                setStroke(dp(1), Color.parseColor("#6600E5FF"))
            }
            setOnClickListener {
                toggleOverlayLiveVoice()
            }
        }
        micButtonView = micBtn
        inputRow.addView(micBtn, LinearLayout.LayoutParams(dp(42), dp(42)))

        val edit = EditText(this).apply {
            hint = "Ask Onyx…"
            setHintTextColor(Color.parseColor("#7E95B4"))
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            isSingleLine = true
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            imeOptions = EditorInfo.IME_ACTION_SEND
            setPadding(dp(12), dp(8), dp(12), dp(8))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#AA0D192B"))
                cornerRadius = dp(18).toFloat()
                setStroke(dp(1), Color.parseColor("#55A8B9D1"))
            }
            setOnEditorActionListener { _, actionId, _ ->
                if (actionId == EditorInfo.IME_ACTION_SEND) {
                    sendOverlayPrompt(text.toString())
                    setText("")
                    true
                } else {
                    false
                }
            }
        }
        inputField = edit
        val editLp = LinearLayout.LayoutParams(0, dp(42), 1f).apply {
            marginStart = dp(6)
            marginEnd = dp(6)
        }
        inputRow.addView(edit, editLp)

        val sendBtn = Button(this).apply {
            text = "Send"
            setTextColor(Color.parseColor("#04101D"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            isAllCaps = false
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#00E5FF"))
                cornerRadius = dp(18).toFloat()
            }
            setPadding(dp(10), 0, dp(10), 0)
            setOnClickListener {
                val msg = edit.text.toString()
                if (msg.isNotBlank()) {
                    sendOverlayPrompt(msg)
                    edit.setText("")
                }
            }
        }
        inputRow.addView(sendBtn, LinearLayout.LayoutParams(dp(64), dp(42)))

        root.addView(inputRow)
        chatPanel = root
    }

    private fun toggleOverlayLiveVoice() {
        val hasMic = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO,
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasMic) {
            appendBubble("Grant Microphone permission in Onyx first to use live voice.", isUser = false)
            launchMainAppAwake()
            return
        }

        if (isLiveVoiceOn) {
            isLiveVoiceOn = false
            wakeWordManager?.stopLoop()
            wakeWordManager?.setAwakeMode(false)
            VoiceMicCoordinator.release(MicOwner.FLOATING_OVERLAY)
            updateMicButtonVisual(active = false)
            statusTextView?.text = "Voice paused • Tap 🎤 to listen"
            return
        }

        VoiceMicCoordinator.claim(MicOwner.FLOATING_OVERLAY)
        ensureOverlayVoiceReady()
        isLiveVoiceOn = true
        wakeWordManager?.setAwakeMode(true)
        wakeWordManager?.startLoop()
        updateMicButtonVisual(active = true)
        statusTextView?.text = "Listening live… say \"show numbers\", \"tap 3\", \"scroll down\""
    }

    private fun ensureOverlayVoiceReady() {
        if (wakeWordManager != null) return
        val voice = VoiceController(
            context = applicationContext,
            onSpeakingStateChanged = { speaking -> wakeWordManager?.pauseForSpeech(speaking) },
        )
        voiceController = voice
        wakeWordManager = OnyxWakeWordManager(
            context = applicationContext,
            onWakeDetected = { trailing ->
                isLiveVoiceOn = true
                updateMicButtonVisual(active = true)
                if (!trailing.isNullOrBlank()) sendOverlayPrompt(trailing)
            },
            onCommandHeard = { cmd ->
                sendOverlayPrompt(cmd)
            },
            onSleepDetected = {
                isLiveVoiceOn = false
                wakeWordManager?.stopLoop()
                updateMicButtonVisual(active = false)
                statusTextView?.text = "Sleeping • Tap 🎤 anytime"
                collapseChatBox()
            },
            onPartialText = { partial ->
                if (partial.isNotBlank()) {
                    statusTextView?.text = "Heard: $partial"
                }
            },
            onListeningChanged = { listening ->
                orbCanvasView?.setAwakeVisual(listening || isExpanded)
            },
            onErrorMessage = { msg ->
                statusTextView?.text = msg
            },
            onEngineChanged = { engineLabel ->
                if (isLiveVoiceOn) {
                    statusTextView?.text = "$engineLabel • Listening…"
                }
            },
        )
    }

    private fun updateMicButtonVisual(active: Boolean) {
        val density = resources.displayMetrics.density
        fun dp(v: Int): Int = (v * density).toInt()
        micButtonView?.apply {
            text = if (active) "⏹" else "🎤"
            background = GradientDrawable().apply {
                setColor(Color.parseColor(if (active) "#4418E6A4" else "#2A00E5FF"))
                cornerRadius = dp(18).toFloat()
                setStroke(dp(1), Color.parseColor(if (active) "#CC18E6A4" else "#6600E5FF"))
            }
        }
    }

    private fun sendOverlayPrompt(raw: String) {
        val prompt = raw.trim()
        if (prompt.isEmpty()) return

        if (OnyxWakeWordManager.matchesSleepPhrase(prompt.lowercase())) {
            isLiveVoiceOn = false
            wakeWordManager?.stopLoop()
            updateMicButtonVisual(active = false)
            collapseChatBox()
            return
        }

        val safePrompt = SafetyFloorAndTaintGuard.audit(prompt).sanitizedText
        appendBubble(safePrompt, isUser = true)

        streamJob?.cancel()
        streamJob = serviceScope.launch {
            val prefs = prefsRepo.preferences.first()
            // 1. Live screen, Form Fill, YouTube, Browser & Official Portal commands execute immediately
            val liveResult = OnyxLiveCommandExecutor.tryExecute(
                context = applicationContext,
                rawPrompt = prompt,
                formProfile = prefs.toFormProfile(),
            )
            if (liveResult.handled) {
                appendBubble(liveResult.replySpeech, isUser = false)
                statusTextView?.text = "Live • ${liveResult.intentTag}"
                if (liveResult.needsAccessibility) {
                    AccessibilityHelper.openAccessibilitySettings(applicationContext)
                }
                if (prefs.ttsEnabled) {
                    voiceController?.speak(liveResult.replySpeech)
                }
                return@launch
            }

            val replyBubble = appendBubble("Thinking…", isUser = false)
            activeBubbleView = replyBubble
            statusTextView?.text = "Reasoning…"

            val memories = database.learnedMemoryDao().getAllSnapshot()
            val telemetry = OnyxTelemetryProvider.snapshot(applicationContext, isTorchOn = false)
            var savedTaught = false

            aiRepository.streamCompanionResponse(
                prompt = prompt,
                companion = prefs.selectedCompanion,
                telemetry = telemetry,
                learnedMemories = memories,
                cloudAiMode = prefs.cloudAiMode,
            ).collect { chunk ->
                val text = chunk.accumulatedSpeech.ifBlank { "Connecting…" }
                activeBubbleView?.text = text
                scrollToBottom()

                if (chunk.isComplete) {
                    statusTextView?.text = "Active over any app • ${chunk.intentTag}"
                    chunk.taughtFact?.let { (topic, fact) ->
                        if (!savedTaught) {
                            savedTaught = true
                            val t = SafetyFloorAndTaintGuard.audit(topic).sanitizedText
                            val f = SafetyFloorAndTaintGuard.audit(fact).sanitizedText
                            database.learnedMemoryDao().insert(LearnedMemoryEntity(topic = t, fact = f))
                        }
                    }
                    chunk.systemAction?.let { action ->
                        val autoIntents = setOf(
                            "HARDWARE_TORCH",
                            "SET_TIMER",
                            "SET_ALARM",
                            "VOLUME_CONTROL",
                            "OPEN_PANEL",
                            "OPEN_CAMERA",
                            "MAPS_ROUTE",
                            "WEB_SEARCH",
                        )
                        if (!action.requiresConfirm && !chunk.isSampleCloudNotice && chunk.intentTag in autoIntents) {
                            OnyxSystemActionExecutor.execute(applicationContext, action)
                        }
                    }
                    database.conversationLogDao().insert(
                        ConversationLogEntity(
                            companionName = prefs.selectedCompanion.displayName,
                            prompt = safePrompt,
                            response = chunk.accumulatedSpeech,
                            dslScript = chunk.accumulatedDsl,
                            safetyBadge = chunk.safetySeverity.name,
                        )
                    )
                }
            }
        }
    }

    private fun appendBubble(text: String, isUser: Boolean): TextView {
        val density = resources.displayMetrics.density
        fun dp(v: Int): Int = (v * density).toInt()

        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = if (isUser) Gravity.END else Gravity.START
            setPadding(0, dp(3), 0, dp(3))
        }
        val bubble = TextView(this).apply {
            this.text = text
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setPadding(dp(12), dp(8), dp(12), dp(8))
            maxWidth = dp(260)
            background = GradientDrawable().apply {
                setColor(
                    if (isUser) Color.parseColor("#3300E5FF")
                    else Color.parseColor("#CC14243D")
                )
                cornerRadius = dp(16).toFloat()
                setStroke(
                    dp(1),
                    if (isUser) Color.parseColor("#8800E5FF")
                    else Color.parseColor("#33A8B9D1"),
                )
            }
        }
        row.addView(bubble)
        messagesContainer?.addView(row)
        scrollToBottom()
        return bubble
    }

    private fun scrollToBottom() {
        messagesScroll?.post {
            messagesScroll?.fullScroll(View.FOCUS_DOWN)
        }
    }

    private fun launchMainAppAwake() {
        val launch = Intent(this, MainActivity::class.java).apply {
            action = Intent.ACTION_ASSIST
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra("extra_onyx_start_awake", true)
        }
        runCatching { startActivity(launch) }
    }

    private fun removeViewSafely(view: View?) {
        if (view != null && view.isAttachedToWindow) {
            runCatching { windowManager.removeView(view) }
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java)
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Onyx Floating Orb",
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = "Keeps the draggable Onyx 3D orb floating over other apps."
                setShowBadge(false)
            }
            nm?.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        val openPending = PendingIntent.getActivity(
            this,
            101,
            Intent(this, MainActivity::class.java).apply {
                action = Intent.ACTION_ASSIST
                addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val stopPending = PendingIntent.getService(
            this,
            102,
            Intent(this, OnyxFloatingOverlayService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Onyx Floating 3D Orb")
            .setContentText("Tap orb on screen to chat over any app.")
            .setOngoing(true)
            .setContentIntent(openPending)
            .addAction(0, "Stop", stopPending)
            .build()
    }

    companion object {
        private const val TAG = "OnyxOverlaySvc"
        private const val CHANNEL_ID = "onyx_floating_orb_channel"
        private const val NOTIFICATION_ID = 4201

        const val ACTION_START = "com.example.action.OVERLAY_START"
        const val ACTION_STOP = "com.example.action.OVERLAY_STOP"
        const val ACTION_EXPAND = "com.example.action.OVERLAY_EXPAND"

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()
    }
}

/**
 * Lightweight animated 3D-styled obsidian sphere orb with orbital rings for system overlay.
 */
private class Onyx3DOrbView(
    context: Context,
    private val accentColor: Int,
) : View(context) {

    private var angleDeg = 0f
    private var awake = false
    private var hintPulse = false
    private var animator: ValueAnimator? = null

    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val arcRect = RectF()

    fun setAwakeVisual(isAwake: Boolean) {
        awake = isAwake
        alpha = if (isAwake || hintPulse) 0.88f else 0.58f
        invalidate()
    }

    fun setHintPulse(active: Boolean) {
        hintPulse = active
        alpha = if (awake || hintPulse) 0.88f else 0.58f
        invalidate()
    }

    init {
        alpha = 0.58f
    }

    fun startAnimation() {
        if (animator?.isRunning == true) return
        animator = ValueAnimator.ofFloat(0f, 360f).apply {
            duration = 3_600L
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener {
                angleDeg = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    fun stopAnimation() {
        animator?.cancel()
        animator = null
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f
        val cy = height / 2f
        val r = min(cx, cy) * 0.90f
        if (r <= 0f) return

        val activeGlow = when {
            awake -> Color.parseColor("#18E6A4")
            hintPulse -> Color.parseColor("#FFB547")
            else -> accentColor
        }

        // Translucent 3D obsidian sphere body
        fillPaint.shader = RadialGradient(
            cx - r * 0.25f,
            cy - r * 0.28f,
            r * 1.1f,
            intArrayOf(
                Color.parseColor("#88213C66"),
                Color.parseColor("#660B162B"),
                Color.parseColor("#44040914"),
            ),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawCircle(cx, cy, r * 0.82f, fillPaint)
        fillPaint.shader = null

        // Subtle translucent outer border glow
        ringPaint.color = activeGlow
        ringPaint.alpha = if (awake) 205 else 135
        ringPaint.strokeWidth = r * 0.08f
        canvas.drawCircle(cx, cy, r * 0.86f, ringPaint)

        // Orbiting 3D arc
        val orbitR = r * 0.64f
        arcRect.set(cx - orbitR, cy - orbitR, cx + orbitR, cy + orbitR)
        ringPaint.strokeWidth = r * 0.07f
        ringPaint.alpha = if (awake) 225 else 160
        canvas.drawArc(arcRect, angleDeg, 115f, false, ringPaint)
        canvas.drawArc(arcRect, angleDeg + 180f, 90f, false, ringPaint)

        // Inner glowing core dot
        fillPaint.color = activeGlow
        fillPaint.alpha = if (awake) 230 else 165
        canvas.drawCircle(cx, cy, r * 0.2f, fillPaint)
    }
}
