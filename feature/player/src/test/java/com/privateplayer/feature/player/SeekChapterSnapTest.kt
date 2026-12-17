package com.privateplayer.feature.player

import com.privateplayer.core.playback.MediaChapter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SeekChapterSnapTest {
    private val chapters = listOf(
        MediaChapter(index = 0, title = "片头", startMs = 0L),
        MediaChapter(index = 1, title = "第一章", startMs = 100_000L),
        MediaChapter(index = 2, title = "第二章", startMs = 500_000L),
        MediaChapter(index = 3, title = "片尾", startMs = 900_000L),
    )

    @Test
    fun `距离章节刻度在阈值内时吸附到精确章节位置`() {
        val result = snapFractionToChapter(
            rawFraction = 0.508f,
            durationMs = 1_000_000L,
            chapters = chapters,
            thresholdFraction = 0.015f,
        )
        assertEquals(0.5f, result.fraction, 0.0001f)
        assertEquals("第二章", result.snappedChapter?.title)
    }

    @Test
    fun `超出阈值时不吸附并保留原始比例`() {
        val result = snapFractionToChapter(
            rawFraction = 0.30f,
            durationMs = 1_000_000L,
            chapters = chapters,
            thresholdFraction = 0.015f,
        )
        assertEquals(0.30f, result.fraction, 0.0001f)
        assertNull(result.snappedChapter)
    }

    @Test
    fun `单章节、空章节与零起点不误吸附`() {
        val single = snapFractionToChapter(0.01f, 1_000_000L, chapters.take(1))
        assertNull(single.snappedChapter)
        assertEquals(0.01f, single.fraction, 0.0001f)

        val zeroPoint = snapFractionToChapter(0.005f, 1_000_000L, chapters)
        assertNull(zeroPoint.snappedChapter)
        assertEquals(0.005f, zeroPoint.fraction, 0.0001f)

        val invalidDuration = snapFractionToChapter(0.5f, 0L, chapters)
        assertNull(invalidDuration.snappedChapter)
        assertEquals(0.5f, invalidDuration.fraction, 0.0001f)
    }

    @Test
    fun `多章节相邻时吸附到距离最近的一个`() {
        val dense = listOf(
            MediaChapter(0, "起点", 0L),
            MediaChapter(1, "近左", 495_000L),
            MediaChapter(2, "近右", 505_000L),
        )
        val result = snapFractionToChapter(0.502f, 1_000_000L, dense, thresholdFraction = 0.015f)
        assertEquals("近右", result.snappedChapter?.title)
        assertEquals(0.505f, result.fraction, 0.0001f)
    }
}
