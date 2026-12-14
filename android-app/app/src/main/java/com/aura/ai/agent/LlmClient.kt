package com.aura.ai.agent

import com.aura.ai.security.SecureSettings
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import org.json.JSONArray
import org.json.JSONObject

/** Any OpenAI-compatible /chat/completions endpoint. */
class LlmClient(private val settings: SecureSettings) {
    fun complete(messages: JSONArray, tools: JSONArray): JSONObject {
        val key = settings.apiKey()
        if (key.isEmpty() || settings.model.isEmpty()) throw IOException("Set API key and model in Settings")
        if (!settings.baseUrl.startsWith("https://")) throw IOException("Base URL must use https")

        val connection = URL("${settings.baseUrl}/chat/completions").openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "POST"
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 20_000
            connection.readTimeout = 90_000
            connection.doOutput = true
            connection.setRequestProperty("Authorization", "Bearer $key")
            connection.setRequestProperty("Content-Type", "application/json")
            val body = JSONObject().put("model", settings.model).put("messages", messages).put("tools", tools)
            connection.outputStream.use { it.write(body.toString().toByteArray()) }
            // Never surface the server's error body: it may echo sensitive data.
            if (connection.responseCode != 200) throw IOException("LLM error: HTTP ${connection.responseCode}")
            val text = connection.inputStream.bufferedReader().use { it.readText() }
            return JSONObject(text).getJSONArray("choices").getJSONObject(0).getJSONObject("message")
        } finally {
            connection.disconnect()
        }
    }
}
