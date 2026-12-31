package com.aura.ai.agent

import android.content.Context
import android.os.Build
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter

/**
 * Keeps the last crash on the phone (no third-party service, nothing is sent anywhere).
 * Settings > Error report shows it so the user can share it with the developer on purpose.
 */
object CrashLogger {
    private const val FILE = "last_crash.txt"

    fun install(context: Context) {
        val app = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try {
                val trace = StringWriter().also { error.printStackTrace(PrintWriter(it)) }.toString()
                val version = try { app.packageManager.getPackageInfo(app.packageName, 0).versionName } catch (e: Exception) { "?" }
                val text = format(version ?: "?", Build.VERSION.RELEASE, Build.VERSION.SDK_INT,
                    Build.MANUFACTURER, Build.MODEL, thread.name, trace)
                File(app.filesDir, FILE).writeText(text)
                app.getExternalFilesDir(null)?.let { File(it, FILE).writeText(text) }
            } catch (e: Exception) { /* never fail while failing */ }
            previous?.uncaughtException(thread, error)
        }
    }

    /** Crash report text, capped so the file stays small. Pure, unit-tested. */
    fun format(version: String, release: String, sdk: Int, maker: String, model: String,
               thread: String, trace: String): String =
        "Zerkso $version · Android $release (API $sdk) · $maker $model\n" +
            "Thread: $thread · ${java.util.Date()}\n\n" + trace.take(6000)

    fun last(context: Context): String? = File(context.filesDir, FILE).takeIf { it.exists() }?.readText()

    fun clear(context: Context) { File(context.filesDir, FILE).delete() }
}
