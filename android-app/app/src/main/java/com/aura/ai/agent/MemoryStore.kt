package com.aura.ai.agent

import android.content.Context
import java.io.File

/** Long-term memory kept only on this phone: what the user said, one line each. */
class MemoryStore(context: Context) {
    private val file = File(context.filesDir, "memory.txt")
    private val prefs = context.getSharedPreferences("zerkso_ui", Context.MODE_PRIVATE)

    fun enabled(): Boolean = prefs.getBoolean("memory_on", true)
    fun setEnabled(on: Boolean) = prefs.edit().putBoolean("memory_on", on).apply()

    @Synchronized
    private fun load(): MutableList<String> =
        if (file.exists()) file.readLines().filter { it.isNotBlank() }.toMutableList() else mutableListOf()

    @Synchronized
    fun count(): Int = load().size

    @Synchronized
    fun clear() { file.delete() }

    @Synchronized
    fun add(text: String) {
        val line = text.replace('\n', ' ').trim().take(400)
        if (line.length < 8 || skip(line)) return
        val all = load()
        if (all.contains(line)) return
        all.add(line)
        while (all.size > 2000) all.removeAt(0)
        file.writeText(all.joinToString("\n"))
    }

    /** Memories that share words with the question, best first (kept small to save tokens). */
    @Synchronized
    fun relevant(query: String, limit: Int = 6): List<String> {
        val words = tokens(query)
        if (words.isEmpty()) return emptyList()
        return load().withIndex()
            .map { (i, line) -> Triple(i, line, tokens(line).count { it in words }) }
            .filter { it.third > 0 }
            .sortedWith(compareByDescending<Triple<Int, String, Int>> { it.third }.thenByDescending { it.first })
            .take(limit)
            .map { it.second.take(200) }
    }

    private fun tokens(text: String): Set<String> =
        Regex("[\\p{L}\\p{N}]{3,}").findAll(text.lowercase()).map { it.value }.toSet()

    companion object {
        private val OPT_OUT = listOf(
            "متحاولش", "متحاول", "متفتكرش", "ما تفتكرش", "متفكرش", "لا تتذكر", "لا تحفظ",
            "don't remember", "do not remember", "don't save", "forget this", "off the record",
        )

        /** The user can opt a message out of memory by saying so. */
        fun skip(text: String): Boolean = OPT_OUT.any { text.contains(it, ignoreCase = true) }
    }
}
