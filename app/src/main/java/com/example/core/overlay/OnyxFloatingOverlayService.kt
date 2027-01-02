package com.example.core.overlay

import android.Manifest
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.content.res.Configuration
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
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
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
import com.example.core.accessibility.VoiceApprovalDecision
import com.example.core.accessibility.VoiceApprovalHelper
import com.example.core.audio.MicOwner
import com.example.core.audio.OnyxWakeWordManager
import com.example.core.audio.VoiceController
import com.example.core.audio.VoiceMicCoordinator
import com.example.core.engine.OnyxSystemAction
import com.example.core.engine.OnyxSystemActionExecutor
import com.example.core.engine.OnyxTelemetryProvider
import com.example.core.engine.SafetyFloorAndTaintGuard
import com.example.core.security.SecureKeyStore
import com.example.core.security.ensureFirebaseInitialized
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
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sin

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
    private var orbToastView: TextView? = null
    private var orbToastParams: WindowManager.LayoutParams? = null
    private val hideToastRunnable = Runnable { hideOrbPill() }

    private var wakeWordManager: OnyxWakeWordManager? = null
    private var voiceController: VoiceController? = null
    private var triggerEngine: OnyxProactiveTriggerEngine? = null
    private var isLiveVoiceOn = false
    private var isBackgroundWakeArmed = false
    private var explicitlyStopped = false
    private var pendingConfirmAction: OnyxSystemAction? = null
    private var pendingConfirmBtn: TextView? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private var lastOrbTapMs = 0L
    private val singleTapVoiceRunnable = Runnable {
        toggleOverlayLiveVoice()
    }

    private var isExpanded = false
    private var accentColorInt: Int = Color.parseColor("#00E5FF")

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        prefsRepo = PreferencesRepository(this)
        database = JarvisDatabase.getInstance(this)
        ensureFirebaseInitialized(applicationContext)
        aiRepository = HybridOnyxAiRepository(SecureKeyStore(this), applicationContext)

        createNotificationChannel()
        startForegroundSafely()
        triggerEngine = OnyxProactiveTriggerEngine(
            context = applicationContext,
            onAlert = { msg, shouldSpeak ->
                mainHandler.post {
                    statusTextView?.text = msg
                    if (isExpanded) {
                        appendBubble(msg, isUser = false)
                    }
                    orbCanvasView?.setOrbVisualState(OnyxOrbState.HINT)
                    if (!isExpanded) {
                        showOrbPill(msg, accentHex = "#FFC107", durationMs = 4_200L) {
                            expandChatBox()
                        }
                    }
                    if (shouldSpeak) {
                        serviceScope.launch {
                            val prefs = prefsRepo.preferences.first()
                            if (prefs.ttsEnabled) {
                                ensureOverlayVoiceReady()
                                voiceController?.speak(msg)
                            }
                        }
                    }
                }
            },
        ).also { it.start() }
        serviceScope.launch {
            VoiceMicCoordinator.owner.collect { owner ->
                when (owner) {
                    MicOwner.MAIN_APP -> {
                        if (isLiveVoiceOn || isBackgroundWakeArmed || wakeWordManager != null) {
                            isLiveVoiceOn = false
                            isBackgroundWakeArmed = false
                            wakeWordManager?.releaseAudioForHandoff()
                            updateMicButtonVisual(active = false)
                            statusTextView?.text = "Mic active in Onyx app"
                        }
                    }
                    MicOwner.NONE -> {
                        if (!explicitlyStopped && !isLiveVoiceOn && !isBackgroundWakeArmed) {
                            maybeStartBackgroundWakeWord()
                        }
                    }
                    MicOwner.FLOATING_OVERLAY -> Unit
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
                if (hint != null && !isExpanded && !hint.isSafetyNotice) {
                    val label = if (!hint.actionLabel.isNullOrBlank()) "${hint.actionLabel} • ${hint.message.take(28)}" else hint.message.take(36)
                    showOrbPill(label, accentHex = "#2EE59D", durationMs = 4_800L) {
                        val cmd = hint.command
                        if (!cmd.isNullOrBlank()) {
                            OnyxScreenControlService.dismissProactiveHint()
                            sendOverlayPrompt(cmd)
                        } else {
                            expandChatBox()
                        }
                    }
                }
            }
        }
    }

    private fun updateHeaderStatus(a11yConnected: Boolean, pkg: String) {
        if (isLiveVoiceOn) return
        val stoppedByOs = !a11yConnected && AccessibilityHelper.isSettingEnabledButStopped(applicationContext)
        val enabled = a11yConnected || AccessibilityHelper.isEnabled(applicationContext)
        statusTextView?.apply {
            val appName = pkg.substringAfterLast('.').replaceFirstChar { it.uppercase() }
            text = when {
                stoppedByOs -> "Paused by battery saver • Tap to fix"
                enabled && appName.isNotBlank() && pkg != packageName -> "Watching $appName • Safe Mode"
                enabled -> "Live Screen Ctrl ON • Watch Active"
                else -> "Tap here to enable Screen Ctrl"
            }
            setTextColor(Color.parseColor(if (enabled && !stoppedByOs) "#2EE59D" else "#FFB547"))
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

    private fun startForegroundSafely() {
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val hasMic = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.RECORD_AUDIO,
            ) == PackageManager.PERMISSION_GRANTED
            val fgsType = if (hasMic) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE or
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            } else {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            }
            val started = runCatching {
                startForeground(NOTIFICATION_ID, notification, fgsType)
                true
            }.getOrDefault(false)
            if (!started) {
                runCatching {
                    startForeground(
                        NOTIFICATION_ID,
                        notification,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
                    )
                }
            }
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        explicitlyStopped = false
        when (intent?.action) {
            ACTION_STOP -> {
                explicitlyStopped = true
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_EXPAND -> {
                ensureOrbAttached()
                expandChatBox()
            }
            else -> {
                if (!Settings.canDrawOverlays(this)) {
                    explicitlyStopped = true
                    stopSelf()
                    return START_NOT_STICKY
                }
                ensureOrbAttached()
                maybeStartBackgroundWakeWord()
            }
        }
        _isRunning.value = true
        return START_STICKY
    }

    private fun maybeStartBackgroundWakeWord() {
        serviceScope.launch {
            val prefs = prefsRepo.preferences.first()
            val hasMic = ContextCompat.checkSelfPermission(
                this@OnyxFloatingOverlayService,
                Manifest.permission.RECORD_AUDIO,
            ) == PackageManager.PERMISSION_GRANTED
            if (prefs.wakeWordEnabled && hasMic && VoiceMicCoordinator.owner.value != MicOwner.MAIN_APP) {
                isBackgroundWakeArmed = true
                VoiceMicCoordinator.claim(MicOwner.FLOATING_OVERLAY)
                ensureOverlayVoiceReady()
                wakeWordManager?.setWakePhrase(prefs.wakePhrase)
                wakeWordManager?.startLoop()
            }
        }
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
        if (explicitlyStopped || !Settings.canDrawOverlays(this)) return
        // Schedule gentle restart so swiping Onyx from Recents keeps the always-on orb alive
        serviceScope.launch {
            val keepOn = runCatching { prefsRepo.preferences.first().systemOverlayAutoStart }.getOrDefault(true)
            if (!keepOn || explicitlyStopped) return@launch
            val restartIntent = Intent(applicationContext, OnyxFloatingOverlayService::class.java).apply {
                action = ACTION_START
            }
            val pi = PendingIntent.getService(
                applicationContext,
                4209,
                restartIntent,
                PendingIntent.FLAG_ONE_SHOT or PendingIntent.FLAG_IMMUTABLE,
            )
            val am = getSystemService(Context.ALARM_SERVICE) as? AlarmManager
            am?.set(AlarmManager.ELAPSED_REALTIME_WAKEUP, SystemClock.elapsedRealtime() + 1_200L, pi)
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        val container = orbView ?: return
        val params = orbParams ?: return
        val density = resources.displayMetrics.density
        val orbSize = (45 * density).toInt()
        val margin = (8 * density).toInt()
        val maxX = (resources.displayMetrics.widthPixels - orbSize - margin).coerceAtLeast(margin)
        val maxY = (resources.displayMetrics.heightPixels - orbSize - (48 * density).toInt()).coerceAtLeast((28 * density).toInt())
        val mid = resources.displayMetrics.widthPixels / 2
        params.x = if (params.x + orbSize / 2 < mid) margin else maxX
        params.y = params.y.coerceIn((28 * density).toInt(), maxY)
        runCatching { windowManager.updateViewLayout(container, params) }
        hideOrbPill()
    }

    override fun onDestroy() {
        super.onDestroy()
        _isRunning.value = false
        mainHandler.removeCallbacksAndMessages(null)
        hideOrbPill()
        triggerEngine?.stop()
        triggerEngine = null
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
        removeViewSafely(orbToastView)
        chatPanel = null
        orbView = null
        orbToastView = null
        serviceScope.cancel()
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun ensureOrbAttached() {
        if (orbView != null && orbView?.isAttachedToWindow == true) return
        if (orbView != null) {
            removeViewSafely(orbView)
            orbView = null
        }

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
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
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
        var downTimeMs = 0L
        var dragged = false

        container.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = params.x
                    initialY = params.y
                    initialTouchX = event.rawX
                    initialTouchY = event.rawY
                    downTimeMs = System.currentTimeMillis()
                    dragged = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - initialTouchX
                    val dy = event.rawY - initialTouchY
                    if (!dragged && (abs(dx) > touchSlop || abs(dy) > touchSlop)) {
                        dragged = true
                        mainHandler.removeCallbacks(singleTapVoiceRunnable)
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
                        val now = System.currentTimeMillis()
                        val heldMs = now - downTimeMs
                        if (heldMs >= 480L || now - lastOrbTapMs < 290L) {
                            // Double-tap or Long-press: open/close full ONYX HUD panel
                            mainHandler.removeCallbacks(singleTapVoiceRunnable)
                            lastOrbTapMs = 0L
                            if (isExpanded) collapseChatBox() else expandChatBox()
                        } else {
                            // Single-tap: quick silent voice toggle right from the orb (Ultron-Vision style!)
                            lastOrbTapMs = now
                            mainHandler.postDelayed(singleTapVoiceRunnable, 290L)
                        }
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

        val widthPx = min(resources.displayMetrics.widthPixels - dp(20), dp(370))
        val heightPx = min((resources.displayMetrics.heightPixels * 0.56f).toInt(), dp(490))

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
                setColor(Color.parseColor("#EC071020"))
                cornerRadius = dp(24).toFloat()
                setStroke(dp(1), Color.parseColor("#AA00E5FF"))
            }
            elevation = dp(12).toFloat()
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

        val eyeBtn = TextView(this).apply {
            text = "EYE"
            setTextColor(Color.parseColor("#38BDF8"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(8), dp(8), dp(8), dp(8))
            setOnClickListener { sendOverlayPrompt("read screen") }
        }
        val openAppBtn = TextView(this).apply {
            text = "Open"
            setTextColor(Color.parseColor("#00E5FF"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            setPadding(dp(8), dp(8), dp(8), dp(8))
            setOnClickListener {
                launchMainAppAwake()
                collapseChatBox()
            }
        }
        val closeBtn = TextView(this).apply {
            text = "—"
            setTextColor(Color.parseColor("#D8E4F5"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
            setPadding(dp(10), dp(4), dp(10), dp(4))
            setOnClickListener { collapseChatBox() }
        }
        header.addView(eyeBtn)
        header.addView(openAppBtn)
        header.addView(closeBtn)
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

        // 2-Row Tactical Control Deck (screen nav + smart window/media actions)
        val controlRows = listOf(
            listOf(
                "#" to "toggle_numbers",
                "↓" to "scroll down",
                "↑" to "scroll up",
                "←" to "back",
                "⌂" to "home",
                "⧉" to "switch app",
            ),
            listOf(
                "Read" to "read screen",
                "Form" to "fill form",
                "⏯" to "play pause",
                "⏭" to "next video",
                "Split" to "split screen",
                "Lock" to "lock screen",
            ),
        )
        controlRows.forEach { rowItems ->
            val quickRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(10), dp(2), dp(10), dp(3))
            }
            rowItems.forEachIndexed { idx, (label, cmd) ->
                val chip = TextView(this).apply {
                    text = label
                    gravity = Gravity.CENTER
                    setTextColor(Color.parseColor("#4CEEFF"))
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                    typeface = Typeface.DEFAULT_BOLD
                    setPadding(dp(2), dp(6), dp(2), dp(6))
                    background = GradientDrawable().apply {
                        setColor(Color.parseColor("#2E143252"))
                        cornerRadius = dp(11).toFloat()
                        setStroke(dp(1), Color.parseColor("#6638E8FF"))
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
                val lp = LinearLayout.LayoutParams(0, dp(36), 1f).apply {
                    if (idx > 0) marginStart = dp(4)
                }
                quickRow.addView(chip, lp)
            }
            root.addView(quickRow)
        }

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
            orbCanvasView?.setOrbVisualState(OnyxOrbState.IDLE)
            statusTextView?.text = "Voice paused • Tap 🎤 to listen"
            if (!isExpanded) showOrbPill("Voice paused", accentHex = "#00E5FF", durationMs = 2_000L)
            return
        }

        VoiceMicCoordinator.claim(MicOwner.FLOATING_OVERLAY)
        ensureOverlayVoiceReady()
        isLiveVoiceOn = true
        wakeWordManager?.setAwakeMode(true)
        wakeWordManager?.startLoop()
        updateMicButtonVisual(active = true)
        orbCanvasView?.setOrbVisualState(OnyxOrbState.LISTENING)
        statusTextView?.text = "Listening live… say \"show numbers\", \"tap 3\", \"scroll down\""
        if (!isExpanded) showOrbPill("Listening… say command", accentHex = "#00E676", durationMs = 3_500L) {
            expandChatBox()
        }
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
                isBackgroundWakeArmed = true
                updateMicButtonVisual(active = true)
                orbCanvasView?.setOrbVisualState(OnyxOrbState.LISTENING)
                statusTextView?.text = "Onyx awake • Listening…"
                if (!isExpanded) {
                    showOrbPill("Onyx awake • Listening…", accentHex = "#00E676", durationMs = 3_500L) {
                        expandChatBox()
                    }
                }
                if (!trailing.isNullOrBlank()) {
                    sendOverlayPrompt(trailing)
                } else {
                    serviceScope.launch {
                        val prefs = prefsRepo.preferences.first()
                        if (prefs.ttsEnabled) {
                            voiceController?.speak("Yes, listening.")
                        }
                    }
                }
            },
            onCommandHeard = { cmd ->
                sendOverlayPrompt(cmd)
            },
            onSleepDetected = {
                isLiveVoiceOn = false
                updateMicButtonVisual(active = false)
                orbCanvasView?.setOrbVisualState(OnyxOrbState.IDLE)
                statusTextView?.text = "Sleeping • Say wake phrase or tap 🎤"
                collapseChatBox()
                serviceScope.launch {
                    val keepWake = prefsRepo.preferences.first().wakeWordEnabled
                    if (!keepWake) {
                        isBackgroundWakeArmed = false
                        wakeWordManager?.releaseAudioForHandoff()
                        VoiceMicCoordinator.release(MicOwner.FLOATING_OVERLAY)
                    }
                }
            },
            onPartialText = { partial ->
                if (partial.isNotBlank()) {
                    statusTextView?.text = "Heard: $partial"
                }
            },
            onListeningChanged = { listening ->
                orbCanvasView?.setAwakeVisual(listening && (isLiveVoiceOn || isExpanded))
            },
            onErrorMessage = { msg ->
                statusTextView?.text = msg
                orbCanvasView?.setOrbVisualState(OnyxOrbState.ERROR)
            },
            onEngineChanged = { engineLabel ->
                if (isLiveVoiceOn) {
                    statusTextView?.text = "$engineLabel • Listening…"
                } else if (isBackgroundWakeArmed) {
                    statusTextView?.text = "$engineLabel • Wake armed"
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

        // Hands-free voice approve/cancel for pending Call/SMS confirmation (no screen touch needed!)
        val stagedAction = pendingConfirmAction
        if (stagedAction != null) {
            when (VoiceApprovalHelper.classify(prompt)) {
                VoiceApprovalDecision.APPROVE -> {
                    val safePrompt = SafetyFloorAndTaintGuard.audit(prompt).sanitizedText
                    appendBubble(safePrompt, isUser = true)
                    val res = OnyxSystemActionExecutor.execute(applicationContext, stagedAction)
                    pendingConfirmBtn?.isEnabled = false
                    pendingConfirmBtn?.alpha = 0.55f
                    pendingConfirmAction = null
                    pendingConfirmBtn = null
                    appendBubble(res.message, isUser = false)
                    statusTextView?.text = "Approved by voice"
                    if (!isExpanded) {
                        showOrbPill(res.message.take(40), accentHex = "#2EE59D", durationMs = 3_200L)
                    }
                    serviceScope.launch {
                        if (prefsRepo.preferences.first().ttsEnabled) {
                            ensureOverlayVoiceReady()
                            voiceController?.speak(res.message)
                        }
                    }
                    return
                }
                VoiceApprovalDecision.CANCEL -> {
                    val safePrompt = SafetyFloorAndTaintGuard.audit(prompt).sanitizedText
                    appendBubble(safePrompt, isUser = true)
                    pendingConfirmBtn?.isEnabled = false
                    pendingConfirmBtn?.alpha = 0.4f
                    pendingConfirmAction = null
                    pendingConfirmBtn = null
                    val cancelMsg = "Cancelled pending action."
                    appendBubble(cancelMsg, isUser = false)
                    statusTextView?.text = cancelMsg
                    if (!isExpanded) showOrbPill("Cancelled", accentHex = "#FFB547", durationMs = 2_200L)
                    serviceScope.launch {
                        if (prefsRepo.preferences.first().ttsEnabled) {
                            ensureOverlayVoiceReady()
                            voiceController?.speak(cancelMsg)
                        }
                    }
                    return
                }
                VoiceApprovalDecision.NONE -> {
                    // User issued a brand-new command; clear stale approval state
                    pendingConfirmAction = null
                    pendingConfirmBtn = null
                }
            }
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
                if (!isExpanded) {
                    showOrbPill(liveResult.replySpeech.take(44), accentHex = "#00E5FF", durationMs = 3_400L) {
                        expandChatBox()
                    }
                }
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
            orbCanvasView?.setOrbVisualState(OnyxOrbState.THINKING)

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
                    orbCanvasView?.setOrbVisualState(
                        if (isLiveVoiceOn) OnyxOrbState.LISTENING else OnyxOrbState.IDLE
                    )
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
                        if (action.requiresConfirm) {
                            pendingConfirmAction = action
                            val approveBtn = TextView(this@OnyxFloatingOverlayService).apply {
                                val d = resources.displayMetrics.density
                                this.text = "Approve: ${action.label} (or say 'Haan')"
                                setTextColor(Color.parseColor("#04101D"))
                                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                                typeface = Typeface.DEFAULT_BOLD
                                setPadding((12 * d).toInt(), (7 * d).toInt(), (12 * d).toInt(), (7 * d).toInt())
                                background = GradientDrawable().apply {
                                    setColor(Color.parseColor("#2EE59D"))
                                    cornerRadius = 12f * d
                                }
                                setOnClickListener { view ->
                                    val res = OnyxSystemActionExecutor.execute(applicationContext, action)
                                    appendBubble(res.message, isUser = false)
                                    view.isEnabled = false
                                    view.alpha = 0.55f
                                    pendingConfirmAction = null
                                    pendingConfirmBtn = null
                                }
                            }
                            pendingConfirmBtn = approveBtn
                            val lp = LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.WRAP_CONTENT,
                                ViewGroup.LayoutParams.WRAP_CONTENT,
                            ).apply {
                                val d = resources.displayMetrics.density
                                topMargin = (4 * d).toInt()
                                bottomMargin = (4 * d).toInt()
                            }
                            messagesContainer?.addView(approveBtn, lp)
                            scrollToBottom()
                            if (!isExpanded) {
                                showOrbPill("Say 'Haan' to ${action.label}", accentHex = "#2EE59D", durationMs = 4_800L)
                            }
                            if (prefs.ttsEnabled) {
                                ensureOverlayVoiceReady()
                                voiceController?.speak("${chunk.accumulatedSpeech} Say Yes or Haan to approve, or No to cancel.")
                            }
                        } else if (!chunk.isSampleCloudNotice && chunk.intentTag in autoIntents) {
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

    private fun showOrbPill(
        text: String,
        accentHex: String = "#00E5FF",
        durationMs: Long = 3_500L,
        onClick: (() -> Unit)? = null,
    ) {
        if (!Settings.canDrawOverlays(this)) return
        val op = orbParams ?: return
        val density = resources.displayMetrics.density
        fun dp(v: Int): Int = (v * density).toInt()

        val pill = orbToastView ?: TextView(this).apply {
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            typeface = Typeface.DEFAULT_BOLD
            maxLines = 2
            maxWidth = dp(210)
            setPadding(dp(12), dp(7), dp(12), dp(7))
        }
        pill.text = text
        pill.background = GradientDrawable().apply {
            setColor(Color.parseColor("#D8081426"))
            cornerRadius = dp(16).toFloat()
            setStroke(dp(1), Color.parseColor(accentHex))
        }
        pill.setOnClickListener {
            hideOrbPill()
            onClick?.invoke()
        }

        val overlayType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }
        val screenW = resources.displayMetrics.widthPixels
        val onRightHalf = op.x > screenW / 2
        val params = orbToastParams ?: WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        )
        params.gravity = Gravity.TOP or if (onRightHalf) Gravity.END else Gravity.START
        params.x = dp(62)
        params.y = op.y.coerceAtLeast(dp(36))

        if (pill.isAttachedToWindow) {
            runCatching { windowManager.updateViewLayout(pill, params) }
        } else {
            runCatching { windowManager.addView(pill, params) }
        }
        orbToastView = pill
        orbToastParams = params
        mainHandler.removeCallbacks(hideToastRunnable)
        mainHandler.postDelayed(hideToastRunnable, durationMs)
    }

    private fun hideOrbPill() {
        mainHandler.removeCallbacks(hideToastRunnable)
        removeViewSafely(orbToastView)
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

private enum class OnyxOrbState {
    IDLE,
    LISTENING,
    THINKING,
    HINT,
    ERROR,
}

/**
 * Lightweight liquid hologram floating orb inspired by Ultron-Vision (45dp translucent):
 * - Breathing radial plasma glow (sin wave)
 * - Counter-rotating dual neon arcs (state color + coral accent)
 * - Glass specular ring with live state color shifts
 */
private class Onyx3DOrbView(
    context: Context,
    private val accentColor: Int,
) : View(context) {

    private var angleDeg = 0f
    private var pulse = 0.88f
    private var orbState = OnyxOrbState.IDLE
    private var animator: ValueAnimator? = null

    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val glassPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(115, 255, 255, 255)
        style = Paint.Style.STROKE
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val arcRect = RectF()
    private val outerArcRect = RectF()

    fun setAwakeVisual(isAwake: Boolean) {
        orbState = if (isAwake) OnyxOrbState.LISTENING else OnyxOrbState.IDLE
        alpha = if (isAwake) 0.90f else 0.62f
        invalidate()
    }

    fun setHintPulse(active: Boolean) {
        if (orbState == OnyxOrbState.LISTENING) return
        orbState = if (active) OnyxOrbState.HINT else OnyxOrbState.IDLE
        alpha = if (active) 0.90f else 0.62f
        invalidate()
    }

    fun setOrbVisualState(state: OnyxOrbState) {
        orbState = state
        alpha = if (state == OnyxOrbState.IDLE) 0.62f else 0.90f
        invalidate()
    }

    init {
        alpha = 0.62f
    }

    fun startAnimation() {
        if (animator?.isRunning == true) return
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 2_600L
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener {
                val f = it.animatedValue as Float
                angleDeg = f * 360f
                pulse = 0.84f + 0.14f * sin(f * PI * 2.0).toFloat()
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
        val r = (min(cx, cy)) - 2f
        if (r <= 0f) return

        val c1 = when (orbState) {
            OnyxOrbState.LISTENING -> Color.parseColor("#00E676")
            OnyxOrbState.THINKING -> Color.parseColor("#BB86FC")
            OnyxOrbState.HINT -> Color.parseColor("#FFC107")
            OnyxOrbState.ERROR -> Color.parseColor("#FF1744")
            OnyxOrbState.IDLE -> accentColor
        }
        val c2 = Color.parseColor("#FF1744")

        // Breathing liquid plasma core
        val glowR = r * pulse
        fillPaint.shader = RadialGradient(
            cx,
            cy,
            glowR,
            intArrayOf(
                Color.argb(215, Color.red(c1), Color.green(c1), Color.blue(c1)),
                Color.argb(85, Color.red(c2), Color.green(c2), Color.blue(c2)),
                Color.TRANSPARENT,
            ),
            floatArrayOf(0f, 0.56f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawCircle(cx, cy, glowR, fillPaint)
        fillPaint.shader = null

        // Subtle outer counter-rotating ring
        val outerR = r * 0.84f
        outerArcRect.set(cx - outerR, cy - outerR, cx + outerR, cy + outerR)
        ringPaint.strokeWidth = r * 0.065f
        ringPaint.color = c1
        ringPaint.alpha = if (orbState == OnyxOrbState.IDLE) 150 else 225
        canvas.drawArc(outerArcRect, -angleDeg * 0.8f, 95f, false, ringPaint)

        // Primary dual counter-arcs (Ultron-Vision hologram feel)
        val orbitR = r * 0.62f
        arcRect.set(cx - orbitR, cy - orbitR, cx + orbitR, cy + orbitR)
        ringPaint.strokeWidth = r * 0.095f
        ringPaint.color = c1
        ringPaint.alpha = 235
        canvas.drawArc(arcRect, angleDeg, 110f, false, ringPaint)
        ringPaint.color = c2
        ringPaint.alpha = 215
        canvas.drawArc(arcRect, angleDeg + 180f, 95f, false, ringPaint)

        // Crisp specular glass ring
        glassPaint.strokeWidth = (r * 0.055f).coerceAtLeast(1.6f)
        canvas.drawCircle(cx, cy, r * 0.44f, glassPaint)
    }
}
