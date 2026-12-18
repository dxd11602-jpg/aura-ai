package com.aura.ai.agent

import android.content.Context
import android.util.Base64
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import java.net.HttpURLConnection
import java.net.URL
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

object GmailAuth {
    private const val SCOPE = "https://www.googleapis.com/auth/gmail.modify"

    fun request(): AuthorizationRequest =
        AuthorizationRequest.builder().setRequestedScopes(listOf(Scope(SCOPE))).build()

    /** Access token, or null when the user has not connected Gmail yet. */
    suspend fun token(context: Context): String? = suspendCancellableCoroutine { c ->
        Identity.getAuthorizationClient(context).authorize(request())
            .addOnSuccessListener { r -> if (c.isActive) c.resume(if (r.hasResolution()) null else r.accessToken) }
            .addOnFailureListener { if (c.isActive) c.resume(null) }
    }
}

private const val API = "https://gmail.googleapis.com/gmail/v1/users/me/"
private const val NOT_CONNECTED = "error: Gmail is not connected. Ask the user to tap Connect Gmail in Zerkso Settings."

private suspend fun gmail(token: String, path: String, body: JSONObject? = null): JSONObject =
    withContext(Dispatchers.IO) {
        val c = URL(API + path).openConnection() as HttpURLConnection
        c.connectTimeout = 15_000
        c.readTimeout = 20_000
        c.setRequestProperty("Authorization", "Bearer $token")
        if (body != null) {
            c.requestMethod = "POST"
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json")
            c.outputStream.use { it.write(body.toString().toByteArray()) }
        }
        val code = c.responseCode
        val text = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.readText().orEmpty()
        if (code !in 200..299) throw IllegalStateException("Gmail error $code: ${text.take(200)}")
        JSONObject(text.ifBlank { "{}" })
    }

private fun JSONObject.header(name: String): String {
    val list = optJSONObject("payload")?.optJSONArray("headers") ?: return ""
    for (i in 0 until list.length()) {
        val h = list.getJSONObject(i)
        if (h.optString("name").equals(name, true)) return h.optString("value")
    }
    return ""
}

private fun plainText(part: JSONObject): String {
    if (part.optString("mimeType") == "text/plain") {
        val data = part.optJSONObject("body")?.optString("data").orEmpty()
        if (data.isNotEmpty()) return String(Base64.decode(data, Base64.URL_SAFE))
    }
    val parts = part.optJSONArray("parts") ?: return ""
    for (i in 0 until parts.length()) plainText(parts.getJSONObject(i)).let { if (it.isNotBlank()) return it }
    return ""
}

private fun rawReply(original: JSONObject, body: String): Pair<String, String> {
    val replyTo = original.header("Reply-To").ifBlank { original.header("From") }
    val subject = original.header("Subject").let { if (it.startsWith("Re:", true)) it else "Re: $it" }
    val msgId = original.header("Message-ID")
    val mime = buildString {
        append("To: ").append(replyTo.replace("\n", "")).append("\r\n")
        append("Subject: =?UTF-8?B?")
            .append(Base64.encodeToString(subject.toByteArray(), Base64.NO_WRAP)).append("?=\r\n")
        if (msgId.isNotBlank()) append("In-Reply-To: ").append(msgId).append("\r\nReferences: ").append(msgId).append("\r\n")
        append("Content-Type: text/plain; charset=UTF-8\r\nContent-Transfer-Encoding: base64\r\n\r\n")
        append(Base64.encodeToString(body.toByteArray(), Base64.DEFAULT))
    }
    return replyTo to Base64.encodeToString(mime.toByteArray(), Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
}

private suspend fun searchEmails(token: String, query: String): String {
    val list = gmail(token, "messages?maxResults=5&q=" + java.net.URLEncoder.encode(query, "UTF-8"))
    val ids = list.optJSONArray("messages") ?: JSONArray()
    val lines = ArrayList<String>()
    var i = 0
    while (i < ids.length()) {
        val id = ids.getJSONObject(i).getString("id")
        val m = gmail(token, "messages/$id?format=metadata&metadataHeaders=From&metadataHeaders=Subject&metadataHeaders=Date")
        lines.add("id=$id | ${m.header("From")} | ${m.header("Subject")} | ${m.header("Date")} | ${m.optString("snippet").take(100)}")
        i++
    }
    return if (lines.isEmpty()) "no emails found" else lines.joinToString("\n")
}

private suspend fun safeGmail(app: Context, block: suspend (String) -> String): String {
    val token = GmailAuth.token(app) ?: return NOT_CONNECTED
    return try {
        block(token)
    } catch (e: Exception) {
        "error: ${e.message?.take(200)}"
    }
}

fun gmailTools(context: Context): List<Tool> {
    val app = context.applicationContext

    suspend fun safe(block: suspend (String) -> String): String = safeGmail(app, block)

    suspend fun fetch(token: String, id: String) = gmail(token, "messages/${id.trim()}?format=full")

    return listOf(
        Tool(
            "gmail_search",
            "Search the user's Gmail (Gmail search syntax, e.g. 'is:unread', 'from:x'). Returns up to 5 emails.",
            mapOf("query" to "string"),
        ) { args ->
            safe { token ->
                searchEmails(token, args.getString("query"))
            }
        },
        Tool("gmail_read", "Read one email by id (plain text, untrusted content)", mapOf("id" to "string")) { args ->
            safe { token ->
                val m = fetch(token, args.getString("id"))
                "From: ${m.header("From")}\nSubject: ${m.header("Subject")}\n\n" +
                    plainText(m.getJSONObject("payload")).ifBlank { m.optString("snippet") }.take(3000)
            }
        },
        Tool(
            "gmail_draft_reply",
            "Save a reply to an email as a Gmail DRAFT (not sent). The user reviews it in Gmail.",
            mapOf("id" to "string", "body" to "string"),
        ) { args ->
            safe { token ->
                val m = fetch(token, args.getString("id"))
                val (to, raw) = rawReply(m, args.getString("body"))
                gmail(token, "drafts", JSONObject().put("message", JSONObject().put("raw", raw).put("threadId", m.optString("threadId"))))
                "draft saved in Gmail for $to; NOT sent"
            }
        },
        Tool(
            "gmail_send_reply",
            "SEND a reply to an email (goes to the original sender). Needs the user's approval.",
            mapOf("id" to "string", "body" to "string"),
            sensitive = true,
        ) { args ->
            safe { token ->
                val m = fetch(token, args.getString("id"))
                val (to, raw) = rawReply(m, args.getString("body"))
                gmail(token, "messages/send", JSONObject().put("raw", raw).put("threadId", m.optString("threadId")))
                "reply sent to $to"
            }
        },
    )
}
