package com.privateplayer.feature.player

import android.view.ViewConfiguration
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** 播放器手势事件。所有数据由 UI 层换算，不涉及播放引擎。 */
sealed interface PlayerGesture {
    data object SingleTap : PlayerGesture

    /** 按触摸层的物理横坐标分区，不随语言方向或视频画面比例翻转。 */
    enum class DoubleTap : PlayerGesture { Rewind, PlayPause, Forward }

    data class DragStart(val position: Offset, val size: Size) : PlayerGesture

    /** 位移使用 dp，纵向百分比仅用于音量和亮度。 */
    data class Drag(
        val dxDp: Float,
        val dyDp: Float,
        val dyFraction: Float,
        val elapsedMs: Long,
    ) : PlayerGesture

    data object DragEnd : PlayerGesture

    data object DragCancel : PlayerGesture

    data object LongPressStart : PlayerGesture

    data object LongPressEnd : PlayerGesture
}

/** 竖屏为三等分，直到 2:1 连续拓宽中央区为 40%，更宽时不再变化。 */
internal fun doubleTapZone(x: Float, width: Int, height: Int): PlayerGesture.DoubleTap {
    val blend = (width.toFloat() / height.coerceAtLeast(1) - 1f).coerceIn(0f, 1f)
    val portraitSide = width / 3f
    val wideSide = width * 0.30f
    val side = portraitSide + (wideSide - portraitSide) * blend
    return when {
        x < side -> PlayerGesture.DoubleTap.Rewind
        x < width - side -> PlayerGesture.DoubleTap.PlayPause
        else -> PlayerGesture.DoubleTap.Forward
    }
}

/** 判断两次点击是否构成同一分区的双击/连击：时间窗、距离与分区必须同时一致。 */
internal fun isDoubleTapMatch(
    previousUpAtMs: Long,
    previousPosition: Offset,
    previousSize: IntSize,
    downAtMs: Long,
    downPosition: Offset,
    size: IntSize,
    minTimeMs: Long,
    timeoutMs: Long,
    maxDistanceSquared: Float,
): Boolean {
    if (previousSize != size) return false
    if (downAtMs - previousUpAtMs !in minTimeMs..timeoutMs) return false
    if ((downPosition - previousPosition).getDistanceSquared() > maxDistanceSquared) return false
    return doubleTapZone(downPosition.x, size.width, size.height) ==
        doubleTapZone(previousPosition.x, previousSize.width, previousSize.height)
}

/** 连续同向双击的累计秒数：2 秒窗口内同向累加，换向或超时重新计数。 */
internal class SeekTapAccumulator(private val windowMs: Long = 2_000L) {
    private var direction = 0
    private var steps = 0
    private var lastAtMs = 0L

    fun add(stepDirection: Int, stepSeconds: Int, nowMs: Long): Int {
        if (stepDirection != 0 && stepDirection == direction && nowMs - lastAtMs in 0..windowMs) {
            steps += 1
        } else {
            direction = stepDirection
            steps = 1
        }
        lastAtMs = nowMs
        return steps * stepSeconds
    }

    fun reset() {
        direction = 0
        steps = 0
        lastAtMs = 0L
    }
}

/**
 * 播放器统一手势识别。
 *
 * 只用一个 `awaitEachGesture` 处理全部手势，避免多个 `detect*` 探测器互相抢事件：
 * - 移动超过阈值进入拖拽，按主方向判定为进度 / 音量 / 亮度；
 * - 静止超过 450ms 触发长按（临时倍速），松手结束；
 * - 未拖拽时按时间窗口区分单击与双击。
 */
@Composable
fun Modifier.playerGestures(
    enabled: Boolean = true,
    longPressEnabled: Boolean = true,
    onGesture: (PlayerGesture) -> Unit,
): Modifier {
    val currentOnGesture by rememberUpdatedState(onGesture)
    val context = LocalContext.current
    val maxDistanceSquared = remember(context, LocalDensity.current) {
        val slop = ViewConfiguration.get(context).scaledDoubleTapSlop.toFloat()
        slop * slop
    }
    return pointerInput(enabled, longPressEnabled, maxDistanceSquared) {
        if (!enabled) return@pointerInput

        var lastUpAt = 0L
        var lastPosition = Offset.Zero
        var lastSize = IntSize.Zero
        var pendingTapJob: kotlinx.coroutines.Job? = null
        var doubleTapChain = false
        val scope = kotlinx.coroutines.CoroutineScope(kotlin.coroutines.coroutineContext)

        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = true)
            // 屏幕四边保留系统全面屏手势区，防止下拉通知栏或侧滑返回误触发亮度/音量/进度手势。
            val edgeVerticalPx = EDGE_GUARD_VERTICAL_DP * density
            val edgeHorizontalPx = EDGE_GUARD_HORIZONTAL_DP * density
            val inEdgeGuard = size.width > edgeHorizontalPx * 4 && size.height > edgeVerticalPx * 4 && (
                down.position.y < edgeVerticalPx ||
                    down.position.y > size.height - edgeVerticalPx ||
                    down.position.x < edgeHorizontalPx ||
                    down.position.x > size.width - edgeHorizontalPx
                )
            if (inEdgeGuard) return@awaitEachGesture
            down.consume()
            val zone = doubleTapZone(down.position.x, size.width, size.height)
            // 二次按下时领取仍待定的首击；双击后连击窗口内同侧再点继续直接命中双击。
            val pending = pendingTapJob
            val timeoutMs = viewConfiguration.doubleTapTimeoutMillis
            val pendingDouble = pending?.isActive == true && isDoubleTapMatch(
                previousUpAtMs = lastUpAt,
                previousPosition = lastPosition,
                previousSize = lastSize,
                downAtMs = down.uptimeMillis,
                downPosition = down.position,
                size = size,
                minTimeMs = viewConfiguration.doubleTapMinTimeMillis,
                timeoutMs = timeoutMs,
                maxDistanceSquared = maxDistanceSquared,
            )
            val chainDouble = pending == null && doubleTapChain && isDoubleTapMatch(
                previousUpAtMs = lastUpAt,
                previousPosition = lastPosition,
                previousSize = lastSize,
                downAtMs = down.uptimeMillis,
                downPosition = down.position,
                size = size,
                minTimeMs = 0L,
                timeoutMs = timeoutMs,
                maxDistanceSquared = maxDistanceSquared,
            )
            val isDouble = pendingDouble || chainDouble
            if (pending != null) {
                pending.cancel()
                pendingTapJob = null
                if (!isDouble) currentOnGesture(PlayerGesture.SingleTap)
            }
            if (doubleTapChain && !isDouble) doubleTapChain = false

            var dragging = false
            var totalDx = 0f
            var totalDy = 0f
            var finished: PointerInputChange? = null

            fun dragEvent(elapsedMs: Long) = PlayerGesture.Drag(
                dxDp = totalDx / density,
                dyDp = totalDy / density,
                dyFraction = totalDy / size.height.coerceAtLeast(1),
                elapsedMs = elapsedMs,
            )

            val longPress = LongPressWatcher(
                scope = scope,
                enabled = longPressEnabled,
                timeoutMs = LONG_PRESS_TIMEOUT_MS,
                onStart = { currentOnGesture(PlayerGesture.LongPressStart) },
            )
            longPress.start()

            try {
                while (true) {
                    val event = awaitPointerEvent()
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (change.isConsumed) break
                    val delta = change.position - down.position
                    totalDx = delta.x
                    totalDy = delta.y
                    val elapsedMs = (change.uptimeMillis - down.uptimeMillis).coerceAtLeast(0L)

                    if (!dragging && !longPress.fired &&
                        (abs(totalDx) > viewConfiguration.touchSlop || abs(totalDy) > viewConfiguration.touchSlop)
                    ) {
                        dragging = true
                        longPress.startDrag()
                        currentOnGesture(PlayerGesture.DragStart(down.position, size.toSize()))
                    }
                    if (dragging) {
                        change.consume()
                        currentOnGesture(dragEvent(elapsedMs))
                    }
                    if (!change.pressed) {
                        finished = change
                        break
                    }
                }
            } finally {
                longPress.cancel()
                if (longPress.fired) {
                    currentOnGesture(PlayerGesture.LongPressEnd)
                } else if (dragging && finished == null) {
                    currentOnGesture(PlayerGesture.DragCancel)
                }
            }

            if (longPress.fired) return@awaitEachGesture
            val up = finished ?: return@awaitEachGesture
            if (dragging) {
                currentOnGesture(PlayerGesture.DragEnd)
                return@awaitEachGesture
            }

            lastPosition = up.position
            lastSize = size
            lastUpAt = up.uptimeMillis
            if (isDouble) {
                doubleTapChain = true
                currentOnGesture(zone)
            } else {
                doubleTapChain = false
                pendingTapJob = scope.launch {
                    delay(timeoutMs)
                    pendingTapJob = null
                    currentOnGesture(PlayerGesture.SingleTap)
                }
            }
        }
    }
}

/**
 * 管理单手长按计时：未开启长按时不启动任务，拖拽或手势结束则取消，
 * 避免超过超时阈值后松手静默吞掉单击。
 */
internal class LongPressWatcher(
    private val scope: CoroutineScope,
    private val enabled: Boolean,
    private val timeoutMs: Long,
    private val onStart: () -> Unit,
) {
    private var job: Job? = null
    private var dragging = false
    var fired: Boolean = false
        private set

    fun start() {
        if (!enabled) return
        job = scope.launch {
            delay(timeoutMs)
            if (!dragging) {
                fired = true
                onStart()
            }
        }
    }

    fun startDrag() {
        dragging = true
        job?.cancel()
    }

    fun cancel() {
        job?.cancel()
    }
}

private const val LONG_PRESS_TIMEOUT_MS = 450L
private const val EDGE_GUARD_VERTICAL_DP = 28f
private const val EDGE_GUARD_HORIZONTAL_DP = 20f
