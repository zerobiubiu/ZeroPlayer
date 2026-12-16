package com.privateplayer.data.webupload

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WebAuthProtectionTest {
    @Test
    fun `口令清洗容忍拷贝空格与首尾空白`() {
        assertEquals("123456", normalizeAuthPin("123 456"))
        assertEquals("123456", normalizeAuthPin("12 34 56"))
        assertEquals("123456", normalizeAuthPin(" 123 456 "))
        assertEquals("123456", normalizeAuthPin("123456"))
        assertNull(normalizeAuthPin(null))
    }

    @Test
    fun `连续五次错误进入六十秒锁定且成功清零`() {
        var now = 0L
        val limiter = AuthAttemptLimiter(clock = { now })
        val address = "192.168.1.20"

        repeat(4) {
            assertFalse(limiter.recordFailure(address))
            assertFalse(limiter.isLocked(address))
        }
        assertTrue(limiter.recordFailure(address))
        assertTrue(limiter.isLocked(address))
        assertFalse(limiter.isLocked("192.168.1.21"))

        now += 59_000_000_000L
        assertTrue(limiter.isLocked(address))
        now += 1_000_000_000L
        assertFalse(limiter.isLocked(address))

        repeat(4) { assertFalse(limiter.recordFailure(address)) }
        assertFalse(limiter.isLocked(address))
        limiter.recordSuccess(address)
        repeat(4) { assertFalse(limiter.recordFailure(address)) }
        assertFalse(limiter.isLocked(address))
        assertTrue(limiter.recordFailure(address))
        assertTrue(limiter.isLocked(address))
    }

    @Test
    fun `配置字段包含 pinRequired 布尔值`() {
        val required = webConfigFields("影片", 123L, true)
        assertEquals("影片", required["initialPath"])
        assertEquals(123L, required["freeBytes"])
        assertEquals(true, required["pinRequired"])

        val optional = webConfigFields("", -1L, false)
        assertEquals(false, optional["pinRequired"])
    }
}
