package com.aura.ai.agent

import com.aura.ai.security.SecureSettings
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** "Delete my data": asks the server to forget this account's usage and activity (chats are never stored there). */
class AccountClient(private val settings: SecureSettings) {
    suspend fun deleteMyData() = withContext(Dispatchers.IO) {
        val c = URL(SecureSettings.BASE + "/api/account").openConnection() as HttpURLConnection
        try {
            c.requestMethod = "POST"
            c.instanceFollowRedirects = false
            c.connectTimeout = 15_000
            c.readTimeout = 20_000
            c.doOutput = true
            c.setRequestProperty("Authorization", "Bearer " + settings.idToken())
            c.setRequestProperty("Content-Type", "application/json")
            c.outputStream.use { it.write(JSONObject().put("action", "delete").toString().toByteArray()) }
            if (c.responseCode != 200) throw IOException("HTTP " + c.responseCode)
            Unit
        } finally {
            c.disconnect()
        }
    }
}
