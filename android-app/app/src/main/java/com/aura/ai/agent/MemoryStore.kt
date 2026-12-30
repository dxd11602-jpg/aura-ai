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

    /** Every memory line, for backup export. */
    @Synchronized
    fun all(): List<String> = load()

    /** Restore from a backup: append lines that are not already here, exactly as saved. */
    @Synchronized
    fun restore(lines: List<String>): Int {
        val all = load()
        var added = 0
        for (line in lines) {
            val clean = line.replace('\n', ' ').trim().take(400)
            if (clean.isEmpty() || all.contains(clean)) continue
            all.add(clean); added++
        }
        while (all.size > 2000) all.removeAt(0)
        if (added > 0) file.writeText(all.joinToString("\n"))
        return added
    }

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

    /** Best matches (Arabic-aware, prefix-stemmed) plus the latest lines, so "remember everything" works. */
    @Synchronized
    fun relevant(query: String, limit: Int = 6): List<String> {
        val all = load()
        if (all.isEmpty()) return emptyList()
        val words = tokens(query)
        val matched = all.withIndex()
            .map { (i, line) -> Triple(i, line, tokens(line).count { it in words }) }
            .filter { it.third > 0 }
            .sortedWith(compareByDescending<Triple<Int, String, Int>> { it.third }.thenByDescending { it.first })
            .take(limit).map { it.second }
        val recent = all.takeLast(8)
        return (matched + recent).distinct().map { it.take(200) }
    }

    private fun tokens(text: String): Set<String> =
        Regex("[\\p{L}\\p{N}]{3,}").findAll(text.lowercase()).map { stem(it.value) }.toSet()

    private fun stem(w: String): String {
        var x = w
        for (p in listOf("ال", "وال", "بال", "لل", "و", "ب", "ل", "ف")) {
            if (x.startsWith(p) && x.length - p.length >= 3) { x = x.removePrefix(p); break }
        }
        return x.take(4)
    }

    companion object {
        private val OPT_OUT = listOf(
            "متحاولش", "متحاول", "متفتكرش", "ما تفتكرش", "متفكرش", "لا تتذكر", "لا تحفظ",
            "don't remember", "do not remember", "don't save", "forget this", "off the record",
        )

        /** The user can opt a message out of memory by saying so. */
        fun skip(text: String): Boolean = OPT_OUT.any { text.contains(it, ignoreCase = true) }
    }
}
