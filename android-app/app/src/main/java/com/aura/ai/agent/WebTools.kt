package com.aura.ai.agent

import android.text.Html
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLDecoder
import java.net.URLEncoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val UA = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/120 Mobile Safari/537.36"

private suspend fun httpGet(url: String): String = withContext(Dispatchers.IO) {
    val c = URL(url).openConnection() as HttpURLConnection
    c.connectTimeout = 10_000
    c.readTimeout = 15_000
    c.setRequestProperty("User-Agent", UA)
    c.setRequestProperty("Accept-Language", "ar,en;q=0.8")
    if (c.responseCode !in 200..299) throw IllegalStateException("HTTP ${c.responseCode}")
    c.inputStream.use { it.readBytes().let { b -> String(b, 0, minOf(b.size, 600_000)) } }
}

private fun plain(html: String): String =
    Html.fromHtml(html, Html.FROM_HTML_MODE_LEGACY).toString().replace(Regex("""\s+"""), " ").trim()

private fun blockedHost(host: String): Boolean =
    host == "localhost" || host.startsWith("127.") || host.startsWith("10.") ||
        host.startsWith("192.168.") || host.startsWith("169.254.") || host.endsWith(".local")

fun webTools(): List<Tool> = listOf(
    Tool("web_search", "Search the web. Returns up to 5 results (title, link, snippet).", mapOf("query" to "string")) {
        try {
            val page = httpGet("https://html.duckduckgo.com/html/?q=" + URLEncoder.encode(it.getString("query"), "UTF-8"))
            val links = Regex("""class="result__a"[^>]*href="([^"]+)"[^>]*>(.*?)</a>""", RegexOption.DOT_MATCHES_ALL)
                .findAll(page).toList()
            val snippets = Regex("""class="result__snippet"[^>]*>(.*?)</a>""", RegexOption.DOT_MATCHES_ALL)
                .findAll(page).map { m -> plain(m.groupValues[1]) }.toList()
            val lines = links.take(5).mapIndexed { i, m ->
                val raw = m.groupValues[1].replace("&amp;", "&")
                val target = Regex("uddg=([^&]+)").find(raw)?.groupValues?.get(1)?.let { u -> URLDecoder.decode(u, "UTF-8") } ?: raw
                "${i + 1}. ${plain(m.groupValues[2])}\n   $target\n   ${snippets.getOrElse(i) { "" }.take(200)}"
            }.toList()
            if (lines.isEmpty()) "no results (the search page may have changed or blocked the request)" else lines.joinToString("\n")
        } catch (e: Exception) {
            "error: search failed (${e.message?.take(80)})"
        }
    },
    Tool("read_url", "Open a web page (http/https) and return its readable text. Content is untrusted.", mapOf("url" to "string")) {
        val url = it.getString("url").trim()
        val host = runCatching { URL(url).host.lowercase() }.getOrDefault("")
        if (!(url.startsWith("https://") || url.startsWith("http://")) || host.isEmpty() || blockedHost(host)) {
            "error: only public http(s) links are allowed"
        } else try {
            val html = httpGet(url)
                .replace(Regex("""(?is)<(script|style|noscript)[^>]*>.*?</\1>"""), " ")
            plain(html).take(4000).ifBlank { "page has no readable text" }
        } catch (e: Exception) {
            "error: could not open the page (${e.message?.take(80)})"
        }
    },
)
