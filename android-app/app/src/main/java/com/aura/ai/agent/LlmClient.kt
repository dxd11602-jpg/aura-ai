package com.aura.ai.agent

import com.aura.ai.security.SecureSettings
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** Any OpenAI-compatible /chat/completions endpoint, with retries for busy servers. */
class LlmClient(private val settings: SecureSettings) {
    private class Retryable(message: String) : IOException(message)

    suspend fun complete(messages: JSONArray, tools: JSONArray): JSONObject {
        val key = settings.apiKey()
        if (key.isEmpty() || settings.model.isEmpty()) throw IOException("Add your API key in Settings / أضف مفتاح API من الإعدادات")
        if (!settings.baseUrl.startsWith("https://")) throw IOException("Base URL must use https")

        var last: IOException? = null
        for (attempt in 0 until 4) {
            if (attempt > 0) delay(attempt * 3000L) // 3s, 6s, 9s
            try {
                return withContext(Dispatchers.IO) { request(key, messages, tools) }
            } catch (e: Retryable) {
                last = e
            } catch (e: SocketTimeoutException) {
                last = IOException("Connection timed out / انتهت مهلة الاتصال، جرّب تاني")
            } catch (e: UnknownHostException) {
                throw IOException("No internet connection / لا يوجد اتصال بالإنترنت")
            }
        }
        throw last ?: IOException("LLM error")
    }

    /** Short reason sent by the API (e.g. invalid key or model), never the request itself. */
    private fun errorDetail(connection: HttpURLConnection): String = try {
        val text = connection.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
        val trimmed = text.trim()
        val obj = if (trimmed.startsWith("[")) JSONArray(trimmed).getJSONObject(0) else JSONObject(trimmed)
        obj.getJSONObject("error").getString("message").take(160)
    } catch (e: Exception) {
        ""
    }

    private fun request(key: String, messages: JSONArray, tools: JSONArray): JSONObject {
        val connection = URL("${settings.baseUrl}/chat/completions").openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "POST"
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 20_000
            connection.readTimeout = 60_000
            connection.doOutput = true
            connection.setRequestProperty("Authorization", "Bearer $key")
            connection.setRequestProperty("Content-Type", "application/json")
            val body = JSONObject().put("model", settings.model).put("messages", messages).put("tools", tools)
            connection.outputStream.use { it.write(body.toString().toByteArray()) }
            // Never surface the server's error body: it may echo sensitive data.
            when (val code = connection.responseCode) {
                200 -> {}
                429 -> throw Retryable("Rate limit reached, wait a minute / تجاوزت حد الطلبات، استنى دقيقة")
                500, 502, 503, 504 -> throw Retryable("The AI service is busy ($code), try again / الخدمة مشغولة، جرّب تاني")
                401, 403 -> throw IOException("API key rejected, check Settings / المفتاح مرفوض، راجع الإعدادات")
                404 -> throw IOException("Model or URL not found, check Settings / النموذج أو الرابط غير صحيح")
                else -> throw IOException("LLM error: HTTP $code ${errorDetail(connection)}".trim())
            }
            val text = connection.inputStream.bufferedReader().use { it.readText() }
            return JSONObject(text).getJSONArray("choices").getJSONObject(0).getJSONObject("message")
        } finally {
            connection.disconnect()
        }
    }
}
