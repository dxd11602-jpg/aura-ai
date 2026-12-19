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
        const val SERVER_URL = "https://aura-ai-server-rust.vercel.app/api/chat"
        const val TTS_URL = "https://aura-ai-server-rust.vercel.app/api/tts"
        const val DEFAULT_URL = "https://generativelanguage.googleapis.com/v1beta/openai"
        const val DEFAULT_MODEL = "gemini-3.5-flash"
        private const val ALIAS = "aura_api_key"
        private const val TRANSFORM = "AES/GCM/NoPadding"
    }
}
