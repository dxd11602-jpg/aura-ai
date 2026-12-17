package com.aura.ai.agent

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat

/** Heads-up banner so a pending approval is noticed even when another app is on screen. */
object ApprovalNotifier {
    private const val CHANNEL = "zerkso_approvals"

    fun show(context: Context, tool: String) {
        try {
            val manager = context.getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL, "Approvals", NotificationManager.IMPORTANCE_HIGH)
            )
            val open = Intent(context, Class.forName("com.aura.ai.ui.MainActivity"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            val pending = PendingIntent.getActivity(
                context, 0, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val notification = NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle("Zerkso — approval needed")
                .setContentText(tool)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_MESSAGE)
                .setAutoCancel(true)
                .setContentIntent(pending)
                .build()
            manager.notify(2002, notification)
        } catch (e: Exception) {
            // The in-app popup still works without the banner.
        }
    }
}
