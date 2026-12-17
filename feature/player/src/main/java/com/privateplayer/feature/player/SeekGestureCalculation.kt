package com.privateplayer.feature.player

import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/** 慢滑基准：每 8dp 约 1 秒，保证小范围微调。 */
private const val SLOW_DP_PER_SECOND = 8f

/** 手势峰值速度每提高 0.25dp/ms 放大一档，最多 4 档（16 倍）。 */
private const val VELOCITY_STEP_DP_PER_MS = 0.25f
private const val MAX_ACCELERATION_STEPS = 4

/** 各档位的时间刻度（秒）；越快的档位刻度越大，显示与吸附都用它。 */
private val TICK_SECONDS = intArrayOf(1, 2, 5, 10, 20)

internal data class SeekGesturePreview(
    val targetMs: Long,
    val deltaMs: Long,
    val durationMs: Long,
    /** 当前档位的跳动刻度（秒）。 */
    val tickSeconds: Int,
    /** 手势足够快，已进入放大档位。 */
    val accelerated: Boolean,
    /** 手指上滑超过取消阈值，松手将放弃本次跳转。 */
    val cancelled: Boolean = false,
)

/**
 * 把横向滑动换算成跳转目标。
 *
 * 不再有固定的 30 秒上限：跳幅随滑动距离线性增长，并随手势峰值速度放大档位
 * （1×/2×/4×/8×/16×），最后对齐到 1/2/5/10/20 秒刻度。
 * 慢滑时每 8dp 约 1 秒，因此小范围仍然精准；快速长滑可以一次跨越几十分钟。
 */
internal fun calculateSeekGesture(
    positionMs: Long,
    durationMs: Long,
    dxDp: Float,
    peakVelocityDpPerMs: Float,
): SeekGesturePreview? {
    if (durationMs <= 0L || !dxDp.isFinite() || !peakVelocityDpPerMs.isFinite()) return null

    val origin = positionMs.coerceIn(0L, durationMs)
    val distance = abs(dxDp)
    val steps = (peakVelocityDpPerMs.coerceAtLeast(0f) / VELOCITY_STEP_DP_PER_MS)
        .toInt()
        .coerceIn(0, MAX_ACCELERATION_STEPS)
    val acceleration = 1 shl steps
    val tickSeconds = TICK_SECONDS[steps]
    if (distance == 0f) {
        return SeekGesturePreview(origin, 0L, durationMs, tickSeconds, steps > 0)
    }

    val rawSeconds = distance * acceleration / SLOW_DP_PER_SECOND
    val seconds = (rawSeconds / tickSeconds).roundToInt().toLong() * tickSeconds
    // 先限制可移动距离，避免接近 Long 上限的时间相加溢出。
    val requestedMs = seconds * 1_000L
    val target = when {
        dxDp > 0f -> origin + requestedMs.coerceAtMost(durationMs - origin)
        dxDp < 0f -> origin - requestedMs.coerceAtMost(origin)
        else -> origin
    }
    return SeekGesturePreview(
        targetMs = target,
        deltaMs = target - origin,
        durationMs = durationMs,
        tickSeconds = tickSeconds,
        accelerated = steps > 0,
    )
}

/** 上滑取消阈值：与底部进度条上滑取消距离保持一致（dp）。 */
private const val SEEK_CANCEL_UPWARD_DP = 44f

/** 慢划瞬时速度上限（dp/ms）：不超过该速度时保持 1× 精细微调。 */
private const val FINE_SEEK_MAX_VELOCITY_DP_PER_MS = 0.20f

/** 快划时瞬时速度每增加 0.1dp/ms，倍率连续增加 1 倍。 */
private const val VELOCITY_TO_MULTIPLIER = 10f
private const val FINE_SEEK_MULTIPLIER = 1f
private const val MAX_SEEK_MULTIPLIER = 12f
private const val FAST_SEEK_TICK_THRESHOLD = 4f
private const val ACCELERATED_SEEK_THRESHOLD = 2f
private const val MIN_FRAME_INTERVAL_MS = 8L

/**
 * 横向进度手势的瞬时增量跟踪器。
 *
 * 每帧只累加本帧位移对应的时间增量，倍率按本帧瞬时速度连续变化，
 * 不记录历史峰值：慢下来立即回到 1×（每 8dp 约 1 秒）精细微调，
 * 也不会出现按速度分档造成的跳档断崖。
 */
internal class IncrementalSeekTracker(
    originMs: Long,
    private val durationMs: Long,
) {
    private val originMs: Long = if (durationMs > 0L) originMs.coerceIn(0L, durationMs) else 0L
    private var accumulatedMs: Double = 0.0
    private var lastDxDp: Float = 0f
    private var lastElapsedMs: Long = 0L

    fun update(dxDp: Float, dyDp: Float, elapsedMs: Long): SeekGesturePreview? {
        if (durationMs <= 0L || !dxDp.isFinite() || !dyDp.isFinite() || elapsedMs < 0L) return null

        val stepDx = dxDp - lastDxDp
        val stepDt = (elapsedMs - lastElapsedMs).coerceAtLeast(MIN_FRAME_INTERVAL_MS)
        lastDxDp = dxDp
        lastElapsedMs = elapsedMs

        val instantVelocity = abs(stepDx) / stepDt.toFloat()
        val multiplier = if (instantVelocity <= FINE_SEEK_MAX_VELOCITY_DP_PER_MS) {
            FINE_SEEK_MULTIPLIER
        } else {
            (FINE_SEEK_MULTIPLIER +
                (instantVelocity - FINE_SEEK_MAX_VELOCITY_DP_PER_MS) * VELOCITY_TO_MULTIPLIER)
                .coerceAtMost(MAX_SEEK_MULTIPLIER)
        }
        accumulatedMs += (stepDx * multiplier / SLOW_DP_PER_SECOND) * 1000.0

        val tickSeconds = if (multiplier >= FAST_SEEK_TICK_THRESHOLD) 5 else 1
        val tickMs = tickSeconds * 1_000L
        val clampedTarget = (originMs + accumulatedMs).coerceIn(0.0, durationMs.toDouble())
        val targetMs = ((clampedTarget / tickMs.toDouble()).roundToLong() * tickMs)
            .coerceIn(0L, durationMs)
        return SeekGesturePreview(
            targetMs = targetMs,
            deltaMs = targetMs - originMs,
            durationMs = durationMs,
            tickSeconds = tickSeconds,
            accelerated = multiplier >= ACCELERATED_SEEK_THRESHOLD,
            cancelled = dyDp < -SEEK_CANCEL_UPWARD_DP,
        )
    }
}
