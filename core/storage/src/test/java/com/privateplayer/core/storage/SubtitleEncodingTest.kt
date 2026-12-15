package com.privateplayer.core.storage

import java.nio.charset.Charset
import java.nio.charset.StandardCharsets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class SubtitleEncodingTest {

    @Test
    fun `valid utf8 without bom stays untouched`() {
        val sample = "1\n00:00:01,000 --> 00:00:03,000\n你好世界\n".toByteArray(StandardCharsets.UTF_8)
        assertNull(SubtitleEncoding.normalizeToUtf8IfNeeded(sample, "srt"))
    }

    @Test
    fun `gb18030 subtitle converts cleanly to utf8`() {
        val text = "1\n00:00:01,000 --> 00:00:03,000\n中文字幕测试\n"
        val gbkBytes = text.toByteArray(Charset.forName("GB18030"))
        val converted = SubtitleEncoding.normalizeToUtf8IfNeeded(gbkBytes, "srt")
        assertNotNull(converted)
        assertEquals(text, String(converted!!, StandardCharsets.UTF_8))
    }

    @Test
    fun `utf16le bom subtitle converts cleanly to utf8`() {
        val text = "[Script Info]\nTitle: 测试\n"
        val payload = byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + text.toByteArray(StandardCharsets.UTF_16LE)
        val converted = SubtitleEncoding.normalizeToUtf8IfNeeded(payload, "ass")
        assertNotNull(converted)
        assertEquals(text, String(converted!!, StandardCharsets.UTF_8))
    }

    @Test
    fun `binary vobsub sub file is not mangled`() {
        val binary = ByteArray(128) { index -> if (index % 2 == 0) 0 else 0xA5.toByte() }
        assertNull(SubtitleEncoding.normalizeToUtf8IfNeeded(binary, "sub"))
    }
}
