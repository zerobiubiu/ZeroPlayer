package com.privateplayer.core.playback.session

import android.os.Looper
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import androidx.media3.common.util.UnstableApi
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors
import com.google.common.util.concurrent.SettableFuture
import com.privateplayer.core.playback.PlaybackEngine
import com.privateplayer.core.playback.PlaybackSnapshot
import com.privateplayer.core.playback.PlaybackStatus
import com.privateplayer.domain.model.PlaybackSpeedLimits
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch

/** 队列上下集边界快照；由会话按队列位置与播放模式计算。 */
data class QueueNavigationState(
    val hasPrevious: Boolean,
    val hasNext: Boolean,
)

/** 引擎可提供的队列边界流；Media3 适配器据此动态声明上下集命令。 */
interface QueueNavigationSource {
    val queueNavigation: StateFlow<QueueNavigationState>
}

/**
 * 将现有引擎映射为 Media3 Player；构造、Player 调用和释放均应在主线程执行。
 * [executeForMedia] 必须在与切源共用的协程同步门内核对媒体 ID 并立即执行 action。
 * 释放此适配器不会释放传入的引擎。
 */
@OptIn(UnstableApi::class)
class MpvMedia3Player(
    private val engine: PlaybackEngine,
    private val media: StateFlow<SessionMedia?>,
    executeForMedia: suspend (expectedMediaId: Long, action: () -> Unit) -> Boolean,
    private val registerCommand: (command: Int) -> Long,
    private val isCommandCurrent: (command: Int, ticket: Long) -> Boolean,
    private val registerSpeedRequest: (speed: Float) -> Long,
    private val applySpeedRequest: (ticket: Long, speed: Float) -> Unit,
    private val discardSpeedRequest: (ticket: Long) -> Unit,
    private val onSeekBack: (() -> Unit)? = null,
    private val onSeekForward: (() -> Unit)? = null,
    private val onPlayNext: (() -> Unit)? = null,
    private val onPlayPrevious: (() -> Unit)? = null,
    private val hasPrevious: (() -> Boolean)? = null,
    private val hasNext: (() -> Boolean)? = null,
) : SimpleBasePlayer(Looper.getMainLooper()) {

    private val released = AtomicBoolean(false)
    private val observerScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val commandQueue = SerialEngineCommandQueue(engine.snapshot, media, executeForMedia)

    // 同一条目的快照会频繁更新进度，不必每次复制封面或重建媒体信息。
    private var cachedMedia: SessionMedia? = null
    private var cachedDurationMs: Long? = null
    private var cachedSeekable = false
    private var cachedItem: MediaItemData? = null
    private var currentError: PlaybackException? = null
    // 1.11.1 在主线程把 getState 的返回值设为初态或立即发布；getPlaceholderState 的返回值也立即发布。
    // 有待完成操作时 invalidateState 不读取它，最后一个 Future 完成后才读，因此不在快照收集处推进基线。
    private var lastReportedState: SessionPlaybackState? = null
    private var lastReportedNavigation: QueueNavigationState? = null
    private var lastInvalidateAtMs = 0L

    private data class ObservedSessionState(
        val snapshot: PlaybackSnapshot,
        val mapped: SessionPlaybackState,
        val navigation: QueueNavigationState,
    )

    init {
        // Player 的状态与监听器只在主 Looper 更新；播放中纯进度 tick 降频以减少主线程 State 重建。
        observerScope.launch {
            val navigationFlow = (engine as? QueueNavigationSource)?.queueNavigation
            val observed = if (navigationFlow != null) {
                combine(engine.snapshot, media, navigationFlow) { snapshot, currentMedia, navigation ->
                    ObservedSessionState(snapshot, mapSessionPlayback(snapshot, currentMedia), navigation)
                }
            } else {
                combine(engine.snapshot, media) { snapshot, currentMedia ->
                    ObservedSessionState(snapshot, mapSessionPlayback(snapshot, currentMedia), queueNavigationState())
                }
            }
            observed.collect { observedState ->
                if (released.get()) return@collect
                val snapshot = observedState.snapshot
                val mapped = observedState.mapped
                val previous = lastReportedState
                val now = SystemClock.elapsedRealtime()
                val needsImmediate = previous == null ||
                    mapped.media != previous.media ||
                    mapped.playbackState != previous.playbackState ||
                    mapped.playWhenReady != previous.playWhenReady ||
                    mapped.isLoading != previous.isLoading ||
                    mapped.canControl != previous.canControl ||
                    mapped.canSeek != previous.canSeek ||
                    mapped.durationMs != previous.durationMs ||
                    mapped.speed != previous.speed ||
                    mapped.volume != previous.volume ||
                    mapped.hasPausedPositionCorrection(previous, snapshot.status) ||
                    observedState.navigation != lastReportedNavigation ||
                    now - lastInvalidateAtMs >= MEDIA3_PROGRESS_INVALIDATE_INTERVAL_MS
                if (needsImmediate) {
                    lastInvalidateAtMs = now
                    invalidateState()
                }
            }
        }
    }

    override fun getState(): State {
        val snapshot = engine.snapshot.value
        val mapped = mapSessionPlayback(snapshot, media.value)
        val pausedPositionChanged = mapped.hasPausedPositionCorrection(lastReportedState, snapshot.status)
        val error = if (mapped.media != null && snapshot.status == PlaybackStatus.ERROR) {
            // 原始错误可能包含私有路径；外部控制器只能看到错误状态与通用说明。
            currentError ?: PlaybackException(
                "播放引擎发生错误", null, PlaybackException.ERROR_CODE_UNSPECIFIED,
            ).also { currentError = it }
        } else {
            currentError = null
            null
        }
        val navigation = queueNavigationState()
        val item = mapped.media?.let { mediaItemData(it, mapped.durationMs, mapped.canSeek) }
        if (item == null) {
            cachedMedia = null
            cachedItem = null
        }
        return State.Builder()
            .setAvailableCommands(availableCommandsFor(mapped, navigation))
            .setPlaylist(if (item == null) emptyList() else listOf(item))
            .setPlaybackState(mapped.playbackState)
            .setPlayWhenReady(mapped.playWhenReady, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
            .setPlayerError(error)
            .setIsLoading(mapped.isLoading)
            .setPlaybackParameters(PlaybackParameters(mapped.speed))
            .setVolume(mapped.volume)
            // 使用原始快照而非按墙钟推算，避免把暂停、缓冲或卡顿误报成进度。
            .setContentPositionMs(PositionSupplier.getConstant(mapped.positionMs))
            .setContentBufferedPositionMs(PositionSupplier.getConstant(mapped.bufferedPositionMs))
            .setTotalBufferedDurationMs(PositionSupplier.getConstant(mapped.bufferedDurationMs))
            .apply {
                // 1.11.1 默认忽略同一条目不足 1 秒的位移。命令返回并不代表 mpv 已经落帧；
                // 只用后来实际读到的暂停位置校准控制器，不把请求目标或正常播放 tick 当作跳转。
                if (pausedPositionChanged) setPositionDiscontinuity(Player.DISCONTINUITY_REASON_INTERNAL, mapped.positionMs)
            }
            .build().also {
                lastReportedState = mapped
                lastReportedNavigation = navigation
            }
    }

    override fun getPlaceholderState(suggestedPlaceholderState: State): State {
        // SimpleBasePlayer 默认会乐观地显示命令目标；等待 JNI 时仍只显示引擎事实。
        return getState()
    }

    override fun handleSetPlayWhenReady(playWhenReady: Boolean): ListenableFuture<*> {
        val mediaId = currentCommandMediaId() ?: return Futures.immediateVoidFuture()
        val ticket = registerCommand(Player.COMMAND_PLAY_PAUSE)
        return enqueue(mediaId) {
            executeIfCurrentCommand(Player.COMMAND_PLAY_PAUSE, ticket, isCommandCurrent) {
                if (playWhenReady) engine.play() else engine.pause()
            }
        }
    }

    override fun handleSeek(mediaItemIndex: Int, positionMs: Long, seekCommand: Int): ListenableFuture<*> {
        when (seekCommand) {
            Player.COMMAND_SEEK_BACK -> {
                val callback = onSeekBack ?: return Futures.immediateVoidFuture()
                val mediaId = currentCommandMediaId() ?: return Futures.immediateVoidFuture()
                return enqueue(mediaId, requiresSeekable = true) { callback() }
            }
            Player.COMMAND_SEEK_FORWARD -> {
                val callback = onSeekForward ?: return Futures.immediateVoidFuture()
                val mediaId = currentCommandMediaId() ?: return Futures.immediateVoidFuture()
                return enqueue(mediaId, requiresSeekable = true) { callback() }
            }
            Player.COMMAND_SEEK_TO_NEXT, Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM -> {
                onPlayNext?.invoke()
                return Futures.immediateVoidFuture()
            }
            Player.COMMAND_SEEK_TO_PREVIOUS, Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM -> {
                onPlayPrevious?.invoke()
                return Futures.immediateVoidFuture()
            }
        }
        if (mediaItemIndex != 0 || seekCommand != Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM) {
            return Futures.immediateVoidFuture()
        }
        val mediaId = currentCommandMediaId() ?: return Futures.immediateVoidFuture()
        val target = if (positionMs == C.TIME_UNSET) 0L else positionMs.coerceAtLeast(0L)
        val ticket = registerCommand(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM)
        return enqueue(mediaId, requiresSeekable = true) {
            executeIfCurrentCommand(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM, ticket, isCommandCurrent) {
                engine.seekTo(target)
            }
        }
    }

    override fun handleSetPlaybackParameters(playbackParameters: PlaybackParameters): ListenableFuture<*> {
        // 引擎只提供倍速，不提供独立音调；拒绝不能完整实现的音调变更。
        val speed = playbackParameters.speed
        if (speed !in PlaybackSpeedLimits.MIN..PlaybackSpeedLimits.MAX || playbackParameters.pitch != 1f) {
            return Futures.immediateFailedFuture<Void>(IllegalArgumentException(
                "仅支持 ${PlaybackSpeedLimits.MIN} 至 ${PlaybackSpeedLimits.MAX} 倍速，不能单独调整音调",
            ))
        }
        val mediaId = currentCommandMediaId() ?: return Futures.immediateVoidFuture()
        val ticket = registerSpeedRequest(speed)
        return enqueue(mediaId, onDiscard = { discardSpeedRequest(ticket) }) {
            applySpeedRequest(ticket, speed)
        }
    }

    override fun handleSetVolume(volume: Float, volumeOperationType: Int): ListenableFuture<*> {
        if (!volume.isFinite() || volume !in 0f..1f) return Futures.immediateVoidFuture()
        val mediaId = currentCommandMediaId() ?: return Futures.immediateVoidFuture()
        return enqueue(mediaId) { engine.setVolume(volume) }
    }

    override fun handleRelease(): ListenableFuture<*> {
        if (released.compareAndSet(false, true)) {
            observerScope.cancel()
            commandQueue.close()
        }
        return Futures.immediateVoidFuture()
    }

    private fun currentCommandMediaId(): Long? {
        if (released.get()) return null
        val mediaId = currentMediaItem?.mediaId?.toLongOrNull() ?: return null
        return mediaId.takeIf { media.value?.mediaId == it && engine.snapshot.value.mediaId == it }
    }

    private fun enqueue(
        mediaId: Long,
        requiresSeekable: Boolean = false,
        onDiscard: (() -> Unit)? = null,
        action: () -> Unit,
    ): ListenableFuture<*> =
        commandQueue.enqueue(mediaId, requiresSeekable, onDiscard, action)

    private fun mediaItemData(media: SessionMedia, durationMs: Long?, seekable: Boolean): MediaItemData {
        val old = cachedItem
        if (old != null && cachedMedia === media && cachedDurationMs == durationMs && cachedSeekable == seekable) {
            return old
        }
        val metadata = MediaMetadata.Builder()
            .setTitle(media.title)
            .setArtist(media.artist)
            .setDurationMs(durationMs)
            .setArtworkData(media.artworkData, MediaMetadata.PICTURE_TYPE_FRONT_COVER)
            .build()
        val item = MediaItem.Builder()
            .setMediaId(media.mediaId.toString())
            .setMediaMetadata(metadata)
            .build()
        val result = MediaItemData.Builder(media.mediaId.toString())
            .setMediaItem(item)
            .setMediaMetadata(metadata)
            .setIsSeekable(seekable)
            .setDurationUs(durationMs?.times(1_000L) ?: C.TIME_UNSET)
            .build()
        cachedMedia = media
        cachedDurationMs = durationMs
        cachedSeekable = seekable
        cachedItem = result
        return result
    }

    private fun queueNavigationState(): QueueNavigationState {
        val source = (engine as? QueueNavigationSource)?.queueNavigation?.value
        return QueueNavigationState(
            hasPrevious = hasPrevious?.invoke() ?: source?.hasPrevious ?: (onPlayPrevious != null),
            hasNext = hasNext?.invoke() ?: source?.hasNext ?: (onPlayNext != null),
        )
    }

    private fun availableCommandsFor(mapped: SessionPlaybackState, navigation: QueueNavigationState): Player.Commands {
        val ids = availableCommandIds(
            mapped = mapped,
            canSeekBack = onSeekBack != null,
            canSeekForward = onSeekForward != null,
            hasNext = onPlayNext != null && navigation.hasNext,
            hasPrevious = onPlayPrevious != null && navigation.hasPrevious,
        )
        return Player.Commands.Builder().apply { ids.forEach(::add) }.build()
    }

    private companion object {
        const val MEDIA3_PROGRESS_INVALIDATE_INTERVAL_MS = 500L
    }
}

private val READ_COMMAND_IDS: Set<Int> = setOf(
    Player.COMMAND_GET_CURRENT_MEDIA_ITEM,
    Player.COMMAND_GET_TIMELINE,
    Player.COMMAND_GET_METADATA,
    Player.COMMAND_GET_VOLUME,
    Player.COMMAND_RELEASE,
)

private val CONTROL_COMMAND_IDS: Set<Int> = READ_COMMAND_IDS + setOf(
    Player.COMMAND_PLAY_PAUSE,
    Player.COMMAND_SET_SPEED_AND_PITCH,
    Player.COMMAND_SET_VOLUME,
)

/** 纯命令可用性映射：仅当引擎可控制且队列确有上下集时才声明切集命令。 */
internal fun availableCommandIds(
    mapped: SessionPlaybackState,
    canSeekBack: Boolean,
    canSeekForward: Boolean,
    hasNext: Boolean,
    hasPrevious: Boolean,
): Set<Int> {
    if (!mapped.canControl) return READ_COMMAND_IDS
    return buildSet {
        addAll(CONTROL_COMMAND_IDS)
        if (mapped.canSeek) {
            add(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM)
            if (canSeekBack) add(Player.COMMAND_SEEK_BACK)
            if (canSeekForward) add(Player.COMMAND_SEEK_FORWARD)
        }
        if (hasNext) {
            add(Player.COMMAND_SEEK_TO_NEXT)
            add(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
        }
        if (hasPrevious) {
            add(Player.COMMAND_SEEK_TO_PREVIOUS)
            add(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
        }
    }
}

internal inline fun executeIfCurrentCommand(
    command: Int,
    ticket: Long,
    isCommandCurrent: (Int, Long) -> Boolean,
    action: () -> Unit,
) {
    if (isCommandCurrent(command, ticket)) action()
}

/** 顺序处理外部命令；关闭后丢弃尚未开始执行的命令。 */
internal class SerialEngineCommandQueue(
    private val snapshots: StateFlow<PlaybackSnapshot>,
    private val media: StateFlow<SessionMedia?>,
    private val executeForMedia: suspend (expectedMediaId: Long, action: () -> Unit) -> Boolean,
) {
    private class Command(
        val mediaId: Long,
        val requiresSeekable: Boolean,
        val completion: SettableFuture<Void>,
        val action: () -> Unit,
        onDiscard: (() -> Unit)?,
    ) {
        private val discardAction = onDiscard?.let { AtomicReference<(() -> Unit)?>(it) }

        fun discard() {
            discardAction?.getAndSet(null)?.invoke()
        }

        fun cancel() {
            // Future 先唤醒等待者，再通知监听器；队列主动取消时须先退役仍持有的票据。
            try {
                discard()
            } finally {
                completion.cancel(false)
            }
        }
    }

    private val closed = AtomicBoolean(false)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val commands = Channel<Command>(Channel.UNLIMITED, onUndeliveredElement = Command::cancel)

    init {
        scope.launch {
            for (command in commands) {
                try {
                    var executed = false
                    val accepted = if (!command.completion.isCancelled && !closed.get() &&
                        media.value?.mediaId == command.mediaId
                    ) {
                        val snapshot = snapshots.value
                        if (snapshot.mediaId == command.mediaId && snapshot.status.canControl() &&
                            (!command.requiresSeekable || snapshot.status.canSeek())
                        ) {
                            // 切源与最终校验必须共用协调器的同步门，不能只靠快照的两次读取。
                            executeForMedia(command.mediaId) {
                                val current = snapshots.value
                                if (!command.completion.isCancelled && !closed.get() &&
                                    current.mediaId == command.mediaId && media.value?.mediaId == command.mediaId &&
                                    current.status.canControl() && (!command.requiresSeekable || current.status.canSeek())
                                ) {
                                    command.action()
                                    executed = true
                                }
                            }
                        } else {
                            false
                        }
                    } else {
                        false
                    }
                    if (!executed && closed.get()) {
                        // 切源门正常返回而未执行时，关闭仍应是取消，不是切换媒体引起的正常无操作。
                        command.cancel()
                        continue
                    }
                    if (!accepted || !executed) command.discard()
                    command.completion.set(null)
                } catch (cancelled: CancellationException) {
                    command.cancel()
                    throw cancelled
                } catch (error: Exception) {
                    try {
                        command.discard()
                    } finally {
                        command.completion.setException(error)
                    }
                } catch (error: LinkageError) {
                    try {
                        command.discard()
                    } finally {
                        command.completion.setException(error)
                    }
                }
            }
        }
    }

    fun enqueue(
        expectedMediaId: Long? = media.value?.mediaId,
        requiresSeekable: Boolean = false,
        onDiscard: (() -> Unit)? = null,
        action: () -> Unit,
    ): ListenableFuture<*> {
        if (closed.get() || expectedMediaId == null || media.value?.mediaId != expectedMediaId ||
            snapshots.value.mediaId != expectedMediaId
        ) {
            onDiscard?.invoke()
            return Futures.immediateVoidFuture()
        }
        val future = SettableFuture.create<Void>()
        val command = Command(expectedMediaId, requiresSeekable, future, action, onDiscard)
        if (onDiscard != null) {
            future.addListener({ if (future.isCancelled) command.discard() }, MoreExecutors.directExecutor())
        }
        if (commands.trySend(command).isFailure) command.cancel()
        return future
    }

    fun close() {
        if (closed.compareAndSet(false, true)) {
            commands.cancel()
            scope.cancel()
        }
    }
}

/** 纯快照映射：0 时长表示未知，缓存终点是 mpv 的绝对时间戳。 */
internal data class SessionPlaybackState(
    val media: SessionMedia?,
    val playbackState: Int,
    val playWhenReady: Boolean,
    val isLoading: Boolean,
    val canControl: Boolean,
    val canSeek: Boolean,
    val durationMs: Long?,
    val positionMs: Long,
    val bufferedPositionMs: Long,
    val bufferedDurationMs: Long,
    val speed: Float,
    val volume: Float,
)

/** 对外已经是静止的同一条目；只比较真实落点，速度、缓冲或相同位置的重读不发事件。 */
internal fun SessionPlaybackState.hasPausedPositionCorrection(previous: SessionPlaybackState?, status: PlaybackStatus): Boolean =
    status == PlaybackStatus.PAUSED && playbackState == Player.STATE_READY && !playWhenReady && media != null &&
        previous != null && previous.playbackState == Player.STATE_READY && !previous.playWhenReady &&
        media.mediaId == previous.media?.mediaId && positionMs != previous.positionMs

internal fun mapSessionPlayback(snapshot: PlaybackSnapshot, media: SessionMedia?): SessionPlaybackState {
    val matchedMedia = media?.takeIf { it.mediaId == snapshot.mediaId }
    val hasMedia = matchedMedia != null
    val state = if (!hasMedia) {
        Player.STATE_IDLE
    } else {
        when (snapshot.status) {
            PlaybackStatus.IDLE, PlaybackStatus.ERROR -> Player.STATE_IDLE
            PlaybackStatus.LOADING -> Player.STATE_BUFFERING
            PlaybackStatus.PLAYING -> Player.STATE_READY
            // 恢复意图先于 mpv 的暂停属性更新，不能提前宣称实际正在播放。
            PlaybackStatus.PAUSED -> if (snapshot.playWhenReady) Player.STATE_BUFFERING else Player.STATE_READY
            PlaybackStatus.ENDED -> Player.STATE_ENDED
        }
    }
    val duration = if (matchedMedia == null) {
        null
    } else if (snapshot.durationMs > 0L && snapshot.durationMs <= Long.MAX_VALUE / 1_000L) {
        snapshot.durationMs
    } else {
        matchedMedia.durationMs.takeIf { it > 0L && it <= Long.MAX_VALUE / 1_000L }
    }
    val position = if (hasMedia) snapshot.positionMs.coerceAtLeast(0L) else 0L
    val buffered = if (hasMedia) snapshot.bufferedMs.coerceAtLeast(0L) else 0L
    return SessionPlaybackState(
        media = matchedMedia,
        playbackState = state,
        playWhenReady = hasMedia && snapshot.playWhenReady,
        isLoading = hasMedia && snapshot.status == PlaybackStatus.LOADING,
        canControl = hasMedia && snapshot.status.canControl(),
        canSeek = hasMedia && snapshot.status.canSeek(),
        durationMs = duration,
        positionMs = position,
        bufferedPositionMs = buffered,
        bufferedDurationMs = (buffered - position).coerceAtLeast(0L),
        speed = snapshot.speed.takeIf { it.isFinite() && it > 0f } ?: 1f,
        volume = snapshot.volume.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 1f,
    )
}

private fun PlaybackStatus.canControl(): Boolean = when (this) {
    PlaybackStatus.LOADING, PlaybackStatus.PLAYING, PlaybackStatus.PAUSED, PlaybackStatus.ENDED -> true
    PlaybackStatus.IDLE, PlaybackStatus.ERROR -> false
}

private fun PlaybackStatus.canSeek(): Boolean = when (this) {
    PlaybackStatus.PLAYING, PlaybackStatus.PAUSED -> true
    // EOF 后引擎只暂存下次播放位置，不能立即完成 seek。
    PlaybackStatus.IDLE, PlaybackStatus.LOADING, PlaybackStatus.ENDED, PlaybackStatus.ERROR -> false
}
