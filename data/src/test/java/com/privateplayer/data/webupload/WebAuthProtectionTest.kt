package com.privateplayer.data.webupload

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class WebAuthProtectionTest {
    @Test
    fun `配置只包含初始目录和可用空间`() {
        val fields = webConfigFields("影片", 123L)
        assertEquals("影片", fields["initialPath"])
        assertEquals(123L, fields["freeBytes"])
        assertFalse(fields.containsKey("pinRequired"))
    }
}
