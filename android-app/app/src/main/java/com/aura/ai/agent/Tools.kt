package com.aura.ai.agent

import android.content.Context
import com.aura.ai.data.AuraDao
import com.aura.ai.data.NoteEntity
import java.time.ZonedDateTime
import org.json.JSONArray
import org.json.JSONObject

class Tool(
    val name: String,
    val description: String,
    val params: Map<String, String>, // name -> JSON type, all required
    val sensitive: Boolean = false,
    val run: suspend (JSONObject) -> String,
) {
    fun schema(): JSONObject {
        val properties = JSONObject()
        params.forEach { (k, type) -> properties.put(k, JSONObject().put("type", type)) }
        val parameters = JSONObject().put("type", "object").put("properties", properties)
            .put("required", JSONArray(params.keys.toList()))
        return JSONObject().put("type", "function").put(
            "function",
            JSONObject().put("name", name).put("description", description).put("parameters", parameters),
        )
    }
}

/** Only tools listed here can ever run. Add new capabilities here. */
fun toolRegistry(dao: AuraDao, context: Context): Map<String, Tool> = (listOf(
    Tool("get_time", "Current date and time", emptyMap()) { ZonedDateTime.now().toString() },
    Tool("save_note", "Save a note or draft locally", mapOf("text" to "string")) {
        "saved note ${dao.insertNote(NoteEntity(text = it.getString("text")))}"
    },
    Tool("list_notes", "List saved notes with their ids", emptyMap()) {
        dao.notes().joinToString("\n") { n -> "${n.id}: ${n.text}" }.ifEmpty { "no notes" }
    },
    Tool(
        "propose_plan",
        "Big tasks only: show the user a numbered plan and wait for approval before doing anything else",
        mapOf("plan" to "string"),
        sensitive = true,
    ) { "approved: now carry out the plan step by step and keep to every detail of the brief" },
    Tool("delete_note", "Delete a note by id", mapOf("id" to "integer"), sensitive = true) {
        if (dao.deleteNote(it.getLong("id")) == 1) "deleted" else "not found"
    },
) + phoneTools(context) + screenTools() + webTools()).associateBy { it.name }
