package com.example.core.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.util.Log
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Hardware-backed Android Keystore (AES-256-GCM) store for the user's optional
 * Gemini API key. Never logs key values and stores only encrypted bytes in
 * MODE_PRIVATE SharedPreferences (excluded from backups via manifest & backup rules).
 */
class SecureKeyStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun saveGeminiApiKey(rawKey: String): Result<Unit> {
        val cleaned = rawKey.trim()
        if (cleaned.length < 16 || cleaned.length > 256) {
            return Result.failure(IllegalArgumentException("API key length looks invalid."))
        }
        if (cleaned.any { it.isWhitespace() || it.code < 33 || it.code > 126 }) {
            return Result.failure(IllegalArgumentException("API key must not contain spaces or control characters."))
        }
        return runCatching {
            val secretKey = getOrCreateKey()
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, secretKey)
            val iv = cipher.iv
            val cipherBytes = cipher.doFinal(cleaned.toByteArray(Charsets.UTF_8))

            prefs.edit()
                .putString(KEY_IV, Base64.encodeToString(iv, Base64.NO_WRAP))
                .putString(KEY_CIPHERTEXT, Base64.encodeToString(cipherBytes, Base64.NO_WRAP))
                .putString(KEY_SUFFIX, cleaned.takeLast(4))
                .apply()
            Unit
        }.onFailure {
            Log.e(TAG, "Failed to encrypt API key", it)
        }
    }

    fun getGeminiApiKey(): String? {
        val ivB64 = prefs.getString(KEY_IV, null) ?: return null
        val ctB64 = prefs.getString(KEY_CIPHERTEXT, null) ?: return null
        return runCatching {
            val iv = Base64.decode(ivB64, Base64.NO_WRAP)
            val cipherBytes = Base64.decode(ctB64, Base64.NO_WRAP)
            val secretKey = getOrCreateKey()
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_BITS, iv))
            String(cipher.doFinal(cipherBytes), Charsets.UTF_8)
        }.onFailure {
            Log.e(TAG, "Failed to decrypt stored API key", it)
        }.getOrNull()
    }

    fun hasGeminiApiKey(): Boolean =
        !prefs.getString(KEY_CIPHERTEXT, null).isNullOrBlank() &&
            !prefs.getString(KEY_IV, null).isNullOrBlank()

    fun getMaskedPreview(): String? {
        if (!hasGeminiApiKey()) return null
        val suffix = prefs.getString(KEY_SUFFIX, null).orEmpty()
        return if (suffix.length == 4) "••••••••$suffix" else "••••••••••••"
    }

    fun clearGeminiApiKey() {
        prefs.edit()
            .remove(KEY_IV)
            .remove(KEY_CIPHERTEXT)
            .remove(KEY_SUFFIX)
            .apply()
    }

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    private companion object {
        const val TAG = "SecureKeyStore"
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val KEY_ALIAS = "onyx_gemini_key_aes"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val GCM_TAG_BITS = 128
        const val PREFS_NAME = "onyx_secure_keys"
        const val KEY_IV = "gemini_iv"
        const val KEY_CIPHERTEXT = "gemini_ct"
        const val KEY_SUFFIX = "gemini_suffix"
    }
}
