package com.privateplayer.feature.player

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.privateplayer.core.design.theme.Obsidian
import com.privateplayer.core.design.theme.PrismAmber
import com.privateplayer.core.design.theme.PrismIndigo
import com.privateplayer.core.design.theme.Radius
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

    /** 悬浮玻璃面板与胶囊底色：黑曜石 88%。 */
    val GlassScrim: Color = Obsidian.copy(alpha = 0.88f)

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

    /** 进度条缓冲轨：45% 白。 */
    val BufferedTrack: Color = Text.copy(alpha = 0.45f)

    /** 顶部渐变遮罩（0.82 → 0.45 → 0），亮画面下片名与按钮仍清晰。 */
    val TopBarGradient: Brush = Brush.verticalGradient(
        0f to Scrim.copy(alpha = 0.82f),
        0.55f to Scrim.copy(alpha = 0.45f),
        1f to Color.Transparent,
    )

    /** 底部渐变遮罩（0 → 0.55 → 0.90），亮画面下时间与进度仍清晰。 */
    val BottomBarGradient: Brush = Brush.verticalGradient(
        0f to Color.Transparent,
        0.45f to Scrim.copy(alpha = 0.55f),
        1f to Scrim.copy(alpha = 0.90f),
    )

    /** 浮层 HUD 遮罩：92% 黑。 */
    val HudScrim: Color = Scrim.copy(alpha = 0.92f)

    /** 轻量反馈胶囊遮罩：62% 黑。 */
    val FeedbackScrim: Color = Scrim.copy(alpha = 0.62f)

    /** 手势引导遮罩：55% 黑。 */
    val GuideScrim: Color = Scrim.copy(alpha = 0.55f)

    /** 片尾重播按钮遮罩：70% 黑。 */
    val ReplayScrim: Color = Scrim.copy(alpha = 0.70f)

    /** 文字阴影：顶部片名与底栏时间在亮画面上的可读性保障。 */
    val TextShadow: Shadow = Shadow(
        color = Scrim.copy(alpha = 0.65f),
        offset = Offset(0f, 1f),
        blurRadius = 4f,
    )

    /** 常用圆角语义：HUD/气泡、胶囊、引导卡片与进度轨。 */
    val HudShape: RoundedCornerShape = RoundedCornerShape(Radius.thumbnail)
    val PillShape: RoundedCornerShape = RoundedCornerShape(Radius.pill)
    val GuideShape: RoundedCornerShape = RoundedCornerShape(Radius.card)
    val TrackShape: RoundedCornerShape = RoundedCornerShape(Radius.pill)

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

    /** 进度条与 HUD 尺寸。 */
    val SeekTrackHeight: Dp = 3.dp
    val SeekTrackHeightActive: Dp = 6.dp
    val SeekThumbSize: Dp = 10.dp
    val SeekThumbSizeActive: Dp = 16.dp
    val MeterBarHeight: Dp = 4.dp
    val MeterHudWidth: Dp = 196.dp
    val HudIcon: Dp = 20.dp

    // 间距复用应用刻度。
    val GapSmall: Dp = Spacing.sm
    val GapMedium: Dp = Spacing.md
    val GapLarge: Dp = Spacing.lg
    val BottomBarHorizontal: Dp = Spacing.lg
    val BottomBarTop: Dp = Spacing.xl
}
