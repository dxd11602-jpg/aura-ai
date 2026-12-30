package com.aura.ai.service

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WakeWordMatcherTest {
    @Test
    fun matchesWakePhrasesInBothLanguages() {
        assertTrue(WakeWordMatcher.matches(listOf("hey zerkso")))
        assertTrue(WakeWordMatcher.matches(listOf("Hey Zerkso, open the app")))
        assertTrue(WakeWordMatcher.matches(listOf("يا زيركسو")))
        assertTrue(WakeWordMatcher.matches(listOf("هاي زيركسو عامل ايه")))
    }

    @Test
    fun ignoresOrdinarySpeech() {
        assertFalse(WakeWordMatcher.matches(listOf("what is the weather today")))
        assertFalse(WakeWordMatcher.matches(listOf("عامل ايه النهارده")))
        assertFalse(WakeWordMatcher.matches(emptyList()))
    }
}
