package com.zerkso.cut

import org.junit.Assert.assertEquals
import org.junit.Test

class CoreTest {
    @Test fun autoWindowCenters() {
        assertEquals(35_000L to 65_000L, autoWindow(100_000, 30))
        assertEquals(0L to 10_000L, autoWindow(10_000, 30))
        assertEquals(0L to 0L, autoWindow(0, 30))
    }
    @Test fun aspectSizes() {
        assertEquals(1080 to 1920, aspectSize(0, 0))
        assertEquals(1920 to 1080, aspectSize(2, 0))
        assertEquals(1280 to 1280, aspectSize(1, 1))
    }
    @Test fun lerpClamps() {
        assertEquals(0.5f, lerp(0f, 1f, 0.5f), 0.001f)
        assertEquals(1f, lerp(0f, 1f, 2f), 0.001f)
    }
}
