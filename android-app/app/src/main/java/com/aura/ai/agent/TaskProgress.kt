package com.aura.ai.agent

import org.json.JSONArray

/** Marker appended to a task's messages when the user retries it, so the
 *  loop keeps every earlier step and only the step budget restarts. */
const val RETRY_MARK = "[retry: continue from where you stopped, do not redo finished steps]"

data class TaskProgress(val current: Int, val total: Int)

/**
 * Progress of a big (mission) task, derived from its saved messages:
 * the approved plan's numbered steps are the total, and tool results
 * after the plan are the steps already done. Null for ordinary tasks.
 */
object TaskProgressParser {
    fun parse(messagesJson: String): TaskProgress? {
        val messages = runCatching { JSONArray(messagesJson) }.getOrNull() ?: return null
        if (messages.length() == 0) return null
        if (!messages.getJSONObject(0).optString("content").contains("BIG TASK MODE")) return null
        var total = 0
        var done = 0
        var planSeen = false
        var approvalResultPending = false
        for (i in 0 until messages.length()) {
            val m = messages.getJSONObject(i)
            val call = m.optJSONArray("tool_calls")?.optJSONObject(0)
            val name = call?.optJSONObject("function")?.optString("name")
            if (name == "propose_plan") {
                val args = runCatching {
                    org.json.JSONObject(call.getJSONObject("function").optString("arguments", "{}"))
                }.getOrNull()
                val plan = args?.optString("plan").orEmpty()
                total = plan.lineSequence().count { Regex("""^\s*\d+\s*[.)\-]""").containsMatchIn(it) }
                planSeen = true
                approvalResultPending = true
                done = 0
            } else if (planSeen && m.optString("role") == "tool") {
                // The plan's own approval result is not a finished step.
                if (approvalResultPending) approvalResultPending = false else done++
            }
        }
        if (!planSeen || total == 0) return null
        return TaskProgress(current = minOf(done + 1, total), total = total)
    }

    /** Tool steps used since the last manual retry (the budget window). */
    fun stepsUsedSinceRetry(messages: JSONArray): Int {
        var used = 0
        for (i in 0 until messages.length()) {
            val m = messages.getJSONObject(i)
            if (m.optString("content").contains(RETRY_MARK)) used = 0
            else if (m.has("tool_calls")) used++
        }
        return used
    }
}
