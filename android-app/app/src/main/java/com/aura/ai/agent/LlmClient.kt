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

/**
 * Normal mode: sends the Google ID token to the Zerkso server (which holds the AI key).
 * Advanced mode: if the user saved a personal API key, talks to the AI endpoint directly.
 */
class LlmClient(private val settings: SecureSettings) {
    private class Retryable(message: String) : IOException(message)

    private var calls = 0
    private var netMs = 0L
    private var verifyMs = 0L
    private var aiMs = 0L

    fun resetStats() { calls = 0; netMs = 0; verifyMs = 0; aiMs = 0 }

    /** Human-readable timing, shown under the reply to find out where time goes. */
    fun summary(totalMs: Long): String {
        fun s(ms: Long) = "%.1f".format(ms / 1000.0)
        var text = "⏱ ${s(totalMs)}s · $calls call(s) · network ${s(netMs)}s · " + (if (settings.hasKey()) "own key" else "server")
        if (aiMs > 0 || verifyMs > 0) text += " · server: sign-in ${s(verifyMs)}s, AI ${s(aiMs)}s"
        return text
    }

    fun historyLimit(): Int = settings.planHistory.coerceIn(4, 100)

    suspend fun complete(messages: JSONArray, tools: JSONArray, voice: Boolean = false): JSONObject {
        val direct = settings.hasKey()
        val urls: List<String>
        val bearer: String
        if (direct) {
            if (!settings.baseUrl.startsWith("https://")) throw IOException("Base URL must use https")
            urls = listOf("${settings.baseUrl}/chat/completions")
            bearer = settings.apiKey()
        } else {
            bearer = settings.idToken()
            if (bearer.isEmpty()) throw IOException("Sign in from Settings / سجّل الدخول من الإعدادات")
            urls = settings.serverBases().map { it + "/api/chat" } // main server first, then the backups
        }

        var last: IOException? = null
        for (attempt in 0 until (if (voice) 2 else 4)) {
            if (attempt > 0) delay(if (voice) 1000L else attempt * 3000L) // 3s, 6s, 9s (voice: one quick retry)
            try {
                return withContext(Dispatchers.IO) { request(urls[attempt % urls.size], bearer, direct, messages, tools, voice) }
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

    /** Short reason sent by the API, never the request itself. */
    private fun errorDetail(connection: HttpURLConnection): String = try {
        val trimmed = connection.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty().trim()
        val obj = if (trimmed.startsWith("[")) JSONArray(trimmed).getJSONObject(0) else JSONObject(trimmed)
        val error = obj.get("error")
        (if (error is JSONObject) error.getString("message") else error.toString()).take(160)
    } catch (e: Exception) {
        ""
    }

    private fun request(url: String, bearer: String, direct: Boolean, messages: JSONArray, tools: JSONArray, voice: Boolean): JSONObject {
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "POST"
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 20_000
            connection.readTimeout = 60_000
            connection.doOutput = true
            connection.setRequestProperty("Authorization", "Bearer $bearer")
            connection.setRequestProperty("Content-Type", "application/json")
            val body = JSONObject().put("model", settings.model).put("messages", messages).also { if (tools.length() > 0) it.put("tools", tools); if (voice && !direct) it.put("voice", true); if (!direct) it.put("tier", settings.modelTier) }
            val started = System.currentTimeMillis()
            connection.outputStream.use { it.write(body.toString().toByteArray()) }
            val code = connection.responseCode
            calls++
            netMs += System.currentTimeMillis() - started
            connection.getHeaderField("x-zerkso-plan")?.let { h ->
                h.substringAfter("history=", "").substringBefore(";").toIntOrNull()?.let { settings.planHistory = it }
                settings.isOwner = h.contains("owner=1")
                settings.planMission = h.contains("mission=1")
            }
            connection.getHeaderField("x-zerkso-timing")?.split(";")?.forEach { part ->
                val pieces = part.split("=")
                val ms = pieces.getOrNull(1)?.toLongOrNull() ?: 0L
                if (pieces[0] == "verify") verifyMs += ms else if (pieces[0] == "upstream") aiMs += ms
            }
            when (code) {
                200 -> {}
                429 ->
                    if (direct) throw Retryable("Rate limit reached, wait a minute / تجاوزت حد الطلبات، استنى دقيقة")
                    else throw IOException("Plan limit reached, see Settings > Plan / وصلت لحد خطتك، شوف الإعدادات ← الخطة")
                504 ->
                    if (direct) throw Retryable("The AI service is busy (504) / الخدمة مشغولة")
                    else throw IOException("The AI took too long, try again / الذكاء الاصطناعي تأخر، جرّب تاني")
                500, 502, 503 -> throw Retryable("The AI service is busy ($code), try again / الخدمة مشغولة، جرّب تاني")
                401, 403 ->
                    if (direct) throw IOException("API key rejected, check Settings / المفتاح مرفوض، راجع الإعدادات")
                    else throw IOException("Session expired, sign in again from Settings / انتهت الجلسة، سجّل الدخول تاني")
                404 -> throw IOException("Model or URL not found / النموذج أو الرابط غير صحيح")
                else -> throw IOException("LLM error: HTTP $code ${errorDetail(connection)}".trim())
            }
            val text = connection.inputStream.bufferedReader().use { it.readText() }
            return JSONObject(text).getJSONArray("choices").getJSONObject(0).getJSONObject("message")
        } finally {
            connection.disconnect()
        }
    }
}
