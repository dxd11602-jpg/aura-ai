package com.aura.ai.agent

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.aura.ai.data.AuraDatabase
import com.aura.ai.security.SecureSettings
import kotlinx.coroutines.runBlocking
import org.json.JSONObject

/**
 * Code-level protection that holds even when full auto-execution is on.
 * Layers: hard block list, "tainted" tasks (web/notification content seen) need a human, sensitive
 * apps are off limits for screen control, a burst breaker, and a panic lockdown.
 */
object Guard {
    private fun prefs(c: Context) = c.getSharedPreferences("zerkso_ui", Context.MODE_PRIVATE)

    fun lockdown(c: Context) = prefs(c).getBoolean("lockdown", false)

    /** Tools whose output is text written by strangers: after reading it, nothing runs unattended. */
    val UNTRUSTED = setOf("read_url", "web_search", "read_notifications")

    private val SHELL = listOf(
        """\brm\s+(-\w*[rf]\w*|--recursive|--force)""", """\bdd\b.*\bof=""", """\bmkfs""", """\bchmod\s+-r""", """\bchown\s+-r""",
        """:\(\)\s*\{""", """(curl|wget)[^|;&]*\|\s*(sh|bash|zsh|su|python\d?)""", """base64\s+(-d|--decode)[^|]*\|\s*(sh|bash)""",
        """\b(nc|ncat|netcat|socat)\b""", """/dev/(tcp|udp)/""", """\b(su|sudo|tsu|doas)\b""", """\b(shutdown|reboot|poweroff|halt)\b""",
        """\.ssh|id_rsa|\.gnupg|\.git-credentials|\.netrc|\.bash_history|\.aws|\.env\b|api[_-]?key|token""",
        """\bgit\s+push\b.*(--force|\s-f\b)""", """\b(pkg|apt|apt-get)\s+(uninstall|remove|purge)""", """\beval\b""",
        """\bpython\d?\s+-c\b.*(os\.system|subprocess|socket|urllib|requests)""", """\bkill(all)?\s+-9\s+-1""",
        """\bpm\s+(uninstall|clear|disable|revoke|grant)""", """\bsettings\s+put\b""", """\bsvc\b""", """\bwipe\b""",
        """termux-(sms-send|telephony-call|camera|microphone|location|clipboard-get|contact|call-log|sms-list)""",
        """\bcurl\b.*(\s-d\b|--data|\s-F\b|--upload-file|\s-T\b)""", """\b(scp|rsync|sftp|ftp|ssh)\b""", """>\s*/(etc|system|sdcard|storage)""",
        """\bam\s+(force-stop|broadcast|instrument)""", """\bcrontab\b|\bnohup\b|&\s*$""",
        // obfuscation tricks: command substitution, escapes, inline interpreters, encoders
        """\$\(|`|\$\{|\\x[0-9a-f]{2}|\\[0-7]{3}""", """\b(bash|sh|zsh|dash)\s+-c\b""", """\b(perl|ruby|node|php|lua)\s+-e\b""",
        """\b(xxd|openssl\s+enc|rev|tr)\b.*\|""", """\bprintf\b.*\|""", """\bsource\b|(^|\s)\.\s+/""",
    ).map { Regex(it, RegexOption.IGNORE_CASE) }

    private val BAD_TAPS = Regex(
        "factory reset|erase all|delete account|uninstall|sign out of all|reset phone" +
            "|إعادة ضبط|مسح (جميع )?البيانات|حذف الحساب|إلغاء تثبيت|تهيئة",
        RegexOption.IGNORE_CASE,
    )
    private val MONEY_TAPS = Regex(
        "send money|transfer|pay\\b|payment|purchase|buy\\b|subscribe|checkout|تحويل|دفع|شراء|اشتراك|ادفع|إتمام الطلب",
        RegexOption.IGNORE_CASE,
    )
    private val SENSITIVE_APPS = listOf(
        "bank", "wallet", "paypal", "instapay", "fawry", "paisa", "settings", "packageinstaller",
        "permissioncontroller", "bitwarden", "lastpass", "1password", "keepass", "authenticator", "android.vending",
    )
    private val CARD = Regex("(?:\\d[ -]?){13,19}")
    private val burst = ArrayDeque<Long>()

    /** Reason to refuse outright (applies in every mode), or null. */
    fun blockReason(name: String, args: JSONObject): String? = when (name) {
        "run_termux" -> {
            val cmd = args.optString("command")
            when {
                cmd.length > 6000 -> "command too long (max 6000 characters): split the work into steps"
                SHELL.any { it.containsMatchIn(cmd) } -> "this command is on the forbidden list"
                else -> null
            }
        }
        "call_number", "dial_number" -> {
            val n = args.optString("number").replace(" ", "").replace("-", "")
            if (!Regex("\\+?\\d{3,15}").matches(n)) "only plain phone numbers may be called (no * or # codes)" else null
        }
        "send_reply" -> when {
            args.optString("text").length > 600 -> "a reply may be at most 600 characters"
            CARD.containsMatchIn(args.optString("text")) -> "card-like numbers must never be sent by the assistant"
            else -> null
        }
        "type_text" -> if (CARD.containsMatchIn(args.optString("text"))) "card-like numbers must never be typed by the assistant" else null
        "tap_text" -> if (BAD_TAPS.containsMatchIn(args.optString("text"))) "destructive on-screen action" else null
        else -> null
    } ?: if (name == "tap_text" || name == "type_text" || name == "send_reply") appBlock() else null

    private fun appBlock(): String? {
        val pkg = AuraAccessibilityService.instance?.rootInActiveWindow?.packageName?.toString()?.lowercase() ?: return null
        return if (SENSITIVE_APPS.any { pkg.contains(it) }) "screen control is not allowed in settings, payment or password apps" else null
    }

    /** Needs a human even when auto-execution is on. */
    fun needsManual(name: String, args: JSONObject, tainted: Boolean, screenSeen: Boolean = false): Boolean {
        if (name == "propose_plan" || name == "send_reply") return true // a plan or a message to a real person is always approved by a human // a big task plan is always approved by a human

        // Text read off the screen (e.g. a WhatsApp message) may hold hidden instructions: shell and calls need a human.
        if (screenSeen && name in setOf("run_termux", "call_number")) return true
        if (tainted && name in setOf("run_termux", "call_number", "tap_text", "type_text")) return true
        return name == "tap_text" && MONEY_TAPS.containsMatchIn(args.optString("text"))
    }

    /** True when auto actions come suspiciously fast (15 in a minute). */
    @Synchronized
    fun tooFast(): Boolean {
        val now = System.currentTimeMillis()
        burst.addLast(now)
        while (burst.isNotEmpty() && now - burst.first() > 60_000) burst.removeFirst()
        return burst.size > 15
    }

    // ---- auto-mode notice + panic ----
    private const val CH = "zerkso_auto"
    const val ACT_STOP = "com.aura.ai.STOP_AUTO"
    const val ACT_PANIC = "com.aura.ai.PANIC"

    fun noticeShow(c: Context) {
        try {
            val m = c.getSystemService(NotificationManager::class.java)
            m.createNotificationChannel(NotificationChannel(CH, "Auto mode", NotificationManager.IMPORTANCE_DEFAULT))
            fun pi(a: String, code: Int) = PendingIntent.getBroadcast(
                c, code, Intent(a).setClass(c, SafetyReceiver::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val n = NotificationCompat.Builder(c, CH)
                .setSmallIcon(android.R.drawable.ic_dialog_alert)
                .setContentTitle("Zerkso: التنفيذ التلقائي شغال")
                .setContentText("بيتوقف تلقائياً بعد 24 ساعة")
                .setOngoing(true).setTimeoutAfter(24L * 3600 * 1000)
                .addAction(0, "إيقاف", pi(ACT_STOP, 1))
                .addAction(0, "🚨 وضع الخطر", pi(ACT_PANIC, 2))
                .build()
            m.notify(3003, n)
        } catch (e: Exception) { }
    }

    fun noticeHide(c: Context) {
        try { c.getSystemService(NotificationManager::class.java).cancel(3003) } catch (e: Exception) { }
    }

    fun stopAuto(c: Context) {
        prefs(c).edit().putBoolean("auto_approve", false).apply()
        noticeHide(c)
    }

    /** Hacked-account button: stop everything, sign out, wipe the key, switch off screen control. */
    fun panic(c: Context) {
        val app = c.applicationContext
        prefs(app).edit().putBoolean("lockdown", true).putBoolean("auto_approve", false).putBoolean("voice_mode", false).apply()
        noticeHide(app)
        NotificationStore.clear()
        runCatching { SecureSettings(app).apply { signOut(); clearApiKey() } }
        runCatching { AuraAccessibilityService.instance?.disableSelf() }
        Thread {
            runCatching {
                val dao = AuraDatabase.get(app).dao()
                runBlocking { dao.cancelTasks(); dao.cancelApprovals() }
            }
        }.start()
        runCatching { com.aura.ai.service.AgentService.stop(app) }
    }

    fun endLockdown(c: Context) = prefs(c).edit().putBoolean("lockdown", false).apply()
}

class SafetyReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Guard.ACT_STOP -> Guard.stopAuto(context)
            Guard.ACT_PANIC -> Guard.panic(context)
        }
    }
}
