package com.aura.ai.data

import android.util.Log

/**
 * Typed result for operations that can fail: callers handle Ok and Err
 * explicitly instead of catching broad exceptions at every call site.
 */
sealed interface Outcome<out T> {
    data class Ok<T>(val value: T) : Outcome<T>
    data class Err(val error: AppError) : Outcome<Nothing>
}

/** Error kinds the UI can explain; details stay in the log, not on screen. */
enum class AppError { NETWORK, AUTH, SERVER, PARSE, UNKNOWN }

fun Throwable.toAppError(): AppError = when (this) {
    is java.io.IOException -> AppError.NETWORK
    is org.json.JSONException -> AppError.PARSE
    is SecurityException -> AppError.AUTH
    else -> AppError.UNKNOWN
}

/** Runs [block], mapping any failure to a typed [Outcome.Err]. */
inline fun <T> outcomeOf(tag: String, block: () -> T): Outcome<T> = try {
    Outcome.Ok(block())
} catch (e: Exception) {
    AppLog.warn(tag, "operation failed: ${e.javaClass.simpleName}")
    Outcome.Err(e.toAppError())
}

/**
 * One log entry point: consistent tag, no message content, no tokens,
 * no personal data — only event names and error classes.
 */
object AppLog {
    private const val TAG = "Zerkso"
    fun info(tag: String, message: String) { runCatching { Log.i(TAG, "[$tag] $message") } }
    fun warn(tag: String, message: String) { runCatching { Log.w(TAG, "[$tag] $message") } }
    fun error(tag: String, message: String) { runCatching { Log.e(TAG, "[$tag] $message") } }
}
