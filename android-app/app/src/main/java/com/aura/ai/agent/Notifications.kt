package com.aura.ai.agent

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

/** Recent notifications, kept in memory only (never written to disk). */
object NotificationStore {
    private val items = ArrayDeque<String>()

    @Synchronized
    fun add(line: String) {
        items.addFirst(line)
        while (items.size > 30) items.removeLast()
    }

    @Synchronized
    fun clear() = items.clear()

    @Synchronized
    fun recent(): String = items.joinToString("\n").ifEmpty { "no recent notifications" }
}

class AuraNotificationListener : NotificationListenerService() {
    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (sbn.packageName == packageName || sbn.isOngoing) return
        val extras = sbn.notification.extras
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        if (title.isBlank() && text.isBlank()) return
        NotificationStore.add("[${sbn.packageName}] $title: $text".take(300))
    }
}
