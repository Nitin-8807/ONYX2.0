package com.example.core.accessibility

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import android.os.SystemClock
import android.view.KeyEvent

/**
 * Real Android intents and media-key controls for YouTube, Web Browser,
 * and official public-service portals (e.g. myAadhaar / DigiLocker).
 */
object OnyxWebAndMediaActions {

    const val OFFICIAL_MY_AADHAAR_URL = "https://myaadhaar.uidai.gov.in/"
    const val OFFICIAL_DIGILOCKER_URL = "https://www.digilocker.gov.in/"
    const val OFFICIAL_PARIVAHAN_URL = "https://parivahan.gov.in/"
    const val OFFICIAL_IRCTC_URL = "https://www.irctc.co.in/"
    const val OFFICIAL_UMANG_URL = "https://web.umang.gov.in/"
    const val GOOGLE_HOME_URL = "https://www.google.com/"

    private val SAFE_HOST_REGEX = Regex("^[a-zA-Z0-9]([a-zA-Z0-9\\-]{0,61}[a-zA-Z0-9])?(\\.[a-zA-Z0-9]([a-zA-Z0-9\\-]{0,61}[a-zA-Z0-9])?)+$")

    fun openYouTube(context: Context): Boolean {
        val launch = context.packageManager.getLaunchIntentForPackage("com.google.android.youtube")
        if (launch != null) {
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            return runCatching { context.startActivity(launch); true }.getOrDefault(false)
        }
        return openHttpsUrl(context, "https://www.youtube.com/")
    }

    fun openYouTubeReelsOrShorts(context: Context): Boolean {
        val shortsIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/shorts")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            setPackage("com.google.android.youtube")
        }
        if (runCatching { context.startActivity(shortsIntent); true }.getOrDefault(false)) return true
        return openHttpsUrl(context, "https://www.youtube.com/shorts")
    }

    fun searchYouTube(context: Context, query: String): Boolean {
        val clean = query.replace(Regex("[\\p{Cntrl}]"), " ").trim().take(120)
        if (clean.isEmpty()) return openYouTube(context)
        val encoded = Uri.encode(clean)
        val ytIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=$encoded")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            setPackage("com.google.android.youtube")
        }
        val launchedApp = runCatching { context.startActivity(ytIntent); true }.getOrDefault(false)
        if (launchedApp) return true
        return openHttpsUrl(context, "https://www.youtube.com/results?search_query=$encoded")
    }

    fun openMusicApp(context: Context, preferQuery: String? = null): Boolean {
        if (!preferQuery.isNullOrBlank()) {
            val ytMusicSearch = Intent(Intent.ACTION_VIEW, Uri.parse("https://music.youtube.com/search?q=${Uri.encode(preferQuery)}")).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                setPackage("com.google.android.apps.youtube.music")
            }
            if (runCatching { context.startActivity(ytMusicSearch); true }.getOrDefault(false)) return true
            val spotifySearch = Intent(Intent.ACTION_VIEW, Uri.parse("spotify:search:${Uri.encode(preferQuery)}")).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                setPackage("com.spotify.music")
            }
            if (runCatching { context.startActivity(spotifySearch); true }.getOrDefault(false)) return true
            return searchYouTube(context, preferQuery)
        }
        val musicIntent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_APP_MUSIC)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (runCatching { context.startActivity(musicIntent); true }.getOrDefault(false)) return true
        return openKnownApp(context, "youtube music") ?: openYouTube(context)
    }

    fun openKnownApp(context: Context, appQuery: String): Boolean? {
        val key = appQuery.lowercase().trim()
        val packageMap = mapOf(
            "youtube" to "com.google.android.youtube",
            "yt" to "com.google.android.youtube",
            "youtube music" to "com.google.android.apps.youtube.music",
            "yt music" to "com.google.android.apps.youtube.music",
            "spotify" to "com.spotify.music",
            "chrome" to "com.android.chrome",
            "browser" to "com.android.chrome",
            "maps" to "com.google.android.apps.maps",
            "google maps" to "com.google.android.apps.maps",
            "whatsapp" to "com.whatsapp",
            "instagram" to "com.instagram.android",
            "telegram" to "org.telegram.messenger",
            "gmail" to "com.google.android.gm",
            "play store" to "com.android.vending",
            "calculator" to "com.google.android.calculator",
            "clock" to "com.google.android.deskclock",
            "photos" to "com.google.android.apps.photos",
            "drive" to "com.google.android.apps.docs",
        )
        val pkg = packageMap[key] ?: return null
        val launch = context.packageManager.getLaunchIntentForPackage(pkg)
        if (launch != null) {
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (runCatching { context.startActivity(launch); true }.getOrDefault(false)) return true
        }
        return false
    }

    fun adjustMediaVolume(context: Context, direction: Int): Boolean {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return false
        return runCatching {
            val flag = AudioManager.FLAG_SHOW_UI
            when {
                direction == 2 -> {
                    val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                    am.setStreamVolume(AudioManager.STREAM_MUSIC, (max * 0.85f).toInt().coerceAtLeast(1), flag)
                }
                direction > 0 -> am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, flag)
                direction < 0 -> am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, flag)
                else -> am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_TOGGLE_MUTE, flag)
            }
            true
        }.getOrDefault(false)
    }

    fun sendMediaKey(context: Context, keyCode: Int): Boolean {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return false
        return runCatching {
            val eventTime = SystemClock.uptimeMillis()
            val down = KeyEvent(eventTime, eventTime, KeyEvent.ACTION_DOWN, keyCode, 0)
            val up = KeyEvent(eventTime, eventTime, KeyEvent.ACTION_UP, keyCode, 0)
            am.dispatchMediaKeyEvent(down)
            am.dispatchMediaKeyEvent(up)
            true
        }.getOrDefault(false)
    }

    fun openBrowser(context: Context): Boolean {
        val chrome = context.packageManager.getLaunchIntentForPackage("com.android.chrome")
        if (chrome != null) {
            chrome.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (runCatching { context.startActivity(chrome); true }.getOrDefault(false)) return true
        }
        return openHttpsUrl(context, GOOGLE_HOME_URL)
    }

    fun openWebsiteSafely(context: Context, rawInput: String): String? {
        val trimmed = rawInput.trim()
            .removePrefix("https://")
            .removePrefix("http://")
            .removePrefix("HTTPS://")
            .removePrefix("HTTP://")
            .trimEnd('/')
        if (trimmed.isEmpty() || trimmed.length > 200) return null

        val hostPart = trimmed.substringBefore('/').substringBefore('?').substringBefore('#').lowercase()
        // Block non-domain or suspicious schemes
        if (hostPart.contains(':') || hostPart.contains('@') || hostPart.contains(' ')) return null

        val normalizedHost = if ('.' !in hostPart) {
            // Friendly domain expansion for common bare names spoken aloud
            when (hostPart) {
                "google" -> "www.google.com"
                "youtube", "yt" -> "www.youtube.com"
                "wikipedia", "wiki" -> "en.wikipedia.org"
                "github" -> "github.com"
                "gmail" -> "mail.google.com"
                "amazon" -> "www.amazon.in"
                "flipkart" -> "www.flipkart.com"
                "uidai", "aadhaar", "aadhar", "myaadhaar" -> "myaadhaar.uidai.gov.in"
                "digilocker" -> "www.digilocker.gov.in"
                "irctc" -> "www.irctc.co.in"
                "parivahan" -> "parivahan.gov.in"
                "umang" -> "web.umang.gov.in"
                else -> return null
            }
        } else {
            hostPart
        }

        if (!SAFE_HOST_REGEX.matches(normalizedHost)) return null
        val pathPart = if ('/' in trimmed) "/" + trimmed.substringAfter('/').take(120) else "/"
        val finalUrl = "https://$normalizedHost$pathPart"
        return if (openHttpsUrl(context, finalUrl)) normalizedHost else null
    }

    fun openOfficialAadhaarPortal(context: Context): Boolean =
        openHttpsUrl(context, OFFICIAL_MY_AADHAAR_URL)

    fun openHttpsUrl(context: Context, url: String): Boolean {
        val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return false
        if (!uri.scheme.equals("https", ignoreCase = true)) return false
        val intent = Intent(Intent.ACTION_VIEW, uri).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching { context.startActivity(intent); true }.getOrDefault(false)
    }
}
