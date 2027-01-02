package com.example.core.accessibility

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import android.view.animation.DecelerateInterpolator
import com.example.core.engine.CrossScriptMatcher
import com.example.core.engine.SafetyFloorAndTaintGuard
import com.example.core.model.ScreenElement
import com.example.core.overlay.OnyxFloatingOverlayService
import com.example.core.overlay.SystemOverlayHelper
import com.example.data.local.PreferencesRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.abs

data class LiveScreenNode(
    val number: Int,
    val label: String,
    val role: String,
    val bounds: Rect,
    val isClickable: Boolean,
    val isEditable: Boolean,
    val isScrollable: Boolean,
    val isSensitive: Boolean,
)

data class TapActionResult(
    val success: Boolean,
    val message: String,
    val blockedSensitive: Boolean = false,
    val nodeLabel: String? = null,
)

data class FormFillResult(
    val filledCount: Int,
    val skippedSensitiveCount: Int,
    val message: String,
)

data class OnyxProactiveHint(
    val id: String,
    val message: String,
    val actionLabel: String?,
    val command: String?,
    val packageName: String,
    val isSafetyNotice: Boolean = false,
    val timestampMs: Long = System.currentTimeMillis(),
)

/**
 * Real Android AccessibilityService powering Jarvis / Sky-style live screen control:
 * - Reads visible non-password UI nodes across ANY app
 * - Draws live translucent numbered badges (Set-of-Marks) via TYPE_ACCESSIBILITY_OVERLAY
 * - Shows a glowing Visual Ink ripple cursor when executing taps or swipes
 * - Performs real taps, cross-script text matching, scrolling, typing, Back/Home/Recents/Screenshot
 * - Never reads password fields and blocks blind auto-taps on sensitive Pay/Send/Delete buttons
 */
class OnyxScreenControlService : AccessibilityService() {

    private lateinit var windowManager: WindowManager
    private val mainHandler = Handler(Looper.getMainLooper())
    private var overlayView: OnyxVisualInkOverlayView? = null
    private var overlayAttached = false
    private var lastScanTimeMs = 0L
    private var lastProactiveCheckMs = 0L
    private var lastProactiveHintId = ""
    private var autoScrollDown = true
    private var autoScrollStepsRemaining = 0

    private val refreshOverlayRunnable = Runnable {
        runCatching {
            if (_isNumbersOverlayVisible.value) {
                scanCurrentScreen(force = true)
                overlayView?.setNodes(_lastSnapshot.value)
            }
        }
    }

    private val autoScrollRunnable = object : Runnable {
        override fun run() {
            if (!_isAutoScrolling.value || autoScrollStepsRemaining <= 0) {
                stopAutoScroll()
                return
            }
            val pkg = _currentPackage.value.lowercase()
            val sensitiveTokens = listOf("paytm", "phonepe", "gpay", "paisa", "bhim", "bank", "hdfc", "icici", "sbi", "axis", "kotak", "cred", "authenticator", "myaadhaar")
            if (sensitiveTokens.any { it in pkg }) {
                stopAutoScroll()
                return
            }
            autoScrollStepsRemaining--
            if (autoScrollDown) scrollDown() else scrollUp()
            if (autoScrollStepsRemaining > 0 && _isAutoScrolling.value) {
                mainHandler.postDelayed(this, AUTO_SCROLL_INTERVAL_MS)
            } else {
                stopAutoScroll()
            }
        }
    }

    private val proactiveScanRunnable = Runnable {
        runCatching {
            if (_isProactiveAssistEnabled.value) {
                evaluateProactiveHint()
            }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        _instance.value = this
        _isConnected.value = true
        ensureOverlayAttached()
        scanCurrentScreen(force = true)
        if (_isProactiveAssistEnabled.value) {
            evaluateProactiveHint()
        }
        // Keep the floating hologram orb alive everywhere when Accessibility reconnects
        if (SystemOverlayHelper.canDrawOverlays(this) && !OnyxFloatingOverlayService.isRunning.value) {
            val ctx = applicationContext
            CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                val autoStart = runCatching {
                    PreferencesRepository(ctx).preferences.first().systemOverlayAutoStart
                }.getOrDefault(false)
                if (autoStart && SystemOverlayHelper.canDrawOverlays(ctx) && !OnyxFloatingOverlayService.isRunning.value) {
                    SystemOverlayHelper.startOverlay(ctx)
                }
            }
        }
        Log.i(TAG, "OnyxScreenControlService connected")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        runCatching {
            val pkg = event.packageName?.toString().orEmpty()
            val isRealApp = isAppWindowPackage(pkg)
            val pkgChanged = isRealApp && pkg != _currentPackage.value
            if (isRealApp) {
                _currentPackage.value = pkg
            }
            val now = System.currentTimeMillis()
            if (_isNumbersOverlayVisible.value && now - lastScanTimeMs >= 380L) {
                mainHandler.removeCallbacks(refreshOverlayRunnable)
                mainHandler.postDelayed(refreshOverlayRunnable, 180L)
            }
            // Gently throttled proactive Jarvis screen watching (low CPU/RAM so OEMs don't kill Accessibility!)
            val shouldWatch = _isProactiveAssistEnabled.value &&
                isRealApp &&
                (pkgChanged ||
                    (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED && now - lastProactiveCheckMs >= 2_200L) ||
                    (now - lastProactiveCheckMs >= 5_500L))
            if (shouldWatch) {
                lastProactiveCheckMs = now
                mainHandler.removeCallbacks(proactiveScanRunnable)
                mainHandler.postDelayed(proactiveScanRunnable, 600L)
            }
        }.onFailure { err ->
            Log.w(TAG, "Ignored transient accessibility event error", err)
        }
    }

    private fun evaluateProactiveHint() {
        val pkg = _currentPackage.value.lowercase()
        if (pkg.isBlank() || pkg == packageName.lowercase() || pkg.contains("launcher") || pkg.contains("systemui")) {
            _proactiveHint.value = null
            lastProactiveHintId = ""
            return
        }

        // Strict privacy shield: never watch banking/payment/wallet apps proactively
        val sensitiveAppTokens = listOf("paytm", "phonepe", "gpay", "paisa", "bhim", "bank", "hdfc", "icici", "sbi", "axis", "kotak", "cred", "authenticator")
        if (sensitiveAppTokens.any { it in pkg }) {
            emitProactiveHint(
                id = "shield_$pkg",
                message = "Privacy shield ON — Onyx paused screen watching on this finance app.",
                actionLabel = null,
                command = null,
                packageName = pkg,
                isSafetyNotice = true,
            )
            return
        }

        val nodes = scanCurrentScreen(force = false)
        if (nodes.isEmpty()) return

        // 1. Official Aadhaar / Govt portal safety reminder (never reads Aadhaar/OTP/CAPTCHA)
        val joinedLabels = nodes.joinToString(" ") { it.label.lowercase() }
        if ("myaadhaar" in joinedLabels || "uidai" in joinedLabels || "download aadhaar" in joinedLabels) {
            emitProactiveHint(
                id = "aadhaar_$pkg",
                message = "Official myAadhaar page detected. Enter Aadhaar, OTP & CAPTCHA manually.",
                actionLabel = null,
                command = null,
                packageName = pkg,
                isSafetyNotice = true,
            )
            return
        }

        // 2. YouTube ad skip helper
        if ("youtube" in pkg && nodes.any { it.isClickable && ("skip ad" in it.label.lowercase() || it.label.equals("Skip", ignoreCase = true)) }) {
            emitProactiveHint(
                id = "yt_skip_$pkg",
                message = "YouTube Skip button visible — tap to skip ad hands-free.",
                actionLabel = "Skip Ad",
                command = "skip ad",
                packageName = pkg,
            )
            return
        }

        // 3. Safe Form Helper (2+ non-sensitive editable boxes)
        val safeEditableCount = nodes.count { it.isEditable && !it.isSensitive }
        if (safeEditableCount >= 2) {
            emitProactiveHint(
                id = "form_${pkg}_$safeEditableCount",
                message = "Form detected ($safeEditableCount safe fields) — ready for voice autofill.",
                actionLabel = "Fill Form",
                command = "fill form",
                packageName = pkg,
            )
            return
        }

        // 4. Browser page helper
        if ("chrome" in pkg || "browser" in pkg || "firefox" in pkg || "edge" in pkg) {
            emitProactiveHint(
                id = "browser_$pkg",
                message = "Web page open — I can read it aloud or add tap numbers.",
                actionLabel = "Read Page",
                command = "read screen",
                packageName = pkg,
            )
            return
        }

        // 5. Generic app screen control hint
        val clickableCount = nodes.count { it.isClickable }
        if (clickableCount >= 4) {
            val niceApp = pkg.substringAfterLast('.').replaceFirstChar { it.uppercase() }
            emitProactiveHint(
                id = "app_$pkg",
                message = "$niceApp ready ($clickableCount buttons) — show numbers to control by voice.",
                actionLabel = "Show #",
                command = "show numbers",
                packageName = pkg,
            )
        }
    }

    private fun emitProactiveHint(
        id: String,
        message: String,
        actionLabel: String?,
        command: String?,
        packageName: String,
        isSafetyNotice: Boolean = false,
    ) {
        if (id == lastProactiveHintId && _proactiveHint.value != null) return
        lastProactiveHintId = id
        _proactiveHint.value = OnyxProactiveHint(
            id = id,
            message = message,
            actionLabel = actionLabel,
            command = command,
            packageName = packageName,
            isSafetyNotice = isSafetyNotice,
        )
    }

    override fun onInterrupt() {
        mainHandler.removeCallbacks(refreshOverlayRunnable)
    }

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        detachOverlay()
        _isConnected.value = false
        _isNumbersOverlayVisible.value = false
        _instance.value = null
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        super.onDestroy()
        stopAutoScroll()
        mainHandler.removeCallbacksAndMessages(null)
        detachOverlay()
        _isConnected.value = false
        _isNumbersOverlayVisible.value = false
        _instance.value = null
    }

    // ---- Live Screen Scanning (skips all password fields) ----

    fun scanCurrentScreen(force: Boolean = false): List<LiveScreenNode> {
        val now = System.currentTimeMillis()
        if (!force && now - lastScanTimeMs < 200L && _lastSnapshot.value.isNotEmpty()) {
            return _lastSnapshot.value
        }
        lastScanTimeMs = now

        val root = getTargetWindowRoot() ?: return emptyList()
        val displayW = resources.displayMetrics.widthPixels
        val displayH = resources.displayMetrics.heightPixels
        val collected = mutableListOf<LiveScreenNode>()
        val seenKeys = HashSet<String>()

        try {
            val activePkg = root.packageName?.toString().orEmpty()
            if (isAppWindowPackage(activePkg)) {
                _currentPackage.value = activePkg
            }
            walkTree(
                node = root,
                depth = 0,
                displayW = displayW,
                displayH = displayH,
                seenKeys = seenKeys,
                out = collected,
            )
        } finally {
            recycleCompat(root)
        }

        _lastSnapshot.value = collected
        if (_isNumbersOverlayVisible.value) {
            mainHandler.post { overlayView?.setNodes(collected) }
        }
        return collected
    }

    private fun walkTree(
        node: AccessibilityNodeInfo,
        depth: Int,
        displayW: Int,
        displayH: Int,
        seenKeys: MutableSet<String>,
        out: MutableList<LiveScreenNode>,
    ) {
        if (depth > MAX_SCAN_DEPTH || out.size >= MAX_NODES) return

        // Privacy shield: never read or index password fields
        if (node.isPassword) return

        val bounds = Rect()
        node.getBoundsInScreen(bounds)
        val isVisible = node.isVisibleToUser &&
            bounds.width() > 20 &&
            bounds.height() > 20 &&
            bounds.right > 0 &&
            bounds.bottom > 0 &&
            bounds.left < displayW &&
            bounds.top < displayH

        val rawText = when {
            !node.text.isNullOrBlank() -> node.text.toString()
            !node.contentDescription.isNullOrBlank() -> node.contentDescription.toString()
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !node.hintText.isNullOrBlank() -> node.hintText.toString()
            else -> ""
        }.trim()

        val safeLabel = if (rawText.isNotBlank()) {
            SafetyFloorAndTaintGuard.audit(rawText).sanitizedText.replace(Regex("\\s+"), " ").take(48)
        } else {
            ""
        }

        val isInteractive = node.isClickable || node.isEditable || node.isLongClickable
        if (isVisible && (isInteractive || (safeLabel.isNotBlank() && node.childCount == 0))) {
            val role = shortRoleName(node.className?.toString())
            val labelToUse = safeLabel.ifBlank { role }
            val key = "${labelToUse.lowercase()}_${bounds.left / 24}_${bounds.top / 24}"
            if (isInteractive && seenKeys.add(key)) {
                val sensitive = isSensitiveLabel(labelToUse) || isSensitiveLabel(node.viewIdResourceName.orEmpty())
                out += LiveScreenNode(
                    number = out.size + 1,
                    label = labelToUse,
                    role = role,
                    bounds = Rect(bounds),
                    isClickable = node.isClickable || node.isLongClickable,
                    isEditable = node.isEditable,
                    isScrollable = node.isScrollable,
                    isSensitive = sensitive,
                )
            } else if (!isInteractive && safeLabel.isNotBlank() && out.size < MAX_NODES - 10 && seenKeys.add(key)) {
                // Keep non-clickable readable text too for screen summary, numbered separately if desired
                val sensitive = isSensitiveLabel(safeLabel)
                out += LiveScreenNode(
                    number = out.size + 1,
                    label = safeLabel,
                    role = role,
                    bounds = Rect(bounds),
                    isClickable = false,
                    isEditable = false,
                    isScrollable = node.isScrollable,
                    isSensitive = sensitive,
                )
            }
        }

        val count = node.childCount
        for (i in 0 until count) {
            if (out.size >= MAX_NODES) break
            val child = node.getChild(i) ?: continue
            try {
                walkTree(child, depth + 1, displayW, displayH, seenKeys, out)
            } finally {
                recycleCompat(child)
            }
        }
    }

    // ---- Visual Ink Number Badges & Tap/Swipe Cursor ----

    fun setNumbersOverlayVisible(visible: Boolean): Boolean {
        _isNumbersOverlayVisible.value = visible
        mainHandler.post {
            ensureOverlayAttached()
            if (visible) {
                val nodes = scanCurrentScreen(force = true)
                overlayView?.setNodes(nodes)
            } else {
                overlayView?.setNodes(emptyList())
            }
        }
        return true
    }

    private fun showTapRipple(x: Float, y: Float, sensitive: Boolean = false) {
        mainHandler.post {
            ensureOverlayAttached()
            overlayView?.triggerTapRipple(x, y, sensitive)
        }
    }

    private fun showSwipeTrail(startX: Float, startY: Float, endX: Float, endY: Float) {
        mainHandler.post {
            ensureOverlayAttached()
            overlayView?.triggerSwipeTrail(startX, startY, endX, endY)
        }
    }

    private fun ensureOverlayAttached() {
        if (overlayAttached || !::windowManager.isInitialized) return
        val view = OnyxVisualInkOverlayView(this)
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
        }
        val ok = runCatching {
            windowManager.addView(view, params)
            true
        }.onFailure {
            Log.w(TAG, "Could not attach accessibility visual overlay", it)
        }.getOrDefault(false)
        if (ok) {
            overlayView = view
            overlayAttached = true
        }
    }

    private fun detachOverlay() {
        if (overlayAttached && overlayView != null) {
            runCatching { windowManager.removeView(overlayView) }
        }
        overlayView = null
        overlayAttached = false
    }

    // ---- Global Navigation & Window Controls (deepx-jarvis WindowControlHub pattern) ----

    fun goBack(): Boolean = performGlobalAction(GLOBAL_ACTION_BACK)
    fun goHome(): Boolean = performGlobalAction(GLOBAL_ACTION_HOME)
    fun openRecents(): Boolean = performGlobalAction(GLOBAL_ACTION_RECENTS)
    fun openNotifications(): Boolean = performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS)
    fun openQuickSettings(): Boolean = performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS)

    fun switchToPreviousApp(): Boolean {
        val first = runCatching { performGlobalAction(GLOBAL_ACTION_RECENTS) }.getOrDefault(false)
        if (!first) return false
        mainHandler.postDelayed({
            runCatching { performGlobalAction(GLOBAL_ACTION_RECENTS) }
        }, 170L)
        return true
    }

    fun isSplitScreenActive(): Boolean = runCatching {
        val w = resources.displayMetrics.widthPixels
        val h = resources.displayMetrics.heightPixels
        val appWindows = windows.orEmpty().filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
        if (appWindows.size < 2) return@runCatching false
        val rect = Rect()
        appWindows.count { win ->
            win.getBoundsInScreen(rect)
            rect.width() > w * 0.25f && rect.height() > h * 0.2f
        } >= 2
    }.getOrDefault(false)

    fun toggleSplitScreen(): Boolean {
        return runCatching { performGlobalAction(GLOBAL_ACTION_TOGGLE_SPLIT_SCREEN) }.getOrDefault(false)
    }

    fun lockScreenAction(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            runCatching { performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN) }.getOrDefault(false)
        } else {
            false
        }
    }

    fun startAutoScroll(down: Boolean = true, maxSteps: Int = 25): Boolean {
        autoScrollDown = down
        autoScrollStepsRemaining = maxSteps.coerceIn(1, 40)
        _isAutoScrolling.value = true
        mainHandler.removeCallbacks(autoScrollRunnable)
        mainHandler.postDelayed(autoScrollRunnable, 350L)
        return true
    }

    fun stopAutoScroll() {
        autoScrollStepsRemaining = 0
        _isAutoScrolling.value = false
        mainHandler.removeCallbacks(autoScrollRunnable)
    }

    fun takeScreenshotAction(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            performGlobalAction(GLOBAL_ACTION_TAKE_SCREENSHOT)
        } else {
            false
        }
    }

    // ---- Scroll / Swipe Actions ----

    fun scrollDown(): Boolean {
        if (tryNodeScroll(forward = true)) {
            val w = resources.displayMetrics.widthPixels.toFloat()
            val h = resources.displayMetrics.heightPixels.toFloat()
            showSwipeTrail(w * 0.5f, h * 0.72f, w * 0.5f, h * 0.30f)
            return true
        }
        return performSwipe(0.5f, 0.76f, 0.5f, 0.26f)
    }

    fun scrollUp(): Boolean {
        if (tryNodeScroll(forward = false)) {
            val w = resources.displayMetrics.widthPixels.toFloat()
            val h = resources.displayMetrics.heightPixels.toFloat()
            showSwipeTrail(w * 0.5f, h * 0.30f, w * 0.5f, h * 0.72f)
            return true
        }
        return performSwipe(0.5f, 0.26f, 0.5f, 0.76f)
    }

    fun swipeLeft(): Boolean = performSwipe(0.84f, 0.50f, 0.16f, 0.50f)
    fun swipeRight(): Boolean = performSwipe(0.16f, 0.50f, 0.84f, 0.50f)
    fun scrollToTop(): Boolean {
        val ok = tryNodeScroll(forward = false)
        if (!ok) performSwipe(0.5f, 0.22f, 0.5f, 0.86f)
        mainHandler.postDelayed({ performSwipe(0.5f, 0.22f, 0.5f, 0.86f) }, 260L)
        return true
    }
    fun scrollToBottom(): Boolean {
        val ok = tryNodeScroll(forward = true)
        if (!ok) performSwipe(0.5f, 0.84f, 0.5f, 0.20f)
        mainHandler.postDelayed({ performSwipe(0.5f, 0.84f, 0.5f, 0.20f) }, 260L)
        return true
    }

    private fun tryNodeScroll(forward: Boolean): Boolean {
        val root = getTargetWindowRoot() ?: return false
        return try {
            val scrollable = findFirstScrollable(root, 0) ?: return false
            try {
                val action = if (forward) {
                    AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
                } else {
                    AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
                }
                scrollable.performAction(action)
            } finally {
                if (scrollable !== root) recycleCompat(scrollable)
            }
        } finally {
            recycleCompat(root)
        }
    }

    private fun findFirstScrollable(node: AccessibilityNodeInfo, depth: Int): AccessibilityNodeInfo? {
        if (depth > MAX_SCAN_DEPTH) return null
        if (node.isScrollable && node.isVisibleToUser) return AccessibilityNodeInfo.obtain(node)
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val hit = findFirstScrollable(child, depth + 1)
            recycleCompat(child)
            if (hit != null) return hit
        }
        return null
    }

    private fun performSwipe(startXFrac: Float, startYFrac: Float, endXFrac: Float, endYFrac: Float): Boolean {
        val w = resources.displayMetrics.widthPixels.toFloat().coerceAtLeast(100f)
        val h = resources.displayMetrics.heightPixels.toFloat().coerceAtLeast(100f)
        val sx = w * startXFrac
        val sy = h * startYFrac
        val ex = w * endXFrac
        val ey = h * endYFrac

        showSwipeTrail(sx, sy, ex, ey)
        val path = Path().apply {
            moveTo(sx, sy)
            lineTo(ex, ey)
        }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0L, 260L))
            .build()
        return runCatching { dispatchGesture(gesture, null, null) }.getOrDefault(false)
    }

    // ---- Tap / Double-Tap / Long-Press by Number or Cross-Script Text ----

    fun tapByNumber(number: Int, doubleTap: Boolean = false, longPress: Boolean = false): TapActionResult {
        val nodes = _lastSnapshot.value.ifEmpty { scanCurrentScreen(force = true) }
        val target = nodes.firstOrNull { it.number == number }
            ?: return TapActionResult(false, "Badge #$number not found on current screen. Say \"show numbers\" to refresh.")
        return executeSafeTap(target, doubleTap = doubleTap, longPress = longPress)
    }

    fun tapByText(query: String, doubleTap: Boolean = false, longPress: Boolean = false): TapActionResult {
        val clean = query.trim()
        if (clean.isEmpty()) return TapActionResult(false, "Tell me which button name to tap.")

        val nodes = scanCurrentScreen(force = true)
        if (nodes.isEmpty()) {
            return TapActionResult(false, "No readable buttons found on this screen.")
        }

        // Convert live nodes into ScreenElement list to leverage CrossScriptMatcher (English + Hindi/Hinglish)
        val asElements = nodes.map { node ->
            ScreenElement(
                id = "live_${node.number}",
                badgeNumber = node.number,
                label = node.label,
                subtitle = node.role,
                category = "Live",
                normX = node.bounds.centerX(),
                normY = node.bounds.centerY(),
                normW = node.bounds.width(),
                normH = node.bounds.height(),
                isSensitive = node.isSensitive,
            )
        }

        val best = CrossScriptMatcher.match(clean, asElements)
            .sortedWith(
                compareByDescending<com.example.core.engine.ScriptMatchResult> { it.score }
                    .thenByDescending { matched ->
                        nodes.firstOrNull { it.number == matched.element.badgeNumber }?.isClickable == true
                    }
            )
            .firstOrNull()

        if (best == null || best.score < 58) {
            return TapActionResult(false, "Couldn't find \"$clean\" on screen. Say \"show numbers\" to see badges.")
        }

        val node = nodes.firstOrNull { it.number == best.element.badgeNumber }
            ?: return TapActionResult(false, "Screen changed before tapping \"$clean\".")
        return executeSafeTap(node, doubleTap = doubleTap, longPress = longPress)
    }

    private fun executeSafeTap(
        node: LiveScreenNode,
        doubleTap: Boolean = false,
        longPress: Boolean = false,
    ): TapActionResult {
        val cx = node.bounds.exactCenterX()
        val cy = node.bounds.exactCenterY()

        // Safety gate: never blindly auto-tap sensitive payment / delete / outbound buttons
        if (node.isSensitive) {
            showTapRipple(cx, cy, sensitive = true)
            return TapActionResult(
                success = false,
                message = "Safety guard paused auto-tap on \"${node.label}\" (#${node.number}). Please tap it manually to confirm.",
                blockedSensitive = true,
                nodeLabel = node.label,
            )
        }

        showTapRipple(cx, cy, sensitive = false)

        // Dispatch real tap / long-press (600ms like Joyride) / double-tap gesture
        val holdMs = if (longPress) 620L else 55L
        val path = Path().apply {
            moveTo(cx, cy)
            lineTo(cx + 0.5f, cy + 0.5f)
        }
        val gestureBuilder = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0L, holdMs))
        if (doubleTap && !longPress) {
            val secondPath = Path().apply {
                moveTo(cx, cy)
                lineTo(cx + 0.5f, cy + 0.5f)
            }
            gestureBuilder.addStroke(GestureDescription.StrokeDescription(secondPath, 130L, 50L))
        }
        var dispatched = runCatching {
            dispatchGesture(gestureBuilder.build(), null, null)
        }.getOrDefault(false)

        // Reliable fallback: if gesture dispatch fails, invoke AccessibilityNodeInfo ACTION_CLICK/ACTION_LONG_CLICK directly
        if (!dispatched) {
            dispatched = tryNodeClickFallback(node.bounds, longPress)
        }

        // Refresh badges shortly after UI transition
        if (_isNumbersOverlayVisible.value) {
            mainHandler.removeCallbacks(refreshOverlayRunnable)
            mainHandler.postDelayed(refreshOverlayRunnable, 480L)
        }

        val verb = when {
            longPress -> "Long-pressed"
            doubleTap -> "Double-tapped"
            else -> "Tapped"
        }
        return if (dispatched) {
            TapActionResult(true, "$verb \"${node.label}\" (#${node.number}).", nodeLabel = node.label)
        } else {
            TapActionResult(false, "Could not tap \"${node.label}\" right now.")
        }
    }

    private fun tryNodeClickFallback(targetBounds: Rect, longPress: Boolean): Boolean {
        val root = getTargetWindowRoot() ?: return false
        return try {
            val match = findNodeMatchingBounds(root, targetBounds, 0) ?: return false
            try {
                val action = if (longPress) {
                    AccessibilityNodeInfo.ACTION_LONG_CLICK
                } else {
                    AccessibilityNodeInfo.ACTION_CLICK
                }
                match.performAction(action)
            } finally {
                if (match !== root) recycleCompat(match)
            }
        } finally {
            recycleCompat(root)
        }
    }

    private fun findNodeMatchingBounds(
        node: AccessibilityNodeInfo,
        target: Rect,
        depth: Int,
    ): AccessibilityNodeInfo? {
        if (depth > MAX_SCAN_DEPTH) return null
        val rect = Rect()
        node.getBoundsInScreen(rect)
        if ((node.isClickable || node.isLongClickable) &&
            abs(rect.centerX() - target.centerX()) <= 20 &&
            abs(rect.centerY() - target.centerY()) <= 20
        ) {
            return AccessibilityNodeInfo.obtain(node)
        }
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val hit = findNodeMatchingBounds(child, target, depth + 1)
            recycleCompat(child)
            if (hit != null) return hit
        }
        return null
    }

    // ---- Text Input (never touches password fields) ----

    fun typeTextIntoFocusedOrVisibleInput(rawText: String): TapActionResult {
        val safeText = SafetyFloorAndTaintGuard.audit(rawText).sanitizedText.take(240)
        if (safeText.isBlank()) return TapActionResult(false, "Nothing to type.")

        val root = getTargetWindowRoot() ?: return TapActionResult(false, "No active window to type into.")
        return try {
            val focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
            val candidate = when {
                focused != null && focused.isEditable && !focused.isPassword -> focused
                else -> {
                    if (focused != null) recycleCompat(focused)
                    findFirstEditable(root, 0)
                }
            } ?: return TapActionResult(false, "Tap a text box first, then say \"type ...\".")

            try {
                if (candidate.isPassword) {
                    return TapActionResult(false, "Safety guard blocked typing into a password field.", blockedSensitive = true)
                }
                val args = Bundle().apply {
                    putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, safeText)
                }
                val ok = candidate.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
                val bounds = Rect()
                candidate.getBoundsInScreen(bounds)
                if (ok) showTapRipple(bounds.exactCenterX(), bounds.exactCenterY(), sensitive = false)
                if (ok) {
                    TapActionResult(true, "Typed \"$safeText\".")
                } else {
                    TapActionResult(false, "This text field did not accept voice input.")
                }
            } finally {
                if (candidate !== root) recycleCompat(candidate)
            }
        } finally {
            recycleCompat(root)
        }
    }

    fun clearFocusedInput(): TapActionResult {
        val root = getTargetWindowRoot() ?: return TapActionResult(false, "No active app window.")
        return try {
            val candidate = findEditableCandidate(root)
                ?: return TapActionResult(false, "Tap a text box first, then say \"clear text\".")
            try {
                if (candidate.isPassword) {
                    return TapActionResult(false, "Safety guard blocked modifying a password field.", blockedSensitive = true)
                }
                val args = Bundle().apply {
                    putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, "")
                }
                val ok = candidate.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
                if (ok) TapActionResult(true, "Cleared text box.")
                else TapActionResult(false, "Could not clear this text field.")
            } finally {
                if (candidate !== root) recycleCompat(candidate)
            }
        } finally {
            recycleCompat(root)
        }
    }

    fun submitSafeImeAction(): TapActionResult {
        val root = getTargetWindowRoot() ?: return TapActionResult(false, "No active app window.")
        return try {
            val candidate = findEditableCandidate(root)
                ?: return TapActionResult(false, "No focused input box found.")
            try {
                if (candidate.isPassword) {
                    return TapActionResult(false, "Safety guard blocked submitting a password field.", blockedSensitive = true)
                }
                val ok = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    candidate.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
                } else {
                    false
                }
                if (ok) TapActionResult(true, "Submitted input.")
                else TapActionResult(false, "Press Enter/Search on keyboard for this field.")
            } finally {
                if (candidate !== root) recycleCompat(candidate)
            }
        } finally {
            recycleCompat(root)
        }
    }

    private fun findEditableCandidate(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        val focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
        return when {
            focused != null && focused.isEditable && !focused.isPassword -> focused
            else -> {
                if (focused != null) recycleCompat(focused)
                findFirstEditable(root, 0)
            }
        }
    }

    fun fillVisibleForm(profile: OnyxFormProfile): FormFillResult {
        if (!profile.hasAnyField()) {
            return FormFillResult(0, 0, "Save your non-sensitive Form Profile first in Settings → Form Profile & Quick Portals.")
        }
        val root = getTargetWindowRoot() ?: return FormFillResult(0, 0, "No active form window detected.")
        var filled = 0
        var skippedSensitive = 0
        val filledFields = mutableListOf<String>()

        try {
            val editNodes = mutableListOf<AccessibilityNodeInfo>()
            collectEditableNodes(root, 0, editNodes)
            for (node in editNodes) {
                try {
                    val hintDescriptor = buildFieldDescriptor(node)
                    if (node.isPassword || isSensitiveFormField(hintDescriptor)) {
                        skippedSensitive++
                        continue
                    }
                    val matchPair = matchProfileValueForField(hintDescriptor, profile) ?: continue
                    val (fieldName, value) = matchPair
                    val args = Bundle().apply {
                        putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, value)
                    }
                    if (node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) {
                        filled++
                        filledFields += fieldName
                        val rect = Rect()
                        node.getBoundsInScreen(rect)
                        showTapRipple(rect.exactCenterX(), rect.exactCenterY(), sensitive = false)
                    }
                } finally {
                    recycleCompat(node)
                }
            }
        } finally {
            recycleCompat(root)
        }

        val message = when {
            filled > 0 && skippedSensitive > 0 ->
                "Filled $filled field(s): ${filledFields.distinct().joinToString(", ")}. Skipped $skippedSensitive sensitive field(s) (enter OTP/Aadhaar/password/CAPTCHA manually)."
            filled > 0 ->
                "Filled $filled field(s): ${filledFields.distinct().joinToString(", ")}."
            skippedSensitive > 0 ->
                "Skipped $skippedSensitive sensitive field(s) — please enter OTP, Aadhaar, PAN, CAPTCHA, or password manually."
            else ->
                "No matching safe form fields found on screen. Tap a box and say \"type ...\"."
        }
        return FormFillResult(filled, skippedSensitive, message)
    }

    fun fillSingleFieldByLabel(labelQuery: String, rawValue: String): TapActionResult {
        val safeValue = SafetyFloorAndTaintGuard.audit(rawValue).sanitizedText.take(200)
        if (safeValue.isBlank()) return TapActionResult(false, "Nothing to fill.")
        if (isSensitiveFormField(labelQuery)) {
            return TapActionResult(
                success = false,
                message = "Safety guard blocked auto-filling sensitive field \"$labelQuery\". Enter it manually.",
                blockedSensitive = true,
            )
        }

        val root = getTargetWindowRoot() ?: return TapActionResult(false, "No active window.")
        return try {
            val editNodes = mutableListOf<AccessibilityNodeInfo>()
            collectEditableNodes(root, 0, editNodes)
            var bestNode: AccessibilityNodeInfo? = null
            var bestScore = 0
            try {
                for (node in editNodes) {
                    val descriptor = buildFieldDescriptor(node)
                    if (node.isPassword || isSensitiveFormField(descriptor)) continue
                    val score = CrossScriptMatcher.match(
                        labelQuery,
                        listOf(
                            ScreenElement(
                                id = "fld",
                                badgeNumber = 1,
                                label = descriptor.ifBlank { "field" },
                                subtitle = "",
                                category = "Form",
                                normX = 0,
                                normY = 0,
                                normW = 0,
                                normH = 0,
                            )
                        ),
                    ).firstOrNull()?.score ?: 0
                    if (score > bestScore) {
                        bestScore = score
                        bestNode = node
                    }
                }
                val chosen = bestNode
                if (chosen == null || bestScore < 45) {
                    return TapActionResult(false, "Couldn't find \"$labelQuery\" input box on screen.")
                }
                val args = Bundle().apply {
                    putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, safeValue)
                }
                val ok = chosen.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
                val rect = Rect()
                chosen.getBoundsInScreen(rect)
                if (ok) showTapRipple(rect.exactCenterX(), rect.exactCenterY(), sensitive = false)
                if (ok) TapActionResult(true, "Filled \"$labelQuery\" with \"$safeValue\".")
                else TapActionResult(false, "Field \"$labelQuery\" did not accept automated text.")
            } finally {
                for (node in editNodes) {
                    recycleCompat(node)
                }
            }
        } finally {
            recycleCompat(root)
        }
    }

    private fun collectEditableNodes(
        node: AccessibilityNodeInfo,
        depth: Int,
        out: MutableList<AccessibilityNodeInfo>,
    ) {
        if (depth > MAX_SCAN_DEPTH || out.size >= 25) return
        if (node.isEditable && node.isVisibleToUser) {
            out += AccessibilityNodeInfo.obtain(node)
            return
        }
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            try {
                collectEditableNodes(child, depth + 1, out)
            } finally {
                recycleCompat(child)
            }
        }
    }

    private fun buildFieldDescriptor(node: AccessibilityNodeInfo): String {
        val parts = listOfNotNull(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) node.hintText?.toString() else null,
            node.contentDescription?.toString(),
            node.text?.toString(),
            node.viewIdResourceName?.substringAfterLast('/'),
        )
        return parts.joinToString(" ").trim()
    }

    private fun isSensitiveFormField(descriptor: String): Boolean {
        val lower = descriptor.lowercase()
        val blocked = listOf(
            "password", "passwd", "passcode", "otp", "pin", "cvv", "cvc",
            "aadhaar", "aadhar", "uidai", "vid", "pan card", "pan number",
            "card number", "debit", "credit", "account no", "account number",
            "ifsc", "upi", "mpin", "captcha", "security code", "verification code",
        )
        return blocked.any { it in lower } || lower == "pan" || lower == "uid"
    }

    private fun matchProfileValueForField(descriptor: String, profile: OnyxFormProfile): Pair<String, String>? {
        val d = descriptor.lowercase()
        return when {
            ("email" in d || "e-mail" in d || "mail" in d) && profile.email.isNotBlank() ->
                "Email" to profile.email
            ("phone" in d || "mobile" in d || "contact" in d || "tel" in d) && profile.phone.isNotBlank() ->
                "Phone" to profile.phone
            ("pincode" in d || "pin code" in d || "postal" in d || "zip" in d) && profile.pincode.isNotBlank() ->
                "Pincode" to profile.pincode
            ("city" in d || "town" in d || "district" in d) && profile.city.isNotBlank() ->
                "City" to profile.city
            ("state" in d || "province" in d) && profile.state.isNotBlank() ->
                "State" to profile.state
            ("address" in d || "street" in d || "locality" in d) && profile.address.isNotBlank() ->
                "Address" to profile.address
            ("name" in d && "user" !in d && "file" !in d) && profile.fullName.isNotBlank() ->
                "Name" to profile.fullName
            else -> null
        }
    }

    private fun findFirstEditable(node: AccessibilityNodeInfo, depth: Int): AccessibilityNodeInfo? {
        if (depth > MAX_SCAN_DEPTH) return null
        if (node.isEditable && !node.isPassword && node.isVisibleToUser) {
            return AccessibilityNodeInfo.obtain(node)
        }
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val hit = findFirstEditable(child, depth + 1)
            recycleCompat(child)
            if (hit != null) return hit
        }
        return null
    }

    // ---- Screen Summary ----

    fun summarizeCurrentScreen(): String {
        val nodes = scanCurrentScreen(force = true)
        if (nodes.isEmpty()) {
            return "I couldn't detect readable text on this screen right now."
        }
        val appLabel = _currentPackage.value.substringAfterLast('.').replaceFirstChar { it.uppercase() }.ifBlank { "current app" }
        val clickableCount = nodes.count { it.isClickable }
        val topLabels = nodes
            .filter { it.label.length in 2..28 && it.label != "View" && it.label != "Button" }
            .distinctBy { it.label.lowercase() }
            .take(8)
            .joinToString(", ") { "#${it.number} ${it.label}" }

        return if (topLabels.isNotBlank()) {
            "On $appLabel ($clickableCount buttons): $topLabels. Say \"tap\" with a number or name."
        } else {
            "On $appLabel with $clickableCount interactive items visible. Say \"show numbers\" to badge them."
        }
    }

    private fun isSensitiveLabel(label: String): Boolean {
        val lower = label.lowercase()
        val keywords = listOf(
            "password", "passwd", "passcode", "otp", "pin", "cvv",
            "aadhaar", "aadhar", "captcha", "pan number",
            "pay now", "send money", "transfer", "checkout", "place order",
            "buy now", "purchase", "uninstall", "delete account", "factory reset",
            "confirm payment", "proceed to pay",
        )
        return keywords.any { it in lower } || lower == "pay" || lower == "send" || lower == "delete" || lower == "buy"
    }

    private fun shortRoleName(className: String?): String {
        val simple = className?.substringAfterLast('.') ?: "Item"
        return when {
            simple.contains("Button", ignoreCase = true) -> "Button"
            simple.contains("EditText", ignoreCase = true) -> "Input"
            simple.contains("Image", ignoreCase = true) -> "Icon"
            simple.contains("Switch", ignoreCase = true) -> "Switch"
            simple.contains("CheckBox", ignoreCase = true) -> "Check"
            else -> "Item"
        }
    }

    private fun isAppWindowPackage(pkg: String): Boolean {
        if (pkg.isBlank() || pkg == packageName) return false
        val lower = pkg.lowercase()
        return lower != "com.android.systemui" &&
            lower != "android" &&
            !lower.contains("inputmethod") &&
            !lower.contains("permissioncontroller")
    }

    private fun getTargetWindowRoot(): AccessibilityNodeInfo? {
        // When ONYX HUD overlay is expanded, rootInActiveWindow points to Onyx/SystemUI instead of the app underneath.
        // Inspect interactive windows (flagRetrieveInteractiveWindows) to pick the topmost real application window.
        val windowList = runCatching { windows }.getOrNull()
        if (!windowList.isNullOrEmpty()) {
            val appWindows = windowList
                .filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
                .sortedWith(
                    compareByDescending<AccessibilityWindowInfo> { it.isActive }
                        .thenByDescending { it.isFocused }
                        .thenByDescending { it.layer }
                )
            for (window in appWindows) {
                val root = runCatching { window.root }.getOrNull() ?: continue
                val pkg = root.packageName?.toString().orEmpty()
                if (isAppWindowPackage(pkg)) {
                    return root
                }
                recycleCompat(root)
            }
        }

        val fallback = rootInActiveWindow ?: return null
        val fallbackPkg = fallback.packageName?.toString().orEmpty()
        return if (isAppWindowPackage(fallbackPkg)) {
            fallback
        } else {
            recycleCompat(fallback)
            null
        }
    }

    private fun recycleCompat(node: AccessibilityNodeInfo) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            @Suppress("DEPRECATION")
            node.recycle()
        }
    }

    companion object {
        private const val TAG = "OnyxScreenCtrl"
        private const val MAX_SCAN_DEPTH = 16
        private const val MAX_NODES = 60
        private const val AUTO_SCROLL_INTERVAL_MS = 3_600L

        private val _instance = MutableStateFlow<OnyxScreenControlService?>(null)
        val instance: StateFlow<OnyxScreenControlService?> = _instance.asStateFlow()

        private val _isConnected = MutableStateFlow(false)
        val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

        private val _isNumbersOverlayVisible = MutableStateFlow(false)
        val isNumbersOverlayVisible: StateFlow<Boolean> = _isNumbersOverlayVisible.asStateFlow()

        private val _isAutoScrolling = MutableStateFlow(false)
        val isAutoScrolling: StateFlow<Boolean> = _isAutoScrolling.asStateFlow()

        private val _lastSnapshot = MutableStateFlow<List<LiveScreenNode>>(emptyList())
        val lastSnapshot: StateFlow<List<LiveScreenNode>> = _lastSnapshot.asStateFlow()

        private val _currentPackage = MutableStateFlow("")
        val currentPackage: StateFlow<String> = _currentPackage.asStateFlow()

        private val _isProactiveAssistEnabled = MutableStateFlow(true)
        val isProactiveAssistEnabled: StateFlow<Boolean> = _isProactiveAssistEnabled.asStateFlow()

        private val _proactiveHint = MutableStateFlow<OnyxProactiveHint?>(null)
        val proactiveHint: StateFlow<OnyxProactiveHint?> = _proactiveHint.asStateFlow()

        fun setProactiveAssistEnabled(enabled: Boolean) {
            _isProactiveAssistEnabled.value = enabled
            if (!enabled) _proactiveHint.value = null
        }

        fun dismissProactiveHint() {
            _proactiveHint.value = null
        }
    }
}

/**
 * Lightweight, non-touchable Visual Ink overlay drawn directly over the live screen:
 * - Translucent numbered pills (Set-of-Marks) on interactive elements
 * - Amber highlight on sensitive/protected buttons
 * - Animated tap ripple & swipe trail cursor feedback
 */
private class OnyxVisualInkOverlayView(context: Context) : View(context) {

    private val density = context.resources.displayMetrics.density
    private var nodes: List<LiveScreenNode> = emptyList()

    private var rippleX = -1f
    private var rippleY = -1f
    private var rippleProgress = 1f
    private var rippleSensitive = false
    private var rippleAnimator: ValueAnimator? = null

    private var swipeStartX = 0f
    private var swipeStartY = 0f
    private var swipeEndX = 0f
    private var swipeEndY = 0f
    private var swipeProgress = 1f
    private var swipeAnimator: ValueAnimator? = null

    private val pillBgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pillStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.4f * density
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 11f * density
        typeface = Typeface.DEFAULT_BOLD
        textAlign = Paint.Align.CENTER
    }
    private val ripplePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3f * density
    }
    private val swipePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 5f * density
        strokeCap = Paint.Cap.ROUND
    }
    private val boxRect = RectF()

    fun setNodes(list: List<LiveScreenNode>) {
        nodes = list.filter { it.isClickable || it.isEditable }.take(40)
        invalidate()
    }

    fun triggerTapRipple(x: Float, y: Float, sensitive: Boolean) {
        rippleX = x
        rippleY = y
        rippleSensitive = sensitive
        rippleAnimator?.cancel()
        rippleAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 650L
            interpolator = DecelerateInterpolator()
            addUpdateListener {
                rippleProgress = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    fun triggerSwipeTrail(sx: Float, sy: Float, ex: Float, ey: Float) {
        swipeStartX = sx
        swipeStartY = sy
        swipeEndX = ex
        swipeEndY = ey
        swipeAnimator?.cancel()
        swipeAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 520L
            interpolator = DecelerateInterpolator()
            addUpdateListener {
                swipeProgress = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        rippleAnimator?.cancel()
        swipeAnimator?.cancel()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        val pillR = 11f * density
        // 1. Number badges (Set-of-Marks)
        for (node in nodes) {
            val accent = if (node.isSensitive) Color.parseColor("#FFB300") else Color.parseColor("#00E5FF")
            val bg = if (node.isSensitive) Color.parseColor("#CC4A2C00") else Color.parseColor("#B8051B2E")

            // Subtle element outline
            boxRect.set(node.bounds)
            pillStrokePaint.color = accent
            pillStrokePaint.alpha = 110
            canvas.drawRoundRect(boxRect, 6f * density, 6f * density, pillStrokePaint)

            // Number pill at top-left edge
            val px = (node.bounds.left + pillR).coerceIn(pillR, (width - pillR).coerceAtLeast(pillR))
            val py = (node.bounds.top + pillR).coerceIn(pillR, (height - pillR).coerceAtLeast(pillR))
            pillBgPaint.color = bg
            canvas.drawCircle(px, py, pillR, pillBgPaint)

            pillStrokePaint.color = accent
            pillStrokePaint.alpha = 230
            canvas.drawCircle(px, py, pillR, pillStrokePaint)

            val label = node.number.toString()
            val baseline = py - (textPaint.descent() + textPaint.ascent()) / 2f
            canvas.drawText(label, px, baseline, textPaint)
        }

        // 2. Tap ripple cursor
        if (rippleProgress < 1f && rippleX >= 0f && rippleY >= 0f) {
            val alpha = ((1f - rippleProgress) * 235).toInt().coerceIn(0, 255)
            val color = if (rippleSensitive) Color.parseColor("#FF5252") else Color.parseColor("#18E6A4")
            ripplePaint.color = color
            ripplePaint.alpha = alpha
            val radius = (14f + 42f * rippleProgress) * density
            canvas.drawCircle(rippleX, rippleY, radius, ripplePaint)

            pillBgPaint.color = color
            pillBgPaint.alpha = (alpha * 0.65f).toInt()
            canvas.drawCircle(rippleX, rippleY, 8f * density, pillBgPaint)
        }

        // 3. Swipe trail visual ink
        if (swipeProgress < 1f) {
            val alpha = ((1f - swipeProgress) * 220).toInt().coerceIn(0, 255)
            swipePaint.color = Color.parseColor("#00E5FF")
            swipePaint.alpha = alpha
            val curX = swipeStartX + (swipeEndX - swipeStartX) * swipeProgress
            val curY = swipeStartY + (swipeEndY - swipeStartY) * swipeProgress
            val tailX = swipeStartX + (swipeEndX - swipeStartX) * (swipeProgress - 0.35f).coerceAtLeast(0f)
            val tailY = swipeStartY + (swipeEndY - swipeStartY) * (swipeProgress - 0.35f).coerceAtLeast(0f)
            if (abs(curX - tailX) + abs(curY - tailY) > 1f) {
                canvas.drawLine(tailX, tailY, curX, curY, swipePaint)
            }
            pillBgPaint.color = Color.parseColor("#18E6A4")
            pillBgPaint.alpha = alpha
            canvas.drawCircle(curX, curY, 7f * density, pillBgPaint)
        }
    }
}
