package com.aura.ai.agent

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Runs commands through Termux's RUN_COMMAND service. One-time setup in Termux:
 * allow-external-apps=true in ~/.termux/termux.properties, plus the permission in Zerkso Settings.
 */
object TermuxBridge {
    const val PERMISSION = "com.termux.permission.RUN_COMMAND"
    private val pending = ConcurrentHashMap<Int, CompletableDeferred<String>>()
    private val counter = AtomicInteger(1000)

    suspend fun run(context: Context, command: String): String {
        if (context.packageManager.getLaunchIntentForPackage("com.termux") == null) {
            return "error: Termux is not installed"
        }
        if (ContextCompat.checkSelfPermission(context, PERMISSION) != PackageManager.PERMISSION_GRANTED) {
            return "error: Termux permission is off. Ask the user to enable it in Zerkso Settings."
        }
        val id = counter.incrementAndGet()
        val deferred = CompletableDeferred<String>()
        pending[id] = deferred

        val resultIntent = Intent(context, TermuxResultReceiver::class.java).putExtra("exec_id", id)
        val pendingIntent = PendingIntent.getBroadcast(
            context, id, resultIntent, PendingIntent.FLAG_ONE_SHOT or PendingIntent.FLAG_MUTABLE,
        )
        val intent = Intent("com.termux.RUN_COMMAND")
            .setClassName("com.termux", "com.termux.app.RunCommandService")
            .putExtra("com.termux.RUN_COMMAND_PATH", "/data/data/com.termux/files/usr/bin/bash")
            .putExtra("com.termux.RUN_COMMAND_ARGUMENTS", arrayOf("-c", command))
            .putExtra("com.termux.RUN_COMMAND_WORKDIR", "/data/data/com.termux/files/home")
            .putExtra("com.termux.RUN_COMMAND_BACKGROUND", true)
            .putExtra("com.termux.RUN_COMMAND_PENDING_INTENT", pendingIntent)
        try {
            context.startService(intent)
        } catch (e: Exception) {
            pending.remove(id)
            return "error: could not reach Termux. Make sure allow-external-apps=true is set in Termux."
        }
        val output = withTimeoutOrNull(60_000) { deferred.await() }
        pending.remove(id)
        return output ?: "error: the command did not finish within 60 seconds"
    }

    fun complete(id: Int, text: String) {
        pending[id]?.complete(text)
    }
}

class TermuxResultReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getIntExtra("exec_id", -1)
        val result = intent.getBundleExtra("result")
        val out = result?.getString("stdout").orEmpty().take(3000)
        val err = result?.getString("stderr").orEmpty().take(1000)
        val code = result?.getInt("exitCode", -1) ?: -1
        TermuxBridge.complete(id, "exit code $code\nstdout:\n$out\nstderr:\n$err")
    }
}
