package com.aura.ai

import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith

/** Emulator smoke test: the app package exists and MainActivity launches. */
@RunWith(AndroidJUnit4::class)
class SmokeTest {
    @Test
    fun packageAndLaunchIntent() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        assertEquals("com.aura.ai", context.packageName)
        val intent = context.packageManager.getLaunchIntentForPackage(context.packageName)
        assertNotNull(intent)
        intent!!.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
    }
}
