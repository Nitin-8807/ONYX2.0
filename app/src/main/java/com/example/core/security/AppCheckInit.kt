package com.example.core.security

import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.BuildConfig
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import com.google.firebase.appcheck.recaptcha.RecaptchaAppCheckProviderFactory

private const val TAG = "AppCheckInit"

// App Check contract keys defined by the Firebase SDK and runtime harness.
private const val DEBUG_TOKEN_EXTRA = "FIREBASE_APPCHECK_DEBUG_TOKEN"
private const val DEBUG_STORE_PREFIX = "com.google.firebase.appcheck.debug.store."
private const val DEBUG_SECRET_KEY = "com.google.firebase.appcheck.debug.DEBUG_SECRET"
private const val RECAPTCHA_SITE_KEY_RES = "recaptcha_site_key"

@Volatile
private var lastFirebaseInitError: String? = null

@Volatile
private var appCheckInstalled: Boolean = false

fun getFirebaseInitDiagnostic(context: Context): String {
    val appContext = context.applicationContext ?: context
    if (FirebaseApp.getApps(appContext).isNotEmpty()) return "initialized"
    val appId = findStringResource(appContext, "google_app_id")
    if (appId.isNullOrBlank()) {
        return "google_app_id missing in this APK build (google-services.json was not bundled)."
    }
    return lastFirebaseInitError ?: "FirebaseApp not initialized (unknown error)."
}

private fun findStringResource(context: Context, name: String): String? {
    val candidatePackages = linkedSetOf(
        context.packageName,
        BuildConfig.APPLICATION_ID,
        context.applicationInfo.packageName,
    )
    for (pkg in candidatePackages) {
        val id = runCatching { context.resources.getIdentifier(name, "string", pkg) }.getOrDefault(0)
        if (id != 0) {
            val value = runCatching { context.getString(id).trim() }.getOrNull()
            if (!value.isNullOrBlank()) return value
        }
    }
    // Compile-safe fallback to generated com.example.R.string without breaking builds missing google-services.json.
    return runCatching {
        val rStringClass = Class.forName("com.example.R\$string")
        val field = rStringClass.getField(name)
        val resId = field.getInt(null)
        context.getString(resId).trim().takeIf { it.isNotBlank() }
    }.getOrNull()
}

private fun buildOptionsFromResources(context: Context): FirebaseOptions? {
    FirebaseOptions.fromResource(context)?.let { return it }
    val appId = findStringResource(context, "google_app_id") ?: return null
    val apiKey = findStringResource(context, "google_api_key") ?: return null
    val builder = FirebaseOptions.Builder()
        .setApplicationId(appId)
        .setApiKey(apiKey)
    findStringResource(context, "project_id")?.let { builder.setProjectId(it) }
    findStringResource(context, "google_storage_bucket")?.let { builder.setStorageBucket(it) }
    findStringResource(context, "gcm_defaultSenderId")?.let { builder.setGcmSenderId(it) }
    return builder.build()
}

fun ensureFirebaseInitialized(context: Context): Boolean {
    val appContext = context.applicationContext ?: context
    return try {
        if (FirebaseApp.getApps(appContext).isNotEmpty()) {
            lastFirebaseInitError = null
            true
        } else {
            val defaultApp = runCatching { FirebaseApp.initializeApp(appContext) }.getOrNull()
            val app = defaultApp ?: run {
                val options = buildOptionsFromResources(appContext)
                if (options != null) {
                    FirebaseApp.initializeApp(appContext, options)
                } else {
                    null
                }
            }
            if (app != null) {
                lastFirebaseInitError = null
                configureAppCheck(appContext, null)
                true
            } else {
                val reason = getFirebaseInitDiagnostic(appContext)
                lastFirebaseInitError = reason
                Log.w(TAG, "FirebaseApp initialization returned null: $reason")
                false
            }
        }
    } catch (e: Exception) {
        lastFirebaseInitError = "${e.javaClass.simpleName}: ${e.message ?: "init failed"}"
        Log.e(TAG, "Failed to ensure FirebaseApp initialization", e)
        false
    }
}

fun configureAppCheck(context: Context, intent: Intent?) {
    try {
        val appContext = context.applicationContext ?: context
        if (FirebaseApp.getApps(appContext).isEmpty()) {
            val defaultApp = runCatching { FirebaseApp.initializeApp(appContext) }.getOrNull()
            val initialized = defaultApp ?: run {
                val options = buildOptionsFromResources(appContext)
                if (options != null) {
                    FirebaseApp.initializeApp(appContext, options)
                } else {
                    null
                }
            }
            if (initialized == null) {
                lastFirebaseInitError = getFirebaseInitDiagnostic(appContext)
                Log.w(TAG, "Skipping App Check: FirebaseApp could not be initialized ($lastFirebaseInitError).")
                return
            }
            lastFirebaseInitError = null
        }

        val hasDebugIntentToken = BuildConfig.DEBUG && !intent?.getStringExtra(DEBUG_TOKEN_EXTRA).isNullOrEmpty()
        if (appCheckInstalled && !hasDebugIntentToken) return

        if (BuildConfig.DEBUG) {
            val debugToken = intent?.getStringExtra(DEBUG_TOKEN_EXTRA)
            if (!debugToken.isNullOrEmpty()) {
                val persistenceKey = FirebaseApp.getInstance().persistenceKey
                val prefs = appContext.getSharedPreferences(
                    "$DEBUG_STORE_PREFIX$persistenceKey",
                    Context.MODE_PRIVATE,
                )
                // Must commit() synchronously so DebugAppCheckProviderFactory reads the secret immediately.
                prefs.edit()
                    .putString(DEBUG_SECRET_KEY, debugToken)
                    .commit()
                Log.d(TAG, "App Check debug secret configured successfully.")
            } else {
                Log.w(TAG, "No debug token found in Intent extra.")
            }

            FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                DebugAppCheckProviderFactory.getInstance()
            )
            appCheckInstalled = true
            Log.d(TAG, "DebugAppCheckProviderFactory installed.")
        } else {
            val resId = appContext.resources.getIdentifier(
                RECAPTCHA_SITE_KEY_RES,
                "string",
                appContext.packageName,
            )
            if (resId != 0) {
                val siteKey = appContext.getString(resId)
                if (siteKey.isNotBlank()) {
                    FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                        RecaptchaAppCheckProviderFactory.getInstance(siteKey)
                    )
                    appCheckInstalled = true
                    Log.d(TAG, "RecaptchaAppCheckProviderFactory installed.")
                } else {
                    Log.e(TAG, "recaptcha_site_key resource string is blank.")
                }
            } else {
                Log.e(TAG, "recaptcha_site_key string resource not found in package.")
            }
        }
    } catch (e: Exception) {
        Log.e(TAG, "Failed to initialize Firebase App Check", e)
    }
}
