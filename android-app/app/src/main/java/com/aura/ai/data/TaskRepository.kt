package com.aura.ai.data

import com.aura.ai.agent.RETRY_MARK
import org.json.JSONArray
import org.json.JSONObject

/**
 * Repository layer between the UI and Room: multi-step data operations
 * live here once, instead of being assembled inline in the activity.
 */
class TaskRepository(private val dao: AuraDao) {

    /** Retry keeps the whole task state; only the step budget restarts. */
    suspend fun queueRetry(task: TaskEntity) {
        val messages = JSONArray(task.messages)
        messages.put(JSONObject().put("role", "user").put("content", RETRY_MARK))
        dao.deleteApprovalsOfTask(task.id)
        dao.updateTask(task.id, messages.toString(), TaskStatus.QUEUED, "")
    }

    /** Records an approval decision; an already-expired one stays expired. */
    suspend fun decide(approval: ApprovalEntity, approve: Boolean) {
        val status = if (approve) "approved" else "rejected"
        if (dao.decide(approval.id, status, System.currentTimeMillis()) == 0) {
            dao.expire(approval.id)
        }
    }

    suspend fun stopAll() {
        dao.cancelTasks()
        dao.cancelApprovals()
    }

    /** Deletes a conversation with its tasks and approvals, in safe order. */
    suspend fun deleteConversation(id: Long) {
        dao.deleteApprovalsOf(id)
        dao.deleteTasksOf(id)
        dao.deleteConversation(id)
    }

    suspend fun togglePin(conversation: ConversationEntity) =
        dao.setPinned(conversation.id, !conversation.pinned)

    suspend fun rename(id: Long, title: String) = dao.renameConversation(id, title)
}
