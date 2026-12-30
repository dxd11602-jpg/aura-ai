package com.aura.ai.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupTest {
    private val sample = BackupData(
        conversations = listOf(
            ConversationEntity(id = 7, title = "محادثة عربي", createdAt = 123456789L, pinned = true),
            ConversationEntity(id = 9, title = "Second", createdAt = 123456999L, pinned = false),
        ),
        tasks = listOf(
            TaskEntity(id = 3, prompt = "hello \"world\"\nline2", messages = "[{\"role\":\"user\"}]",
                status = TaskStatus.DONE, result = "done ✓", conversationId = 7, info = "meta"),
            TaskEntity(id = 4, prompt = "running one", messages = "[]",
                status = TaskStatus.RUNNING, result = "", conversationId = 9),
        ),
        notes = listOf(NoteEntity(id = 1, text = "note one"), NoteEntity(id = 2, text = "ملحوظة")),
        memory = listOf("user likes tea", "بيحب القهوة"),
    )

    @Test
    fun plainRoundTripRestoresEverything() {
        val json = Backup.encode(sample, exportedAt = 42L)
        assertFalse(Backup.isEncrypted(json))
        val restored = Backup.decode(json)
        assertEquals(sample.conversations, restored.conversations)
        assertEquals(sample.notes, restored.notes)
        assertEquals(sample.memory, restored.memory)
        // The finished task restores exactly; the mid-flight one cannot resume.
        assertEquals(sample.tasks[0], restored.tasks[0])
        assertEquals(TaskStatus.CANCELLED, restored.tasks[1].status)
        assertEquals(sample.tasks[1].copy(status = TaskStatus.CANCELLED), restored.tasks[1])
    }

    @Test
    fun encryptedRoundTripAndWrongPasswordFails() {
        val plain = Backup.encode(sample)
        val sealed = Backup.encrypt(plain, "correct horse battery staple")
        assertTrue(Backup.isEncrypted(sealed))
        assertFalse(sealed.contains("محادثة"))
        assertEquals(plain, Backup.decrypt(sealed, "correct horse battery staple"))
        assertThrows(Exception::class.java) { Backup.decrypt(sealed, "wrong password") }
        val restored = Backup.decode(Backup.decrypt(sealed, "correct horse battery staple"))
        assertEquals(sample.conversations, restored.conversations)
        assertEquals(sample.memory, restored.memory)
    }

    @Test
    fun rejectsForeignOrDamagedFiles() {
        assertThrows(Exception::class.java) { Backup.decode("{\"app\":\"other\",\"format\":1}") }
        assertThrows(Exception::class.java) { Backup.decode("not json") }
        assertFalse(Backup.isEncrypted("not json"))
    }

    @Test
    fun emptyBackupRoundTrips() {
        val empty = BackupData(emptyList(), emptyList(), emptyList(), emptyList())
        assertEquals(empty, Backup.decode(Backup.encode(empty)))
    }
}
