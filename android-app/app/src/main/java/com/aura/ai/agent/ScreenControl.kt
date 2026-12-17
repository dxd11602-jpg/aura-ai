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
    Tool("press_key", "Press a system key: back, home or recents", mapOf("key" to "string"), sensitive = true) {
        ScreenControl.key(it.getString("key"))
    },
    Tool("scroll_screen", "Scroll the current screen: up or down", mapOf("direction" to "string"), sensitive = true) {
        ScreenControl.scroll(it.getString("direction"))
    },
)
