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
data class CatalogPlan(val key: String, val name: String, val prices: Map<Int, Int>, val features: List<String>)
data class PlanInfo(
    val plan: String, val name: String, val period: String, val used: Long, val budget: Long, val until: Long,
    val tiers: List<TierOpt> = emptyList(), val voices: List<VoiceOpt> = emptyList(),
    val catalog: List<CatalogPlan> = emptyList(), val pay: String = "", val me: String = "",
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
            parse(j)
        } finally {
            c.disconnect()
        }
    }

    companion object {
        /** Parses the /api/usage reply. Pure, so it is unit-tested. */
        fun parse(j: JSONObject): PlanInfo {
        val tierArr = j.optJSONArray("tiers")
        val voiceArr = j.optJSONArray("voices")
        val catArr = j.optJSONArray("catalog")
        return PlanInfo(
            j.getString("plan"), j.getString("name"), j.getString("period"), j.getLong("used"), j.getLong("budget"), j.optLong("until", 0L),
            tiers = (0 until (tierArr?.length() ?: 0)).map { val t = tierArr!!.getJSONObject(it); TierOpt(t.getString("key"), t.getString("name"), t.optInt("weight", 1), t.optBoolean("allowed", false)) },
            catalog = (0 until (catArr?.length() ?: 0)).map {
                val c = catArr!!.getJSONObject(it)
                val pr = c.optJSONObject("prices")
                val fe = c.optJSONArray("features")
                CatalogPlan(
                    c.getString("key"), c.getString("name"),
                    listOf(1, 6, 12).mapNotNull { m -> if (pr != null && pr.has(m.toString())) m to pr.getInt(m.toString()) else null }.toMap(),
                    (0 until (fe?.length() ?: 0)).map { i -> fe!!.getString(i) },
                )
            },
            pay = j.optString("pay"), me = j.optString("me"),
            voices = (0 until (voiceArr?.length() ?: 0)).map { val v = voiceArr!!.getJSONObject(it); VoiceOpt(v.getString("id"), v.optString("style"), v.optBoolean("allowed", false)) },
        )
        }
    }
}
