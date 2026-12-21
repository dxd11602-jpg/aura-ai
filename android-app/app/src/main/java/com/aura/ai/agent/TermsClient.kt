package com.aura.ai.agent

import com.aura.ai.security.SecureSettings
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

data class Terms(val version: String, val title: String, val disclaimer: String, val sections: List<Pair<String, String>>)

/** Downloads the terms and privacy text from the server, so they can change without a new APK. */
object TermsClient {
    suspend fun fetch(): Terms = withContext(Dispatchers.IO) {
        val c = URL(SecureSettings.BASE + "/api/terms").openConnection() as HttpURLConnection
        try {
            c.instanceFollowRedirects = false
            c.connectTimeout = 15_000
            c.readTimeout = 20_000
            if (c.responseCode != 200) throw IOException("HTTP " + c.responseCode)
            val j = JSONObject(c.inputStream.use { it.readBytes().toString(Charsets.UTF_8) })
            val arr = j.getJSONArray("sections")
            Terms(
                j.getString("version"), j.getString("title"), j.getString("disclaimer"),
                (0 until arr.length()).map { val s = arr.getJSONObject(it); s.getString("h") to s.getString("p") },
            )
        } finally {
            c.disconnect()
        }
    }
}
