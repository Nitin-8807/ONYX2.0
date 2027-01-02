package com.example

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.speech.RecognizerIntent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.accessibility.AccessibilityHelper
import com.example.core.assistant.DefaultAssistantHelper
import com.example.core.model.NavTab
import com.example.core.overlay.SystemOverlayHelper
import com.example.core.security.configureAppCheck
import com.example.ui.JarvisViewModel
import com.example.ui.components.FloatingOnyxChatOverlay
import com.example.ui.screens.AutomateScreen
import com.example.ui.screens.CompanionScreen
import com.example.ui.screens.HistoryScreen
import com.example.ui.screens.LiveCallOverlay
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.ToolsScreen
import com.example.ui.theme.OnyxTheme
import kotlinx.coroutines.launch
import java.util.Locale

class MainActivity : ComponentActivity() {
    private val viewModel: JarvisViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Must run before setContent, ViewModels, or any Firebase operation.
        configureAppCheck(this, intent)
        enableEdgeToEdge()
        handleAssistantLaunch(intent)
        setContent {
            val prefs by viewModel.preferences.collectAsStateWithLifecycle()
            OnyxTheme(darkTheme = prefs.darkTheme) {
                OnyxRoot(viewModel = viewModel, activity = this)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleAssistantLaunch(intent)
    }

    override fun onResume() {
        super.onResume()
        val hasMic = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO,
        ) == PackageManager.PERMISSION_GRANTED
        viewModel.ensureAlwaysOnOrbIfPermitted()
        viewModel.syncWakeLoopWithLifecycle(isForeground = true, hasMicPermission = hasMic)
    }

    override fun onPause() {
        val hasMic = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO,
        ) == PackageManager.PERMISSION_GRANTED
        viewModel.syncWakeLoopWithLifecycle(isForeground = false, hasMicPermission = hasMic)
        super.onPause()
    }

    private fun handleAssistantLaunch(launchIntent: Intent?) {
        val action = launchIntent?.action
        val startAwakeExtra = launchIntent?.getBooleanExtra(
            "extra_onyx_start_awake",
            false,
        ) == true
        if (action == Intent.ACTION_ASSIST || action == Intent.ACTION_VOICE_COMMAND || startAwakeExtra) {
            val hasMic = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.RECORD_AUDIO,
            ) == PackageManager.PERMISSION_GRANTED
            viewModel.wakeOnyx(hasMicPermission = hasMic)
        }
    }
}

@Composable
private fun OnyxRoot(
    viewModel: JarvisViewModel,
    activity: Activity,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val preferences by viewModel.preferences.collectAsStateWithLifecycle()
    val logs by viewModel.conversationLogs.collectAsStateWithLifecycle()
    val macros by viewModel.savedMacros.collectAsStateWithLifecycle()
    val learnedMemories by viewModel.learnedMemories.collectAsStateWithLifecycle()

    LaunchedEffect(uiState.statusSnackbar) {
        val message = uiState.statusSnackbar
        if (!message.isNullOrBlank()) {
            snackbarHostState.showSnackbar(message)
            viewModel.consumeSnackbar()
        }
    }

    val speechLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        viewModel.setListeningVoice(false)
        if (result.resultCode == Activity.RESULT_OK) {
            val spoken = result.data
                ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull()
            if (!spoken.isNullOrBlank()) {
                viewModel.submitPrompt(spoken)
            }
        }
    }

    val launchSpeech: () -> Unit = {
        if (viewModel.isSpeechRecognitionAvailable()) {
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(
                    RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                    RecognizerIntent.LANGUAGE_MODEL_FREE_FORM,
                )
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault())
                putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak a command for ${preferences.selectedCompanion.displayName}")
            }
            viewModel.setListeningVoice(true)
            runCatching { speechLauncher.launch(intent) }
                .onFailure {
                    viewModel.setListeningVoice(false)
                    scope.launch {
                        snackbarHostState.showSnackbar("Voice recognizer unavailable on this device.")
                    }
                }
        } else {
            scope.launch {
                snackbarHostState.showSnackbar("No speech recognizer installed. Use the text box or quick prompts.")
            }
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            launchSpeech()
        } else {
            scope.launch {
                snackbarHostState.showSnackbar(context.getString(R.string.mic_permission_rationale))
            }
        }
    }

    val hasMicPermission: () -> Boolean = {
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO,
        ) == PackageManager.PERMISSION_GRANTED
    }

    val wakePermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            viewModel.setWakeWordEnabled(true, hasMicPermission = true)
        } else {
            scope.launch {
                snackbarHostState.showSnackbar(context.getString(R.string.mic_permission_rationale))
            }
        }
    }

    val awakeNowPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        viewModel.wakeOnyx(hasMicPermission = granted)
        if (!granted) {
            scope.launch {
                snackbarHostState.showSnackbar("Awake in text mode. Grant mic for hands-free voice.")
            }
        }
    }

    val onVoiceClick: () -> Unit = {
        when {
            !hasMicPermission() -> permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            uiState.voskModelInstalled || uiState.isAwakeActive -> {
                if (uiState.isAwakeActive) viewModel.putOnyxToSleep(speakFarewell = false)
                else viewModel.wakeOnyx(hasMicPermission = true)
            }
            else -> launchSpeech()
        }
    }

    val onToggleWakeWord: (Boolean) -> Unit = { enabled ->
        if (enabled && !hasMicPermission()) {
            wakePermLauncher.launch(Manifest.permission.RECORD_AUDIO)
        } else {
            viewModel.setWakeWordEnabled(enabled, hasMicPermission = hasMicPermission())
        }
    }

    val notifPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ ->
        viewModel.toggleSystemOverlay()
    }

    val continueGuidedPermissions: () -> Unit = {
        viewModel.refreshOverlayStatus()
        when {
            !SystemOverlayHelper.canDrawOverlays(context) -> viewModel.toggleSystemOverlay()
            !AccessibilityHelper.isEnabled(context) -> {
                viewModel.openAccessibilitySettings()
                scope.launch {
                    snackbarHostState.showSnackbar("Enable Onyx under Accessibility for live Jarvis screen watch.")
                }
            }
            !SystemOverlayHelper.isIgnoringBatteryOptimizations(context) -> {
                viewModel.openBatteryOptimizationSettings()
            }
            !DefaultAssistantHelper.isDefaultAssistant(context) -> viewModel.openDefaultAssistantSettings()
            else -> scope.launch {
                snackbarHostState.showSnackbar("All 6 Jarvis permissions & background modes are active!")
            }
        }
    }

    val allPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { _ ->
        continueGuidedPermissions()
    }

    val onGrantAllPermissions: () -> Unit = {
        val missingRuntime = buildList {
            if (!hasMicPermission()) add(Manifest.permission.RECORD_AUDIO)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS,
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        if (missingRuntime.isNotEmpty()) {
            allPermLauncher.launch(missingRuntime.toTypedArray())
        } else {
            continueGuidedPermissions()
        }
    }

    val onToggleSystemOverlay: () -> Unit = {
        val needsNotif = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !uiState.isSystemOverlayRunning &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) != PackageManager.PERMISSION_GRANTED
        if (needsNotif && uiState.hasOverlayPermission) {
            notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            viewModel.toggleSystemOverlay()
        }
    }

    val onWakeOrSleepClick: () -> Unit = {
        if (uiState.isAwakeActive) {
            viewModel.putOnyxToSleep(speakFarewell = true)
        } else if (hasMicPermission()) {
            viewModel.wakeOnyx(hasMicPermission = true)
        } else {
            awakeNowPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    // Keep screen awake continuously while Onyx is in Awake-Until-Sleep mode
    DisposableEffect(uiState.isAwakeActive) {
        if (uiState.isAwakeActive) {
            activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            activity.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            activity.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    // Back from secondary tabs returns to Companion home
    if (uiState.currentTab != NavTab.COMPANION && !uiState.isLiveCallOpen && !uiState.isFloatingChatExpanded) {
        BackHandler { viewModel.selectTab(NavTab.COMPANION) }
    }

    val navItems = listOf(
        Triple(NavTab.COMPANION, R.string.nav_companion, Icons.Filled.GraphicEq to Icons.Outlined.GraphicEq),
        Triple(NavTab.AUTOMATE, R.string.nav_automate, Icons.Filled.AutoFixHigh to Icons.Outlined.AutoFixHigh),
        Triple(NavTab.TOOLS, R.string.nav_tools, Icons.Filled.Tune to Icons.Outlined.Tune),
        Triple(NavTab.HISTORY, R.string.nav_history, Icons.Filled.History to Icons.Outlined.History),
        Triple(NavTab.SETTINGS, R.string.nav_settings, Icons.Filled.Settings to Icons.Outlined.Settings),
    )

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            snackbarHost = { SnackbarHost(snackbarHostState) },
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets.safeDrawing,
            bottomBar = {
                if (!useRail) {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        windowInsets = WindowInsets.navigationBars,
                    ) {
                        navItems.forEach { (tab, labelRes, icons) ->
                            val selected = uiState.currentTab == tab
                            NavigationBarItem(
                                selected = selected,
                                onClick = { viewModel.selectTab(tab) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) icons.first else icons.second,
                                        contentDescription = stringResource(labelRes),
                                    )
                                },
                                label = { Text(stringResource(labelRes)) },
                                modifier = Modifier.testTag("nav_${tab.route}"),
                            )
                        }
                    }
                }
            },
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                if (useRail) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars),
                    ) {
                        navItems.forEach { (tab, labelRes, icons) ->
                            val selected = uiState.currentTab == tab
                            NavigationRailItem(
                                selected = selected,
                                onClick = { viewModel.selectTab(tab) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) icons.first else icons.second,
                                        contentDescription = stringResource(labelRes),
                                    )
                                },
                                label = { Text(stringResource(labelRes)) },
                                modifier = Modifier.testTag("rail_${tab.route}"),
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    Crossfade(
                        targetState = uiState.currentTab,
                        modifier = Modifier
                            .fillMaxSize()
                            .widthIn(max = 720.dp),
                        label = "tab_crossfade",
                    ) { tab ->
                        when (tab) {
                            NavTab.COMPANION -> CompanionScreen(
                                uiState = uiState,
                                preferences = preferences,
                                onStepCompanion = viewModel::stepCompanion,
                                onSelectCompanion = viewModel::selectCompanion,
                                onSelectAnimationState = viewModel::setAnimationState,
                                onPromptInputChange = viewModel::updatePromptInput,
                                onSubmitPrompt = viewModel::submitPrompt,
                                onVoiceButtonClick = onVoiceClick,
                                onOpenLiveCall = { viewModel.setLiveCallOpen(true) },
                                onToggleTts = { viewModel.setTtsEnabled(!preferences.ttsEnabled) },
                                onApproveConfirm = viewModel::approvePendingConfirm,
                                onExecuteAction = viewModel::executeSystemAction,
                                onToggleTorch = viewModel::toggleTorch,
                                onOpenAutomate = { viewModel.selectTab(NavTab.AUTOMATE) },
                                onOpenSettings = { viewModel.selectTab(NavTab.SETTINGS) },
                                onWakeOrSleepClick = onWakeOrSleepClick,
                                onToggleSystemOverlay = onToggleSystemOverlay,
                            )

                            NavTab.AUTOMATE -> AutomateScreen(
                                uiState = uiState,
                                preferences = preferences,
                                onPlayPlan = viewModel::playPlan,
                                onStepPlan = viewModel::stepPlanForward,
                                onResetPlan = viewModel::resetPlanPlayback,
                                onSelectBadge = viewModel::selectBadge,
                                onSelectInkStyle = viewModel::setInkStyle,
                                onToggleBadges = viewModel::setShowNumericBadges,
                                onSaveMacro = viewModel::saveCurrentAsMacro,
                                onApproveConfirm = viewModel::approvePendingConfirm,
                            )

                            NavTab.TOOLS -> ToolsScreen(
                                uiState = uiState,
                                savedMacros = macros,
                                onCrossScriptQueryChange = viewModel::updateCrossScriptQuery,
                                onSafetyInputChange = viewModel::updateSafetyInput,
                                onRunMacro = viewModel::runMacro,
                                onDeleteMacro = viewModel::deleteMacro,
                                onExecuteAction = viewModel::executeSystemAction,
                                onToggleTorch = viewModel::toggleTorch,
                                onRefreshTelemetry = viewModel::refreshTelemetry,
                            )

                            NavTab.HISTORY -> HistoryScreen(
                                uiState = uiState,
                                logs = logs,
                                learnedMemories = learnedMemories,
                                onSearchChange = viewModel::updateHistorySearch,
                                onDeleteLog = viewModel::deleteLog,
                                onClearAllLogs = viewModel::clearAllLogs,
                                onAddMemory = viewModel::addLearnedMemory,
                                onDeleteMemory = viewModel::deleteLearnedMemory,
                                onOpenSettings = { viewModel.selectTab(NavTab.SETTINGS) },
                            )

                            NavTab.SETTINGS -> SettingsScreen(
                                uiState = uiState,
                                preferences = preferences,
                                onSelectBrainProfile = viewModel::setBrainProfile,
                                onCompactBrainHeap = viewModel::compactBrainHeap,
                                onTeachFact = viewModel::addLearnedMemory,
                                onSelectCompanion = viewModel::selectCompanion,
                                onSelectInkStyle = viewModel::setInkStyle,
                                onToggleBadges = viewModel::setShowNumericBadges,
                                onToggleDarkTheme = viewModel::setDarkTheme,
                                onToggleTts = viewModel::setTtsEnabled,
                                onSpeechRateChange = viewModel::setSpeechRate,
                                onTestVoice = viewModel::testVoicePlayback,
                                onClearAllLogs = viewModel::clearAllLogs,
                                onClearLearnedFacts = viewModel::clearLearnedMemories,
                                onSelectCloudAiMode = viewModel::setCloudAiMode,
                                onSaveCustomApiKey = viewModel::saveCustomApiKey,
                                onClearCustomApiKey = viewModel::clearCustomApiKey,
                                onToggleWakeWord = onToggleWakeWord,
                                onSaveWakePhrase = viewModel::setWakePhrase,
                                onToggleFloatingChat = viewModel::setFloatingChatEnabled,
                                onWakeOrSleepClick = onWakeOrSleepClick,
                                onOpenDefaultAssistantSettings = viewModel::openDefaultAssistantSettings,
                                onToggleSystemOverlay = onToggleSystemOverlay,
                                onGrantAllPermissions = onGrantAllPermissions,
                                onSelectVoskModelLang = viewModel::selectVoskModelLang,
                                onDownloadVoskModel = viewModel::downloadVoskModel,
                                onDeleteVoskModel = viewModel::deleteVoskModel,
                                onOpenAccessibilitySettings = viewModel::openAccessibilitySettings,
                                onToggleScreenNumbers = viewModel::toggleScreenNumbersOverlay,
                                onRunQuickScreenCommand = viewModel::runQuickScreenCommand,
                                onSaveFormProfile = viewModel::saveFormProfile,
                                onClearFormProfile = viewModel::clearFormProfile,
                                onToggleProactiveWatch = viewModel::setProactiveScreenAssist,
                                onOpenBatterySettings = viewModel::openBatteryOptimizationSettings,
                            )
                        }
                    }
                }
            }
        }

        // Draggable Floating 3D Onyx Orb + Expandable Chat Box
        if (preferences.floatingChatEnabled && !uiState.isLiveCallOpen) {
            FloatingOnyxChatOverlay(
                persona = preferences.selectedCompanion,
                animationState = uiState.animationState,
                messages = uiState.chatMessages,
                streamingSpeech = uiState.streamingSpeech,
                isStreaming = uiState.isStreaming,
                isExpanded = uiState.isFloatingChatExpanded,
                isAwakeActive = uiState.isAwakeActive,
                isWakeListening = uiState.isWakeListening,
                wakeWordEnabled = preferences.wakeWordEnabled,
                wakePhrase = preferences.wakePhrase,
                livePartialTranscript = uiState.livePartialTranscript,
                onToggleExpanded = viewModel::setFloatingChatExpanded,
                onWakeOrSleepClick = onWakeOrSleepClick,
                onMicClick = onVoiceClick,
                onSendMessage = { text -> viewModel.submitPrompt(text) },
                showCollapsedOrb = uiState.currentTab != NavTab.COMPANION && !uiState.isSystemOverlayRunning,
                modifier = Modifier.windowInsetsPadding(WindowInsets.safeDrawing),
            )
        }

        AnimatedVisibility(
            visible = uiState.isLiveCallOpen,
            enter = fadeIn(),
            exit = fadeOut(),
        ) {
            LiveCallOverlay(
                persona = preferences.selectedCompanion,
                isMicMuted = uiState.isMicMuted,
                lastSpeech = uiState.streamingSpeech,
                onToggleMute = viewModel::toggleMicMute,
                onTriggerVoice = onVoiceClick,
                onEndCall = { viewModel.setLiveCallOpen(false) },
            )
        }
    }
}
