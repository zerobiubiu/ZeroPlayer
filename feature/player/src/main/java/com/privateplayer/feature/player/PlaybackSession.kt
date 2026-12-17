package com.privateplayer.feature.player

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.annotation.RequiresApi
import androidx.annotation.StringRes
import androidx.media3.common.Player
import com.privateplayer.core.playback.AbLoopState
import com.privateplayer.core.playback.EngineMediaInfo
import com.privateplayer.core.playback.MediaChapter
import com.privateplayer.core.playback.MediaTrack
import com.privateplayer.core.playback.PlaybackDiagnostics
import com.privateplayer.core.playback.PlaybackEvent
import com.privateplayer.core.playback.PlaybackSnapshot
import com.privateplayer.core.playback.PlaybackSource
import com.privateplayer.core.playback.PlaybackStatus
import com.privateplayer.core.playback.VideoColorAdjustment
import com.privateplayer.core.playback.VideoTransform
import com.privateplayer.core.playback.session.QueueNavigationState
import com.privateplayer.core.playback.session.SessionMedia
import com.privateplayer.domain.model.AppSettings
import com.privateplayer.domain.model.GesturePreferences
import com.privateplayer.domain.model.HardwareDecoderMode
import com.privateplayer.domain.model.PlaybackPreferences
import com.privateplayer.domain.model.PlaybackSpeedLimits
import com.privateplayer.domain.model.SubtitlePreferences
import com.privateplayer.domain.model.SubtitleTextColor
import com.privateplayer.domain.model.Media
import com.privateplayer.domain.model.VideoAspect
import com.privateplayer.domain.repository.FileTreeRepository
import com.privateplayer.domain.repository.MediaFileLocator
import com.privateplayer.domain.repository.MediaRepository
import com.privateplayer.domain.repository.SettingsRepository
import com.privateplayer.domain.repository.SubtitleImportResult
import com.privateplayer.domain.repository.SubtitleStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

object PlayerRouteArgs {
    const val ARG_MEDIA_ID = "mediaId"
}

/** 媒体记录中表示“用户主动关闭字幕”的哨兵值；轨道 ID 均为数字，不会冲突。 */
internal const val SUBTITLE_OFF = "off"

/** 播放模式与领域层统一；保留包内别名以兼容既有调用。 */
typealias PlayMode = com.privateplayer.domain.model.PlayMode

data class QueueItem(
    val mediaId: Long,
    val path: String,
)

/** 播完当前条目后的会话动作；由播放模式与全局自动续播开关共同决定。 */
internal sealed interface EndedAction {
    data object Stop : EndedAction
    data object RepeatCurrent : EndedAction
    data class PlayIndex(val index: Int) : EndedAction
}

internal fun decideEndedAction(
    playMode: PlayMode,
    autoPlayNext: Boolean,
    queueSize: Int,
    queueIndex: Int,
    nextRandomIndex: () -> Int,
): EndedAction {
    if (queueSize <= 0) return EndedAction.Stop
    return when (playMode) {
        PlayMode.REPEAT_ONE -> EndedAction.RepeatCurrent
        PlayMode.SEQUENTIAL -> when {
            !autoPlayNext -> EndedAction.Stop
            queueIndex < queueSize - 1 -> EndedAction.PlayIndex(queueIndex + 1)
            else -> EndedAction.Stop
        }
        PlayMode.REPEAT_ALL -> EndedAction.PlayIndex(
            if (queueIndex in 0 until queueSize - 1) queueIndex + 1 else 0,
        )
        PlayMode.SHUFFLE -> EndedAction.PlayIndex(nextRandomIndex().coerceIn(0, queueSize - 1))
    }
}

internal fun persistPlayMode(
    scope: CoroutineScope,
    settingsRepository: SettingsRepository,
    mode: PlayMode,
    onError: (Exception) -> Unit,
) {
    scope.launch {
        try {
            settingsRepository.setPlayMode(mode)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            onError(error)
        }
    }
}

/** 睡眠定时预设档位。 */
enum class SleepTimerOption(@StringRes val labelRes: Int, val durationMinutes: Int?) {
    OFF(R.string.player_sleep_off, null),
    END_OF_EPISODE(R.string.player_sleep_end_of_episode, null),
    MIN_15(R.string.player_sleep_15m, 15),
    MIN_30(R.string.player_sleep_30m, 30),
    MIN_60(R.string.player_sleep_60m, 60),
}

/** 当前生效的睡眠定时状态。 */
sealed interface SleepTimerState {
    data object Off : SleepTimerState
    data object EndOfEpisode : SleepTimerState
    data class Countdown(val option: SleepTimerOption, val remainingSeconds: Long) : SleepTimerState
}

data class PlayerUiState(
    val isLoading: Boolean = true,
    val mediaId: Long = 0L,
    val title: String = "",
    val playback: PlaybackSnapshot = PlaybackSnapshot(),
    val surfaceHoldSpeed: Float? = null,
    val audioTracks: List<MediaTrack> = emptyList(),
    val subtitleTracks: List<MediaTrack> = emptyList(),
    val selectedAudioTrackId: String? = null,
    val selectedSubtitleTrackId: String? = null,
    val subtitleDelayMs: Long = 0L,
    val subtitleFileNames: List<String> = emptyList(),
    val engineLabel: String = "",
    val engineDetail: String = "",
    val mediaInfo: EngineMediaInfo? = null,
    val queue: List<QueueItem> = emptyList(),
    val queueIndex: Int = 0,
    val playMode: PlayMode = PlayMode.SEQUENTIAL,
    val sleepTimer: SleepTimerState = SleepTimerState.Off,
    val autoPlayNext: Boolean = true,
    val controlsVisible: Boolean = true,
    val locked: Boolean = false,
    val error: String? = null,
    val ended: Boolean = false,
    val playbackPrefs: PlaybackPreferences = PlaybackPreferences(),
    val gesturePrefs: GesturePreferences = GesturePreferences(),
    val subtitlePrefs: SubtitlePreferences = SubtitlePreferences(),
    val chapters: List<MediaChapter> = emptyList(),
    val secondarySubtitleTrackId: String? = null,
    val audioDelayMs: Long = 0L,
    /** 软件音量倍率：1.0 为原始响度，允许 0.5～2.0。 */
    val softwareVolume: Float = 1.0f,
    val videoTransform: VideoTransform = VideoTransform(),
    val videoColor: VideoColorAdjustment = VideoColorAdjustment(),
    /** 本次会话是否开启夜间护眼预设；仅临时叠加到画面与字幕，不写回持久化设置。 */
    val nightModeEnabled: Boolean = false,
    /** 当前已装载私有视频的本地文件路径，供进度预览抽帧使用；未装载时为 null。 */
    val mediaFilePath: String? = null,
    val deinterlace: Boolean = false,
    val abLoop: AbLoopState = AbLoopState(),
    val diagnostics: PlaybackDiagnostics = PlaybackDiagnostics(),
) {
    val hasNext: Boolean
        get() = when (playMode) {
            PlayMode.REPEAT_ALL, PlayMode.SHUFFLE -> queue.size > 1
            else -> queueIndex < queue.lastIndex
        }

    val hasPrevious: Boolean
        get() = when (playMode) {
            PlayMode.REPEAT_ALL -> queue.size > 1
            else -> queueIndex > 0
        }
}

/** 夜间护眼预设：在用户当前画面参数基础上叠加柔化偏移（亮度 -12、对比度 -8、饱和度 -10），不覆盖持久化设置。 */
internal fun applyNightModeColor(base: VideoColorAdjustment): VideoColorAdjustment = VideoColorAdjustment(
    brightness = (base.brightness - 12).coerceIn(-100, 100),
    contrast = (base.contrast - 8).coerceIn(-100, 100),
    saturation = (base.saturation - 10).coerceIn(-100, 100),
)

/** 夜间护眼字幕样式：仅当用户当前为高刺眼纯白字幕时临时切为护眼暖黄，保留字号/描边/位置不变。 */
internal fun applyNightModeSubtitle(base: SubtitlePreferences): SubtitlePreferences =
    if (base.textColor == SubtitleTextColor.WHITE) base.copy(textColor = SubtitleTextColor.YELLOW) else base

/** A 点规则：记录新 A；旧 B 不再位于 A 之后时清除。 */
internal fun updateAbLoopPointA(current: AbLoopState, positionMs: Long): AbLoopState = current.copy(
    pointAMs = positionMs,
    pointBMs = current.pointBMs?.takeIf { it > positionMs },
)

/** B 点规则：必须已有 A 且 B 位于 A 之后，否则保持原状态。 */
internal fun updateAbLoopPointB(current: AbLoopState, positionMs: Long): AbLoopState? {
    val pointA = current.pointAMs ?: return null
    if (positionMs <= pointA) return null
    return current.copy(pointBMs = positionMs)
}

/** 与 MediaSessionService 同生共死的播放业务；页面不拥有引擎。 */
internal class PlaybackSession(
    val engine: FocusPlaybackEngine,
    private val engineDetail: String,
    private val mediaRepository: MediaRepository,
    private val fileTreeRepository: FileTreeRepository,
    private val fileLocator: MediaFileLocator,
    private val subtitleStore: SubtitleStore,
    private val settingsRepository: SettingsRepository,
    private val saveProgress: (PlaybackProgress) -> Unit,
    private val saveSubtitleTrack: (mediaId: Long, trackId: String) -> Unit,
    private val saveSubtitleDelay: (mediaId: Long, delayMs: Long) -> Unit,
    private val awaitSubtitleWrites: suspend () -> Unit,
    private val scope: CoroutineScope,
    private val ioDispatcher: CoroutineDispatcher,
    private val context: Context,
) {
    @Volatile private var currentMedia: Media? = null
    /** 本会话内用户是否已主动选择播放模式；避免初始化装载覆盖刚选中的模式。 */
    @Volatile private var playModeChosen = false
    /** 本次装载是否已按媒体记录恢复过字幕选择。 */
    private var subtitleSelectionRestored = false
    private val firstSubtitleStyle = CompletableDeferred<Unit>()
    /** 夜间护眼开启前的用户画面色彩；手动调节色彩后清空，退出护眼时不再覆盖用户手调结果。 */
    private var nightModeBaseColor: VideoColorAdjustment? = null
    private val subtitleDelayLock = Any()
    private var requestedMediaId: Long? = null
    private var loadJob: Job? = null
    @Volatile private var loadStage = "尚未装载"
    private val progressStatsLock = Any()
    private val loadMetaLock = Any()
    @Volatile private var loadGeneration = 0L
    private val transitionMutex = Mutex()
    /** UI 请求的队列跳转是否在执行；受理判定在主线程，执行在切源门内。 */
    private val queueSwitchInFlight = java.util.concurrent.atomic.AtomicBoolean(false)
    private var handlingEnd = false
    private var watchedDeltaMs = 0L
    private var lastTickPosition = 0L
    private var progressJob: Job? = null
    private var pausedPersistJob: Job? = null
    private var sleepTimerJob: Job? = null
    /** 本次装载是否已经计过播放次数：每次装载只 +1，避免每 5 秒保存进度都累加。 */
    private var playCountRecorded = false
    private var hasPlayed = false
    private data class SpeedRequest(
        val ticket: Long, val speed: Float, val remote: Boolean = false,
        val restoreOnDiscard: Float? = null, var issued: Boolean = false,
    )
    private val speedLock = Any()
    private var nextTicket = 0L
    private val commandTickets = mutableMapOf<Int, Long>()
    private var pendingSpeed: SpeedRequest? = null
    private var speedBeforeTemporary: Float? = null
    private var speedPreview: SpeedPreview? = null
    private var lastIssuedSpeed = 1f
    private var requestedSpeed = 1.0f
    private val speedRequests = Channel<SpeedRequest>(Channel.CONFLATED)
    private val mutableMedia = MutableStateFlow<SessionMedia?>(null)
    val media: StateFlow<SessionMedia?> = mutableMedia

    private val audioDelayLock = Any()
    private val state = MutableStateFlow(
        PlayerUiState(
            isLoading = true,
            engineLabel = engine.backendLabel,
            engineDetail = engineDetail,
        ),
    )

    val uiState: StateFlow<PlayerUiState> = state

    fun diagnosticState(): String =
        "requestedMediaId=$requestedMediaId, currentMediaId=${currentMedia?.id}, " +
            "relativePath=${currentMedia?.relativePath}, thumbnailPath=${currentMedia?.thumbnailPath}, " +
            "loadActive=${loadJob?.isActive}, loadStage=$loadStage"

    /** 当前装载媒体相对文件树根的路径；供文件操作前判定播放引用，未装载时为 null。 */
    fun currentTreePath(): String? = currentMedia?.relativePath?.removePrefix("media/")

    init {
        scope.launch {
            state
                .map { QueueNavigationState(hasPrevious = it.hasPrevious, hasNext = it.hasNext) }
                .distinctUntilChanged()
                .collect { engine.updateQueueNavigation(it) }
        }
        observeEngine()
        scope.launch(ioDispatcher) {
            for (request in speedRequests) {
                transitionMutex.withLock { applySpeedRequest(request.ticket, request.speed) }
            }
        }
        observeSettings()
    }

    @Synchronized
    fun open(mediaId: Long, autoStart: Boolean = true) {
        if (currentMedia?.id == mediaId) {
            if (!autoStart) return
            when (engine.snapshot.value.status) {
                PlaybackStatus.PAUSED -> {
                    onCurrentMedia(Player.COMMAND_PLAY_PAUSE) {
                        if (engine.snapshot.value.status == PlaybackStatus.PAUSED) engine.play()
                    }
                    return
                }
                PlaybackStatus.ENDED -> {
                    onCurrentMedia(Player.COMMAND_PLAY_PAUSE) {
                        if (engine.snapshot.value.status == PlaybackStatus.ENDED) {
                            engine.seekTo(0L)
                            engine.play()
                        }
                    }
                    return
                }
                PlaybackStatus.ERROR -> Unit
                else -> {
                    if (requestedMediaId != mediaId) loadJob?.cancel()
                    requestedMediaId = mediaId
                    return
                }
            }
        }
        if (requestedMediaId == mediaId && loadJob?.isActive == true) return
        requestedMediaId = mediaId
        loadJob?.cancel()
        loadJob = scope.launch {
            try {
                transitionMutex.withLock { loadInitial(mediaId, autoStart) }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                reportError(error.message ?: context.getString(R.string.player_error_open_file))
            }
        }
        // 外部重新装载可能顶掉尚未执行的队列跳转，同步清除受理标记。
        queueSwitchInFlight.set(false)
    }

    /** 与切源共用门：旧媒体命令不能越过新的 load 作用于新媒体。 */
    suspend fun executeForMedia(expectedMediaId: Long, action: () -> Unit): Boolean =
        transitionMutex.withLock {
            if (mutableMedia.value?.mediaId != expectedMediaId || engine.snapshot.value.mediaId != expectedMediaId) {
                false
            } else {
                action()
                true
            }
        }

    /** 持有切源门执行动作；供测试串行化并发的切源请求，不改变门的语义。 */
    suspend fun <T> withTransitionGate(action: suspend () -> T): T = transitionMutex.withLock { action() }

    fun registerCommand(command: Int): Long = synchronized(speedLock) {
        (++nextTicket).also { commandTickets[command] = it }
    }

    fun isCommandCurrent(command: Int, ticket: Long): Boolean = synchronized(speedLock) {
        commandTickets[command] == ticket
    }

    private fun onCurrentMedia(command: Int? = null, action: () -> Unit) {
        val mediaId = currentMedia?.id ?: return
        val ticket = command?.let(::registerCommand)
        scope.launch {
            executeForMedia(mediaId) {
                if (command == null || (ticket != null && isCommandCurrent(command, ticket))) action()
            }
        }
    }

    private fun observeSettings() {
        scope.launch {
            var appliedStyle: SubtitlePreferences? = null
            try {
                // 上一会话关闭前提交的样式，必须赶在新引擎第一次读取 DataStore 之前落盘。
                awaitSubtitleWrites()
                settingsRepository.observeSettings().collect { settings ->
                    val first = appliedStyle == null
                    if (settings.subtitle != appliedStyle) {
                        applySubtitleStyle(settings.subtitle)
                        appliedStyle = settings.subtitle
                    }
                    state.update {
                        it.copy(
                            playbackPrefs = settings.playback,
                            gesturePrefs = settings.gesture,
                            subtitlePrefs = settings.subtitle,
                            autoPlayNext = settings.playback.autoPlayNext,
                            playMode = if (!playModeChosen && currentMedia == null) settings.playback.playMode else it.playMode,
                        )
                    }
                    if (first) firstSubtitleStyle.complete(Unit)
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                firstSubtitleStyle.completeExceptionally(error)
                reportError(error.message ?: context.getString(R.string.player_unknown_error))
            }
        }
    }

    private fun observeEngine() {
        scope.launch {
            engine.snapshot.collect { snapshot ->
                val media = currentMedia
                if (media == null || snapshot.mediaId != media.id) return@collect
                val previous = state.value.playback
                val purePlayingTick = previous.status == PlaybackStatus.PLAYING &&
                    snapshot.status == PlaybackStatus.PLAYING &&
                    previous.mediaId == snapshot.mediaId &&
                    previous.speed == snapshot.speed &&
                    previous.durationMs == snapshot.durationMs &&
                    snapshot.errorMessage == null
                if (purePlayingTick) {
                    // 高频纯进度帧不争抢切源锁，避免与加载、切集和系统命令互相排队。
                    hasPlayed = true
                    accumulateWatchedProgress(snapshot.positionMs, snapshot.speed)
                    state.update { it.copy(playback = snapshot) }
                    return@collect
                }
                transitionMutex.withLock {
                    if (snapshot.mediaId != currentMedia?.id) return@withLock
                    val before = state.value.playback
                    if (snapshot.status == PlaybackStatus.PLAYING) {
                        hasPlayed = true
                        accumulateWatchedProgress(snapshot.positionMs, snapshot.speed)
                    } else {
                        synchronized(progressStatsLock) { lastTickPosition = snapshot.positionMs }
                    }
                    state.update {
                        it.copy(
                            playback = snapshot,
                            ended = snapshot.status == PlaybackStatus.ENDED,
                            error = snapshot.errorMessage ?: it.error,
                            isLoading = snapshot.status == PlaybackStatus.LOADING,
                        )
                    }
                    synchronized(speedLock) {
                        if (snapshot === engine.snapshot.value) {
                            if (pendingSpeed?.let { it.issued && it.speed == snapshot.speed } == true) pendingSpeed = null
                            if (pendingSpeed == null && speedBeforeTemporary == null && speedPreview == null) {
                                requestedSpeed = snapshot.speed
                                lastIssuedSpeed = snapshot.speed
                            }
                        }
                    }
                    if (snapshot.status == PlaybackStatus.PLAYING) {
                        handlingEnd = false
                        pausedPersistJob?.cancel()
                        pausedPersistJob = null
                    }
                    if (before.status != PlaybackStatus.PLAYING && snapshot.status == PlaybackStatus.PLAYING) {
                        startProgressTicker()
                        val info = engine.mediaInfo()
                        state.update { it.copy(mediaInfo = info) }
                    }
                    if (snapshot.status != PlaybackStatus.PLAYING) {
                        progressJob?.cancel()
                        progressJob = null
                        if (snapshot.status == PlaybackStatus.PAUSED) {
                            if (before.status != PlaybackStatus.PAUSED) {
                                pausedPersistJob?.cancel()
                                pausedPersistJob = null
                                persistProgress()
                            } else if (snapshot.positionMs != before.positionMs) {
                                schedulePausedPersist()
                            }
                        }
                        if (snapshot.status == PlaybackStatus.ERROR && before.status != PlaybackStatus.ERROR) {
                            pausedPersistJob?.cancel()
                            pausedPersistJob = null
                            persistProgress()
                            engine.pause()
                        }
                    }
                }
            }
        }
        scope.launch {
            engine.audioTracks.collect { tracks ->
                state.update {
                    it.copy(
                        audioTracks = tracks,
                        selectedAudioTrackId = tracks.firstOrNull { track -> track.isDefault }?.id,
                    )
                }
            }
        }
        scope.launch {
            engine.chapters.collect { chapters ->
                state.update { it.copy(chapters = chapters) }
            }
        }
        scope.launch {
            engine.subtitleTracks.collect { tracks ->
                state.update {
                    it.copy(
                        subtitleTracks = tracks,
                        selectedSubtitleTrackId = tracks.firstOrNull { track -> track.isDefault }?.id,
                        secondarySubtitleTrackId = tracks.firstOrNull { track -> track.isSecondary }?.id,
                    )
                }
                restoreSubtitleSelection(tracks)
            }
        }
        scope.launch {
            engine.events.collect { event ->
                when (event) {
                    is PlaybackEvent.Ended -> handleEnded()
                    is PlaybackEvent.Failed -> {
                        if (engine.snapshot.value.mediaId == currentMedia?.id) {
                            state.update { it.copy(error = event.message) }
                        }
                    }
                    is PlaybackEvent.TrackChanged -> Unit
                }
            }
        }
    }

    private suspend fun loadInitial(mediaId: Long, autoStart: Boolean) {
        loadStage = "读取播放设置"
        val settings = settingsRepository.observeSettings().first()
        firstSubtitleStyle.await()
        loadStage = "读取媒体记录"
        val media = findMediaForPlayback(mediaId) ?: run {
            state.update { it.copy(isLoading = false, error = context.getString(R.string.player_error_media_missing)) }
            return
        }

        // 同目录队列改在起播后由后台协程异步构建，避免目录扫描阻塞首帧。
        state.update {
            it.copy(
                queue = emptyList(),
                queueIndex = 0,
                playMode = if (!playModeChosen && currentMedia == null) settings.playback.playMode else it.playMode,
                autoPlayNext = settings.playback.autoPlayNext,
            )
        }
        setSpeed(settings.playback.defaultSpeed)
        engine.setAspect(settings.playback.defaultAspect)
        playMedia(media, settings, autoStart = autoStart)
    }

    private suspend fun findMediaForPlayback(mediaId: Long): Media? {
        awaitSubtitleWrites()
        return mediaRepository.findById(mediaId)
    }

    private suspend fun buildQueue(media: Media): List<QueueItem> {
        val path = media.relativePath.removePrefix("media/")
        val directory = path.substringBeforeLast('/', "")
        val queue = fileTreeRepository.list(directory).mapNotNull {
            if (!it.isDirectory && it.isVideo) QueueItem(it.mediaId ?: 0L, it.path) else null
        }
        return if (queue.any { it.path == path || it.mediaId == media.id }) queue
        else queue + QueueItem(media.id, path)
    }

    /** 加载并播放指定媒体；队列与封面改为起播后异步补齐，优先冲向 loadfile 抢首帧。 */
    private suspend fun playMedia(media: Media, settings: AppSettings, autoStart: Boolean) {
        val generation = nextLoadGeneration()
        loadStage = "解析私有媒体文件"
        val retry = currentMedia?.id == media.id && engine.snapshot.value.status == PlaybackStatus.ERROR
        val retryPosition = engine.snapshot.value.positionMs.takeIf { retry && hasPlayed }
        val fileInfo = fileLocator.mediaFile(media.relativePath)
        if (!fileInfo.exists) {
            persistProgress()
            engine.stop()
            switchSpeedMedia(null)
            hasPlayed = false
            synchronized(subtitleDelayLock) {
                currentMedia = null
                state.update {
                    it.copy(
                        isLoading = false,
                        mediaId = media.id,
                        subtitleDelayMs = media.subtitleDelayMs.coerceIn(-MAX_SUBTITLE_DELAY_MS, MAX_SUBTITLE_DELAY_MS),
                        title = media.displayName,
                        mediaFilePath = null,
                        error = context.getString(R.string.player_error_file_missing, media.relativePath),
                    )
                }
            }
            return
        }
        val treePath = media.relativePath.removePrefix("media/")
        loadStage = "发现外挂及同目录字幕"
        val rawSubtitles = (subtitleStore.list(media.id).map { it.absolutePath } +
            fileTreeRepository.matchingSubtitles(treePath)).distinct()
        val subtitles = withContext(ioDispatcher) {
            rawSubtitles.map { fileLocator.prepareSubtitleForPlayback(it) }
        }
        val startPosition = retryPosition ?: settings.playback.progressMode.positionOnOpen(
            media.playbackPositionMs, media.durationMs,
        )
        val rememberedSubtitle = media.selectedSubtitleTrackId
        val source = PlaybackSource(
            mediaId = media.id,
            title = media.displayName,
            absolutePath = fileInfo.absolutePath,
            durationHintMs = media.durationMs,
            subtitleFiles = subtitles,
            preferredSubtitleTrackId = rememberedSubtitle?.takeIf { it != SUBTITLE_OFF },
            disableInitialSubtitle = rememberedSubtitle == SUBTITLE_OFF,
        )
        if (engine.snapshot.value.status != PlaybackStatus.ENDED) persistProgress()
        switchSpeedMedia(SessionMedia(
            mediaId = media.id,
            title = media.displayName.substringAfterLast('/').substringAfterLast('\\'),
            durationMs = media.durationMs,
        ))
        resetProgressStats(startPosition)
        if (!retry) {
            playCountRecorded = false
            hasPlayed = false
        }
        handlingEnd = false
        synchronized(subtitleDelayLock) {
            // 同片重试期间仍可收到微调；不能用切源开始时读到的旧记录覆盖它。
            val delay = if (currentMedia?.id == media.id) state.value.subtitleDelayMs
                else media.subtitleDelayMs.coerceIn(-MAX_SUBTITLE_DELAY_MS, MAX_SUBTITLE_DELAY_MS)
            val retained = state.value
            currentMedia = media
            subtitleSelectionRestored = false
            engine.setHardwareDecoderMode(settings.playback.hardwareDecoderMode)
            engine.setAudioDelay(0L)
            engine.setAbLoop(null, null)
            engine.selectSecondarySubtitleTrack(null)
            engine.setVolume(retained.softwareVolume)
            engine.setVideoTransform(retained.videoTransform)
            engine.setVideoColor(retained.videoColor)
            engine.setDeinterlace(retained.deinterlace)
            engine.setSubtitleDelay(delay)
            // 夜间护眼开启时切集后保持对新片应用护眼字幕样式。
            if (retained.nightModeEnabled) {
                engine.setSubtitleStyle(applyNightModeSubtitle(retained.subtitlePrefs))
            }
            state.update {
                it.copy(
                    isLoading = true,
                    playback = PlaybackSnapshot(
                        status = PlaybackStatus.LOADING,
                        positionMs = startPosition,
                        durationMs = media.durationMs.coerceAtLeast(0L),
                        playWhenReady = autoStart,
                        mediaId = media.id,
                    ),
                    audioTracks = emptyList(),
                    subtitleTracks = emptyList(),
                    selectedAudioTrackId = null,
                    selectedSubtitleTrackId = null,
                    secondarySubtitleTrackId = null,
                    subtitleDelayMs = delay,
                    audioDelayMs = 0L,
                    softwareVolume = retained.softwareVolume,
                    videoTransform = retained.videoTransform,
                    videoColor = retained.videoColor,
                    mediaFilePath = fileInfo.absolutePath,
                    deinterlace = retained.deinterlace,
                    abLoop = AbLoopState(),
                    chapters = emptyList(),
                    diagnostics = PlaybackDiagnostics(),
                    mediaInfo = null,
                    mediaId = media.id,
                    title = media.displayName,
                    subtitleFileNames = subtitles.map { path -> path.substringAfterLast('/') },
                    error = null,
                    ended = false,
                )
            }
        }
        try {
            withContext(ioDispatcher) {
                loadStage = "初始化唯一引擎"
                engine.initialize()
                loadStage = "装载媒体并取得音频焦点"
                engine.load(source, startPosition, autoStart)
                loadStage = "已提交原生装载"
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            engine.pause()
            state.update { it.copy(isLoading = false, error = error.message ?: context.getString(R.string.player_error_play_video)) }
            return
        }
        launchQueueLoad(media, generation)
        launchArtworkLoad(media, generation)
    }

    /** 起播后异步构建同目录队列；generation 不匹配时丢弃，避免旧加载串片改写当前队列。 */
    private fun launchQueueLoad(media: Media, generation: Long) {
        scope.launch(ioDispatcher) {
            val queue = try {
                buildQueue(media)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                synchronized(loadMetaLock) {
                    if (generation == loadGeneration) {
                        reportError(error.message ?: context.getString(R.string.player_error_open_file))
                    }
                }
                return@launch
            }
            val index = queue.indexOfFirst {
                it.mediaId == media.id || it.path == media.relativePath.removePrefix("media/")
            }.coerceAtLeast(0)
            synchronized(loadMetaLock) {
                if (generation == loadGeneration) {
                    state.update { it.copy(queue = queue, queueIndex = index) }
                }
            }
        }
    }

    /** 起播后异步读取会话封面；完成时若已切到下一次加载则丢弃。 */
    private fun launchArtworkLoad(media: Media, generation: Long) {
        scope.launch(ioDispatcher) {
            val artwork = readArtworkData(media)
            if (!isCurrentLoad(generation)) return@launch
            synchronized(speedLock) {
                if (!isCurrentLoad(generation)) return@launch
                val current = mutableMedia.value ?: return@launch
                if (current.mediaId == media.id) {
                    mutableMedia.value = current.copy(artworkData = artwork)
                }
            }
        }
    }

    private fun readArtworkData(media: Media): ByteArray? = runCatching {
        val file = fileLocator.thumbnailFile(media.thumbnailPath) ?: return@runCatching null
        val expectedLength = file.length()
        if (expectedLength <= 0L || expectedLength > MAX_ARTWORK_BYTES) return@runCatching null
        file.inputStream().use { input ->
            val bytes = ByteArray(expectedLength.toInt() + 1)
            var length = 0
            while (length < bytes.size) {
                val count = input.read(bytes, length, bytes.size - length)
                if (count < 0) break
                if (count == 0) continue
                length += count
            }
            if (length != expectedLength.toInt()) null else bytes.copyOf(length)
        }
    }.getOrNull()

    private fun nextLoadGeneration(): Long = synchronized(loadMetaLock) { ++loadGeneration }

    private fun isCurrentLoad(generation: Long): Boolean = synchronized(loadMetaLock) {
        generation == loadGeneration
    }

    /** 记录已观看增量；与 persistProgress 的清零点共用同一把锁，避免并发丢增量。 */
    private fun accumulateWatchedProgress(positionMs: Long, speed: Float) {
        synchronized(progressStatsLock) {
            if (lastTickPosition > 0 && positionMs > lastTickPosition) {
                val delta = (positionMs - lastTickPosition)
                    .coerceAtMost((speed * 1_000L).toLong() + 500L)
                watchedDeltaMs += delta
            }
            lastTickPosition = positionMs
        }
    }

    private fun resetProgressStats(startPosition: Long) {
        synchronized(progressStatsLock) {
            watchedDeltaMs = 0L
            lastTickPosition = startPosition
        }
    }

    private fun handleEnded() {
        // 只在当前媒体确实处于结束态时处理，避免上一段播放的迟到事件把刚跳转的媒体顶走。
        scope.launch {
            transitionMutex.withLock {
                if (engine.snapshot.value.status != PlaybackStatus.ENDED ||
                    engine.snapshot.value.mediaId != currentMedia?.id || handlingEnd
                ) return@withLock
                handlingEnd = true
                try {
                    persistProgress()
                    val settings = settingsRepository.observeSettings().first()
                    val stopForSleep = state.value.sleepTimer is SleepTimerState.EndOfEpisode
                    if (stopForSleep) {
                        sleepTimerJob?.cancel()
                        sleepTimerJob = null
                        state.update { it.copy(sleepTimer = SleepTimerState.Off) }
                    }
                    val queue = state.value.queue
                    val action = if (stopForSleep) {
                        EndedAction.Stop
                    } else {
                        decideEndedAction(
                            playMode = state.value.playMode,
                            autoPlayNext = settings.playback.autoPlayNext,
                            queueSize = queue.size,
                            queueIndex = state.value.queueIndex,
                            nextRandomIndex = ::randomIndex,
                        )
                    }
                    val continued = when (action) {
                        EndedAction.Stop -> false
                        EndedAction.RepeatCurrent -> {
                            engine.seekTo(0L)
                            engine.play()
                            true
                        }
                        is EndedAction.PlayIndex -> playQueueIndex(action.index, settings)
                    }
                    if (!continued) engine.pause()
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (error: Exception) {
                    engine.pause()
                    reportError(error.message ?: context.getString(R.string.player_error_auto_next))
                }
            }
        }
    }

    private fun randomIndex(): Int {
        val size = state.value.queue.size
        if (size <= 1) return 0
        var next = state.value.queueIndex
        while (next == state.value.queueIndex) next = (0 until size).random()
        return next
    }

    private suspend fun playQueueIndex(index: Int, settings: AppSettings): Boolean {
        val queue = state.value.queue
        if (index !in queue.indices) return false
        val target = queue[index]
        val mediaId = if (target.mediaId > 0L) target.mediaId else {
            try {
                fileTreeRepository.ensureMedia(target.path)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                state.update { it.copy(error = error.message ?: context.getString(R.string.player_error_open_file)) }
                return false
            }
        }
        val media = findMediaForPlayback(mediaId) ?: run {
            reportError(context.getString(R.string.player_error_file_gone))
            return false
        }
        state.update { it.copy(queueIndex = index) }
        playMedia(media, settings, autoStart = true)
        return true
    }

    // ------------------------------------------------------------- 对外操作


    fun playPause() = onCurrentMedia(Player.COMMAND_PLAY_PAUSE) {
        when (engine.snapshot.value.status) {
            PlaybackStatus.PLAYING -> engine.pause()
            PlaybackStatus.ENDED -> {
                engine.seekTo(0L)
                engine.play()
            }
            else -> engine.play()
        }
    }

    fun pauseForFailure() = onCurrentMedia(Player.COMMAND_PLAY_PAUSE) { engine.pause() }

    fun seekTo(positionMs: Long) = onCurrentMedia(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM) {
        engine.seekTo(positionMs, exact = !state.value.playbackPrefs.fastSeekEnabled)
    }

    fun seekBy(deltaMs: Long) = onCurrentMedia(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM) {
        val snapshot = engine.snapshot.value
        val target = (snapshot.positionMs + deltaMs)
            .coerceIn(0L, snapshot.durationMs.coerceAtLeast(0L))
        engine.seekTo(target, exact = !state.value.playbackPrefs.fastSeekEnabled)
    }

    private fun newSpeedRequestLocked(speed: Float, remote: Boolean = false, restoreOnDiscard: Float? = null): SpeedRequest {
        val request = SpeedRequest(++nextTicket, speed, remote, restoreOnDiscard)
        pendingSpeed = request
        requestedSpeed = speed
        return request
    }

    /** 切片或新命令接管时同时撤销旧手势的展示权；撤回基线仍由已有票据顺序保护。 */
    private fun withdrawSpeedGestureLocked(): Float? {
        speedPreview?.let {
            speedPreview = null
            it.revoke()
            return it.originalSpeed
        }
        val base = speedBeforeTemporary ?: return null
        speedBeforeTemporary = null
        state.update { it.copy(surfaceHoldSpeed = null) }
        return base
    }

    /** Media3 的新命令取得所有权；若在切片时被丢弃，还需撤回它接手的试播。 */
    fun registerSpeedRequest(speed: Float): Long = synchronized(speedLock) {
        val fallback = withdrawSpeedGestureLocked() ?: pendingSpeed?.takeUnless { it.issued }?.restoreOnDiscard
        newSpeedRequestLocked(speed.coerceIn(PlaybackSpeedLimits.MIN, PlaybackSpeedLimits.MAX), true, fallback).ticket
    }

    /** 已持有切源门；旧票据不能覆盖更新的手势或系统命令。 */
    fun applySpeedRequest(ticket: Long, speed: Float) {
        synchronized(speedLock) {
            val request = pendingSpeed?.takeIf { it.ticket == ticket && !it.issued && it.speed == speed } ?: return
            request.issued = true
            if (lastIssuedSpeed == speed) {
                if (engine.snapshot.value.speed == speed) pendingSpeed = null
                return
            }
            lastIssuedSpeed = speed
        }
        engine.setSpeedFromUi(speed)
    }

    fun discardSpeedRequest(ticket: Long) {
        synchronized(speedLock) {
            val request = pendingSpeed?.takeIf { it.ticket == ticket && !it.issued } ?: return
            pendingSpeed = null
            val restore = request.restoreOnDiscard
            if (restore != null) {
                speedRequests.trySend(newSpeedRequestLocked(restore))
            } else if (speedBeforeTemporary == null) {
                requestedSpeed = engine.snapshot.value.speed
            }
        }
    }

    /** 只在切源门内调用。先撤销旧手势再装载下一片，不让已送入 libmpv 的试播跨片。 */
    private fun switchSpeedMedia(next: SessionMedia?) {
        val request = synchronized(speedLock) {
            mutableMedia.value = next
            val rollback = withdrawSpeedGestureLocked() ?: pendingSpeed?.takeUnless { it.issued }?.restoreOnDiscard
            if (rollback != null) newSpeedRequestLocked(rollback) else pendingSpeed?.takeUnless { it.remote || it.issued }
        }
        if (request != null) applySpeedRequest(request.ticket, request.speed)
    }

    fun setSpeed(speed: Float) {
        if (!speed.isFinite()) return
        synchronized(speedLock) {
            withdrawSpeedGestureLocked()
            speedRequests.trySend(newSpeedRequestLocked(speed.coerceIn(PlaybackSpeedLimits.MIN, PlaybackSpeedLimits.MAX)))
        }
    }

    fun beginSpeedPreview(mediaId: Long): SpeedPreview? = synchronized(speedLock) {
        if (mutableMedia.value?.mediaId != mediaId || engine.snapshot.value.mediaId != mediaId ||
            speedBeforeTemporary != null || speedPreview != null
        ) return null
        SpeedPreview(requestedSpeed) { owner, speed, finished ->
            synchronized(speedLock) {
                if (speedPreview === owner) {
                    if (speed != null) speedRequests.trySend(newSpeedRequestLocked(speed))
                    if (finished) speedPreview = null
                }
            }
        }.also { speedPreview = it }
    }

    fun cancelSpeedPreview(): Unit = synchronized(speedLock) {
        val preview = speedPreview ?: return
        withdrawSpeedGestureLocked()
        if (requestedSpeed != preview.originalSpeed) speedRequests.trySend(newSpeedRequestLocked(preview.originalSpeed))
    }

    fun setAspect(aspect: VideoAspect) = engine.setAspect(aspect)

    fun applyHardwareDecoderMode(mode: HardwareDecoderMode) {
        engine.setHardwareDecoderMode(mode)
        state.update { it.copy(playbackPrefs = it.playbackPrefs.copy(hardwareDecoderMode = mode)) }
    }

    fun adjustAudioDelay(deltaMs: Long) {
        synchronized(audioDelayLock) {
            val previous = state.value.audioDelayMs
            val next = (previous + deltaMs.coerceIn(-MAX_AUDIO_DELAY_MS, MAX_AUDIO_DELAY_MS))
                .coerceIn(-MAX_AUDIO_DELAY_MS, MAX_AUDIO_DELAY_MS)
            if (next == previous) return
            engine.setAudioDelay(next)
            state.update { it.copy(audioDelayMs = next) }
        }
    }

    fun resetAudioDelay() {
        synchronized(audioDelayLock) {
            engine.setAudioDelay(0L)
            if (state.value.audioDelayMs != 0L) {
                state.update { it.copy(audioDelayMs = 0L) }
            }
        }
    }

    fun setSoftwareVolume(volume: Float) {
        if (!volume.isFinite()) return
        val bounded = volume.coerceIn(MIN_SOFTWARE_VOLUME, MAX_SOFTWARE_VOLUME)
        engine.setVolume(bounded)
        state.update { it.copy(softwareVolume = bounded) }
    }

    fun selectSecondarySubtitleTrack(trackId: String?) {
        val primary = state.value.selectedSubtitleTrackId
        val resolved = if (trackId != null && trackId == primary) null else trackId
        engine.selectSecondarySubtitleTrack(resolved)
        state.update { it.copy(secondarySubtitleTrackId = resolved) }
    }

    fun setSubtitleOutlineWidth(width: Int) {
        val bounded = width.coerceIn(MIN_SUBTITLE_OUTLINE_WIDTH, MAX_SUBTITLE_OUTLINE_WIDTH)
        val preferences = state.value.subtitlePrefs.copy(outlineWidth = bounded)
        applySubtitleStyle(preferences)
        state.update { it.copy(subtitlePrefs = preferences) }
    }

    fun setSubtitleShadowEnabled(enabled: Boolean) {
        val preferences = state.value.subtitlePrefs.copy(shadowEnabled = enabled)
        applySubtitleStyle(preferences)
        state.update { it.copy(subtitlePrefs = preferences) }
    }

    /** 向引擎发送字幕样式：夜间护眼开启时自动叠加护眼字幕，不修改用户持久化偏好。 */
    private fun applySubtitleStyle(preferences: SubtitlePreferences) {
        engine.setSubtitleStyle(
            if (state.value.nightModeEnabled) applyNightModeSubtitle(preferences) else preferences,
        )
    }

    /** 会话级夜间护眼开关：只作用于当前播放会话的引擎与状态，不写回任何持久化设置。 */
    fun setNightMode(enabled: Boolean) {
        val current = state.value
        if (enabled == current.nightModeEnabled) return
        if (enabled) {
            val baseColor = current.videoColor
            nightModeBaseColor = baseColor
            val nightColor = applyNightModeColor(baseColor)
            engine.setVideoColor(nightColor)
            engine.setSubtitleStyle(applyNightModeSubtitle(current.subtitlePrefs))
            state.update { it.copy(nightModeEnabled = true, videoColor = nightColor) }
        } else {
            val restoreColor = nightModeBaseColor
            nightModeBaseColor = null
            engine.setSubtitleStyle(current.subtitlePrefs)
            if (restoreColor != null) {
                engine.setVideoColor(restoreColor)
                state.update { it.copy(nightModeEnabled = false, videoColor = restoreColor) }
            } else {
                // 开启期间用户手动调过色彩：保留手调结果，只恢复字幕与开关状态。
                state.update { it.copy(nightModeEnabled = false) }
            }
        }
    }

    fun updateVideoTransform(transform: VideoTransform) {
        engine.setVideoTransform(transform)
        state.update { it.copy(videoTransform = transform) }
    }

    fun rotateVideo90() {
        val current = state.value.videoTransform
        val nextDegrees = ((current.rotateDegrees + 90) % 360 + 360) % 360
        updateVideoTransform(current.copy(rotateDegrees = nextDegrees))
    }

    fun toggleVideoMirror() {
        val current = state.value.videoTransform
        updateVideoTransform(current.copy(mirrorHorizontal = !current.mirrorHorizontal))
    }

    fun resetVideoTransform() = updateVideoTransform(VideoTransform())

    fun updateVideoColor(adjustment: VideoColorAdjustment) {
        if (state.value.nightModeEnabled) nightModeBaseColor = null
        engine.setVideoColor(adjustment)
        state.update { it.copy(videoColor = adjustment) }
    }

    fun resetVideoColor() = updateVideoColor(VideoColorAdjustment())

    fun setDeinterlace(enabled: Boolean) {
        engine.setDeinterlace(enabled)
        state.update { it.copy(deinterlace = enabled) }
    }

    fun setAbLoopPointA() {
        val positionMs = engine.snapshot.value.positionMs.coerceAtLeast(0L)
        val next = updateAbLoopPointA(state.value.abLoop, positionMs)
        state.update { it.copy(abLoop = next) }
        if (next.isActive) engine.setAbLoop(next.pointAMs, next.pointBMs) else engine.setAbLoop(null, null)
    }

    fun setAbLoopPointB() {
        val positionMs = engine.snapshot.value.positionMs.coerceAtLeast(0L)
        val next = updateAbLoopPointB(state.value.abLoop, positionMs) ?: return
        state.update { it.copy(abLoop = next) }
        engine.setAbLoop(next.pointAMs, next.pointBMs)
    }

    fun clearAbLoop() {
        state.update { it.copy(abLoop = AbLoopState()) }
        engine.setAbLoop(null, null)
    }

    fun stepFrame(forward: Boolean) = engine.stepFrame(forward)

    fun refreshDiagnostics() {
        val diagnostics = engine.diagnostics()
        state.update { it.copy(diagnostics = diagnostics) }
    }

    fun jumpToChapter(chapter: MediaChapter) = seekTo(chapter.startMs)

    fun captureScreenshot(onResult: (Result<String>) -> Unit) {
        scope.launch {
            val result = try {
                withContext(ioDispatcher) { performScreenshot() }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                Result.failure(error)
            }
            withContext(Dispatchers.Main.immediate) { onResult(result) }
        }
    }

    private suspend fun performScreenshot(): Result<String> {
        val fileName = "ZeroPlayer_${System.currentTimeMillis()}.png"
        val tempDir = File(context.cacheDir, "screenshots")
        if (!tempDir.exists() && !tempDir.mkdirs()) {
            return Result.failure(IOException(context.getString(R.string.player_error_screenshot)))
        }
        val tempFile = File(tempDir, fileName)
        try {
            val capture = engine.captureScreenshot(tempFile.absolutePath, includeSubtitles = true)
            val failure = capture.exceptionOrNull()
            if (failure != null) return Result.failure(failure)
            val returned = capture.getOrNull()?.takeIf { it.isNotBlank() }?.let(::File)
            val source = returned?.takeIf { it.isFile } ?: tempFile
            if (!source.isFile) {
                return Result.failure(IOException(context.getString(R.string.player_error_screenshot)))
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                return publishScreenshotToGallery(source, fileName)
            }
            val picturesDir = context.getExternalFilesDir(Environment.DIRECTORY_PICTURES)
                ?: return Result.failure(IOException(context.getString(R.string.player_error_screenshot)))
            if (!picturesDir.exists() && !picturesDir.mkdirs()) {
                return Result.failure(IOException(context.getString(R.string.player_error_screenshot)))
            }
            val target = File(picturesDir, fileName)
            if (source.canonicalPath != target.canonicalPath) {
                source.copyTo(target, overwrite = true)
            }
            return Result.success(fileName)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            return Result.failure(error)
        } finally {
            tempFile.delete()
        }
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun publishScreenshotToGallery(source: File, fileName: String): Result<String> {
        val resolver = context.contentResolver
        val pending = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
            put(MediaStore.MediaColumns.MIME_TYPE, "image/png")
            put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/ZeroPlayer")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, pending)
            ?: return Result.failure(IOException(context.getString(R.string.player_error_screenshot)))
        return try {
            val output = resolver.openOutputStream(uri)
                ?: throw IOException(context.getString(R.string.player_error_screenshot))
            output.use { stream ->
                source.inputStream().use { input -> input.copyTo(stream) }
            }
            val completed = ContentValues().apply {
                put(MediaStore.MediaColumns.IS_PENDING, 0)
            }
            resolver.update(uri, completed, null, null)
            Result.success(fileName)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            runCatching { resolver.delete(uri, null, null) }
            Result.failure(error)
        }
    }

    fun selectAudioTrack(trackId: String?) = onCurrentMedia { engine.selectAudioTrack(trackId) }

    /** 用户切换字幕时记住选择：经应用级字幕写入队列落盘，切字幕秒退或切集不丢记忆。 */
    fun selectSubtitleTrack(trackId: String?) {
        onCurrentMedia {
            engine.selectSubtitleTrack(trackId)
            val mediaId = currentMedia?.id ?: return@onCurrentMedia
            saveSubtitleTrack(mediaId, trackId ?: SUBTITLE_OFF)
        }
    }

    /** 首次拿到字幕轨时恢复该视频上次的选择；轨道已不存在则保持文件默认。 */
    private fun restoreSubtitleSelection(tracks: List<MediaTrack>) {
        if (subtitleSelectionRestored || tracks.isEmpty()) return
        val media = currentMedia ?: return
        subtitleSelectionRestored = true
        val remembered = media.selectedSubtitleTrackId ?: return
        if (remembered == SUBTITLE_OFF) {
            engine.selectSubtitleTrack(null)
        } else if (tracks.any { it.id == remembered }) {
            engine.selectSubtitleTrack(remembered)
        }
    }

    /** 播放过程中直接导入外挂字幕并立刻选中，无需退出播放器。 */
    fun importExternalSubtitle(uri: String, onMessage: (String) -> Unit) {
        val mediaId = currentMedia?.id ?: return
        scope.launch {
            val result = withContext(ioDispatcher) { subtitleStore.importAndLocate(mediaId, uri) }
            when (result) {
                is SubtitleImportResult.Imported -> {
                    val playablePath = withContext(ioDispatcher) {
                        fileLocator.prepareSubtitleForPlayback(result.file.absolutePath)
                    }
                    transitionMutex.withLock {
                        if (currentMedia?.id == mediaId) {
                            engine.addExternalSubtitle(playablePath, select = true)
                            state.update {
                                it.copy(subtitleFileNames = (it.subtitleFileNames + result.file.name).distinct())
                            }
                            engine.subtitleTracks.value.firstOrNull { it.isDefault }?.id?.let { selectedId ->
                                saveSubtitleTrack(mediaId, selectedId)
                            }
                        }
                    }
                    withContext(Dispatchers.Main.immediate) {
                        onMessage(context.getString(R.string.player_subtitle_import_success, result.file.name))
                    }
                }
                is SubtitleImportResult.Failure -> {
                    withContext(Dispatchers.Main.immediate) {
                        onMessage(context.getString(R.string.player_subtitle_import_failed, result.message))
                    }
                }
            }
        }
    }

    /** 拖动字幕外观滑块时即时预览到引擎，不写 DataStore。 */
    fun previewSubtitleStyle(preferences: SubtitlePreferences) {
        applySubtitleStyle(preferences)
    }

    /** 设置睡眠定时：支持按分钟倒计时或播完本集自动暂停。 */
    fun setSleepTimer(option: SleepTimerOption, onExpired: (() -> Unit)? = null) {
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        when (option) {
            SleepTimerOption.OFF -> state.update { it.copy(sleepTimer = SleepTimerState.Off) }
            SleepTimerOption.END_OF_EPISODE -> state.update { it.copy(sleepTimer = SleepTimerState.EndOfEpisode) }
            else -> {
                val totalSeconds = (option.durationMinutes ?: return) * 60L
                state.update { it.copy(sleepTimer = SleepTimerState.Countdown(option, totalSeconds)) }
                sleepTimerJob = scope.launch {
                    var remaining = totalSeconds
                    while (remaining > 0L) {
                        delay(1_000L)
                        remaining--
                        state.update { it.copy(sleepTimer = SleepTimerState.Countdown(option, remaining)) }
                    }
                    state.update { it.copy(sleepTimer = SleepTimerState.Off) }
                    engine.pause()
                    withContext(Dispatchers.Main.immediate) { onExpired?.invoke() }
                }
            }
        }
    }

    fun adjustSubtitleDelay(mediaId: Long, deltaMs: Long) = changeSubtitleDelay(mediaId) { previous ->
        previous + deltaMs.coerceIn(-MAX_SUBTITLE_DELAY_MS - previous, MAX_SUBTITLE_DELAY_MS - previous)
    }

    fun resetSubtitleDelay(mediaId: Long) = changeSubtitleDelay(mediaId) { 0L }

    private inline fun changeSubtitleDelay(mediaId: Long, change: (Long) -> Long) {
        synchronized(subtitleDelayLock) {
            val displayed = state.value
            if (mediaId != displayed.mediaId || mediaId != currentMedia?.id) return
            val delay = change(displayed.subtitleDelayMs)
            if (delay == displayed.subtitleDelayMs) return
            saveSubtitleDelay(mediaId, delay)
            engine.setSubtitleDelay(delay)
            state.update { it.copy(subtitleDelayMs = delay) }
        }
    }

    fun toggleControls() {
        if (state.value.locked) return
        state.update { it.copy(controlsVisible = !it.controlsVisible) }
    }

    fun setControlsVisible(visible: Boolean) {
        if (state.value.locked && visible) return
        state.update { it.copy(controlsVisible = visible) }
    }

    fun toggleLock() {
        state.update {
            if (it.locked) {
                it.copy(locked = false, controlsVisible = true)
            } else {
                it.copy(locked = true, controlsVisible = false)
            }
        }
    }

    fun setPlayMode(mode: PlayMode) {
        playModeChosen = true
        state.update { it.copy(playMode = mode) }
        persistPlayMode(scope, settingsRepository, mode) { error ->
            reportError(
                context.getString(
                    R.string.player_error_save_play_mode,
                    error.message ?: context.getString(R.string.player_unknown_error),
                ),
            )
        }
    }

    fun playNext() {
        scope.launch {
            transitionMutex.withLock {
                val settings = settingsRepository.observeSettings().first()
                val snapshot = state.value
                when (snapshot.playMode) {
                    PlayMode.SHUFFLE -> if (snapshot.queue.size > 1) playQueueIndex(randomIndex(), settings)
                    PlayMode.REPEAT_ALL -> if (snapshot.queue.size > 1) {
                        playQueueIndex((snapshot.queueIndex + 1) % snapshot.queue.size, settings)
                    }
                    else -> if (snapshot.queueIndex < snapshot.queue.lastIndex) {
                        playQueueIndex(snapshot.queueIndex + 1, settings)
                    }
                }
                Unit
            }
        }
    }

    fun playPrevious() {
        scope.launch {
            transitionMutex.withLock {
                val settings = settingsRepository.observeSettings().first()
                val snapshot = state.value
                when {
                    snapshot.queueIndex > 0 -> playQueueIndex(snapshot.queueIndex - 1, settings)
                    snapshot.playMode == PlayMode.REPEAT_ALL && snapshot.queue.size > 1 ->
                        playQueueIndex(snapshot.queue.lastIndex, settings)
                }
                Unit
            }
        }
    }

    /**
     * UI 请求播放队列中的指定条目（受控跳转入口）。
     *
     * 只表达意图：受理判定在主线程同步完成（空队列/越界/重复目标/切换中均为
     * 无操作），真实切换经与 playNext/playPrevious 相同的切源门执行，
     * 不向 UI 暴露可变的 queueIndex。
     */
    fun playQueueItem(index: Int) {
        val snapshot = state.value
        val target = snapshot.queue.getOrNull(index) ?: return
        if (!QueueSelection.shouldAccept(
                index = index,
                queueSize = snapshot.queue.size,
                currentIndex = snapshot.queueIndex,
                targetMediaId = target.mediaId,
                currentMediaId = snapshot.mediaId,
                switchInFlight = queueSwitchInFlight.get(),
            )
        ) return
        if (!queueSwitchInFlight.compareAndSet(false, true)) return
        scope.launch {
            try {
                transitionMutex.withLock {
                    val settings = settingsRepository.observeSettings().first()
                    playQueueIndex(index, settings)
                }
            } finally {
                queueSwitchInFlight.set(false)
            }
        }
    }


    /** 长按临时倍速：按下提高倍速，松开恢复。 */
    fun beginTemporarySpeed(multiplier: Float) {
        if (!multiplier.isFinite()) return
        synchronized(speedLock) {
            if (speedBeforeTemporary != null || speedPreview != null) return
            speedBeforeTemporary = requestedSpeed
            val speed = multiplier.coerceIn(PlaybackSpeedLimits.MIN_TEMPORARY, PlaybackSpeedLimits.MAX)
            state.update { it.copy(surfaceHoldSpeed = speed) }
            speedRequests.trySend(newSpeedRequestLocked(speed))
        }
    }

    fun endTemporarySpeed() {
        synchronized(speedLock) {
            val previous = speedBeforeTemporary ?: return
            withdrawSpeedGestureLocked()
            speedRequests.trySend(newSpeedRequestLocked(previous))
        }
    }

    fun consumeError() {
        state.update { it.copy(error = null) }
    }

    // ------------------------------------------------------------- 进度持久化

    private fun schedulePausedPersist() {
        pausedPersistJob?.cancel()
        pausedPersistJob = scope.launch {
            delay(PAUSED_PERSIST_DEBOUNCE_MS)
            transitionMutex.withLock { persistProgress() }
        }
    }

    private fun startProgressTicker() {
        progressJob?.cancel()
        progressJob = scope.launch {
            while (isActive) {
                delay(PROGRESS_SAVE_INTERVAL_MS)
                transitionMutex.withLock { persistProgress() }
            }
        }
    }

    private fun persistProgress() {
        val media = currentMedia ?: return
        val snapshot = engine.snapshot.value
        if (!hasPlayed || snapshot.mediaId != media.id) return
        val watched = synchronized(progressStatsLock) {
            val pending = watchedDeltaMs
            watchedDeltaMs = 0L
            pending
        }
        // 片尾后关闭会话也会保存；最后一帧的时间戳可能早于容器时长。
        val position = if (snapshot.status == PlaybackStatus.ENDED && snapshot.durationMs > 0L) {
            snapshot.durationMs
        } else {
            snapshot.positionMs
        }
        val playIncrement = if (!playCountRecorded) 1 else 0
        if (playIncrement > 0) playCountRecorded = true
        saveProgress(PlaybackProgress(media.id, position, snapshot.durationMs, watched, playIncrement))
    }

    fun reportError(message: String) {
        state.update { it.copy(isLoading = false, error = message) }
    }

    /** 与切源及外部命令串行；完成持久化入队后才销毁唯一原生引擎。 */
    suspend fun closeAndRelease() = transitionMutex.withLock {
        synchronized(loadMetaLock) { loadGeneration++ }
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        pausedPersistJob?.cancel()
        pausedPersistJob = null
        persistProgress()
        mutableMedia.value = null
        engine.updateQueueNavigation(QueueNavigationState(hasPrevious = false, hasNext = false))
        synchronized(speedLock) { withdrawSpeedGestureLocked() }
        speedRequests.close()
        engine.pause()
        engine.release()
    }

    companion object {
        private const val PROGRESS_SAVE_INTERVAL_MS = 5_000L
        private const val PAUSED_PERSIST_DEBOUNCE_MS = 350L
        private const val MAX_SUBTITLE_DELAY_MS = 60_000L
        private const val MAX_ARTWORK_BYTES = 256 * 1024
        private const val MAX_AUDIO_DELAY_MS = 5_000L
        private const val MIN_SOFTWARE_VOLUME = 0.5f
        private const val MAX_SOFTWARE_VOLUME = 2.0f
        internal const val MIN_SUBTITLE_OUTLINE_WIDTH = 0
        internal const val MAX_SUBTITLE_OUTLINE_WIDTH = 6
    }
}
