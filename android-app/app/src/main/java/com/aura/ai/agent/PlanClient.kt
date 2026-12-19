package com.aura.ai.agent

import com.aura.ai.security.SecureSettings
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

data class TierOpt(val key: String, val name: String, val weight: Int, val allowed: Boolean)
data class VoiceOpt(val id: String, val style: String, val allowed: Boolean)
data class PlanInfo(
    val plan: String, val name: String, val period: String, val used: Long, val budget: Long, val until: Long,
    val tiers: List<TierOpt> = emptyList(), val voices: List<VoiceOpt> = emptyList(),
)

/** Reads the user's plan and token usage from the Zerkso server. */
class PlanClient(private val settings: SecureSettings) {
    suspend fun fetch(): PlanInfo = withContext(Dispatchers.IO) {
        val c = URL(SecureSettings.USAGE_URL).openConnection() as HttpURLConnection
        try {
            c.instanceFollowRedirects = false
            c.connectTimeout = 15_000
            c.readTimeout = 20_000
            c.setRequestProperty("Authorization", "Bearer " + settings.idToken())
            if (c.responseCode != 200) throw IOException("HTTP " + c.responseCode)
            val j = JSONObject(c.inputStream.use { it.readBytes().toString(Charsets.UTF_8) })
            settings.isOwner = j.optBoolean("owner", false)
            val tierArr = j.optJSONArray("tiers")
            val voiceArr = j.optJSONArray("voices")
            PlanInfo(
                j.getString("plan"), j.getString("name"), j.getString("period"), j.getLong("used"), j.getLong("budget"), j.optLong("until", 0L),
                tiers = (0 until (tierArr?.length() ?: 0)).map { val t = tierArr!!.getJSONObject(it); TierOpt(t.getString("key"), t.getString("name"), t.optInt("weight", 1), t.optBoolean("allowed", false)) },
                voices = (0 until (voiceArr?.length() ?: 0)).map { val v = voiceArr!!.getJSONObject(it); VoiceOpt(v.getString("id"), v.optString("style"), v.optBoolean("allowed", false)) },
            )
        } finally {
            c.disconnect()
        }
    }
}
