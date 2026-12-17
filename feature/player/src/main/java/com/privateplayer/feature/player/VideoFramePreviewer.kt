package com.privateplayer.feature.player

import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.os.Build
import android.os.SystemClock
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.privateplayer.core.playback.MediaChapter
import java.io.Closeable
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.abs
import kotlin.math.roundToInt

/** 章节刻度磁吸结果：命中某章节时吸附至其精确比例并返回章节对象。 */
internal data class ChapterSnapResult(
    val fraction: Float,
    val snappedChapter: MediaChapter?,
)

/**
 * 将进度条拖动比例在章节刻度附近做温和磁吸，便于精准定位章节起点。
 * 仅在存在多个章节且距离某个非零起点章节不超过 [thresholdFraction] 时触发吸附。
 */
internal fun snapFractionToChapter(
    rawFraction: Float,
    durationMs: Long,
    chapters: List<MediaChapter>,
    thresholdFraction: Float = 0.015f,
): ChapterSnapResult {
    val clamped = if (rawFraction.isFinite()) rawFraction.coerceIn(0f, 1f) else 0f
    if (durationMs <= 0L || chapters.size < 2 || thresholdFraction <= 0f) {
        return ChapterSnapResult(clamped, null)
    }
    var bestChapter: MediaChapter? = null
    var bestFraction = clamped
    var bestDistance = Float.MAX_VALUE
    for (chapter in chapters) {
        if (chapter.startMs <= 0L || chapter.startMs >= durationMs) continue
        val chapterFraction = (chapter.startMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
        val distance = abs(clamped - chapterFraction)
        if (distance <= thresholdFraction && distance < bestDistance) {
            bestDistance = distance
            bestChapter = chapter
            bestFraction = chapterFraction
        }
    }
    return if (bestChapter != null) {
        ChapterSnapResult(bestFraction, bestChapter)
    } else {
        ChapterSnapResult(clamped, null)
    }
}

/**
 * 轻量异步关键帧预览器：
 * - 独立最低优先级单线程 + 140ms 节流 + 最新位置优先，不阻塞主线程、不积压旧帧、不与 libmpv 抢解码器；
 * - 仅解关键帧（OPTION_CLOSEST_SYNC）并按 1 秒时间槽做 24 张 LRU 内存缓存；
 * - 遇系统不支持的封装或编码时静默降级为 null，不抛出异常打断播放。
 */
internal class VideoFramePreviewer(private val filePath: String) : Closeable {
    private val closed = AtomicBoolean(false)
    private val unsupported = AtomicBoolean(false)
    private val scheduled = AtomicBoolean(false)
    private val latestTargetMs = AtomicLong(-1L)
    @Volatile private var latestCallback: ((Long, ImageBitmap?) -> Unit)? = null
    private var retriever: MediaMetadataRetriever? = null
    private var lastDecodeAtMs = 0L

    private val cacheLock = Any()
    private val cache = LruCache<Long, ImageBitmap>(MAX_CACHED_FRAMES)

    private val executor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "zero-frame-preview").apply {
            isDaemon = true
            priority = Thread.MIN_PRIORITY
        }
    }

    /** 请求对应时间点的关键帧缩略图；缓存命中时立刻同步回调，未命中时异步取最新槽位帧。 */
    fun requestFrame(positionMs: Long, onResult: (targetMs: Long, frame: ImageBitmap?) -> Unit) {
        if (closed.get() || unsupported.get() || filePath.isBlank()) {
            onResult(positionMs, null)
            return
        }
        val clamped = positionMs.coerceAtLeast(0L)
        val bucket = clamped / 1_000L
        val cached = synchronized(cacheLock) { cache.get(bucket) }
        if (cached != null) {
            onResult(clamped, cached)
            return
        }
        latestTargetMs.set(clamped)
        latestCallback = onResult
        if (scheduled.compareAndSet(false, true)) {
            runCatching { executor.execute(::drainLatest) }
                .onFailure { scheduled.set(false) }
        }
    }

    private fun drainLatest() {
        try {
            while (!closed.get() && !unsupported.get()) {
                val targetMs = latestTargetMs.getAndSet(-1L)
                if (targetMs < 0L) break
                val callback = latestCallback
                val bucket = targetMs / 1_000L
                val cached = synchronized(cacheLock) { cache.get(bucket) }
                if (cached != null) {
                    if (!closed.get()) callback?.invoke(targetMs, cached)
                    continue
                }
                val now = SystemClock.uptimeMillis()
                val waitMs = DECODE_THROTTLE_MS - (now - lastDecodeAtMs)
                if (waitMs > 0L) {
                    runCatching { Thread.sleep(waitMs) }
                    if (closed.get()) break
                    // 休眠期间若有更新的位置进来，直接跳过旧帧。
                    if (latestTargetMs.get() >= 0L) continue
                }
                val frame = decodeFrame(targetMs)
                lastDecodeAtMs = SystemClock.uptimeMillis()
                if (frame != null) {
                    synchronized(cacheLock) { cache.put(bucket, frame) }
                }
                if (!closed.get()) {
                    callback?.invoke(targetMs, frame)
                }
            }
        } finally {
            scheduled.set(false)
            if (!closed.get() && !unsupported.get() && latestTargetMs.get() >= 0L &&
                scheduled.compareAndSet(false, true)
            ) {
                runCatching { executor.execute(::drainLatest) }
                    .onFailure { scheduled.set(false) }
            }
        }
    }

    private fun decodeFrame(positionMs: Long): ImageBitmap? {
        val active = ensureRetriever() ?: return null
        val timeUs = positionMs.coerceAtLeast(0L) * 1_000L
        val bitmap = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                active.getScaledFrameAtTime(
                    timeUs,
                    MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                    PREVIEW_MAX_WIDTH,
                    PREVIEW_MAX_HEIGHT,
                )
            } else {
                val raw = active.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                raw?.let(::scaleDownIfNeeded)
            }
        }.getOrNull() ?: return null
        return runCatching { bitmap.asImageBitmap() }.getOrNull()
    }

    private fun scaleDownIfNeeded(source: Bitmap): Bitmap {
        val width = source.width
        val height = source.height
        if (width <= 0 || height <= 0 || (width <= PREVIEW_MAX_WIDTH && height <= PREVIEW_MAX_HEIGHT)) {
            return source
        }
        val ratio = minOf(PREVIEW_MAX_WIDTH.toFloat() / width, PREVIEW_MAX_HEIGHT.toFloat() / height)
        val targetW = (width * ratio).roundToInt().coerceAtLeast(1)
        val targetH = (height * ratio).roundToInt().coerceAtLeast(1)
        val scaled = Bitmap.createScaledBitmap(source, targetW, targetH, true)
        if (scaled !== source) source.recycle()
        return scaled
    }

    private fun ensureRetriever(): MediaMetadataRetriever? {
        if (unsupported.get() || closed.get()) return null
        retriever?.let { return it }
        return try {
            MediaMetadataRetriever().apply { setDataSource(filePath) }.also { retriever = it }
        } catch (_: Throwable) {
            unsupported.set(true)
            null
        }
    }

    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        latestCallback = null
        synchronized(cacheLock) { cache.evictAll() }
        runCatching {
            executor.execute {
                runCatching { retriever?.release() }
                retriever = null
            }
        }
        executor.shutdown()
    }

    private companion object {
        const val MAX_CACHED_FRAMES = 24
        const val DECODE_THROTTLE_MS = 140L
        const val PREVIEW_MAX_WIDTH = 192
        const val PREVIEW_MAX_HEIGHT = 108
    }
}
