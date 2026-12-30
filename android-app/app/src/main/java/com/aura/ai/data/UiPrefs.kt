package com.aura.ai.data

import android.content.Context

/**
 * Typed access to the "zerkso_ui" preferences. One place owns the keys,
 * so call sites stop repeating raw strings (and typos stop compiling).
 */
class UiPrefs(context: Context) {
    private val prefs = context.getSharedPreferences(NAME, Context.MODE_PRIVATE)

    var themeMode: String
        get() = prefs.getString("theme_mode", "system") ?: "system"
        set(value) = prefs.edit().putString("theme_mode", value).apply()

    var language: String
        get() = prefs.getString("lang", "").orEmpty()
        set(value) = prefs.edit().putString("lang", value).apply()

    var agentLanguage: String
        get() = prefs.getString("agent_lang", "").orEmpty()
        set(value) = prefs.edit().putString("agent_lang", value).apply()

    var voiceMode: Boolean
        get() = prefs.getBoolean("voice_mode", false)
        set(value) = prefs.edit().putBoolean("voice_mode", value).apply()

    var wakeWordOn: Boolean
        get() = prefs.getBoolean("wake_word_on", false)
        set(value) = prefs.edit().putBoolean("wake_word_on", value).apply()

    var onboardingDone: Boolean
        get() = prefs.getBoolean("onboarding_done", false)
        set(value) = prefs.edit().putBoolean("onboarding_done", value).apply()

    var autoApprove: Boolean
        get() = prefs.getBoolean("auto_approve", false)
        set(value) = prefs.edit().putBoolean("auto_approve", value).apply()

    var lockdown: Boolean
        get() = prefs.getBoolean("lockdown", false)
        set(value) = prefs.edit().putBoolean("lockdown", value).apply()

    companion object {
        const val NAME = "zerkso_ui"
    }
}
