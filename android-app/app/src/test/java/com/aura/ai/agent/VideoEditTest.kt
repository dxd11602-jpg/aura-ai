package com.aura.ai.agent

import org.junit.Assert.assertTrue
import org.junit.Test

class VideoEditTest {
    @Test
    fun buildsCommandsInsideMediaFolderOnly() {
        val trim = VideoEdit.command("trim", "clip.mp4", "short.mp4", 5.0, 10.0)
        assertTrue(trim.contains("~/zerkso-media/clip.mp4"))
        assertTrue(trim.contains("-ss 5"))
        assertTrue(VideoEdit.command("speed", "a.mp4", "b.mp4", speed = 2.0).contains("atempo=2.0"))
        assertTrue(VideoEdit.command("merge", "a.mp4", "b.mp4", secondInput = "c.mp4").contains("concat"))
        assertTrue(VideoEdit.command("music", "a.mp4", "b.mp4", secondInput = "song.mp3").contains("-shortest"))
        assertTrue(VideoEdit.command("text", "a.mp4", "b.mp4", text = "hello").contains("drawtext"))
    }

    @Test
    fun rejectsEscapesAndBadInput() {
        assertTrue(VideoEdit.command("trim", "../../etc/passwd", "b.mp4", durationSeconds = 5.0)
            .contains("~/zerkso-media/passwd"))
        assertTrue(VideoEdit.command("trim", "a.mp4", "a.mp4", durationSeconds = 5.0).startsWith("error:"))
        assertTrue(VideoEdit.command("trim", "a.mp4", "b.mp4").startsWith("error:"))
        assertTrue(VideoEdit.command("speed", "a.mp4", "b.mp4", speed = 9.0).startsWith("error:"))
        assertTrue(VideoEdit.command("delete", "a.mp4", "b.mp4").startsWith("error:"))
        assertTrue(VideoEdit.command("trim", "a;rm.mp4", "b.mp4", durationSeconds = 5.0).startsWith("error:"))
    }
}
