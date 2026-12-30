package com.aura.ai.data

import org.json.JSONArray
import org.json.JSONObject
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/** Everything a backup file carries. IDs are the exporting phone's IDs;
 *  import remaps them, so a restore never collides with existing rows. */
data class BackupData(
    val conversations: List<ConversationEntity>,
    val tasks: List<TaskEntity>,
    val notes: List<NoteEntity>,
    val memory: List<String>,
)

/**
 * Backup file format (JSON). Plain, or wrapped in an encrypted envelope:
 * AES-256-GCM with a key derived from the user's password via
 * PBKDF2-HMAC-SHA256. The password never leaves the phone.
 */
object Backup {
    const val FORMAT = 1
    private const val ITERATIONS = 210_000

    fun encode(data: BackupData, exportedAt: Long = System.currentTimeMillis()): String {
        val root = JSONObject()
        root.put("app", "zerkso")
        root.put("format", FORMAT)
        root.put("exportedAt", exportedAt)
        root.put("conversations", JSONArray().apply {
            data.conversations.forEach { c ->
                put(JSONObject()
                    .put("id", c.id).put("title", c.title)
                    .put("createdAt", c.createdAt).put("pinned", c.pinned))
            }
        })
        root.put("tasks", JSONArray().apply {
            data.tasks.forEach { t ->
                put(JSONObject()
                    .put("id", t.id).put("prompt", t.prompt).put("messages", t.messages)
                    .put("status", t.status).put("result", t.result)
                    .put("conversationId", t.conversationId).put("info", t.info))
            }
        })
        root.put("notes", JSONArray().apply {
            data.notes.forEach { n -> put(JSONObject().put("id", n.id).put("text", n.text)) }
        })
        root.put("memory", JSONArray().apply { data.memory.forEach { put(it) } })
        return root.toString()
    }

    fun decode(json: String): BackupData {
        val root = JSONObject(json)
        require(root.optString("app") == "zerkso") { "not a Zerkso backup" }
        require(root.optInt("format", -1) == FORMAT) { "unsupported backup format" }
        val conversations = root.optJSONArray("conversations")?.let { arr ->
            List(arr.length()) { i ->
                val o = arr.getJSONObject(i)
                ConversationEntity(
                    id = o.optLong("id"), title = o.optString("title"),
                    createdAt = o.optLong("createdAt"), pinned = o.optBoolean("pinned"),
                )
            }
        } ?: emptyList()
        val tasks = root.optJSONArray("tasks")?.let { arr ->
            List(arr.length()) { i ->
                val o = arr.getJSONObject(i)
                TaskEntity(
                    id = o.optLong("id"), prompt = o.optString("prompt"),
                    messages = o.optString("messages"),
                    // A task that was mid-flight on the old phone cannot resume here.
                    status = when (val s = o.optString("status")) {
                        TaskStatus.DONE, TaskStatus.FAILED, TaskStatus.CANCELLED -> s
                        else -> TaskStatus.CANCELLED
                    },
                    result = o.optString("result"),
                    conversationId = o.optLong("conversationId"), info = o.optString("info"),
                )
            }
        } ?: emptyList()
        val notes = root.optJSONArray("notes")?.let { arr ->
            List(arr.length()) { i ->
                val o = arr.getJSONObject(i)
                NoteEntity(id = o.optLong("id"), text = o.optString("text"))
            }
        } ?: emptyList()
        val memory = root.optJSONArray("memory")?.let { arr ->
            List(arr.length()) { i -> arr.optString(i) }.filter { it.isNotBlank() }
        } ?: emptyList()
        return BackupData(conversations, tasks, notes, memory)
    }

    fun isEncrypted(json: String): Boolean =
        runCatching { JSONObject(json).optBoolean("encrypted") }.getOrDefault(false)

    fun encrypt(plain: String, password: String): String {
        require(password.isNotEmpty()) { "empty password" }
        val random = SecureRandom()
        val salt = ByteArray(16).also { random.nextBytes(it) }
        val iv = ByteArray(12).also { random.nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key(password, salt, ITERATIONS), GCMParameterSpec(128, iv))
        val data = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        val b64 = Base64.getEncoder()
        return JSONObject()
            .put("app", "zerkso").put("format", FORMAT).put("encrypted", true)
            .put("kdf", "PBKDF2WithHmacSHA256").put("iterations", ITERATIONS)
            .put("salt", b64.encodeToString(salt)).put("iv", b64.encodeToString(iv))
            .put("data", b64.encodeToString(data))
            .toString()
    }

    /** Throws on a wrong password or a damaged file (GCM tag mismatch). */
    fun decrypt(json: String, password: String): String {
        val root = JSONObject(json)
        require(root.optBoolean("encrypted")) { "not an encrypted backup" }
        val b64 = Base64.getDecoder()
        val salt = b64.decode(root.getString("salt"))
        val iv = b64.decode(root.getString("iv"))
        val iterations = root.optInt("iterations", ITERATIONS)
        require(iterations in 10_000..2_000_000) { "bad iteration count" }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(password, salt, iterations), GCMParameterSpec(128, iv))
        return String(cipher.doFinal(b64.decode(root.getString("data"))), Charsets.UTF_8)
    }

    private fun key(password: String, salt: ByteArray, iterations: Int): SecretKeySpec {
        val spec = PBEKeySpec(password.toCharArray(), salt, iterations, 256)
        val bytes = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        return SecretKeySpec(bytes, "AES")
    }
}
