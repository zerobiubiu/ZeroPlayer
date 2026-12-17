package com.privateplayer.feature.player

import com.privateplayer.core.playback.VideoColorAdjustment
import com.privateplayer.domain.model.SubtitleBackground
import com.privateplayer.domain.model.SubtitleFont
import com.privateplayer.domain.model.SubtitleFontStyle
import com.privateplayer.domain.model.SubtitlePreferences
import com.privateplayer.domain.model.SubtitleTextColor
import org.junit.Assert.assertEquals
import org.junit.Test

class NightModePolicyTest {
    @Test
    fun `默认色彩叠加夜间护眼偏移`() {
        assertEquals(
            VideoColorAdjustment(brightness = -12, contrast = -8, saturation = -10),
            applyNightModeColor(VideoColorAdjustment()),
        )
    }

    @Test
    fun `当前色彩叠加偏移并夹紧在负一百到正一百`() {
        assertEquals(
            VideoColorAdjustment(brightness = -100, contrast = 87, saturation = -100),
            applyNightModeColor(VideoColorAdjustment(brightness = -95, contrast = 95, saturation = -100)),
        )
        assertEquals(
            VideoColorAdjustment(brightness = -12, contrast = -8, saturation = 90),
            applyNightModeColor(VideoColorAdjustment(brightness = 0, contrast = 0, saturation = 100)),
        )
    }

    @Test
    fun `纯白字幕在夜间护眼下转为暖黄且保留其余样式`() {
        val base = SubtitlePreferences(
            fontSizeScale = 1.35f,
            background = SubtitleBackground.NAVY,
            textColor = SubtitleTextColor.WHITE,
            delayStepMs = 150,
            font = SubtitleFont.SERIF,
            fontStyle = SubtitleFontStyle.BOLD,
            verticalOffsetPercent = 12,
            overrideAss = true,
            outlineWidth = 4,
            shadowEnabled = false,
        )

        val result = applyNightModeSubtitle(base)

        assertEquals(SubtitleTextColor.YELLOW, result.textColor)
        assertEquals(base.copy(textColor = SubtitleTextColor.YELLOW), result)
        assertEquals(1.35f, result.fontSizeScale, 0.0001f)
        assertEquals(4, result.outlineWidth)
        assertEquals(false, result.shadowEnabled)
        assertEquals(12, result.verticalOffsetPercent)
    }

    @Test
    fun `非纯白字幕在夜间护眼下保持原样`() {
        val yellow = SubtitlePreferences(textColor = SubtitleTextColor.YELLOW, outlineWidth = 3)
        val cyan = SubtitlePreferences(textColor = SubtitleTextColor.CYAN, shadowEnabled = true)

        assertEquals(yellow, applyNightModeSubtitle(yellow))
        assertEquals(cyan, applyNightModeSubtitle(cyan))
    }
}
