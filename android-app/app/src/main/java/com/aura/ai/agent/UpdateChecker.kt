package com.aura.ai.agent

import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** Looks for a newer release on GitHub (the app is not on Google Play, so it tells the user itself). */
object UpdateChecker {
    private const val LATEST = "https://api.github.com/repos/dxd11602-jpg/aura-ai/releases/latest"

    /** Returns (tag, page) of the newest release, or null if it cannot be read. */
    suspend fun latest(): Pair<String, String>? = withContext(Dispatchers.IO) {
        val c = URL(LATEST).openConnection() as HttpURLConnection
        try {
            c.instanceFollowRedirects = false
            c.connectTimeout = 10_000
            c.readTimeout = 10_000
            c.setRequestProperty("Accept", "application/vnd.github+json")
            if (c.responseCode != 200) return@withContext null
            val j = JSONObject(c.inputStream.use { it.readBytes().toString(Charsets.UTF_8) })
            j.getString("tag_name") to j.getString("html_url")
        } catch (e: Exception) {
            com.aura.ai.data.AppLog.warn("update", "check failed: ${e.javaClass.simpleName}")
            null
        } finally {
            c.disconnect()
        }
    }

    private fun parts(v: String): List<Int> = v.trim().trimStart('v', 'V').split('.').map { it.takeWhile { ch -> ch.isDigit() }.toIntOrNull() ?: 0 }

    fun isNewer(tag: String, current: String): Boolean {
        val a = parts(tag)
        val b = parts(current)
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }
            val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }
}
