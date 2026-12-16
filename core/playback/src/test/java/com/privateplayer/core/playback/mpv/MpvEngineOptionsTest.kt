package com.privateplayer.core.playback.mpv

import com.privateplayer.core.playback.AbLoopState
import com.privateplayer.core.playback.VideoColorAdjustment
import com.privateplayer.core.playback.VideoTransform
import com.privateplayer.domain.model.HardwareDecoderMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MpvEngineOptionsTest {
    @Test
    fun `硬件解码模式映射为 libmpv hwdec 选项`() {
        assertEquals("mediacodec,mediacodec-copy", hwdecOptionValue(HardwareDecoderMode.AUTO))
        assertEquals("mediacodec", hwdecOptionValue(HardwareDecoderMode.MEDIACODEC))
        assertEquals("mediacodec-copy", hwdecOptionValue(HardwareDecoderMode.MEDIACODEC_COPY))
        assertEquals("no", hwdecOptionValue(HardwareDecoderMode.SOFTWARE))
    }

    @Test
    fun `A-B 循环属性值映射空值复位并钳制负数`() {
        assertEquals("no", abLoopPropertyValue(null))
        assertEquals("0.0", abLoopPropertyValue(0L))
        assertEquals("0.0", abLoopPropertyValue(-1500L))
        assertEquals("1.0", abLoopPropertyValue(1000L))
        assertEquals("12.345", abLoopPropertyValue(12_345L))
        assertEquals("5.0", abLoopPropertyValue(5_000L))
    }

    @Test
    fun `画面变换默认值判定覆盖全部字段`() {
        assertTrue(VideoTransform().isDefault)
        assertFalse(VideoTransform(zoom = 0.1f).isDefault)
        assertFalse(VideoTransform(panX = 0.1f).isDefault)
        assertFalse(VideoTransform(panY = -0.1f).isDefault)
        assertFalse(VideoTransform(rotateDegrees = 90).isDefault)
        assertFalse(VideoTransform(mirrorHorizontal = true).isDefault)
    }

    @Test
    fun `画面色彩默认值判定覆盖全部字段`() {
        assertTrue(VideoColorAdjustment().isDefault)
        assertFalse(VideoColorAdjustment(brightness = 1).isDefault)
        assertFalse(VideoColorAdjustment(contrast = -1).isDefault)
        assertFalse(VideoColorAdjustment(saturation = 100).isDefault)
    }

    @Test
    fun `A-B 循环仅两个端点都设置时激活`() {
        assertFalse(AbLoopState().isActive)
        assertFalse(AbLoopState(pointAMs = 1000L).isActive)
        assertFalse(AbLoopState(pointBMs = 2000L).isActive)
        assertTrue(AbLoopState(pointAMs = 0L, pointBMs = 0L).isActive)
        assertTrue(AbLoopState(pointAMs = 1000L, pointBMs = 2000L).isActive)
    }
}
