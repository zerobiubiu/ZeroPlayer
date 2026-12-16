package com.privateplayer.feature.player

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.privateplayer.core.design.theme.Obsidian
import com.privateplayer.core.design.theme.PrismAmber
import com.privateplayer.core.design.theme.PrismIndigo
import com.privateplayer.core.design.theme.Spacing

/**
 * 播放器覆盖层 Token（F-34）：色板与关键尺寸的单一来源。
 *
 * 播放器保持独立深色媒体语境（不跟随应用明暗主题），但色板与间距集中定义、
 * 间距复用应用 [Spacing] 刻度。强调色统一为分光棱镜靛紫，睡眠定时等非默认状态
 * 使用影院琥珀金点缀。
 */
object PlayerTokens {
    /** 主文本：纯白。 */
    val Text: Color = Color.White

    /** 次级文本：72% 白。 */
    val TextSecondary: Color = Color.White.copy(alpha = 0.72f)

    /** 主控强调色（进度条激活轨道等）：分光棱镜靛紫。 */
    val Accent: Color = PrismIndigo

    /** 非默认状态提示点缀：影院琥珀金。 */
    val Warning: Color = PrismAmber

    /** 锁屏提示底色：黑曜石 72%。 */
    val LockScrim: Color = Obsidian.copy(alpha = 0.72f)

    /** 锁屏提示描边：16% 白。 */
    val LockBorder: Color = Color.White.copy(alpha = 0.16f)

    /** 覆盖层背景黑。 */
    val Scrim: Color = Color.Black

    /** 速度胶囊底：14% 白。 */
    val PillContainer: Color = Color.White.copy(alpha = 0.14f)

    /** 只降低材料的不透明度，数字始终用实白；在亮画面上仍保留深色字底。 */
    private val SpeedMaterial = PillContainer.compositeOver(Scrim)
    val SpeedMenuContainer: Color = SpeedMaterial.copy(alpha = 0.72f)
    val SpeedKeyContainer: Color = SpeedMaterial.copy(alpha = 0.84f)
    val SpeedKeyActive: Color = Accent.copy(alpha = 0.28f)
    val SpeedSeam: Color = Text.copy(alpha = 0.16f)

    /** 进度条未激活轨道：28% 白。 */
    val TrackInactive: Color = Color.White.copy(alpha = 0.28f)

    // 关键尺寸（触控目标 ≥48dp，F-36）。
    val TransportSize: Dp = 48.dp
    val TransportLargeSize: Dp = 56.dp
    val TransportIcon: Dp = 28.dp
    val TransportLargeIcon: Dp = 40.dp
    val TransportLoading: Dp = 22.dp
    val MinTouchTarget: Dp = 48.dp
    val SpeedButtonWidth: Dp = 64.dp
    val SpeedPillHeight: Dp = 28.dp
    val SpeedFanRadius: Dp = 224.dp
    val SpeedBubbleLift: Dp = 52.dp

    // 间距复用应用刻度。
    val GapSmall: Dp = Spacing.sm
    val GapMedium: Dp = Spacing.md
    val GapLarge: Dp = Spacing.lg
    val BottomBarHorizontal: Dp = 20.dp
    val BottomBarTop: Dp = 28.dp
}
