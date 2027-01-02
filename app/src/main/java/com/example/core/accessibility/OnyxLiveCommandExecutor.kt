package com.example.core.accessibility

import android.content.Context
import android.view.KeyEvent

data class LiveCommandResult(
    val handled: Boolean,
    val replySpeech: String,
    val intentTag: String,
    val needsAccessibility: Boolean = false,
    val blockedSensitive: Boolean = false,
)

enum class VoiceApprovalDecision {
    APPROVE,
    CANCEL,
    NONE,
}

/**
 * Classifies hands-free voice replies when Onyx is waiting for confirmation on a gated action
 * (like Call or SMS draft) so users never have to touch the screen to approve or cancel.
 */
object VoiceApprovalHelper {
    private val approvePhrases = setOf(
        "yes", "yeah", "yep", "ok", "okay", "approve", "approved", "confirm", "confirmed",
        "execute", "run", "proceed", "go ahead", "do it", "yes do it", "send", "call",
        "haan", "ha", "han", "haanji", "ha ji", "ji haan", "theek hai", "thik hai",
        "kar do", "kardo", "bhej do", "bhejdo", "chalu karo", "approve karo", "confirm karo",
        "call karo", "call lagao", "haan kar do", "haan bhej do", "yes approve", "yes confirm",
        "हाँ", "हां", "हा", "हाँजी", "ठीक है", "कर दो", "भेज दो", "स्वीकार",
    )

    private val cancelPhrases = setOf(
        "no", "nope", "nah", "cancel", "stop", "abort", "dismiss", "skip", "never mind", "nevermind",
        "nahi", "na", "nahin", "mat karo", "mat bhejo", "ruko", "band karo", "rehne do", "rakh do",
        "cancel karo", "nahi chahiye", "chhodo", "नहीं", "ना", "मत करो", "रद्द", "रुको",
    )

    fun classify(rawPrompt: String): VoiceApprovalDecision {
        val norm = rawPrompt.trim().lowercase().trim(' ', '.', '!', '?', ',')
        if (norm in approvePhrases) return VoiceApprovalDecision.APPROVE
        if (norm in cancelPhrases) return VoiceApprovalDecision.CANCEL
        return VoiceApprovalDecision.NONE
    }
}

/**
 * Parses and executes real-time live screen, media, music, window, and editor control commands
 * in English, Hindi, and Hinglish — combining proven patterns from deepx-jarvis, joyride,
 * deskdive, and freefall with strict safety guards:
 * - Natural music/song/reels/video launch ("lo fi music lagao", "gaana bajao", "reels lagao", "play <query>")
 * - YouTube & universal media keys (play/pause/next/prev/mute/volume up/down/full)
 * - Safe app launching (YouTube, YT Music, Spotify, Chrome, Maps, WhatsApp, Instagram, Telegram, Calculator, etc.)
 * - Official Aadhaar (myAadhaar), DigiLocker, Parivahan, IRCTC, UMANG & HTTPS browser navigation
 * - Window controls (switch/last app, split screen, full screen, lock screen, recents, notifications, screenshot)
 * - Gesture suite (tap, double tap, long press, bare number tap, scroll up/down/top/bottom, swipe left/right, auto-scroll reels)
 * - Editor controls (type, clear text, submit/enter, safe form autofill & field-by-field voice entry)
 */
object OnyxLiveCommandExecutor {

    private val numberWords = mapOf(
        "one" to 1, "ek" to 1, "first" to 1, "एक" to 1,
        "two" to 2, "do" to 2, "second" to 2, "दो" to 2,
        "three" to 3, "teen" to 3, "third" to 3, "तीन" to 3,
        "four" to 4, "char" to 4, "chaar" to 4, "चार" to 4,
        "five" to 5, "paanch" to 5, "panch" to 5, "पांच" to 5, "पाँच" to 5,
        "six" to 6, "chhe" to 6, "che" to 6, "छह" to 6,
        "seven" to 7, "saat" to 7, "सात" to 7,
        "eight" to 8, "aath" to 8, "आठ" to 8,
        "nine" to 9, "nau" to 9, "नौ" to 9,
        "ten" to 10, "das" to 10, "दस" to 10,
        "eleven" to 11, "gyarah" to 11, "ग्यारह" to 11,
        "twelve" to 12, "barah" to 12, "बारह" to 12,
        "thirteen" to 13, "terah" to 13, "तेरह" to 13,
        "fourteen" to 14, "chaudah" to 14, "चौदह" to 14,
        "fifteen" to 15, "pandrah" to 15, "पंद्रह" to 15,
        "sixteen" to 16, "solah" to 16, "सोलह" to 16,
        "seventeen" to 17, "satrah" to 17, "सत्रह" to 17,
        "eighteen" to 18, "atharah" to 18, "अठारह" to 18,
        "nineteen" to 19, "unnis" to 19, "उन्नीस" to 19,
        "twenty" to 20, "bees" to 20, "बीस" to 20,
    )

    private val NUMBER_TOKEN_PATTERN =
        "(\\d{1,2}|one|two|three|four|five|six|seven|eight|nine|ten|eleven|twelve|thirteen|fourteen|fifteen|sixteen|seventeen|eighteen|nineteen|twenty|ek|do|teen|char|chaar|paanch|panch|chhe|che|saat|aath|nau|das|gyarah|barah|terah|chaudah|pandrah|solah|satrah|atharah|unnis|bees|एक|दो|तीन|चार|पांच|पाँच|छह|सात|आठ|नौ|दस|ग्यारह|बारह|तेरह|चौदह|पंद्रह|सोलह|सत्रह|अठारह|उन्नीस|बीस)"

    fun tryExecute(
        context: Context,
        rawPrompt: String,
        formProfile: OnyxFormProfile = OnyxFormProfile(),
    ): LiveCommandResult {
        val digitNormalized = normalizeDigits(rawPrompt.trim())
        val cleaned = if (isFreeTextInputCommand(digitNormalized)) {
            digitNormalized
        } else {
            normalizeDevanagariToHinglish(digitNormalized)
        }
        val lower = cleaned.lowercase().trim(' ', '.', '!', '?', ',')

        // ---- 0. Direct Intent Actions (work even WITHOUT AccessibilityService!) ----

        // 0a. Official Aadhaar Download Portal (never collects/stores Aadhaar/OTP/CAPTCHA)
        if (listOf(
                "aadhaar download", "aadhar download", "download aadhaar", "download aadhar",
                "eaadhaar", "e-aadhaar", "myaadhaar", "uidai", "आधार डाउनलोड", "आधार कार्ड डाउनलोड",
            ).any { it in lower }
        ) {
            val ok = OnyxWebAndMediaActions.openOfficialAadhaarPortal(context)
            return LiveCommandResult(
                handled = true,
                replySpeech = if (ok) {
                    "Opened official myAadhaar portal (myaadhaar.uidai.gov.in). Tap \"Download Aadhaar\", then enter your Aadhaar/VID, CAPTCHA, and OTP manually — Onyx never reads or saves them."
                } else {
                    "Could not open browser for myAadhaar portal."
                },
                intentTag = "OFFICIAL_AADHAAR_PORTAL",
            )
        }

        // 0b. Other official portals
        val portalMap = listOf(
            listOf("digilocker", "digi locker", "डिजीलॉकर") to (OnyxWebAndMediaActions.OFFICIAL_DIGILOCKER_URL to "DigiLocker"),
            listOf("parivahan", "driving licence", "rc download", "परिवहन") to (OnyxWebAndMediaActions.OFFICIAL_PARIVAHAN_URL to "Parivahan"),
            listOf("irctc", "train ticket", "रेल टिकट") to (OnyxWebAndMediaActions.OFFICIAL_IRCTC_URL to "IRCTC"),
            listOf("umang", "उमंग") to (OnyxWebAndMediaActions.OFFICIAL_UMANG_URL to "UMANG"),
        )
        for ((keys, target) in portalMap) {
            if (keys.any { it in lower }) {
                val ok = OnyxWebAndMediaActions.openHttpsUrl(context, target.first)
                return LiveCommandResult(
                    handled = true,
                    replySpeech = if (ok) "Opened official ${target.second} portal in your browser." else "Could not open ${target.second}.",
                    intentTag = "OPEN_OFFICIAL_PORTAL",
                )
            }
        }

        // 0c. Volume controls (instant AudioManager response)
        if (lower in setOf("volume full", "max volume", "full volume", "awaaz full", "awaaz badha do full")) {
            val ok = OnyxWebAndMediaActions.adjustMediaVolume(context, 2)
            return LiveCommandResult(true, if (ok) "Volume turned up high." else "Volume control unavailable.", "MEDIA_VOLUME_MAX")
        }
        if (lower in setOf("volume up", "increase volume", "awaaz badhao", "awaz badhao", "sound up", "louder", "आवाज बढ़ाओ")) {
            val ok = OnyxWebAndMediaActions.adjustMediaVolume(context, 1)
            return LiveCommandResult(true, if (ok) "Volume increased." else "Volume control unavailable.", "MEDIA_VOLUME_UP")
        }
        if (lower in setOf("volume down", "decrease volume", "lower volume", "awaaz kam", "awaaz kam karo", "awaz kam karo", "quieter", "आवाज कम")) {
            val ok = OnyxWebAndMediaActions.adjustMediaVolume(context, -1)
            return LiveCommandResult(true, if (ok) "Volume lowered." else "Volume control unavailable.", "MEDIA_VOLUME_DOWN")
        }
        if (lower in setOf("mute", "unmute", "toggle mute", "mute volume", "sound band", "awaaz band")) {
            val ok = OnyxWebAndMediaActions.adjustMediaVolume(context, 0)
            return LiveCommandResult(true, if (ok) "Toggled media mute." else "Mute control unavailable.", "MEDIA_MUTE")
        }

        // 0d. Reels / Shorts open & playback intents (deepx-jarvis InstantIntentRouter style)
        if (lower in setOf("reels lagao", "reels chalao", "open reels", "open shorts", "shorts lagao", "shorts chalao", "youtube shorts", "रील्स लगाओ", "रील्स चलाओ")) {
            val ok = OnyxWebAndMediaActions.openYouTubeReelsOrShorts(context)
            return LiveCommandResult(true, if (ok) "Opened Shorts / Reels." else "Could not open Shorts.", "REELS_OPEN")
        }

        // 0e. Natural English / Hindi / Hinglish music, song & YouTube play/search commands
        // Fixes screenshot bug: "Lo fi music lagao" now launches music/YouTube instead of RAM tip!
        val isGenericMediaWord = lower in setOf("music", "song", "songs", "gaana", "gana", "music lagao", "gaana lagao", "gana lagao", "gaana bajao", "music bajao", "music chalao", "play music", "play song", "play songs", "गाना चलाओ", "गाना बजाओ", "संगीत चलाओ")
        if (isGenericMediaWord) {
            val ok = OnyxWebAndMediaActions.openMusicApp(context)
            return LiveCommandResult(true, if (ok) "Opened Music app." else "Could not open Music.", "MUSIC_OPEN")
        }

        val hinglishPlaySuffix = Regex("^(.+?)\\s+(?:lagao|bajao|chalao|sunao|play karo|search karo|लगाओ|बजाओ|चलाओ|सुनाओ)$", RegexOption.IGNORE_CASE).find(cleaned)
        val ytPlayPrefix = Regex("^(?:play|chalao|sunao|bajao|lagao)\\s+(.+?)\\s+(?:on youtube|youtube par|youtube pe|in youtube)$", RegexOption.IGNORE_CASE).find(cleaned)
            ?: Regex("^(?:youtube\\s+(?:search|play|par|pe|mein)|search\\s+youtube\\s+(?:for)?)\\s+(.+)$", RegexOption.IGNORE_CASE).find(cleaned)
            ?: Regex("^(?:play|bajao|sunao)\\s+(.+)$", RegexOption.IGNORE_CASE).find(cleaned)

        val matchedMediaQuery = when {
            ytPlayPrefix != null -> ytPlayPrefix.groupValues[1].trim()
            hinglishPlaySuffix != null -> hinglishPlaySuffix.groupValues[1].trim()
            else -> null
        }
        val mediaQueryLower = matchedMediaQuery?.lowercase().orEmpty()
        val isNonMediaVerbTarget = mediaQueryLower in setOf(
            "call", "phone", "timer", "alarm", "torch", "light", "flashlight", "batti",
            "wifi", "bluetooth", "hotspot", "data", "brightness", "video", "pause", "next", "previous", "reels", "reel", "shorts", "short",
            "form", "setting", "settings",
        ) || mediaQueryLower.startsWith("call ") || mediaQueryLower.startsWith("phone ")
        if (!matchedMediaQuery.isNullOrBlank() && !isNonMediaVerbTarget && matchedMediaQuery.length >= 2) {
            val isMusicIntent = listOf("music", "song", "songs", "lo fi", "lofi", "gaana", "gana", "audio", "playlist", "beat", "beats", "bhajan", "rap", "mp3", "गाना", "संगीत")
                .any { it in mediaQueryLower }
            val cleanQuery = matchedMediaQuery
                .replace(Regex("(?i)\\s+(?:on youtube|youtube par|youtube pe|in youtube|on spotify)$"), "")
                .trim()
            if (cleanQuery.isNotBlank()) {
                val ok = if (isMusicIntent && "youtube" !in lower) {
                    OnyxWebAndMediaActions.openMusicApp(context, cleanQuery)
                } else {
                    OnyxWebAndMediaActions.searchYouTube(context, cleanQuery)
                }
                val dest = if (isMusicIntent && "youtube" !in lower) "Music / YouTube" else "YouTube"
                return LiveCommandResult(
                    handled = true,
                    replySpeech = if (ok) "Playing \"$cleanQuery\" on $dest." else "Could not open $dest.",
                    intentTag = if (isMusicIntent) "MUSIC_SEARCH_PLAY" else "YOUTUBE_SEARCH",
                )
            }
        }

        // 0f. Universal media playback keys
        if (lower in setOf("pause", "pause video", "video pause", "youtube pause", "pause music", "roko", "video roko", "रोको")) {
            val ok = OnyxWebAndMediaActions.sendMediaKey(context, KeyEvent.KEYCODE_MEDIA_PAUSE)
            return LiveCommandResult(true, if (ok) "Paused playback." else "Media pause unavailable.", "MEDIA_PAUSE")
        }
        if (lower in setOf("resume", "resume video", "play video", "youtube play", "resume music", "chalu karo")) {
            val ok = OnyxWebAndMediaActions.sendMediaKey(context, KeyEvent.KEYCODE_MEDIA_PLAY)
            return LiveCommandResult(true, if (ok) "Resumed playback." else "Media play unavailable.", "MEDIA_PLAY")
        }
        if (lower in setOf("play pause", "toggle play", "play/pause")) {
            val ok = OnyxWebAndMediaActions.sendMediaKey(context, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
            return LiveCommandResult(true, if (ok) "Toggled play/pause." else "Media toggle unavailable.", "MEDIA_PLAY_PAUSE")
        }
        if (lower in setOf("next video", "next song", "next track", "agla video", "agla gaana", "अगला वीडियो", "अगला गाना")) {
            val ok = OnyxWebAndMediaActions.sendMediaKey(context, KeyEvent.KEYCODE_MEDIA_NEXT)
            return LiveCommandResult(true, if (ok) "Skipped to next." else "Next track unavailable.", "MEDIA_NEXT")
        }
        if (lower in setOf("previous video", "previous song", "prev video", "pichla video", "pichla gaana", "पिछला वीडियो")) {
            val ok = OnyxWebAndMediaActions.sendMediaKey(context, KeyEvent.KEYCODE_MEDIA_PREVIOUS)
            return LiveCommandResult(true, if (ok) "Went to previous." else "Previous track unavailable.", "MEDIA_PREV")
        }

        // 0g. Safe known app launcher (Play-compliant explicit map, no QUERY_ALL_PACKAGES!)
        val openAppMatch = Regex("^(?:open|launch|start|kholo)\\s+(.+?)(?:\\s+(?:app|kholo|open karo))?$", RegexOption.IGNORE_CASE).find(cleaned)
            ?: Regex("^(.+?)\\s+(?:kholo|open karo|खोलो)$", RegexOption.IGNORE_CASE).find(cleaned)
        if (openAppMatch != null) {
            val appName = openAppMatch.groupValues[1].trim()
            val knownResult = OnyxWebAndMediaActions.openKnownApp(context, appName)
            if (knownResult != null) {
                return LiveCommandResult(
                    handled = true,
                    replySpeech = if (knownResult) "Opened $appName." else "$appName is not installed on this device.",
                    intentTag = "OPEN_APP",
                )
            }
        }
        if (lower in setOf("open youtube", "youtube", "youtube kholo", "yt kholo", "यूट्यूब खोलो", "launch youtube")) {
            val ok = OnyxWebAndMediaActions.openYouTube(context)
            return LiveCommandResult(true, if (ok) "Opened YouTube." else "Could not open YouTube.", "YOUTUBE_OPEN")
        }

        // 0h. Web Browser open & safe HTTPS website navigation
        if (lower in setOf("open browser", "open chrome", "browser kholo", "chrome kholo", "ब्राउज़र खोलो")) {
            val ok = OnyxWebAndMediaActions.openBrowser(context)
            return LiveCommandResult(true, if (ok) "Opened browser." else "Could not open browser.", "BROWSER_OPEN")
        }
        val siteMatch = Regex("^(?:open website|open site|go to|visit|browse to|open)\\s+([a-zA-Z0-9][a-zA-Z0-9.\\-]{1,80}(?:/\\S*)?)$", RegexOption.IGNORE_CASE).find(cleaned)
        if (siteMatch != null) {
            val candidate = siteMatch.groupValues[1].trim()
            val openedHost = OnyxWebAndMediaActions.openWebsiteSafely(context, candidate)
            if (openedHost != null) {
                return LiveCommandResult(
                    handled = true,
                    replySpeech = "Opened https://$openedHost in your browser.",
                    intentTag = "BROWSER_NAVIGATE",
                )
            }
        }

        // ---- 1. Accessibility-Backed Live Screen, Window, Reels & Editor Commands ----
        val matchedIntent = detectScreenIntent(cleaned, lower) ?: return LiveCommandResult(
            handled = false,
            replySpeech = "",
            intentTag = "",
        )

        val service = OnyxScreenControlService.instance.value
        if (service == null || !AccessibilityHelper.isEnabled(context)) {
            return LiveCommandResult(
                handled = true,
                replySpeech = "Enable Onyx Live Screen Control in Settings → Accessibility to run live taps, scrolling, split screen, and form filling.",
                intentTag = "LIVE_ACCESSIBILITY_OFF",
                needsAccessibility = true,
            )
        }

        return when (matchedIntent) {
            is ParsedScreenCmd.FillForm -> {
                val res = service.fillVisibleForm(formProfile)
                LiveCommandResult(true, res.message, "LIVE_FILL_FORM", blockedSensitive = res.skippedSensitiveCount > 0)
            }

            is ParsedScreenCmd.FillField -> {
                val res = service.fillSingleFieldByLabel(matchedIntent.fieldLabel, matchedIntent.value)
                LiveCommandResult(
                    handled = true,
                    replySpeech = res.message,
                    intentTag = if (res.blockedSensitive) "LIVE_SAFETY_BLOCK" else "LIVE_FILL_FIELD",
                    blockedSensitive = res.blockedSensitive,
                )
            }

            is ParsedScreenCmd.ClearText -> {
                val res = service.clearFocusedInput()
                LiveCommandResult(true, res.message, "LIVE_CLEAR_TEXT", blockedSensitive = res.blockedSensitive)
            }

            is ParsedScreenCmd.SubmitIme -> {
                val res = service.submitSafeImeAction()
                LiveCommandResult(true, res.message, "LIVE_SUBMIT_IME", blockedSensitive = res.blockedSensitive)
            }

            is ParsedScreenCmd.ShowNumbers -> {
                service.setNumbersOverlayVisible(true)
                val count = service.scanCurrentScreen(force = true).count { it.isClickable || it.isEditable }
                LiveCommandResult(
                    handled = true,
                    replySpeech = if (count > 0) {
                        "Showing $count numbered badges on screen. Say a number or \"tap <number>\"."
                    } else {
                        "Numbers overlay ON, no clickable items detected on the app underneath right now."
                    },
                    intentTag = "LIVE_SHOW_NUMBERS",
                )
            }

            is ParsedScreenCmd.HideNumbers -> {
                service.setNumbersOverlayVisible(false)
                LiveCommandResult(true, "Hidden screen number badges.", "LIVE_HIDE_NUMBERS")
            }

            is ParsedScreenCmd.ReadScreen -> {
                LiveCommandResult(true, service.summarizeCurrentScreen(), "LIVE_READ_SCREEN")
            }

            is ParsedScreenCmd.GoBack -> {
                LiveCommandResult(true, if (service.goBack()) "Went back." else "Back action unavailable.", "LIVE_BACK")
            }

            is ParsedScreenCmd.GoHome -> {
                LiveCommandResult(true, if (service.goHome()) "Going home." else "Home action unavailable.", "LIVE_HOME")
            }

            is ParsedScreenCmd.SwitchApp -> {
                LiveCommandResult(true, if (service.switchToPreviousApp()) "Switched to previous app." else "Couldn't switch apps right now.", "LIVE_SWITCH_APP")
            }

            is ParsedScreenCmd.ToggleSplitScreen -> {
                val wasSplit = service.isSplitScreenActive()
                val ok = service.toggleSplitScreen()
                val msg = when {
                    !ok -> "Split screen is not supported by this app or screen."
                    wasSplit -> "Exited split screen."
                    else -> "Toggled split screen — pick the second app."
                }
                LiveCommandResult(true, msg, "LIVE_SPLIT_SCREEN")
            }

            is ParsedScreenCmd.LockScreen -> {
                LiveCommandResult(true, if (service.lockScreenAction()) "Locking screen." else "Screen lock requires Android 9 or newer.", "LIVE_LOCK_SCREEN")
            }

            is ParsedScreenCmd.Recents -> {
                LiveCommandResult(true, if (service.openRecents()) "Opened recent apps." else "Recents unavailable.", "LIVE_RECENTS")
            }

            is ParsedScreenCmd.Notifications -> {
                LiveCommandResult(true, if (service.openNotifications()) "Opened notifications." else "Could not open notifications.", "LIVE_NOTIFICATIONS")
            }

            is ParsedScreenCmd.QuickSettings -> {
                LiveCommandResult(true, if (service.openQuickSettings()) "Opened quick settings." else "Could not open quick settings.", "LIVE_QUICK_SETTINGS")
            }

            is ParsedScreenCmd.Screenshot -> {
                LiveCommandResult(
                    true,
                    if (service.takeScreenshotAction()) "Screenshot captured." else "Screenshot requires Android 9 or newer.",
                    "LIVE_SCREENSHOT",
                )
            }

            is ParsedScreenCmd.AutoScrollStart -> {
                service.startAutoScroll(down = matchedIntent.down)
                LiveCommandResult(
                    true,
                    "Auto-scrolling ${if (matchedIntent.down) "down" else "up"}. Say \"stop scrolling\" anytime.",
                    "LIVE_AUTO_SCROLL_START",
                )
            }

            is ParsedScreenCmd.AutoScrollStop -> {
                service.stopAutoScroll()
                LiveCommandResult(true, "Stopped auto-scrolling.", "LIVE_AUTO_SCROLL_STOP")
            }

            is ParsedScreenCmd.ScrollTop -> {
                service.scrollToTop()
                LiveCommandResult(true, "Scrolling to top.", "LIVE_SCROLL_TOP")
            }

            is ParsedScreenCmd.ScrollBottom -> {
                service.scrollToBottom()
                LiveCommandResult(true, "Scrolling to bottom.", "LIVE_SCROLL_BOTTOM")
            }

            is ParsedScreenCmd.ScrollDown -> {
                LiveCommandResult(true, if (service.scrollDown()) "Scrolled down." else "Couldn't scroll down here.", "LIVE_SCROLL_DOWN")
            }

            is ParsedScreenCmd.ScrollUp -> {
                LiveCommandResult(true, if (service.scrollUp()) "Scrolled up." else "Couldn't scroll up here.", "LIVE_SCROLL_UP")
            }

            is ParsedScreenCmd.SwipeLeft -> {
                LiveCommandResult(true, if (service.swipeLeft()) "Swiped left." else "Couldn't swipe left.", "LIVE_SWIPE_LEFT")
            }

            is ParsedScreenCmd.SwipeRight -> {
                LiveCommandResult(true, if (service.swipeRight()) "Swiped right." else "Couldn't swipe right.", "LIVE_SWIPE_RIGHT")
            }

            is ParsedScreenCmd.TapNumber -> {
                val res = service.tapByNumber(matchedIntent.number, doubleTap = matchedIntent.doubleTap, longPress = matchedIntent.longPress)
                LiveCommandResult(
                    handled = true,
                    replySpeech = res.message,
                    intentTag = if (res.blockedSensitive) "LIVE_SAFETY_BLOCK" else "LIVE_TAP_NUMBER",
                    blockedSensitive = res.blockedSensitive,
                )
            }

            is ParsedScreenCmd.TapText -> {
                val res = service.tapByText(matchedIntent.query, doubleTap = matchedIntent.doubleTap, longPress = matchedIntent.longPress)
                LiveCommandResult(
                    handled = true,
                    replySpeech = res.message,
                    intentTag = if (res.blockedSensitive) "LIVE_SAFETY_BLOCK" else "LIVE_TAP_TEXT",
                    blockedSensitive = res.blockedSensitive,
                )
            }

            is ParsedScreenCmd.TypeText -> {
                val res = service.typeTextIntoFocusedOrVisibleInput(matchedIntent.text)
                LiveCommandResult(
                    handled = true,
                    replySpeech = res.message,
                    intentTag = if (res.blockedSensitive) "LIVE_SAFETY_BLOCK" else "LIVE_TYPE_TEXT",
                    blockedSensitive = res.blockedSensitive,
                )
            }
        }
    }

    private sealed class ParsedScreenCmd {
        data object FillForm : ParsedScreenCmd()
        data class FillField(val fieldLabel: String, val value: String) : ParsedScreenCmd()
        data object ClearText : ParsedScreenCmd()
        data object SubmitIme : ParsedScreenCmd()
        data object ShowNumbers : ParsedScreenCmd()
        data object HideNumbers : ParsedScreenCmd()
        data object ReadScreen : ParsedScreenCmd()
        data object GoBack : ParsedScreenCmd()
        data object GoHome : ParsedScreenCmd()
        data object SwitchApp : ParsedScreenCmd()
        data object ToggleSplitScreen : ParsedScreenCmd()
        data object LockScreen : ParsedScreenCmd()
        data object Recents : ParsedScreenCmd()
        data object Notifications : ParsedScreenCmd()
        data object QuickSettings : ParsedScreenCmd()
        data object Screenshot : ParsedScreenCmd()
        data class AutoScrollStart(val down: Boolean) : ParsedScreenCmd()
        data object AutoScrollStop : ParsedScreenCmd()
        data object ScrollTop : ParsedScreenCmd()
        data object ScrollBottom : ParsedScreenCmd()
        data object ScrollDown : ParsedScreenCmd()
        data object ScrollUp : ParsedScreenCmd()
        data object SwipeLeft : ParsedScreenCmd()
        data object SwipeRight : ParsedScreenCmd()
        data class TapNumber(val number: Int, val doubleTap: Boolean = false, val longPress: Boolean = false) : ParsedScreenCmd()
        data class TapText(val query: String, val doubleTap: Boolean = false, val longPress: Boolean = false) : ParsedScreenCmd()
        data class TypeText(val text: String) : ParsedScreenCmd()
    }

    private fun detectScreenIntent(cleaned: String, lower: String): ParsedScreenCmd? {
        // 1. Safe Form Autofill & Editor Controls (Joyride SkydiveEditor pattern)
        if (listOf("fill form", "auto fill", "autofill", "form bharo", "form fill", "फॉर्म भरो").any { it in lower }) {
            return ParsedScreenCmd.FillForm
        }
        val fillFieldRegex = Regex("^(?:fill|enter|bharo)\\s+(name|full name|email|phone|mobile|city|state|pincode|pin code|zip|address)\\s+(?:as\\s+|with\\s+)?(.+)$", RegexOption.IGNORE_CASE)
        fillFieldRegex.find(cleaned)?.let { match ->
            return ParsedScreenCmd.FillField(match.groupValues[1].trim(), match.groupValues[2].trim())
        }
        if (lower in setOf("clear text", "clear box", "clear input", "delete text", "saaf karo", "text hatao", "टेक्स्ट हटाओ")) {
            return ParsedScreenCmd.ClearText
        }
        if (lower in setOf("enter", "press enter", "submit search", "search button", "done typing")) {
            return ParsedScreenCmd.SubmitIme
        }

        // 2. YouTube, Reels & Browser on-screen controls
        if (listOf("skip ad", "skip ads", "ad skip", "ऐड स्किप").any { it in lower }) {
            return ParsedScreenCmd.TapText("Skip")
        }
        if (lower in setOf("like video", "like this video", "video like")) {
            return ParsedScreenCmd.TapText("Like")
        }
        if (lower in setOf("next reel", "next short", "skip reel", "agli reel", "अगली रील")) {
            return ParsedScreenCmd.ScrollDown
        }
        if (lower in setOf("previous reel", "prev reel", "last reel", "pichli reel", "पिछली रील")) {
            return ParsedScreenCmd.ScrollUp
        }
        if (lower in setOf("stop scrolling", "stop auto scroll", "stop autoscroll", "stop reels", "scroll band karo", "स्क्रॉल बंद करो")) {
            return ParsedScreenCmd.AutoScrollStop
        }
        if (lower.startsWith("auto scroll") || lower.startsWith("autoscroll") || lower.startsWith("keep scrolling") || lower in setOf("reels scroll", "auto scroll on")) {
            return ParsedScreenCmd.AutoScrollStart(down = "up" !in lower)
        }
        if (lower in setOf("refresh", "refresh page", "reload", "reload page")) {
            return ParsedScreenCmd.TapText("Refresh")
        }
        if (lower in setOf("new tab", "open new tab")) {
            return ParsedScreenCmd.TapText("New tab")
        }

        // 3. Visual Number Badges
        if (listOf(
                "show numbers", "show number", "number dikhao", "numbers dikhao",
                "show badges", "show overlay numbers", "numbers on", "नंबर दिखाओ",
                "overlay numbers",
            ).any { it in lower }
        ) {
            return ParsedScreenCmd.ShowNumbers
        }
        if (listOf(
                "hide numbers", "hide number", "number hatao", "numbers hatao",
                "clear numbers", "remove numbers", "hide badges", "numbers off",
                "नंबर हटाओ",
            ).any { it in lower }
        ) {
            return ParsedScreenCmd.HideNumbers
        }

        // 4. Read Screen
        if (listOf(
                "read screen", "read page", "scan screen", "what's on screen", "whats on screen",
                "what is on screen", "describe screen", "screen padho", "screen dekho",
                "screen batao", "स्क्रीन पढ़ो", "स्क्रीन देखो", "read this screen",
            ).any { it in lower }
        ) {
            return ParsedScreenCmd.ReadScreen
        }

        // 5. Window & Global Navigation (deepx-jarvis WindowControlHub pattern)
        if (lower in setOf("back", "go back", "browser back", "piche", "peeche", "piche jao", "peeche jao", "बैक", "पीछे", "पीछे जाओ")) {
            return ParsedScreenCmd.GoBack
        }
        if (lower in setOf("home", "go home", "home screen", "minimize", "minimize app", "होम", "होम स्क्रीन")) {
            return ParsedScreenCmd.GoHome
        }
        if (lower in setOf("switch app", "last app", "previous app", "pichla app", "app switch", "alt tab")) {
            return ParsedScreenCmd.SwitchApp
        }
        if (lower in setOf("split screen", "snap left", "snap right", "exit split screen", "full screen", "fullscreen", "maximize", "restore window", "स्प्लिट स्क्रीन")) {
            return ParsedScreenCmd.ToggleSplitScreen
        }
        if (lower in setOf("lock screen", "screen lock", "lock phone", "phone lock", "स्क्रीन लॉक")) {
            return ParsedScreenCmd.LockScreen
        }
        if (lower in setOf("recents", "recent apps", "show recents", "app switcher", "रीसेंट")) {
            return ParsedScreenCmd.Recents
        }
        if (lower in setOf("notifications", "open notifications", "show notifications", "notification shade", "नोटिफिकेशन")) {
            return ParsedScreenCmd.Notifications
        }
        if (lower in setOf("quick settings", "control center", "open quick settings")) {
            return ParsedScreenCmd.QuickSettings
        }
        if (listOf("take screenshot", "take a screenshot", "screenshot lo", "स्क्रीनशॉट").any { it in lower } || lower == "screenshot") {
            return ParsedScreenCmd.Screenshot
        }

        // 6. Scroll & Swipe
        if (lower in setOf("scroll to top", "go to top", "top", "sabse upar")) {
            return ParsedScreenCmd.ScrollTop
        }
        if (lower in setOf("scroll to bottom", "go to bottom", "bottom", "sabse niche")) {
            return ParsedScreenCmd.ScrollBottom
        }
        if (listOf("scroll down", "niche scroll", "neeche scroll", "scroll niche", "scroll neeche", "swipe up", "नीचे स्क्रॉल", "स्क्रॉल डाउन").any { it in lower } ||
            lower in setOf("niche", "neeche", "down")
        ) {
            return ParsedScreenCmd.ScrollDown
        }
        if (listOf("scroll up", "upar scroll", "scroll upar", "swipe down", "ऊपर स्क्रॉल", "स्क्रॉल अप").any { it in lower } ||
            lower in setOf("upar", "up")
        ) {
            return ParsedScreenCmd.ScrollUp
        }
        if (listOf("swipe left", "scroll left", "left swipe", "बाएं स्वाइप").any { it in lower }) {
            return ParsedScreenCmd.SwipeLeft
        }
        if (listOf("swipe right", "scroll right", "right swipe", "दाएं स्वाइप").any { it in lower }) {
            return ParsedScreenCmd.SwipeRight
        }

        // 7. Type / Write text
        val typeRegex = Regex("^(?:type|write|enter text|likho|टाइप|लिखो)\\s+(.+)$", RegexOption.IGNORE_CASE)
        typeRegex.find(cleaned)?.let { match ->
            val payload = match.groupValues[1].trim()
            if (payload.isNotBlank()) return ParsedScreenCmd.TypeText(payload)
        }

        // 8. Double-Tap & Long-Press (Joyride click/hold gesture patterns)
        val doubleNumRegex = Regex("^(?:double tap|double click)\\s+(?:number\\s+)?#?$NUMBER_TOKEN_PATTERN$", RegexOption.IGNORE_CASE)
        doubleNumRegex.find(cleaned)?.let { match ->
            val num = parseSpokenNumber(match.groupValues[1])
            if (num != null && num in 1..60) return ParsedScreenCmd.TapNumber(num, doubleTap = true)
        }
        val longNumRegex = Regex("^(?:long press|hold|press and hold)\\s+(?:number\\s+)?#?$NUMBER_TOKEN_PATTERN$", RegexOption.IGNORE_CASE)
        longNumRegex.find(cleaned)?.let { match ->
            val num = parseSpokenNumber(match.groupValues[1])
            if (num != null && num in 1..60) return ParsedScreenCmd.TapNumber(num, longPress = true)
        }
        val doubleTextRegex = Regex("^(?:double tap|double click)\\s+(.+)$", RegexOption.IGNORE_CASE)
        doubleTextRegex.find(cleaned)?.let { match ->
            val target = match.groupValues[1].trim()
            if (target.isNotBlank() && target.length <= 48) return ParsedScreenCmd.TapText(target, doubleTap = true)
        }
        val longTextRegex = Regex("^(?:long press|hold|press and hold)\\s+(.+)$", RegexOption.IGNORE_CASE)
        longTextRegex.find(cleaned)?.let { match ->
            val target = match.groupValues[1].trim()
            if (target.isNotBlank() && target.length <= 48) return ParsedScreenCmd.TapText(target, longPress = true)
        }

        // 9. Tap by Number (supports 1..60 + English/Hindi/Hinglish spoken words 1..20)
        val numPrefixRegex = Regex("^(?:tap|click|press|select|open|number|hit|dabao|टैप|क्लिक|दबाओ)\\s+(?:number\\s+)?#?$NUMBER_TOKEN_PATTERN$", RegexOption.IGNORE_CASE)
        numPrefixRegex.find(cleaned)?.let { match ->
            val num = parseSpokenNumber(match.groupValues[1])
            if (num != null && num in 1..60) return ParsedScreenCmd.TapNumber(num)
        }
        val numSuffixRegex = Regex("^#?(\\d+)\\s+(?:dabao|tap|click|par click|pe click|दबाओ|टैप)$", RegexOption.IGNORE_CASE)
        numSuffixRegex.find(cleaned)?.let { match ->
            val num = match.groupValues[1].toIntOrNull()
            if (num != null && num in 1..60) return ParsedScreenCmd.TapNumber(num)
        }

        // 10. Tap by Visible Text (cross-script matched!)
        val tapTextPrefix = Regex("^(?:tap|click|press|tap on|click on|टैप|क्लिक)\\s+(.+)$", RegexOption.IGNORE_CASE)
        tapTextPrefix.find(cleaned)?.let { match ->
            val target = match.groupValues[1].trim()
            if (target.isNotBlank() && target.length <= 48) {
                return ParsedScreenCmd.TapText(target)
            }
        }
        val tapTextSuffix = Regex("^(.+?)\\s+(?:dabao|pe click|par click|tap karo|click karo|दबाओ|पर क्लिक)$", RegexOption.IGNORE_CASE)
        tapTextSuffix.find(cleaned)?.let { match ->
            val target = match.groupValues[1].trim()
            if (target.isNotBlank() && target.length <= 48) {
                return ParsedScreenCmd.TapText(target)
            }
        }

        // 11. Bare badge number (e.g. "10" or "#10") when live snapshot badges exist
        val bareNumMatch = Regex("^#?(\\d{1,2})$").find(lower)
        bareNumMatch?.let { match ->
            val num = match.groupValues[1].toIntOrNull()
            if (num != null && num in 1..60 &&
                OnyxScreenControlService.lastSnapshot.value.any { it.number == num }
            ) {
                return ParsedScreenCmd.TapNumber(num)
            }
        }

        return null
    }

    private fun parseSpokenNumber(rawToken: String): Int? {
        val token = rawToken.lowercase()
        return token.toIntOrNull() ?: numberWords[token]
    }

    private fun normalizeDigits(input: String): String {
        val sb = StringBuilder(input.length)
        for (ch in input) {
            when (ch) {
                in '०'..'९' -> sb.append(('0'.code + (ch.code - '०'.code)).toChar())
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    private fun isFreeTextInputCommand(input: String): Boolean {
        val lower = input.trim().lowercase()
        return lower.startsWith("type ") ||
            lower.startsWith("write ") ||
            lower.startsWith("enter ") ||
            lower.startsWith("likho ") ||
            lower.startsWith("लिखो ") ||
            lower.startsWith("टाइप ")
    }

    /**
     * Maps common Devanagari speech transcriptions produced by Vosk Hindi (vosk-model-small-hi-0.22)
     * into Hinglish/English command tokens so users can speak naturally in Hindi/Hinglish and still
     * trigger app launches, YouTube/music, Aadhaar, volume, scroll, tap, and window actions.
     */
    private fun normalizeDevanagariToHinglish(input: String): String {
        if (input.none { it in '\u0900'..'\u097F' }) return input
        var out = input
        for ((dev, latin) in devanagariCommandMap) {
            if (dev in out) {
                out = out.replace(dev, latin)
            }
        }
        return out.replace(Regex("\\s+"), " ").trim()
    }

    private val devanagariCommandMap: List<Pair<String, String>> = listOf(
        // Multi-word phrases first so they match before single words
        "आधार कार्ड डाउनलोड" to "aadhaar download",
        "आधार डाउनलोड" to "aadhaar download",
        "आवाज़ बढ़ाओ" to "volume up",
        "आवाज बढ़ाओ" to "volume up",
        "आवाज़ कम करो" to "volume down",
        "आवाज कम करो" to "volume down",
        "आवाज़ कम" to "volume down",
        "आवाज कम" to "volume down",
        "आवाज़ फुल" to "volume full",
        "आवाज फुल" to "volume full",
        "आवाज़ बंद" to "mute",
        "आवाज बंद" to "mute",
        "स्क्रॉल डाउन" to "scroll down",
        "स्क्रॉल अप" to "scroll up",
        "नीचे जाओ" to "scroll down",
        "ऊपर जाओ" to "scroll up",
        "स्क्रीन पढ़ो" to "read screen",
        "रीड स्क्रीन" to "read screen",
        "नंबर दिखाओ" to "show numbers",
        "शो नंबर्स" to "show numbers",
        "नंबर हटाओ" to "hide numbers",
        "नंबर छुपाओ" to "hide numbers",
        "फॉर्म भरो" to "fill form",
        "फिल फॉर्म" to "fill form",
        "स्प्लिट स्क्रीन" to "split screen",
        "लॉक स्क्रीन" to "lock screen",
        "ओपन करो" to "kholo",
        "प्ले करो" to "play",
        "सर्च करो" to "search karo",
        "बंद करो" to "stop",
        "टैप करो" to "tap",
        "क्लिक करो" to "click",
        "लो फाई" to "lo fi",
        "लोफाई" to "lofi",
        // Apps & portals
        "यूट्यूब" to "youtube",
        "स्पॉटिफाई" to "spotify",
        "व्हाट्सएप" to "whatsapp",
        "वाट्सऐप" to "whatsapp",
        "इंस्टाग्राम" to "instagram",
        "टेलीग्राम" to "telegram",
        "ब्राउज़र" to "browser",
        "ब्राउजर" to "browser",
        "क्रोम" to "chrome",
        "गूगल" to "google",
        "जीमेल" to "gmail",
        "मैप्स" to "maps",
        "कैमरा" to "camera",
        "कैलकुलेटर" to "calculator",
        "सेटिंग्स" to "settings",
        "सेटिंग" to "settings",
        "डिजीलॉकर" to "digilocker",
        "परिवहन" to "parivahan",
        "आधार" to "aadhaar",
        // Media & content
        "म्यूज़िक" to "music",
        "म्यूजिक" to "music",
        "संगीत" to "music",
        "गाना" to "gaana",
        "गाने" to "songs",
        "सॉन्ग" to "song",
        "भजन" to "bhajan",
        "रील्स" to "reels",
        "रील" to "reel",
        "शॉर्ट्स" to "shorts",
        "वीडियो" to "video",
        // Actions & controls
        "वॉल्यूम" to "volume",
        "म्यूट" to "mute",
        "अनम्यूट" to "unmute",
        "खोलो" to "kholo",
        "ओपन" to "open",
        "लगाओ" to "lagao",
        "बजाओ" to "bajao",
        "चलाओ" to "chalao",
        "सुनाओ" to "sunao",
        "पॉज़" to "pause",
        "पॉज" to "pause",
        "रोको" to "roko",
        "अगला" to "next",
        "नेक्स्ट" to "next",
        "पिछला" to "previous",
        "स्क्रीनशॉट" to "screenshot",
        "नोटिफिकेशन" to "notifications",
        "वापस" to "back",
        "बैक" to "back",
        "होम" to "home",
        "नीचे" to "scroll down",
        "ऊपर" to "scroll up",
        "टैप" to "tap",
        "टेप" to "tap",
        "क्लिक" to "click",
        "दबाओ" to "dabao",
        "नंबर" to "number",
        "डाउनलोड" to "download",
    )
}
