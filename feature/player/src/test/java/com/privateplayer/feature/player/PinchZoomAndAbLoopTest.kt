package com.privateplayer.feature.player

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import com.privateplayer.core.playback.AbLoopState
import com.privateplayer.core.playback.VideoTransform
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PinchZoomAndAbLoopTest {
    @Test
    fun `捏合放大按以 2 为底的对数换算缩放`() {
        val result = applyPinchToTransform(
            current = VideoTransform(),
            zoomFactor = 2f,
            panDelta = Offset.Zero,
            containerSize = IntSize(400, 200),
        )

        assertEquals(1f, result.zoom, 0.0001f)
        assertEquals(0f, result.panX, 0f)
        assertEquals(0f, result.panY, 0f)
    }

    @Test
    fun `缩放夹紧在负半档到正两点五档之间`() {
        val maxZoom = applyPinchToTransform(
            current = VideoTransform(),
            zoomFactor = 16f,
            panDelta = Offset.Zero,
            containerSize = IntSize(400, 200),
        )
        val minZoom = applyPinchToTransform(
            current = VideoTransform(),
            zoomFactor = 0.25f,
            panDelta = Offset.Zero,
            containerSize = IntSize(400, 200),
        )

        assertEquals(2.5f, maxZoom.zoom, 0.0001f)
        assertEquals(-0.5f, minZoom.zoom, 0.0001f)
    }

    @Test
    fun `放大态叠加平移并在边界夹紧`() {
        val moved = applyPinchToTransform(
            current = VideoTransform(zoom = 1f, panX = 0.1f, panY = 0f),
            zoomFactor = 1f,
            panDelta = Offset(100f, -50f),
            containerSize = IntSize(400, 200),
        )
        val clamped = applyPinchToTransform(
            current = VideoTransform(zoom = 1f, panX = 0.3f, panY = -0.3f),
            zoomFactor = 1f,
            panDelta = Offset(1_000f, -1_000f),
            containerSize = IntSize(400, 200),
        )

        assertEquals(0.35f, moved.panX, 0.0001f)
        assertEquals(-0.25f, moved.panY, 0.0001f)
        assertEquals(0.5f, clamped.panX, 0f)
        assertEquals(-0.5f, clamped.panY, 0f)
    }

    @Test
    fun `缩回原始比例或更低时平移自动归零`() {
        val fromZoomed = applyPinchToTransform(
            current = VideoTransform(zoom = 1f, panX = 0.4f, panY = -0.3f),
            zoomFactor = 0.5f,
            panDelta = Offset(100f, 100f),
            containerSize = IntSize(400, 200),
        )
        val atOriginWithPan = applyPinchToTransform(
            current = VideoTransform(zoom = 0f, panX = 0.4f, panY = 0.3f),
            zoomFactor = 1f,
            panDelta = Offset(100f, -100f),
            containerSize = IntSize(400, 200),
        )

        assertEquals(0f, fromZoomed.zoom, 0.0001f)
        assertEquals(0f, fromZoomed.panX, 0f)
        assertEquals(0f, fromZoomed.panY, 0f)
        assertEquals(0f, atOriginWithPan.zoom, 0.0001f)
        assertEquals(0f, atOriginWithPan.panX, 0f)
        assertEquals(0f, atOriginWithPan.panY, 0f)
    }

    @Test
    fun `从非原始比例捏回接近百分百时磁吸归零并清除平移`() {
        val snapped = applyPinchToTransform(
            current = VideoTransform(zoom = 0.10f, panX = 0.3f, panY = -0.2f),
            zoomFactor = 0.96f,
            panDelta = Offset(50f, -50f),
            containerSize = IntSize(400, 200),
        )
        val crossed = applyPinchToTransform(
            current = VideoTransform(zoom = 0.04f, panX = 0.2f, panY = 0.1f),
            zoomFactor = 0.946f,
            panDelta = Offset.Zero,
            containerSize = IntSize(400, 200),
        )

        assertEquals(0f, snapped.zoom, 0f)
        assertEquals(0f, snapped.panX, 0f)
        assertEquals(0f, snapped.panY, 0f)
        assertEquals(0f, crossed.zoom, 0f)
        assertEquals(0f, crossed.panX, 0f)
        assertEquals(0f, crossed.panY, 0f)
    }

    @Test
    fun `从原始比例起手捏合不会被磁吸卡死`() {
        val zoomedIn = applyPinchToTransform(
            current = VideoTransform(),
            zoomFactor = 1.03f,
            panDelta = Offset.Zero,
            containerSize = IntSize(400, 200),
        )
        val zoomedOut = applyPinchToTransform(
            current = VideoTransform(),
            zoomFactor = 0.97f,
            panDelta = Offset.Zero,
            containerSize = IntSize(400, 200),
        )

        assertTrue(zoomedIn.zoom > 0.03f)
        assertTrue(zoomedIn.zoom <= 0.06f)
        assertTrue(zoomedOut.zoom < -0.03f)
        assertTrue(zoomedOut.zoom >= -0.06f)
    }

    @Test
    fun `远离原始比例的捏合不会误触发磁吸`() {
        val result = applyPinchToTransform(
            current = VideoTransform(zoom = 0.04f, panX = 0.1f, panY = 0.1f),
            zoomFactor = 1.007f,
            panDelta = Offset.Zero,
            containerSize = IntSize(400, 200),
        )

        assertEquals(0.0501f, result.zoom, 0.001f)
        assertEquals(0.1f, result.panX, 0.0001f)
        assertEquals(0.1f, result.panY, 0.0001f)
    }

    @Test
    fun `无效缩放倍率不改变现有变换`() {
        val current = VideoTransform(zoom = 1f, panX = 0.2f, panY = -0.1f)

        assertEquals(
            current,
            applyPinchToTransform(current, 0f, Offset(50f, 50f), IntSize(400, 200)),
        )
        assertEquals(
            current,
            applyPinchToTransform(current, Float.NaN, Offset(50f, 50f), IntSize(400, 200)),
        )
        assertEquals(
            current,
            applyPinchToTransform(current, -2f, Offset(50f, 50f), IntSize(400, 200)),
        )
    }

    @Test
    fun `A-B 循环仅在两段都有效时激活`() {
        assertFalse(AbLoopState().isActive)
        assertFalse(AbLoopState(pointAMs = 1_000L).isActive)
        assertFalse(AbLoopState(pointBMs = 2_000L).isActive)
        assertTrue(AbLoopState(pointAMs = 1_000L, pointBMs = 2_000L).isActive)
    }

    @Test
    fun `设置 A 与 B 点遵守前后顺序并清除失效 B 点`() {
        val pointA = updateAbLoopPointA(AbLoopState(), 1_000L)
        assertEquals(1_000L, pointA.pointAMs)
        assertNull(pointA.pointBMs)
        assertFalse(pointA.isActive)

        val activeLoop = requireNotNull(updateAbLoopPointB(pointA, 2_500L))
        assertEquals(1_000L, activeLoop.pointAMs)
        assertEquals(2_500L, activeLoop.pointBMs)
        assertTrue(activeLoop.isActive)

        assertNull(updateAbLoopPointB(AbLoopState(), 2_000L))
        assertNull(updateAbLoopPointB(activeLoop, 1_000L))
        assertNull(updateAbLoopPointB(activeLoop, 500L))

        val keptB = updateAbLoopPointA(activeLoop, 500L)
        assertEquals(500L, keptB.pointAMs)
        assertEquals(2_500L, keptB.pointBMs)
        assertTrue(keptB.isActive)

        val clearedB = updateAbLoopPointA(activeLoop, 2_500L)
        assertEquals(2_500L, clearedB.pointAMs)
        assertNull(clearedB.pointBMs)
        assertFalse(clearedB.isActive)
    }
}
