package com.aura.ai.agent

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CoreLogicTest {
    @Test
    fun updateCheckerComparesVersions() {
        assertTrue(UpdateChecker.isNewer("v0.37.0", "0.36.0"))
        assertTrue(UpdateChecker.isNewer("1.0.0", "0.99.9"))
        assertFalse(UpdateChecker.isNewer("0.36.0", "0.36.0"))
        assertFalse(UpdateChecker.isNewer("0.35.9", "0.36.0"))
    }

    @Test
    fun planClientParsesUsageReply() {
        val json = JSONObject(
            """{"plan":"cloud","name":"سحابة","period":"month","used":123,"budget":3000000,
               "until":1893456000000,"pay":"pay text","me":"a@b.com",
               "tiers":[{"key":"fast","name":"سريع","weight":1,"allowed":true}],
               "voices":[{"id":"Kore","style":"هادي","allowed":true}],
               "catalog":[{"key":"cloud","name":"سحابة","prices":{"1":400,"12":3840},
                           "features":["f1"]}]}""",
        )
        val info = PlanClient.parse(json)
        assertEquals("cloud", info.plan)
        assertEquals(123L, info.used)
        assertEquals(1, info.tiers.size)
        assertTrue(info.tiers[0].allowed)
        assertEquals(3840, info.catalog[0].prices[12])
        assertEquals("Kore", info.voices[0].id)
    }

    @Test
    fun crashReportIsCappedAndLabelled() {
        val text = CrashLogger.format("0.37.0", "15", 35, "Maker", "Model", "main", "x".repeat(9000))
        assertTrue(text.startsWith("Zerkso 0.37.0"))
        assertTrue(text.length < 6300)
    }
}

class OutcomeTest {
    @org.junit.Test fun mapsErrors() {
        val ok = com.aura.ai.data.outcomeOf("t") { 41 + 1 }
        org.junit.Assert.assertEquals(42, (ok as com.aura.ai.data.Outcome.Ok).value)
        val net = com.aura.ai.data.outcomeOf("t") { throw java.io.IOException("x") }
        org.junit.Assert.assertEquals(com.aura.ai.data.AppError.NETWORK,
            (net as com.aura.ai.data.Outcome.Err).error)
        val parse = com.aura.ai.data.outcomeOf("t") { throw org.json.JSONException("x") }
        org.junit.Assert.assertEquals(com.aura.ai.data.AppError.PARSE,
            (parse as com.aura.ai.data.Outcome.Err).error)
    }
}
