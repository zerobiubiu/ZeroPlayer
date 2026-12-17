package com.privateplayer.core.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackSourceDefaultsTest {
    @Test
    fun `播放源新增字段均提供向后兼容默认值`() {
        val source = PlaybackSource(
            mediaId = 1L,
            title = "演示视频",
            absolutePath = "/private/media/demo.mp4",
            durationHintMs = 0L,
        )
        assertEquals(0L, source.durationHintMs)
        assertTrue(source.subtitleFiles.isEmpty())
        assertNull(source.preferredSubtitleTrackId)
        assertFalse(source.disableInitialSubtitle)
    }

    @Test
    fun `旧位置参数构造播放源保持兼容`() {
        val source = PlaybackSource(
            -1L,
            "片段",
            "/private/media/clip.mp4",
            16_000L,
            listOf("/private/subtitles/clip.ass"),
        )
        assertEquals(16_000L, source.durationHintMs)
        assertEquals(listOf("/private/subtitles/clip.ass"), source.subtitleFiles)
        assertNull(source.preferredSubtitleTrackId)
        assertFalse(source.disableInitialSubtitle)
    }

    @Test
    fun `初始字幕意图字段可显式指定预选与关闭`() {
        val preferred = PlaybackSource(
            mediaId = 2L,
            title = "预选字幕",
            absolutePath = "/private/media/a.mp4",
            preferredSubtitleTrackId = "3",
        )
        assertEquals("3", preferred.preferredSubtitleTrackId)
        assertFalse(preferred.disableInitialSubtitle)

        val disabled = PlaybackSource(
            mediaId = 3L,
            title = "关闭字幕",
            absolutePath = "/private/media/b.mp4",
            disableInitialSubtitle = true,
        )
        assertNull(disabled.preferredSubtitleTrackId)
        assertTrue(disabled.disableInitialSubtitle)
    }
}
