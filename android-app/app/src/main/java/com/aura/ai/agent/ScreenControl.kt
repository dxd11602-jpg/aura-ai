package com.aura.ai.agent

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

/** Lets the agent read the screen and press things, only after the user approves each action. */
class AuraAccessibilityService : AccessibilityService() {
    override fun onServiceConnected() { instance = this }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}
    override fun onUnbind(intent: Intent?): Boolean {
        instance = null
        return super.onUnbind(intent)
    }

    companion object {
        @Volatile var instance: AuraAccessibilityService? = null
    }
}

object ScreenControl {
    private const val OFF = "error: screen control is off. Ask the user to enable it in Zerkso Settings > Phone access."

    private fun root(): AccessibilityNodeInfo? = AuraAccessibilityService.instance?.rootInActiveWindow

    private fun label(n: AccessibilityNodeInfo): String =
        (n.text?.toString() ?: n.contentDescription?.toString()).orEmpty().take(80)

    private fun collect(n: AccessibilityNodeInfo?, out: MutableList<String>) {
        if (n == null || out.size >= 60) return
        val t = label(n)
        if (t.isNotBlank() && n.isVisibleToUser) out.add((if (n.isClickable) "[button] " else "") + t)
        for (i in 0 until n.childCount) collect(n.getChild(i), out)
    }

    private fun find(n: AccessibilityNodeInfo?, wanted: String): AccessibilityNodeInfo? {
        if (n == null) return null
        if (n.isVisibleToUser && label(n).contains(wanted, ignoreCase = true)) return n
        for (i in 0 until n.childCount) find(n.getChild(i), wanted)?.let { return it }
        return null
    }

    private fun scrollable(n: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        if (n == null) return null
        if (n.isScrollable) return n
        for (i in 0 until n.childCount) scrollable(n.getChild(i))?.let { return it }
        return null
    }

    fun read(): String {
        val r = root() ?: return OFF
        val lines = mutableListOf<String>()
        collect(r, lines)
        return if (lines.isEmpty()) "screen has no readable text" else lines.joinToString("\n")
    }

    fun tap(text: String): String {
        val r = root() ?: return OFF
        var node: AccessibilityNodeInfo? = find(r, text.trim()) ?: return "error: nothing on screen matches that text"
        while (node != null && !node.isClickable) node = node.parent
        return if (node != null && node.performAction(AccessibilityNodeInfo.ACTION_CLICK)) "tapped" else "error: could not tap it"
    }

    fun type(text: String): String {
        val r = root() ?: return OFF
        val field = r.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: return "error: no text field is focused (tap it first)"
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        return if (field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) "typed" else "error: could not type"
    }

    private val CHAT_APPS = listOf("whatsapp", "com.facebook.orca", "org.telegram", "com.instagram", "messaging", "mms", "org.thoughtcrime.securesms")
    private val SEND_LABELS = setOf("send", "send message", "إرسال", "ارسال")
    private val sentTimes = ArrayDeque<Long>()

    private fun editable(n: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        if (n == null) return null
        if (n.isEditable && n.isVisibleToUser) return n
        for (i in 0 until n.childCount) editable(n.getChild(i))?.let { return it }
        return null
    }

    private fun findSend(n: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        if (n == null) return null
        if (n.isVisibleToUser && n.isClickable && label(n).trim().lowercase() in SEND_LABELS) return n
        for (i in 0 until n.childCount) findSend(n.getChild(i))?.let { return it }
        return null
    }

    /** Types ONE reply into the open chat and presses Send. Only in messaging apps, at most 12 per 10 minutes. */
    @Synchronized
    fun reply(text: String): String {
        val r = root() ?: return OFF
        val pkg = r.packageName?.toString()?.lowercase().orEmpty()
        if (CHAT_APPS.none { pkg.contains(it) }) return "error: send_reply works only inside a messaging app. Ask the user to open the chat first."
        val now = System.currentTimeMillis()
        while (sentTimes.isNotEmpty() && now - sentTimes.first() > 600_000) sentTimes.removeFirst()
        if (sentTimes.size >= 12) return "error: too many replies in 10 minutes. Ask the user to take a break."
        val field = editable(r) ?: return "error: no message box found on screen"
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text.trim().take(600))
        }
        if (!field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) return "error: could not type the reply"
        Thread.sleep(400) // the Send button appears once there is text
        val send = findSend(root())
        if (send == null || !send.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
            return "typed the reply but could not find the Send button: tell the user to press Send"
        }
        sentTimes.addLast(now)
        return "sent"
    }

    fun key(name: String): String {
        val svc = AuraAccessibilityService.instance ?: return OFF
        val action = when (name.trim().lowercase()) {
            "back" -> AccessibilityService.GLOBAL_ACTION_BACK
            "home" -> AccessibilityService.GLOBAL_ACTION_HOME
            "recents" -> AccessibilityService.GLOBAL_ACTION_RECENTS
            else -> return "error: key must be back, home or recents"
        }
        return if (svc.performGlobalAction(action)) "done" else "error: failed"
    }

    fun scroll(direction: String): String {
        val node = scrollable(root() ?: return OFF) ?: return "error: nothing scrollable on screen"
        val action = if (direction.trim().lowercase() == "up") AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
        else AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
        return if (node.performAction(action)) "scrolled" else "error: could not scroll"
    }
}

fun screenTools(): List<Tool> = listOf(
    Tool("read_screen", "Read the visible text on the phone screen ([button] marks pressable items)", emptyMap(), sensitive = true) {
        ScreenControl.read()
    },
    Tool("tap_text", "Press the on-screen item whose text or description contains the given text", mapOf("text" to "string"), sensitive = true) {
        ScreenControl.tap(it.getString("text"))
    },
    Tool("type_text", "Type text into the focused text field", mapOf("text" to "string"), sensitive = true) {
        ScreenControl.type(it.getString("text"))
    },
    Tool(
        "send_reply",
        "Send ONE chat reply: types the text into the open chat and presses Send. Messaging apps only. The user approves the exact text.",
        mapOf("text" to "string"),
        sensitive = true,
    ) { ScreenControl.reply(it.getString("text")) },
    Tool("press_key", "Press a system key: back, home or recents", mapOf("key" to "string"), sensitive = true) {
        ScreenControl.key(it.getString("key"))
    },
    Tool("scroll_screen", "Scroll the current screen: up or down", mapOf("direction" to "string"), sensitive = true) {
        ScreenControl.scroll(it.getString("direction"))
    },
)
