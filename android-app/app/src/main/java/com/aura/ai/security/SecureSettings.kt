package com.aura.ai.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Secrets (API key, Google session token) are AES-GCM encrypted with a key that never leaves Android Keystore. */
class SecureSettings(context: Context) {
    private val prefs = context.getSharedPreferences("aura_settings", Context.MODE_PRIVATE)

    var baseUrl: String
        get() = prefs.getString("base_url", DEFAULT_URL)!!
        set(v) = prefs.edit().putString("base_url", v.trim().trimEnd('/')).apply()

    var model: String
        get() = prefs.getString("model", "")!!.ifEmpty { DEFAULT_MODEL }
        set(v) = prefs.edit().putString("model", v.trim()).apply()

    /** How many earlier answers are sent as context; the server sets it by plan. */
    var planHistory: Int
        get() = prefs.getInt("plan_history", 10)
        set(v) = prefs.edit().putInt("plan_history", v).apply()

    /** The terms version the user accepted ("" = never) and when; and update-check bookkeeping. */
    var termsVersion: String
        get() = prefs.getString("terms_version", "")!!
        set(v) = prefs.edit().putString("terms_version", v).apply()

    var termsAcceptedAt: Long
        get() = prefs.getLong("terms_at", 0L)
        set(v) = prefs.edit().putLong("terms_at", v).apply()

    var lastUpdateCheck: Long
        get() = prefs.getLong("update_check", 0L)
        set(v) = prefs.edit().putLong("update_check", v).apply()

    var dismissedUpdate: String
        get() = prefs.getString("update_dismissed", "")!!
        set(v) = prefs.edit().putString("update_dismissed", v).apply()

    /** Extra servers (https only), tried in turn if the main one is down. They receive the sign-in token, so only trusted ones. */
    var backupServers: String
        get() = prefs.getString("backup_servers", "")!!
        set(v) = prefs.edit().putString("backup_servers", v).apply()

    fun serverBases(): List<String> =
        (listOf(BASE) + backupServers.lines().map { it.trim().trimEnd('/') }.filter { it.startsWith("https://") && it.length > 12 }).distinct()

    /** The model tier and natural voice the user picked (the server checks that the plan allows them). */
    var modelTier: String
        get() = prefs.getString("model_tier", "fast")!!
        set(v) = prefs.edit().putString("model_tier", v).apply()

    var voiceId: String
        get() = prefs.getString("voice_id", "")!!
        set(v) = prefs.edit().putString("voice_id", v).apply()

    /** Big tasks need a paid plan (or the user's own API key); the server tells the app which plan this is. */
    var planMission: Boolean
        get() = prefs.getBoolean("plan_mission", false)
        set(v) = prefs.edit().putBoolean("plan_mission", v).apply()

    /** Set by the server for the owner account only; it just decides whether the dashboard row is shown. */
    var isOwner: Boolean
        get() = prefs.getBoolean("is_owner", false)
        set(v) = prefs.edit().putBoolean("is_owner", v).apply()

    // Optional personal API key (advanced mode: talks to the AI directly).
    fun saveApiKey(value: String) = putSecret("api_key", value.trim())
    fun apiKey(): String = getSecret("api_key")
    fun hasKey(): Boolean = apiKey().isNotEmpty()
    fun clearApiKey() = prefs.edit().remove("api_key").apply()

    // Google account session (normal mode: talks to the Zerkso server).
    val email: String get() = prefs.getString("email", "")!!
    val signedIn: Boolean get() = email.isNotEmpty()
    val idTokenTime: Long get() = prefs.getLong("id_token_time", 0L)
    fun idToken(): String = getSecret("id_token")

    fun saveSession(idToken: String, email: String) {
        putSecret("id_token", idToken)
        prefs.edit().putString("email", email).putLong("id_token_time", System.currentTimeMillis()).apply()
    }

    fun signOut() = prefs.edit().remove("id_token").remove("email").remove("id_token_time").apply()

    private fun putSecret(name: String, value: String) {
        val cipher = Cipher.getInstance(TRANSFORM).apply { init(Cipher.ENCRYPT_MODE, key()) }
        val data = cipher.iv + cipher.doFinal(value.toByteArray())
        prefs.edit().putString(name, Base64.encodeToString(data, Base64.NO_WRAP)).apply()
    }

    private fun getSecret(name: String): String = runCatching {
        val data = Base64.decode(prefs.getString(name, "")!!, Base64.NO_WRAP)
        val cipher = Cipher.getInstance(TRANSFORM)
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, data, 0, 12))
        String(cipher.doFinal(data, 12, data.size - 12))
    }.getOrDefault("")

    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build()
        )
        return generator.generateKey()
    }

    companion object {
        const val BASE = "https://aura-ai-server-rust.vercel.app"
        const val SERVER_URL = "https://aura-ai-server-rust.vercel.app/api/chat"
        const val TTS_URL = "https://aura-ai-server-rust.vercel.app/api/tts"
        const val USAGE_URL = "https://aura-ai-server-rust.vercel.app/api/usage"
        const val OWNER_URL = "https://aura-ai-server-rust.vercel.app/api/owner"
        const val DEFAULT_URL = "https://generativelanguage.googleapis.com/v1beta/openai"
        const val DEFAULT_MODEL = "gemini-3.5-flash"
        private const val ALIAS = "aura_api_key"
        private const val TRANSFORM = "AES/GCM/NoPadding"
    }
}
