package com.privateplayer.feature.player

import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Forward30
import androidx.compose.material.icons.filled.Forward5
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.Replay30
import androidx.compose.material.icons.filled.Replay5
import androidx.compose.material.icons.outlined.Brightness6
import androidx.compose.material.icons.outlined.ClosedCaption
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.PictureInPictureAlt
import androidx.compose.material.icons.outlined.ScreenRotation
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.automirrored.outlined.QueueMusic
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.privateplayer.core.common.format.formatDuration
import com.privateplayer.core.design.theme.Spacing
import com.privateplayer.core.design.theme.tabular
import com.privateplayer.feature.player.R
import com.privateplayer.core.playback.AbLoopState
import com.privateplayer.core.playback.MediaChapter
import com.privateplayer.core.playback.PlaybackSnapshot
import com.privateplayer.core.playback.PlaybackStatus
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlinx.coroutines.flow.StateFlow

/** 播放器覆盖层色板与尺寸统一来自 [PlayerTokens]（F-34），保持深色媒体语境。 */
private val PlayerText = PlayerTokens.Text
private val PlayerTextSecondary = PlayerTokens.TextSecondary
private val PlayerAccent = PlayerTokens.Accent

/**
 * 计算按当前播放倍速换算后的实际剩余观看时间（毫秒）。
 * 例如剩余 10 分钟、2× 倍速时返回 5 分钟；已播完或未知时长返回 0。
 */
fun calculateRemainingDurationMs(
    durationMs: Long,
    positionMs: Long,
    speed: Float,
    ended: Boolean = false,
): Long {
    if (ended || durationMs <= 0L) return 0L
    val rawRemaining = (durationMs - positionMs.coerceAtLeast(0L)).coerceAtLeast(0L)
    if (rawRemaining == 0L) return 0L
    val effectiveSpeed = speed.takeIf { it.isFinite() && it > 0f } ?: 1f
    return (rawRemaining / effectiveSpeed.toDouble()).roundToLong()
}

@Composable
fun PlayerVideoLayer(
    onSurfaceCreated: (android.view.Surface) -> Unit,
    onSurfaceChanged: (android.view.Surface, Int, Int) -> Unit,
    onSurfaceDestroyed: (android.view.Surface) -> Unit,
    modifier: Modifier = Modifier,
) {
    val surfaceDescription = stringResource(R.string.player_video_surface)
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(PlayerTokens.Scrim),
        contentAlignment = Alignment.Center,
    ) {
        AndroidView(
            factory = { context ->
                SurfaceView(context).apply {
                    holder.addCallback(object : SurfaceHolder.Callback {
                        override fun surfaceCreated(holder: SurfaceHolder) {
                            onSurfaceCreated(holder.surface)
                        }

                        override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
                            onSurfaceChanged(holder.surface, width, height)
                        }

                        override fun surfaceDestroyed(holder: SurfaceHolder) {
                            onSurfaceDestroyed(holder.surface)
                        }
                    })
                }
            },
            onRelease = { onSurfaceDestroyed(it.holder.surface) },
            modifier = Modifier.fillMaxSize().semantics { contentDescription = surfaceDescription },
        )
    }
}

/**
 * 顶部控制条：返回、片名、旋转屏幕、字幕与更多。画面比例从更多菜单进入。
 * 安全区只作用于按钮本身，视频画面仍可铺满异形屏的缺口区域。
 */
@Composable
fun PlayerTopBar(
    title: String,
    onBack: () -> Unit,
    onRotate: () -> Unit,
    onOpenSubtitle: () -> Unit,
    onOpenMore: () -> Unit,
    modifier: Modifier = Modifier,
    onEnterPip: (() -> Unit)? = null,
    hasNonDefaultState: Boolean = false,
    hasSubtitleState: Boolean = false,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .background(PlayerTokens.TopBarGradient)
            .windowInsetsPadding(
                WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
            )
            .padding(horizontal = Spacing.xs, vertical = Spacing.xxs),
    ) {
        IconButton(onClick = onBack) {
            Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = stringResource(R.string.player_back), tint = PlayerText)
        }
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall.copy(shadow = PlayerTokens.TextShadow),
            color = PlayerText,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = Spacing.xs),
        )
        IconButton(onClick = onRotate) {
            Icon(Icons.Outlined.ScreenRotation, contentDescription = stringResource(R.string.player_rotate), tint = PlayerText)
        }
        if (onEnterPip != null) {
            IconButton(onClick = onEnterPip) {
                Icon(
                    Icons.Outlined.PictureInPictureAlt,
                    contentDescription = stringResource(R.string.player_pip),
                    tint = PlayerText,
                )
            }
        }
        val nonDefaultLabel = stringResource(R.string.player_non_default_state)
        Box {
            IconButton(
                onClick = onOpenSubtitle,
                modifier = Modifier.semantics {
                    if (hasSubtitleState) stateDescription = nonDefaultLabel
                },
            ) {
                Icon(Icons.Outlined.ClosedCaption, contentDescription = stringResource(R.string.player_subtitle), tint = PlayerText)
            }
            if (hasSubtitleState) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = Spacing.sm, end = Spacing.sm)
                        .size(Spacing.sm)
                        .background(PlayerTokens.Warning, CircleShape),
                )
            }
        }
        Box {
            IconButton(
                onClick = onOpenMore,
                modifier = Modifier.semantics {
                    if (hasNonDefaultState) stateDescription = nonDefaultLabel
                },
            ) {
                Icon(Icons.Outlined.MoreVert, contentDescription = stringResource(R.string.player_more), tint = PlayerText)
            }
            if (hasNonDefaultState) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = Spacing.sm, end = Spacing.sm)
                        .size(Spacing.sm)
                        .background(PlayerTokens.Warning, CircleShape),
                )
            }
        }
    }
}

/**
 * 底部控制条：时间行、进度条与常用操作。
 * 与顶部一样只让控件避开安全区，底部渐变可以延伸到手势条后面。
 */
@Composable
fun PlayerBottomControls(
    snapshot: PlaybackSnapshot,
    seekStepSeconds: Int,
    onSeekPreview: (Float) -> Unit,
    onSeekCommit: (Float) -> Unit,
    onSeekBack: () -> Unit,
    onSeekForward: () -> Unit,
    onPlayPause: () -> Unit,
    speedControl: @Composable (Modifier) -> Unit,
    onOpenQueue: () -> Unit,
    modifier: Modifier = Modifier,
    onScrubbingChanged: (Boolean) -> Unit = {},
    onLock: () -> Unit = {},
    chapters: List<MediaChapter> = emptyList(),
    abLoop: AbLoopState = AbLoopState(),
) {
    PlayerBottomControlsLayout(
        status = snapshot.status,
        seekStepSeconds = seekStepSeconds,
        progressSection = {
            PlayerProgressSection(
                progress = PlayerProgressState(
                    status = snapshot.status,
                    positionMs = snapshot.positionMs,
                    durationMs = snapshot.durationMs,
                    bufferedMs = snapshot.bufferedMs,
                    speed = snapshot.speed,
                ),
                onSeekPreview = onSeekPreview,
                onSeekCommit = onSeekCommit,
                onScrubbingChanged = onScrubbingChanged,
                chapters = chapters,
                abLoop = abLoop,
            )
        },
        onSeekBack = onSeekBack,
        onSeekForward = onSeekForward,
        onPlayPause = onPlayPause,
        speedControl = speedControl,
        onOpenQueue = onOpenQueue,
        onLock = onLock,
        modifier = modifier,
    )
}

/** 高性能底栏宿主：仅进度子组件订阅高频进度流，下方操作栏不随播放进度重组。 */
@Composable
internal fun PlayerBottomControlsHost(
    progressFlow: StateFlow<PlayerProgressState>,
    status: PlaybackStatus,
    seekStepSeconds: Int,
    onSeekPreview: (Float) -> Unit,
    onSeekCommit: (Float) -> Unit,
    onScrubbingChanged: (Boolean) -> Unit,
    onSeekBack: () -> Unit,
    onSeekForward: () -> Unit,
    onPlayPause: () -> Unit,
    speedControl: @Composable (Modifier) -> Unit,
    onOpenQueue: () -> Unit,
    modifier: Modifier = Modifier,
    onLock: () -> Unit = {},
    chapters: List<MediaChapter> = emptyList(),
    abLoop: AbLoopState = AbLoopState(),
) {
    PlayerBottomControlsLayout(
        status = status,
        seekStepSeconds = seekStepSeconds,
        progressSection = {
            val progress by progressFlow.collectAsStateWithLifecycle()
            PlayerProgressSection(
                progress = progress,
                onSeekPreview = onSeekPreview,
                onSeekCommit = onSeekCommit,
                onScrubbingChanged = onScrubbingChanged,
                chapters = chapters,
                abLoop = abLoop,
            )
        },
        onSeekBack = onSeekBack,
        onSeekForward = onSeekForward,
        onPlayPause = onPlayPause,
        speedControl = speedControl,
        onOpenQueue = onOpenQueue,
        onLock = onLock,
        modifier = modifier,
    )
}

@Composable
private fun PlayerBottomControlsLayout(
    status: PlaybackStatus,
    seekStepSeconds: Int,
    progressSection: @Composable () -> Unit,
    onSeekBack: () -> Unit,
    onSeekForward: () -> Unit,
    onPlayPause: () -> Unit,
    speedControl: @Composable (Modifier) -> Unit,
    onOpenQueue: () -> Unit,
    modifier: Modifier = Modifier,
    onLock: () -> Unit = {},
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(PlayerTokens.BottomBarGradient)
            .windowInsetsPadding(
                WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal),
            )
            .padding(
                start = PlayerTokens.BottomBarHorizontal,
                end = PlayerTokens.BottomBarHorizontal,
                top = PlayerTokens.BottomBarTop,
                bottom = PlayerTokens.GapLarge,
            ),
    ) {
        progressSection()
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val transportsWidth = PlayerTokens.TransportSize * 2 + PlayerTokens.TransportLargeSize
            val labelSize = MaterialTheme.typography.labelLarge.fontSize
            val buttonWidth = maxOf(
                PlayerTokens.SpeedButtonWidth,
                with(LocalDensity.current) { labelSize.toDp() } * 3.5f + Spacing.lg,
            )
            val rightActionsWidth = PlayerTokens.MinTouchTarget * 2 + Spacing.sm
            val transport: @Composable (Dp) -> Unit = { gap ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(gap)) {
                    PlayerTransportButton(
                        icon = seekStepIcon(seekStepSeconds, forward = false),
                        contentDescription = stringResource(R.string.player_rewind_seconds, seekStepSeconds),
                        onClick = onSeekBack,
                    )
                    PlayerTransportButton(
                        icon = if (status == PlaybackStatus.PLAYING) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                        contentDescription = stringResource(if (status == PlaybackStatus.PLAYING) R.string.player_pause else R.string.player_play),
                        onClick = onPlayPause,
                        large = true,
                        loading = status == PlaybackStatus.LOADING,
                    )
                    PlayerTransportButton(
                        icon = seekStepIcon(seekStepSeconds, forward = true),
                        contentDescription = stringResource(R.string.player_forward_seconds, seekStepSeconds),
                        onClick = onSeekForward,
                    )
                }
            }
            val rightActions: @Composable () -> Unit = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onLock) {
                        Icon(Icons.Outlined.Lock, contentDescription = stringResource(R.string.player_lock_screen), tint = PlayerText)
                    }
                    IconButton(onClick = onOpenQueue) {
                        Icon(Icons.AutoMirrored.Outlined.QueueMusic, contentDescription = stringResource(R.string.player_queue), tint = PlayerText)
                    }
                }
            }
            val sideMax = maxOf(buttonWidth, rightActionsWidth)
            if (maxWidth >= transportsWidth + sideMax * 2 + Spacing.md) {
                val gap = ((maxWidth - transportsWidth - sideMax * 2) / 2).coerceIn(0.dp, Spacing.xl)
                Box(Modifier.fillMaxWidth()) {
                    speedControl(Modifier.align(Alignment.CenterStart).width(buttonWidth))
                    Box(Modifier.align(Alignment.Center)) { transport(gap) }
                    Box(Modifier.align(Alignment.CenterEnd)) { rightActions() }
                }
            } else {
                // 分屏等极窄窗口：宁可分行，也不缩小触点或挤掉锁定与队列。
                val edge = minOf(buttonWidth, (maxWidth - rightActionsWidth).coerceAtLeast(0.dp))
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        speedControl(Modifier.width(edge))
                        rightActions()
                    }
                    transport(0.dp)
                }
            }
        }
    }
}

private fun seekStepIcon(seekStepSeconds: Int, forward: Boolean): ImageVector = when (seekStepSeconds) {
    5 -> if (forward) Icons.Filled.Forward5 else Icons.Filled.Replay5
    10 -> if (forward) Icons.Filled.Forward10 else Icons.Filled.Replay10
    30 -> if (forward) Icons.Filled.Forward30 else Icons.Filled.Replay30
    else -> if (forward) Icons.Filled.FastForward else Icons.Filled.FastRewind
}

private data class SeekScrub(
    val startFraction: Float,
    val fraction: Float,
    val cancelled: Boolean,
    val basePositionMs: Long,
)

@Composable
private fun PlayerProgressSection(
    progress: PlayerProgressState,
    onSeekPreview: (Float) -> Unit,
    onSeekCommit: (Float) -> Unit,
    onScrubbingChanged: (Boolean) -> Unit,
    chapters: List<MediaChapter> = emptyList(),
    abLoop: AbLoopState = AbLoopState(),
) {
    var scrub by remember { mutableStateOf<SeekScrub?>(null) }
    val duration = progress.durationMs.coerceAtLeast(0L)
    val baseFraction = if (duration > 0L) (progress.positionMs.toFloat() / duration).coerceIn(0f, 1f) else 0f
    val bufferedFraction = if (duration > 0L) (progress.bufferedMs.toFloat() / duration).coerceIn(0f, 1f) else 0f
    val shownFraction = scrub?.fraction ?: baseFraction
    val shownPosition = if (scrub != null) (shownFraction * duration).toLong() else progress.positionMs.coerceAtLeast(0L)
    val remaining = calculateRemainingDurationMs(
        durationMs = duration,
        positionMs = shownPosition,
        speed = progress.speed,
        ended = progress.status == PlaybackStatus.ENDED,
    )
    val progressDescription = stringResource(R.string.player_progress)
    val fontScale = LocalDensity.current.fontScale
    val timeText = stringResource(
        R.string.player_time_format,
        if (shownPosition == 0L) "00:00" else formatDuration(shownPosition),
        formatDuration(duration),
    )
    val remainingText = stringResource(
        R.string.player_remaining_format,
        when {
            duration == 0L -> formatDuration(duration)
            remaining == 0L -> "00:00"
            else -> formatDuration(remaining)
        },
    )

    if (fontScale >= 1.5f) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = timeText,
                style = MaterialTheme.typography.labelLarge.tabular().copy(shadow = PlayerTokens.TextShadow),
                color = PlayerText,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = remainingText,
                style = MaterialTheme.typography.labelLarge.tabular().copy(shadow = PlayerTokens.TextShadow),
                color = PlayerTextSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    } else {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = timeText,
                style = MaterialTheme.typography.labelLarge.tabular().copy(shadow = PlayerTokens.TextShadow),
                color = PlayerText,
            )
            Spacer(Modifier.weight(1f))
            Text(
                text = remainingText,
                style = MaterialTheme.typography.labelLarge.tabular().copy(shadow = PlayerTokens.TextShadow),
                color = PlayerTextSecondary,
            )
        }
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val thumbDiameter = if (scrub != null) PlayerTokens.SeekThumbSizeActive else PlayerTokens.SeekThumbSize
        val bubbleWidth = 148.dp
        val thumbX = (maxWidth - thumbDiameter) * shownFraction + thumbDiameter / 2
        val bubbleX = (thumbX - bubbleWidth / 2).coerceIn(
            0.dp,
            (maxWidth - bubbleWidth).coerceAtLeast(0.dp),
        )
        scrub?.let { active ->
            val targetMs = (active.fraction * duration).toLong()
            SeekScrubBubble(
                targetMs = targetMs,
                deltaMs = targetMs - active.basePositionMs,
                cancelled = active.cancelled,
                chapters = chapters,
                modifier = Modifier
                    .offset(x = bubbleX, y = (-76).dp)
                    .width(bubbleWidth),
            )
        }
        PlayerSeekSlider(
            fraction = shownFraction,
            bufferedFraction = bufferedFraction,
            enabled = duration > 0L,
            description = progressDescription,
            timeStateDescription = timeText,
            scrubbing = scrub != null,
            modifier = Modifier.fillMaxWidth().height(PlayerTokens.MinTouchTarget),
            durationMs = duration,
            chapters = chapters,
            abLoop = abLoop,
            onScrubStart = { fraction ->
                val currentBase = progress.positionMs.coerceAtLeast(0L)
                scrub = SeekScrub(
                    startFraction = fraction,
                    fraction = fraction,
                    cancelled = false,
                    basePositionMs = currentBase,
                )
                onScrubbingChanged(true)
                onSeekPreview(fraction)
            },
            onScrubMove = { fraction, dyDp ->
                val current = scrub ?: return@PlayerSeekSlider
                val cancelledNow = dyDp < -CANCEL_VERTICAL_DP
                val nextFraction = if (cancelledNow) current.startFraction else fraction
                scrub = current.copy(fraction = nextFraction, cancelled = cancelledNow)
                onSeekPreview(nextFraction)
            },
            onScrubEnd = {
                val current = scrub
                scrub = null
                onScrubbingChanged(false)
                if (current != null && !current.cancelled) onSeekCommit(current.fraction)
            },
            onScrubCancel = {
                scrub = null
                onScrubbingChanged(false)
            },
        )
    }
}

@Composable
private fun SeekScrubBubble(
    targetMs: Long,
    deltaMs: Long,
    cancelled: Boolean,
    chapters: List<MediaChapter> = emptyList(),
    modifier: Modifier = Modifier,
) {
    val targetText = if (targetMs <= 0L) "00:00" else formatDuration(targetMs)
    val sign = if (deltaMs >= 0L) "+" else "−"
    val magnitude = abs(deltaMs)
    val deltaText = stringResource(R.string.player_seek_delta_format, sign, "${magnitude / 1_000L}")
    val cancelText = stringResource(R.string.player_seek_cancel_hint)
    val chapterTitle = chapters.lastOrNull { it.startMs <= targetMs }?.title?.takeIf { it.isNotBlank() }
    Column(
        modifier = modifier
            .background(PlayerTokens.HudScrim, PlayerTokens.HudShape)
            .padding(horizontal = Spacing.sm, vertical = Spacing.xs),
    ) {
        Text(
            text = targetText,
            style = MaterialTheme.typography.titleSmall.tabular(),
            color = PlayerText,
            maxLines = 1,
        )
        if (chapterTitle != null) {
            Text(
                text = chapterTitle,
                style = MaterialTheme.typography.labelSmall,
                color = PlayerTextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            text = if (cancelled) "$deltaText · $cancelText" else deltaText,
            style = MaterialTheme.typography.labelSmall.tabular(),
            color = if (cancelled) PlayerTokens.Warning else PlayerTextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun PlayerSeekSlider(
    fraction: Float,
    bufferedFraction: Float,
    enabled: Boolean,
    description: String,
    timeStateDescription: String,
    scrubbing: Boolean,
    onScrubStart: (Float) -> Unit,
    onScrubMove: (Float, Float) -> Unit,
    onScrubEnd: () -> Unit,
    onScrubCancel: () -> Unit,
    modifier: Modifier = Modifier,
    durationMs: Long = 0L,
    chapters: List<MediaChapter> = emptyList(),
    abLoop: AbLoopState = AbLoopState(),
) {
    val density = LocalDensity.current
    val currentStart by rememberUpdatedState(onScrubStart)
    val currentMove by rememberUpdatedState(onScrubMove)
    val currentEnd by rememberUpdatedState(onScrubEnd)
    val currentCancel by rememberUpdatedState(onScrubCancel)
    val trackHeight by animateDpAsState(
        targetValue = if (scrubbing) PlayerTokens.SeekTrackHeightActive else PlayerTokens.SeekTrackHeight,
        label = "seekTrackHeight",
    )
    val thumbDiameter by animateDpAsState(
        targetValue = if (scrubbing) PlayerTokens.SeekThumbSizeActive else PlayerTokens.SeekThumbSize,
        label = "seekThumbDiameter",
    )
    BoxWithConstraints(
        modifier = modifier
            .semantics {
                contentDescription = description
                stateDescription = timeStateDescription
                progressBarRangeInfo = ProgressBarRangeInfo(fraction.coerceIn(0f, 1f), 0f..1f)
                if (enabled) {
                    setProgress { value ->
                        val target = value.coerceIn(0f, 1f)
                        currentStart(target)
                        currentEnd()
                        true
                    }
                }
            }
            .pointerInput(enabled, density) {
                if (!enabled) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    val width = size.width.coerceAtLeast(1)
                    fun fractionAt(x: Float) = (x / width).coerceIn(0f, 1f)
                    var completed = false
                    try {
                        currentStart(fractionAt(down.position.x))
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            change.consume()
                            val dyDp = with(density) { (change.position.y - down.position.y).toDp().value }
                            currentMove(fractionAt(change.position.x), dyDp)
                            if (!change.pressed) {
                                completed = true
                                currentEnd()
                                break
                            }
                        }
                    } finally {
                        if (!completed) currentCancel()
                    }
                }
            },
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .fillMaxWidth()
                .height(trackHeight)
                .background(PlayerTokens.TrackInactive, PlayerTokens.TrackShape),
        )
        Box(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .fillMaxWidth(bufferedFraction.coerceIn(0f, 1f))
                .height(trackHeight)
                .background(PlayerTokens.BufferedTrack, PlayerTokens.TrackShape),
        )
        Box(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .fillMaxWidth(fraction.coerceIn(0f, 1f))
                .height(trackHeight)
                .background(PlayerAccent, PlayerTokens.TrackShape),
        )
        val chapterFractions = if (durationMs > 0L && chapters.size > 1) {
            chapters.mapNotNull { chapter ->
                if (chapter.startMs <= 0L || chapter.startMs >= durationMs) {
                    null
                } else {
                    (chapter.startMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
                }
            }
        } else {
            emptyList()
        }
        val pointAFraction = abLoop.pointAMs
            ?.takeIf { durationMs > 0L }
            ?.let { (it.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) }
        val pointBFraction = abLoop.pointBMs
            ?.takeIf { durationMs > 0L }
            ?.let { (it.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) }
        if (pointAFraction != null && pointBFraction != null && pointBFraction > pointAFraction) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .offset(x = maxWidth * pointAFraction)
                    .width(maxWidth * (pointBFraction - pointAFraction))
                    .height(trackHeight)
                    .background(PlayerTokens.Warning.copy(alpha = 0.38f), PlayerTokens.TrackShape),
            )
        }
        chapterFractions.forEach { markFraction ->
            val tickWidth = 2.dp
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .offset(
                        x = (maxWidth * markFraction - tickWidth / 2)
                            .coerceIn(0.dp, (maxWidth - tickWidth).coerceAtLeast(0.dp)),
                    )
                    .width(tickWidth)
                    .height(10.dp)
                    .background(PlayerText.copy(alpha = 0.7f), PlayerTokens.TrackShape),
            )
        }
        listOfNotNull(pointAFraction, pointBFraction).forEach { markFraction ->
            val markerSize = 6.dp
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .offset(
                        x = (maxWidth * markFraction - markerSize / 2)
                            .coerceIn(0.dp, (maxWidth - markerSize).coerceAtLeast(0.dp)),
                    )
                    .size(markerSize)
                    .background(PlayerTokens.Warning, CircleShape),
            )
        }
        Box(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .offset(x = (maxWidth - thumbDiameter) * fraction.coerceIn(0f, 1f))
                .size(thumbDiameter)
                .background(PlayerText, CircleShape),
        )
    }
}

private const val CANCEL_VERTICAL_DP = 44f

@Composable
private fun PlayerTransportButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    large: Boolean = false,
    loading: Boolean = false,
) {
    Surface(
        color = Color.Transparent,
        shape = CircleShape,
        onClick = onClick,
        modifier = Modifier.size(if (large) PlayerTokens.TransportLargeSize else PlayerTokens.TransportSize),
    ) {
        Box(contentAlignment = Alignment.Center) {
            if (loading) {
                CircularProgressIndicator(
                    color = PlayerText,
                    strokeWidth = 2.dp,
                    modifier = Modifier
                        .size(PlayerTokens.TransportLoading)
                        .semantics { this.contentDescription = contentDescription },
                )
            } else {
                Icon(
                    imageVector = icon,
                    contentDescription = contentDescription,
                    tint = PlayerText,
                    modifier = Modifier.size(if (large) PlayerTokens.TransportLargeIcon else PlayerTokens.TransportIcon),
                )
            }
        }
    }
}

/** 按手势层实际尺寸定位唯一 HUD，与上下控制条的测量和显隐无关。 */
@Composable
internal fun PlayerFeedbackLayer(
    avoidFan: SpeedFanGeometry? = null,
    content: @Composable () -> Unit,
) {
    val safe = WindowInsets.safeDrawing
    Layout(content = content, modifier = Modifier.fillMaxSize()) { nodes, bounds ->
        val width = bounds.maxWidth
        val height = bounds.maxHeight
        val left = safe.getLeft(this, layoutDirection)
        val right = safe.getRight(this, layoutDirection)
        val safeTop = safe.getTop(this)
        val bottom = (height - safe.getBottom(this)).coerceAtLeast(safeTop)
        val child = nodes.single().measure(Constraints(
            maxWidth = (width - left - right - 2 * PlayerTokens.GapLarge.roundToPx()).coerceAtLeast(0),
            maxHeight = (bottom - safeTop).coerceAtLeast(0),
        ))
        val lastTop = (bottom - child.height).coerceAtLeast(safeTop)
        val firstTop = (safeTop + PlayerTokens.MinTouchTarget.roundToPx() + PlayerTokens.GapSmall.roundToPx()).coerceAtMost(lastTop)
        val y = (height / 4 - child.height / 2).coerceIn(firstTop, lastTop)
        val centered = left + (width - left - right - child.width) / 2
        val gap = PlayerTokens.GapSmall.roundToPx()
        layout(width, height) {
            val x = avoidFan?.speedHudLeft(centered, y, child.width, child.height, width - right - gap, gap,
                coordinates?.positionInRoot() ?: Offset.Zero) ?: centered
            child.place(x, y)
        }
    }
}

/** 拖动时显示与真实进度条分离的预览，不拦截播放器控制。 */
@Composable
internal fun PlayerSeekGestureOverlay(
    preview: SeekGesturePreview,
    modifier: Modifier = Modifier,
) {
    val targetText = if (preview.targetMs == 0L) "00:00" else formatDuration(preview.targetMs)
    val deltaText = formatSeekDelta(preview.deltaMs)
    val mode = stringResource(if (preview.accelerated) R.string.player_seek_mode_accelerated else R.string.player_seek_mode_fine)
    val fraction = (preview.targetMs.toDouble() / preview.durationMs.toDouble()).toFloat().coerceIn(0f, 1f)
    val seekDescription = stringResource(R.string.player_seek_description, targetText, deltaText, mode, preview.tickSeconds)

    Column(
        modifier = modifier
            .widthIn(max = 380.dp)
            .fillMaxWidth()
            .background(PlayerTokens.HudScrim, PlayerTokens.HudShape)
            .semantics(mergeDescendants = true) {
                contentDescription = seekDescription
            }
            .padding(horizontal = Spacing.md, vertical = Spacing.sm),
    ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = stringResource(R.string.player_seek_target, targetText),
                    style = MaterialTheme.typography.titleSmall.tabular(),
                    color = PlayerText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(Spacing.md))
                Text(text = deltaText, style = MaterialTheme.typography.titleSmall.tabular(), color = PlayerText)
            }
            Spacer(Modifier.height(Spacing.xs))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(PlayerTokens.SeekTrackHeight)
                    .background(PlayerTokens.TrackInactive, PlayerTokens.TrackShape),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(fraction)
                        .height(PlayerTokens.SeekTrackHeight)
                        .background(PlayerText, PlayerTokens.TrackShape),
                )
            }
            Spacer(Modifier.height(Spacing.xs))
            Text(
                text = stringResource(R.string.player_seek_tick, mode, preview.tickSeconds),
                style = MaterialTheme.typography.labelSmall.tabular(),
                color = PlayerTextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
    }
}

@Composable
private fun formatSeekDelta(deltaMs: Long): String {
    if (deltaMs == 0L) return stringResource(R.string.player_seek_delta_zero)
    val magnitude = abs(deltaMs)
    val remainder = magnitude % 1_000L
    val decimals = if (remainder == 0L) "" else ".${remainder.toString().padStart(3, '0').trimEnd('0')}"
    val sign = if (deltaMs > 0L) "+" else "−"
    return stringResource(R.string.player_seek_delta_format, sign, "${magnitude / 1_000L}$decimals")
}


@Composable
internal fun PlayerFeedbackPill(message: String) {
    Text(
        text = message,
        style = MaterialTheme.typography.titleSmall.tabular(),
        color = PlayerText,
        modifier = Modifier
            .semantics { liveRegion = LiveRegionMode.Polite }
            .background(PlayerTokens.FeedbackScrim, PlayerTokens.HudShape)
            .padding(horizontal = Spacing.lg, vertical = Spacing.sm),
    )
}

/** 图形化亮度/音量 HUD：图标 + 标签 + 细进度条 + 百分比，替代纯文字胶囊。 */
@Composable
internal fun PlayerMeterHud(
    icon: ImageVector,
    label: String,
    fraction: Float,
    modifier: Modifier = Modifier,
) {
    val clamped = fraction.coerceIn(0f, 1f)
    val percentText = stringResource(R.string.player_percent_format, (clamped * 100f).roundToInt())
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .width(PlayerTokens.MeterHudWidth)
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }
            .background(PlayerTokens.FeedbackScrim, PlayerTokens.HudShape)
            .padding(horizontal = Spacing.lg, vertical = Spacing.sm),
    ) {
        Icon(icon, contentDescription = null, tint = PlayerText, modifier = Modifier.size(PlayerTokens.HudIcon))
        Spacer(Modifier.width(Spacing.md))
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = PlayerText,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = percentText,
                    style = MaterialTheme.typography.labelMedium.tabular(),
                    color = PlayerText,
                )
            }
            Spacer(Modifier.height(Spacing.xs))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(PlayerTokens.MeterBarHeight)
                    .background(PlayerTokens.TrackInactive, PlayerTokens.TrackShape),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(clamped)
                        .height(PlayerTokens.MeterBarHeight)
                        .background(PlayerAccent, PlayerTokens.TrackShape),
                )
            }
        }
    }
}

/** 锁定态提示：单击或长按浮层解锁；72% 黑曜石底在纯白画面仍达 7.5:1。 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LockedIndicator(onUnlock: () -> Unit, modifier: Modifier = Modifier) {
    val shape = PlayerTokens.PillShape
    val unlockLabel = stringResource(R.string.player_locked_hint)
    Surface(
        color = PlayerTokens.LockScrim,
        contentColor = PlayerText,
        shape = shape,
        border = BorderStroke(1.dp, PlayerTokens.LockBorder),
        modifier = modifier
            .defaultMinSize(minHeight = PlayerTokens.MinTouchTarget)
            .clip(shape)
            .combinedClickable(
                onClickLabel = unlockLabel,
                onLongClickLabel = unlockLabel,
                onClick = onUnlock,
                onLongClick = onUnlock,
            ),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = Spacing.md, vertical = Spacing.sm),
        ) {
            Icon(Icons.Outlined.Lock, contentDescription = null, tint = PlayerText, modifier = Modifier.size(Spacing.lg))
            Spacer(Modifier.width(Spacing.xs))
            Text(
                text = unlockLabel,
                style = MaterialTheme.typography.labelMedium,
                color = PlayerText,
            )
        }
    }
}

/** 首次进入播放页的一次性轻量手势引导；遮罩消费触摸，避免穿透到底层视频。 */
@Composable
internal fun GestureGuideOverlay(
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(PlayerTokens.GuideScrim)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {},
            )
            .windowInsetsPadding(WindowInsets.safeDrawing),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            shape = PlayerTokens.GuideShape,
            color = PlayerTokens.LockScrim,
            border = BorderStroke(1.dp, PlayerTokens.LockBorder),
            modifier = Modifier.padding(Spacing.xl).widthIn(max = 360.dp),
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(Spacing.xl),
                verticalArrangement = Arrangement.spacedBy(Spacing.md),
            ) {
                Text(
                    text = stringResource(R.string.player_guide_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = PlayerText,
                )
                GuideRow(Icons.Outlined.Brightness6, stringResource(R.string.player_guide_brightness))
                GuideRow(Icons.AutoMirrored.Outlined.VolumeUp, stringResource(R.string.player_guide_volume))
                GuideRow(Icons.Outlined.SwapHoriz, stringResource(R.string.player_guide_seek))
                GuideRow(Icons.Outlined.Speed, stringResource(R.string.player_guide_speed))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) {
                        Text(stringResource(R.string.player_dismiss), color = PlayerTokens.Accent)
                    }
                }
            }
        }
    }
}

@Composable
private fun GuideRow(icon: ImageVector, text: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Icon(icon, contentDescription = null, tint = PlayerTokens.Warning, modifier = Modifier.size(PlayerTokens.HudIcon))
        Text(text, style = MaterialTheme.typography.bodyMedium, color = PlayerText)
    }
}

/** 仅“知道了”按钮拦截触摸，提示底色和正文不挡视频手势。 */
@Composable
fun PlayerErrorBanner(message: String, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .semantics { liveRegion = LiveRegionMode.Polite }
            .background(MaterialTheme.colorScheme.errorContainer, MaterialTheme.shapes.small)
            .padding(horizontal = PlayerTokens.GapMedium, vertical = PlayerTokens.GapSmall),
    ) {
        Text(message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onErrorContainer,
            modifier = Modifier.weight(1f))
        TextButton(
            onClick = onDismiss,
            colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onErrorContainer),
        ) { Text(stringResource(R.string.player_dismiss)) }
    }
}


