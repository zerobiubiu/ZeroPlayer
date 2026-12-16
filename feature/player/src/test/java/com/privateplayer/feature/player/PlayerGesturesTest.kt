package com.privateplayer.feature.player

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerGesturesTest {
    @Test
    fun disabledLongPressDoesNotStartAfterHoldingPastTimeout() = runBlocking {
        var starts = 0
        val watcher = LongPressWatcher(
            scope = this,
            enabled = false,
            timeoutMs = 10L,
            onStart = { starts++ },
        )

        watcher.start()
        delay(60L)

        assertFalse(watcher.fired)
        assertEquals(0, starts)
    }

    @Test
    fun enabledLongPressStartsOnceAfterTimeout() = runBlocking {
        var starts = 0
        val watcher = LongPressWatcher(
            scope = this,
            enabled = true,
            timeoutMs = 10L,
            onStart = { starts++ },
        )

        watcher.start()
        delay(60L)

        assertTrue(watcher.fired)
        assertEquals(1, starts)
    }

    @Test
    fun startingDragCancelsPendingLongPress() = runBlocking {
        var starts = 0
        val watcher = LongPressWatcher(
            scope = this,
            enabled = true,
            timeoutMs = 10L,
            onStart = { starts++ },
        )

        watcher.start()
        watcher.startDrag()
        delay(60L)

        assertFalse(watcher.fired)
        assertEquals(0, starts)
    }

    @Test
    fun `连续同侧连点保持双击并拒绝异侧与超时`() {
        val size = IntSize(300, 600)
        val side = Offset(40f, 200f)
        val otherSide = Offset(260f, 200f)

        assertTrue(
            isDoubleTapMatch(
                previousUpAtMs = 1_000L,
                previousPosition = side,
                previousSize = size,
                downAtMs = 1_100L,
                downPosition = side,
                size = size,
                minTimeMs = 40L,
                timeoutMs = 300L,
                maxDistanceSquared = 100f,
            ),
        )
        // 第三击以第二次抬手为锚点继续命中双击，不落入单击。
        assertTrue(
            isDoubleTapMatch(
                previousUpAtMs = 1_320L,
                previousPosition = side,
                previousSize = size,
                downAtMs = 1_500L,
                downPosition = side + Offset(2f, 1f),
                size = size,
                minTimeMs = 0L,
                timeoutMs = 300L,
                maxDistanceSquared = 100f,
            ),
        )
        assertFalse(
            isDoubleTapMatch(
                previousUpAtMs = 1_320L,
                previousPosition = side,
                previousSize = size,
                downAtMs = 1_500L,
                downPosition = otherSide,
                size = size,
                minTimeMs = 0L,
                timeoutMs = 300L,
                maxDistanceSquared = 100f,
            ),
        )
        assertFalse(
            isDoubleTapMatch(
                previousUpAtMs = 1_320L,
                previousPosition = side,
                previousSize = size,
                downAtMs = 1_700L,
                downPosition = side,
                size = size,
                minTimeMs = 0L,
                timeoutMs = 300L,
                maxDistanceSquared = 100f,
            ),
        )
    }

    @Test
    fun `连续同向双击在窗口内累加秒数并在换向或超时后重置`() {
        val accumulator = SeekTapAccumulator()
        assertEquals(10, accumulator.add(stepDirection = 1, stepSeconds = 10, nowMs = 1_000L))
        assertEquals(20, accumulator.add(stepDirection = 1, stepSeconds = 10, nowMs = 2_000L))
        assertEquals(30, accumulator.add(stepDirection = 1, stepSeconds = 10, nowMs = 3_000L))
        assertEquals(10, accumulator.add(stepDirection = 1, stepSeconds = 10, nowMs = 5_001L))
        assertEquals(10, accumulator.add(stepDirection = -1, stepSeconds = 10, nowMs = 5_500L))
        accumulator.reset()
        assertEquals(10, accumulator.add(stepDirection = 1, stepSeconds = 10, nowMs = 5_600L))
    }
}
