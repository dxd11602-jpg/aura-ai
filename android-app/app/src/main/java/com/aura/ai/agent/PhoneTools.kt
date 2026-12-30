package com.aura.ai.agent

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.provider.ContactsContract
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * Tools that act on the phone. Anything that sends something to another person only opens a
 * draft in the user's own app, so nothing leaves the phone unless the user presses Send.
 */
fun phoneTools(context: Context): List<Tool> {
    val app = context.applicationContext

    fun launch(intent: Intent, success: String): String = try {
        app.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        success
    } catch (e: Exception) {
        "error: could not open it (no suitable app, or Zerkso is not on screen)"
    }

    fun openApp(name: String): String {
        val pm = app.packageManager
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val wanted = name.trim().lowercase()
        val match = pm.queryIntentActivities(launcher, 0)
            .firstOrNull { it.loadLabel(pm).toString().lowercase().contains(wanted) }
            ?: return "error: app not found"
        val intent = pm.getLaunchIntentForPackage(match.activityInfo.packageName) ?: return "error: cannot launch it"
        return launch(intent, "opened ${match.loadLabel(pm)}")
    }

    fun findContact(name: String): String {
        if (ContextCompat.checkSelfPermission(app, Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
            return "error: contacts permission is off. Ask the user to enable it in Zerkso Settings."
        }
        val phone = ContactsContract.CommonDataKinds.Phone.CONTENT_URI
        val found = mutableListOf<String>()
        app.contentResolver.query(
            phone,
            arrayOf(
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                ContactsContract.CommonDataKinds.Phone.NUMBER,
            ),
            "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ?",
            arrayOf("%${name.trim()}%"),
            null,
        )?.use { cursor ->
            while (cursor.moveToNext() && found.size < 5) found.add("${cursor.getString(0)}: ${cursor.getString(1)}")
        }
        return found.joinToString("\n").ifEmpty { "no matching contact" }
    }

    fun addEvent(title: String, start: String, minutes: Int): String {
        val begin = try {
            LocalDateTime.parse(start.trim().replace(' ', 'T')).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        } catch (e: Exception) {
            return "error: bad date, use yyyy-MM-dd HH:mm"
        }
        val intent = Intent(Intent.ACTION_INSERT)
            .setData(CalendarContract.Events.CONTENT_URI)
            .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, begin)
            .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, begin + minutes * 60_000L)
            .putExtra(CalendarContract.Events.TITLE, title)
        return launch(intent, "calendar event form opened; NOT saved until the user confirms")
    }

    fun deviceStatus(): String {
        val battery = app.registerReceiver(null, android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = battery?.getIntExtra("level", -1) ?: -1
        val scale = battery?.getIntExtra("scale", 100) ?: 100
        val plugged = (battery?.getIntExtra("plugged", 0) ?: 0) != 0
        val stat = android.os.StatFs(android.os.Environment.getDataDirectory().path)
        val freeGb = stat.availableBytes / 1_000_000_000.0
        return "battery ${if (level >= 0) level * 100 / scale else "?"}% (${if (plugged) "charging" else "not charging"}), " +
            "free storage %.1f GB".format(freeGb)
    }

    return listOf(
        Tool("device_status", "Battery level, charging state and free storage of the phone", emptyMap()) {
            deviceStatus()
        },
        Tool("copy_text", "Copy text to the phone clipboard", mapOf("text" to "string")) {
            val clipboard = app.getSystemService(android.content.ClipboardManager::class.java)
            clipboard.setPrimaryClip(android.content.ClipData.newPlainText("Zerkso", it.getString("text")))
            "copied to clipboard"
        },
        Tool("open_app", "Open an installed app by its name", mapOf("name" to "string")) {
            openApp(it.getString("name"))
        },
        Tool("open_url", "Open a web link (http or https) in the browser", mapOf("url" to "string")) {
            val url = it.getString("url").trim()
            if (!url.startsWith("https://") && !url.startsWith("http://")) "error: only http(s) links"
            else launch(Intent(Intent.ACTION_VIEW, Uri.parse(url)), "opened")
        },
        Tool(
            "compose_email",
            "Open an email draft. It is NOT sent until Send is pressed (use read_screen and tap_text).",
            mapOf("to" to "string", "subject" to "string", "body" to "string"),
        ) {
            val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:"))
                .putExtra(Intent.EXTRA_EMAIL, arrayOf(it.getString("to")))
                .putExtra(Intent.EXTRA_SUBJECT, it.getString("subject"))
                .putExtra(Intent.EXTRA_TEXT, it.getString("body"))
            launch(intent, "email draft opened, NOT sent yet. If the user asked to send: read_screen, then tap_text on Send")
        },
        Tool(
            "compose_sms",
            "Open an SMS draft. It is NOT sent until Send is pressed (use read_screen and tap_text).",
            mapOf("number" to "string", "text" to "string"),
        ) {
            val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + Uri.encode(it.getString("number"))))
                .putExtra("sms_body", it.getString("text"))
            launch(intent, "SMS draft opened, NOT sent yet. If the user asked to send: read_screen, then tap_text on Send")
        },
        Tool(
            "compose_whatsapp",
            "Open a WhatsApp chat with the text prefilled. Number in international format. NOT sent until Send is pressed.",
            mapOf("number" to "string", "text" to "string"),
        ) {
            val digits = it.getString("number").filter { c -> c.isDigit() }
            val url = "https://wa.me/$digits?text=" + Uri.encode(it.getString("text"))
            launch(Intent(Intent.ACTION_VIEW, Uri.parse(url)), "WhatsApp opened, NOT sent yet. If the user asked to send: read_screen, then tap_text on Send")
        },
        Tool(
            "call_number",
            "Place a phone call to a number right away. Needs the user's approval. Prefer this when the user asks to call someone.",
            mapOf("number" to "string"),
            sensitive = true,
        ) {
            val digits = it.getString("number").filter { c -> c.isDigit() || c == '+' }
            if (ContextCompat.checkSelfPermission(app, Manifest.permission.CALL_PHONE) != PackageManager.PERMISSION_GRANTED) {
                "error: call permission is off. Ask the user to enable it in Zerkso Settings > Phone access."
            } else {
                launch(Intent(Intent.ACTION_CALL, Uri.parse("tel:$digits")), "call started")
            }
        },
        Tool(
            "dial_number",
            "Open the phone dialer with a number. This tool does not start the call: afterwards use read_screen and tap_text to press Call.",
            mapOf("number" to "string"),
        ) {
            val digits = it.getString("number").filter { c -> c.isDigit() || c == '+' }
            launch(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$digits")), "dialer opened; the call is NOT started yet. Next: read_screen, then tap_text on the Call button")
        },
        Tool(
            "set_alarm",
            "Set an alarm clock (24-hour time)",
            mapOf("hour" to "integer", "minute" to "integer", "label" to "string"),
        ) {
            val intent = Intent(AlarmClock.ACTION_SET_ALARM)
                .putExtra(AlarmClock.EXTRA_HOUR, it.getInt("hour"))
                .putExtra(AlarmClock.EXTRA_MINUTES, it.getInt("minute"))
                .putExtra(AlarmClock.EXTRA_MESSAGE, it.getString("label"))
            launch(intent, "alarm screen opened")
        },
        Tool("set_timer", "Start a countdown timer", mapOf("seconds" to "integer", "label" to "string")) {
            val intent = Intent(AlarmClock.ACTION_SET_TIMER)
                .putExtra(AlarmClock.EXTRA_LENGTH, it.getInt("seconds"))
                .putExtra(AlarmClock.EXTRA_MESSAGE, it.getString("label"))
            launch(intent, "timer screen opened")
        },
        Tool(
            "add_calendar_event",
            "Open the calendar form for a new event. start is local time as yyyy-MM-dd HH:mm",
            mapOf("title" to "string", "start" to "string", "duration_minutes" to "integer"),
        ) {
            addEvent(it.getString("title"), it.getString("start"), it.getInt("duration_minutes"))
        },
        Tool("find_contact", "Look up phone numbers of contacts by name", mapOf("name" to "string")) {
            findContact(it.getString("name"))
        },
        Tool(
            "read_notifications",
            "Read the most recent notifications on the phone",
            emptyMap(),
            sensitive = true,
        ) {
            if (!NotificationManagerCompat.getEnabledListenerPackages(app).contains(app.packageName)) {
                "error: notification access is off. Ask the user to enable it in Zerkso Settings."
            } else {
                NotificationStore.recent()
            }
        },
        Tool(
            "run_termux",
            "Run a shell command in Termux on the phone and return its output (Python is available)",
            mapOf("command" to "string"),
            sensitive = true,
        ) {
            TermuxBridge.run(app, it.getString("command"))
        },
        Tool(
            "edit_video",
            "Edit a video with ffmpeg in Termux, only inside ~/zerkso-media. operation: trim " +
                "(start_seconds, duration_seconds), speed (speed 0.5-4), merge (second_input), " +
                "music (second_input is the music file), text (text overlay). input/output are " +
                "plain file names in that folder. Needs ffmpeg: pkg install ffmpeg in Termux.",
            mapOf(
                "operation" to "string", "input" to "string", "output" to "string",
                "start_seconds" to "number", "duration_seconds" to "number", "speed" to "number",
                "second_input" to "string", "text" to "string",
            ),
            sensitive = true,
        ) {
            val command = VideoEdit.command(
                operation = it.optString("operation"),
                input = it.optString("input"),
                output = it.optString("output"),
                startSeconds = it.optDouble("start_seconds", 0.0),
                durationSeconds = it.optDouble("duration_seconds", 0.0),
                speed = it.optDouble("speed", 1.0),
                secondInput = it.optString("second_input"),
                text = it.optString("text"),
            )
            if (command.startsWith("error:")) command else TermuxBridge.run(app, command)
        },
    )
}
