package com.aura.ai.agent

import com.aura.ai.security.SecureSettings
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

data class OwnerUser(val email: String, val plan: String, val name: String, val until: Long, val used: Long, val budget: Long, val last: Long)
data class OwnerOverview(val users: Int, val paid: Int, val activeToday: Int, val persistent: Boolean, val list: List<OwnerUser>)

/** Talks to the owner-only server endpoint. The server checks that the signed-in Google account is the owner. */
class OwnerClient(private val settings: SecureSettings) {
    private suspend fun call(body: JSONObject): JSONObject = withContext(Dispatchers.IO) {
        val c = URL(SecureSettings.OWNER_URL).openConnection() as HttpURLConnection
        try {
            c.requestMethod = "POST"
            c.instanceFollowRedirects = false
            c.connectTimeout = 15_000
            c.readTimeout = 30_000
            c.doOutput = true
            c.setRequestProperty("Authorization", "Bearer " + settings.idToken())
            c.setRequestProperty("Content-Type", "application/json")
            c.outputStream.use { it.write(body.toString().toByteArray()) }
            if (c.responseCode != 200) throw IOException("HTTP " + c.responseCode)
            JSONObject(c.inputStream.use { it.readBytes().toString(Charsets.UTF_8) })
        } finally {
            c.disconnect()
        }
    }

    suspend fun overview(): OwnerOverview {
        val j = call(JSONObject().put("action", "overview"))
        val arr = j.getJSONArray("list")
        val users = (0 until arr.length()).map {
            val u = arr.getJSONObject(it)
            OwnerUser(u.getString("email"), u.getString("plan"), u.getString("name"), u.optLong("until", 0L), u.optLong("used", 0L), u.optLong("budget", 0L), u.optLong("last", 0L))
        }
        return OwnerOverview(j.getInt("users"), j.getInt("paid"), j.getInt("activeToday"), j.optBoolean("persistent", false), users)
    }

    /** CSV of subscribers for the owner's records; returned as text to share/save. */
    suspend fun exportCsv(): String = withContext(Dispatchers.IO) {
        val c = URL(SecureSettings.OWNER_URL).openConnection() as HttpURLConnection
        try {
            c.requestMethod = "POST"
            c.instanceFollowRedirects = false
            c.connectTimeout = 15_000
            c.readTimeout = 30_000
            c.doOutput = true
            c.setRequestProperty("Authorization", "Bearer " + settings.idToken())
            c.setRequestProperty("Content-Type", "application/json")
            c.outputStream.use { it.write(JSONObject().put("action", "export_csv").toString().toByteArray()) }
            if (c.responseCode != 200) throw IOException("HTTP " + c.responseCode)
            c.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
        } finally {
            c.disconnect()
        }
    }

    suspend fun setPlan(email: String, plan: String, months: Int) {
        call(JSONObject().put("action", "set").put("email", email).put("plan", plan).put("months", months))
    }
}
