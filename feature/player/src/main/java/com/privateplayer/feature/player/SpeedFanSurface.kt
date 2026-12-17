package com.privateplayer.feature.player

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.privateplayer.core.design.theme.Obsidian
import com.privateplayer.core.design.theme.PrismAmber
import com.privateplayer.core.design.theme.PrismIndigo
import com.privateplayer.core.design.theme.Radius
import com.privateplayer.core.design.theme.Spacing
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** 慢速挡位冷月冰蓝强调色，与常规加速冷靛紫、极速琥珀金组成「分光棱镜」语义色带。 */
internal val SpeedSlowAccent: Color = Color(0xFF7DD3FC)

/** 按倍速值返回对应的分光棱镜语义强调色：慢放冰蓝、标准纯白、加速靛紫、极速琥珀金。 */
internal fun speedAccentColor(rate: Float): Color = when {
    rate < 0.99f -> SpeedSlowAccent
    rate <= 1.01f -> PlayerTokens.Text
    rate <= 3.51f -> PrismIndigo
    else -> PrismAmber
}

/**
 * 影院精密扇形拨盘表层（Cinema Prism Radial Dial）：
 * - 左下角圆润倒角轮廓 + 双层柔和暗场投影 + 弧顶微镜面高光，告别尖锐直角量角器感；
 * - 极克制的渐隐分隔与外缘精密表盘微刻度，取代密布网格线；
 * - 中心 1× 呈现为饱满的圆角旋钮，选中与滑选试播沿真实弧形扇格点亮棱镜光晕与外弧指示弧。
 */
@Composable
internal fun FanSurface(
    fan: SpeedFanGeometry,
    hover: Int,
    modifier: Modifier,
    selected: Int = SpeedFanGeometry.Outside,
) {
    val density = LocalDensity.current
    val art = remember(fan, density.density) {
        with(density) {
            FanDrawing(
                fan = fan,
                inset = Spacing.xxs.toPx(),
                corner = Radius.card.toPx(),
                line = 1.dp.toPx(),
                tickLength = 4.dp.toPx(),
                outerArcStroke = 2.5.dp.toPx(),
            )
        }
    }
    val hoverIntensity by animateFloatAsState(
        targetValue = if (hover in art.cells.indices) 1f else 0f,
        animationSpec = tween(120),
        label = "fanHoverGlow",
    )

    Canvas(modifier) {
        // 1. 柔和双层外投影，让扇盘真正“浮”在视频画面之上。
        drawPath(art.shadowOuter, art.shadowOuterColor)
        drawPath(art.shadowInner, art.shadowInnerColor)

        // 2. 扇盘主底色（黑曜石深邃径向渐变 + 内部剪裁光影）。
        drawPath(art.surface, art.surfaceBrush)

        clipPath(art.surface) {
            // 极克制的顶部环境漫反射，营造暗色玻璃深度。
            drawCircle(
                brush = art.ambientTopGlow,
                radius = fan.radius * 0.92f,
                center = Offset(fan.radius * 0.18f, fan.radius * 0.08f),
            )

            // 极低噪的弧形环线与射线分隔，保持空间通透不杂乱。
            drawPath(art.seams, art.subtleSeamColor, style = art.hairline)

            // 外缘精密表盘微刻度（每扇 4 格，共 16 段精密刻度）。
            drawPath(art.dialTicks, art.dialTickColor, style = art.hairline)

            // 3. 原点 1× 中心旋钮底座（饱满大圆角，告别方疙瘩硬插感）。
            drawPath(art.originCell, art.originBrush)
            drawPath(art.originCell, art.originRimColor, style = art.hairline)

            // 4. 当前已生效倍速档位：柔和分光棱镜微填色 + 细腻弧边 + 精致外缘小光点。
            if (selected in art.cells.indices && selected != hover) {
                val accent = speedAccentColor(SpeedPresets[selected])
                drawPath(art.cells[selected], accent.copy(alpha = if (selected == SpeedFanGeometry.Origin) 0.22f else 0.18f))
                drawPath(art.cells[selected], accent.copy(alpha = 0.58f), style = art.hairline)
            }

            // 5. 手指滑选试播档位：通透径向光晕 + 精亮弧格描边 + 外缘指示弧。
            if (hover in art.cells.indices && hoverIntensity > 0.01f) {
                val accent = speedAccentColor(SpeedPresets[hover])
                val cellCenter = fan.labelBounds(hover).center
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            accent.copy(alpha = 0.24f * hoverIntensity),
                            Color.Transparent,
                        ),
                        center = cellCenter,
                        radius = fan.radius * 0.42f,
                    ),
                    radius = fan.radius * 0.42f,
                    center = cellCenter,
                )
                drawPath(art.cells[hover], accent.copy(alpha = 0.30f * hoverIntensity))
                drawPath(art.cells[hover], accent.copy(alpha = 0.92f * hoverIntensity), style = art.edge)
                if (hover != SpeedFanGeometry.Origin) {
                    val sector = SpeedFanGeometry.sector(hover)
                    drawArc(
                        color = accent.copy(alpha = 0.95f * hoverIntensity),
                        startAngle = -90f + sector * SpeedFanGeometry.Sweep + 2.5f,
                        sweepAngle = SpeedFanGeometry.Sweep - 5f,
                        useCenter = false,
                        topLeft = art.indicatorArcBounds.topLeft,
                        size = art.indicatorArcBounds.size,
                        style = art.indicatorStroke,
                    )
                }
            }
        }

        // 6. 扇盘最外圈镜面切边高光（由左上弧顶向右下柔和衰减）。
        drawPath(art.surface, art.rimHighlightBrush, style = art.rimStroke)
    }
}

/** 路径与画刷只在扇面尺寸变化时预建一次，滑选跨档零路径重建开销。 */
private class FanDrawing(
    fan: SpeedFanGeometry,
    inset: Float,
    corner: Float,
    line: Float,
    tickLength: Float,
    outerArcStroke: Float,
) {
    val hairline = Stroke(line)
    val rimStroke = Stroke(line * 1.15f)
    val edge = Stroke(line * 1.6f, cap = StrokeCap.Round)
    val indicatorStroke = Stroke(outerArcStroke, cap = StrokeCap.Round)

    val shadowOuterColor: Color = Color.Black.copy(alpha = 0.22f)
    val shadowInnerColor: Color = Color.Black.copy(alpha = 0.34f)
    val subtleSeamColor: Color = Color.White.copy(alpha = 0.08f)
    val dialTickColor: Color = Color.White.copy(alpha = 0.18f)
    val originRimColor: Color = Color.White.copy(alpha = 0.20f)

    val surfaceBrush: Brush = Brush.radialGradient(
        colorStops = arrayOf(
            0f to Color(0xFF1E1C28).copy(alpha = 0.95f),
            0.58f to Obsidian.copy(alpha = 0.91f),
            1f to Color(0xFF0C0B10).copy(alpha = 0.87f),
        ),
        center = Offset(0f, fan.radius),
        radius = fan.radius.coerceAtLeast(1f),
    )
    val ambientTopGlow: Brush = Brush.radialGradient(
        colors = listOf(Color.White.copy(alpha = 0.07f), Color.Transparent),
        center = Offset(fan.radius * 0.18f, fan.radius * 0.08f),
        radius = (fan.radius * 0.92f).coerceAtLeast(1f),
    )
    val rimHighlightBrush: Brush = Brush.linearGradient(
        colorStops = arrayOf(
            0f to Color.White.copy(alpha = 0.34f),
            0.45f to Color.White.copy(alpha = 0.14f),
            1f to Color.White.copy(alpha = 0.06f),
        ),
        start = Offset(0f, 0f),
        end = Offset(fan.radius, fan.radius),
    )
    val originBrush: Brush = Brush.linearGradient(
        colors = listOf(
            Color.White.copy(alpha = 0.16f),
            Color.White.copy(alpha = 0.07f),
        ),
        start = Offset(fan.origin.left, fan.origin.top),
        end = Offset(fan.origin.right, fan.origin.bottom),
    )

    private val hubRadius = minOf(corner, fan.origin.width * 0.42f)
    private val cornerCut = minOf(corner, fan.origin.width * 0.40f)

    /** 带左下圆润倒角的四分之一扇盘主轮廓。 */
    val surface: Path = buildRoundedQuarterFan(fan.radius, cornerCut, expansion = 0f)
    val shadowOuter: Path = buildRoundedQuarterFan(fan.radius, cornerCut, expansion = line * 6f)
    val shadowInner: Path = buildRoundedQuarterFan(fan.radius, cornerCut, expansion = line * 2.5f)

    val indicatorArcBounds: Rect = fan.arcBounds((fan.radius - outerArcStroke * 0.9f).coerceAtLeast(1f))

    /** 中心 1× 饱满大圆角旋钮区域。 */
    val originCell: Path = run {
        val key = fan.origin.deflate(minOf(inset * 1.4f, fan.origin.width * 0.10f))
        Path().apply {
            addRoundRect(RoundRect(key, CornerRadius(minOf(hubRadius, key.width * 0.42f))))
        }
    }

    /** 极克制的内部分隔线（内端避开中心旋钮留出呼吸感）。 */
    val seams: Path = Path().apply {
        val innerGap = (fan.origin.width * 1.18f).coerceAtMost(fan.radius * 0.45f)
        for (rayIndex in 1 until SpeedFanGeometry.Sectors) {
            val start = fan.pointOnRay(rayIndex, innerGap)
            val end = fan.pointOnRay(rayIndex, fan.radius - tickLength * 1.5f)
            moveTo(start.x, start.y)
            lineTo(end.x, end.y)
        }
        for (ring in 1 until SpeedFanGeometry.Rings) {
            arcTo(fan.arcBounds(fan.innerRadius(ring)), -88.5f, 87f, true)
        }
    }

    /** 外弧精密表盘微刻度（每扇 4 小格）。 */
    val dialTicks: Path = Path().apply {
        val outerR = fan.radius - line * 2.5f
        val subdivisions = SpeedFanGeometry.Sectors * 4
        for (step in 1 until subdivisions) {
            val isMajor = step % 4 == 0
            val len = if (isMajor) tickLength * 1.35f else tickLength * 0.72f
            val angleRad = (step.toDouble() / subdivisions) * (PI / 2.0)
            val dx = sin(angleRad).toFloat()
            val dy = cos(angleRad).toFloat()
            moveTo(dx * (outerR - len), fan.radius - dy * (outerR - len))
            lineTo(dx * outerR, fan.radius - dy * outerR)
        }
    }

    val cells: Array<Path>

    init {
        val hubMask = Path().apply {
            val padded = fan.origin.inflate(inset * 0.5f)
            addRoundRect(RoundRect(padded, CornerRadius(minOf(hubRadius * 1.15f, padded.width * 0.45f))))
        }
        cells = Array(SpeedPresets.size) { index ->
            if (index == SpeedFanGeometry.Origin) {
                originCell
            } else {
                val ring = SpeedFanGeometry.ring(index)
                val sweep = SpeedFanGeometry.Sweep
                val start = -90f + SpeedFanGeometry.sector(index) * sweep
                val cell = Path().apply {
                    arcTo(fan.arcBounds(fan.outerRadius(ring)), start, sweep, true)
                    if (ring == 0) lineTo(0f, fan.radius)
                    else arcTo(fan.arcBounds(fan.innerRadius(ring)), start + sweep, -sweep, false)
                    close()
                }
                val carved = if (ring == 0) Path.combine(PathOperation.Difference, cell, hubMask) else cell
                Path.combine(PathOperation.Intersect, carved, surface)
            }
        }
    }

    private fun buildRoundedQuarterFan(r: Float, cornerRadius: Float, expansion: Float): Path {
        val outer = r + expansion
        val c = cornerRadius.coerceIn(0f, outer * 0.35f)
        return Path().apply {
            moveTo(-expansion, r - c)
            lineTo(-expansion, -expansion)
            arcTo(Rect(-outer, r - outer, outer, r + outer), -90f, 90f, false)
            lineTo(c, r + expansion)
            quadraticTo(-expansion, r + expansion, -expansion, r - c)
            close()
        }
    }
}

private fun SpeedFanGeometry.arcBounds(r: Float) = Rect(-r, radius - r, r, radius + r)
