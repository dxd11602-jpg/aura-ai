package com.aura.ai.agent

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TaskProgressTest {
    private fun missionMessages(planSteps: Int, toolResultsAfterPlan: Int): JSONArray {
        val messages = JSONArray()
        messages.put(JSONObject().put("role", "system").put("content", "You are Zerkso. BIG TASK MODE."))
        messages.put(JSONObject().put("role", "user").put("content", "big brief"))
        val plan = (1..planSteps).joinToString("\n") { "$it. step $it" }
        val args = JSONObject().put("plan", plan).toString()
        messages.put(JSONObject().put("role", "assistant").put("tool_calls", JSONArray().put(
            JSONObject().put("id", "c0").put("function",
                JSONObject().put("name", "propose_plan").put("arguments", args)))))
        messages.put(JSONObject().put("role", "tool").put("content", "approved").put("tool_call_id", "c0"))
        repeat(toolResultsAfterPlan) { i ->
            messages.put(JSONObject().put("role", "assistant").put("tool_calls", JSONArray().put(
                JSONObject().put("id", "c${i + 1}").put("function",
                    JSONObject().put("name", "web_search").put("arguments", "{}")))))
            messages.put(JSONObject().put("role", "tool").put("content", "ok").put("tool_call_id", "c${i + 1}"))
        }
        return messages
    }

    @Test
    fun progressCountsPlanStepsAndFinishedWork() {
        // Plan approval itself is not a finished step.
        assertEquals(TaskProgress(1, 5), TaskProgressParser.parse(missionMessages(5, 0).toString()))
        // One finished step result = working on step 2 of 5.
        assertEquals(TaskProgress(2, 5), TaskProgressParser.parse(missionMessages(5, 1).toString()))
        // Never beyond the total.
        assertEquals(TaskProgress(5, 5), TaskProgressParser.parse(missionMessages(5, 9).toString()))
    }

    @Test
    fun ordinaryTasksHaveNoProgress() {
        val messages = JSONArray()
            .put(JSONObject().put("role", "system").put("content", "You are Zerkso."))
            .put(JSONObject().put("role", "user").put("content", "hi"))
        assertNull(TaskProgressParser.parse(messages.toString()))
        assertNull(TaskProgressParser.parse("not json"))
    }

    @Test
    fun retryRestartsOnlyTheStepBudget() {
        val messages = missionMessages(3, 4)
        assertEquals(5, TaskProgressParser.stepsUsedSinceRetry(messages))
        messages.put(JSONObject().put("role", "user").put("content", RETRY_MARK))
        assertEquals(0, TaskProgressParser.stepsUsedSinceRetry(messages))
        messages.put(JSONObject().put("role", "assistant").put("tool_calls", JSONArray().put(
            JSONObject().put("id", "x").put("function", JSONObject().put("name", "web_search")))))
        assertEquals(1, TaskProgressParser.stepsUsedSinceRetry(messages))
        // Earlier state is untouched, so progress still sees the plan.
        assertEquals(TaskProgress(3, 3), TaskProgressParser.parse(messages.toString()))
    }
}
