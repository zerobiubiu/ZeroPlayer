package com.privateplayer.feature.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SeekGestureCalculationTest {
    @Test
    fun `慢滑保持逐秒精准并按位置生效`() {
        val forward = calculateSeekGesture(90_000, 300_000, 24f, 0.05f)!!
        val backward = calculateSeekGesture(90_000, 300_000, -24f, 0.05f)!!
        assertFalse(forward.accelerated)
        assertEquals(1, forward.tickSeconds)
        assertEquals(93_000L, forward.targetMs)
        assertEquals(3_000L, forward.deltaMs)
        assertEquals(87_000L, backward.targetMs)
        assertEquals(-3_000L, backward.deltaMs)
        // 小于半个刻度不动，避免抖动。
        assertEquals(0L, calculateSeekGesture(90_000, 300_000, 3f, 0.05f)!!.deltaMs)
    }

    @Test
    fun `滑动越快刻度与跳幅越大`() {
        val slow = calculateSeekGesture(0, 3_600_000, 100f, 0.1f)!!
        val medium = calculateSeekGesture(0, 3_600_000, 100f, 0.3f)!!
        val fast = calculateSeekGesture(0, 3_600_000, 100f, 0.6f)!!
        val faster = calculateSeekGesture(0, 3_600_000, 100f, 0.9f)!!
        val fastest = calculateSeekGesture(0, 3_600_000, 100f, 1.2f)!!
        assertEquals(listOf(1, 2, 5, 10, 20), listOf(
            slow.tickSeconds, medium.tickSeconds, fast.tickSeconds,
            faster.tickSeconds, fastest.tickSeconds,
        ))
        assertEquals(13_000L, slow.deltaMs)
        assertEquals(26_000L, medium.deltaMs)
        assertEquals(50_000L, fast.deltaMs)
        assertEquals(100_000L, faster.deltaMs)
        assertEquals(200_000L, fastest.deltaMs)
        assertTrue(fastest.accelerated)
        // 超过最高档仍按 16 倍计算。
        assertEquals(200_000L, calculateSeekGesture(0, 3_600_000, 100f, 50f)!!.deltaMs)
    }

    @Test
    fun `滑动距离不再有固定上限`() {
        // 旧实现把慢滑限制在 30 秒；现在按位移线性增长。
        assertEquals(125_000L, calculateSeekGesture(0, 3_600_000, 1_000f, 0.05f)!!.deltaMs)
        // 快滑长距离可以跨越大半部影片，只受视频边界限制。
        val jump = calculateSeekGesture(0, 7_200_000, 300f, 1.5f)!!
        assertEquals(600_000L, jump.deltaMs)
    }

    @Test
    fun `目标和实际增量限制在视频边界内`() {
        val start = calculateSeekGesture(1_500, 120_000, -20f, 0.05f)!!
        assertEquals(0L, start.targetMs)
        assertEquals(-1_500L, start.deltaMs)
        val end = calculateSeekGesture(119_500, 120_000, 20f, 0.05f)!!
        assertEquals(120_000L, end.targetMs)
        assertEquals(500L, end.deltaMs)
        assertEquals(
            Long.MAX_VALUE,
            calculateSeekGesture(Long.MAX_VALUE - 50, Long.MAX_VALUE, 20f, 0.05f)!!.targetMs,
        )
        assertEquals(0L, calculateSeekGesture(-10, 120_000, -20f, 0.05f)!!.targetMs)
    }

    @Test
    fun `零位移只返回当前刻度`() {
        val preview = calculateSeekGesture(90_000, 120_000, 0f, 1.0f)!!
        assertEquals(90_000L, preview.targetMs)
        assertEquals(0L, preview.deltaMs)
        assertEquals(20, preview.tickSeconds)
        assertTrue(preview.accelerated)
    }

    @Test
    fun `无时长和无效输入不生成预览`() {
        assertNull(calculateSeekGesture(0, 0, 20f, 0.1f))
        assertNull(calculateSeekGesture(0, -1, 20f, 0.1f))
        assertNull(calculateSeekGesture(0, 100_000, Float.NaN, 0.1f))
        assertNull(calculateSeekGesture(0, 100_000, 20f, Float.POSITIVE_INFINITY))
    }

    @Test
    fun `快划后慢下来立即恢复 1 倍精细微调`() {
        val tracker = IncrementalSeekTracker(originMs = 0L, durationMs = 3_600_000L)

        val fast = tracker.update(dxDp = 60f, dyDp = 0f, elapsedMs = 16L)!!
        assertTrue(fast.accelerated)
        assertEquals(5, fast.tickSeconds)
        assertEquals(90_000L, fast.targetMs)

        // 随后 1000ms 内滑动 8dp：倍率立刻回到 1×，只推进 1 秒。
        val slowFirst = tracker.update(dxDp = 68f, dyDp = 0f, elapsedMs = 1_016L)!!
        assertFalse(slowFirst.accelerated)
        assertEquals(1, slowFirst.tickSeconds)
        assertEquals(91_000L, slowFirst.targetMs)
        assertEquals(91_000L, slowFirst.deltaMs)

        val slowSecond = tracker.update(dxDp = 76f, dyDp = 0f, elapsedMs = 2_016L)!!
        assertFalse(slowSecond.accelerated)
        assertEquals(92_000L, slowSecond.targetMs)
        assertEquals(92_000L, slowSecond.deltaMs)
    }

    @Test
    fun `上滑超过阈值标记取消并在滑回后自动恢复`() {
        val tracker = IncrementalSeekTracker(originMs = 60_000L, durationMs = 300_000L)

        val atThreshold = tracker.update(dxDp = 0f, dyDp = -44f, elapsedMs = 16L)!!
        assertFalse(atThreshold.cancelled)

        val pastThreshold = tracker.update(dxDp = 0f, dyDp = -44.5f, elapsedMs = 32L)!!
        assertTrue(pastThreshold.cancelled)

        val backInside = tracker.update(dxDp = 0f, dyDp = -20f, elapsedMs = 48L)!!
        assertFalse(backInside.cancelled)
    }

    @Test
    fun `增量跟踪器目标和增量限制在边界内并拒绝非法输入`() {
        val low = IncrementalSeekTracker(originMs = 1_000L, durationMs = 120_000L)
            .update(dxDp = -100f, dyDp = 0f, elapsedMs = 16L)!!
        assertEquals(0L, low.targetMs)
        assertEquals(-1_000L, low.deltaMs)

        val high = IncrementalSeekTracker(originMs = 119_000L, durationMs = 120_000L)
            .update(dxDp = 100f, dyDp = 0f, elapsedMs = 16L)!!
        assertEquals(120_000L, high.targetMs)
        assertEquals(1_000L, high.deltaMs)

        assertNull(IncrementalSeekTracker(0L, 0L).update(10f, 0f, 16L))
        assertNull(IncrementalSeekTracker(0L, 100_000L).update(Float.NaN, 0f, 16L))
        assertNull(IncrementalSeekTracker(0L, 100_000L).update(10f, Float.POSITIVE_INFINITY, 16L))
        assertNull(IncrementalSeekTracker(0L, 100_000L).update(10f, 0f, -1L))
    }
}
