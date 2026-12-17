package com.privateplayer.core.playback.mpv

import android.content.Context
import android.os.SystemClock
import android.view.Surface
import com.privateplayer.core.playback.EngineMediaInfo
import com.privateplayer.core.playback.MediaChapter
import com.privateplayer.core.playback.MediaTrack
import com.privateplayer.core.playback.PlaybackDiagnostics
import com.privateplayer.core.playback.PlaybackEngine
import com.privateplayer.core.playback.PlaybackEvent
import com.privateplayer.core.playback.PlaybackSnapshot
import com.privateplayer.core.playback.PlaybackSource
import com.privateplayer.core.playback.PlaybackStatus
import com.privateplayer.core.playback.TrackKind
import com.privateplayer.core.playback.VideoColorAdjustment
import com.privateplayer.core.playback.VideoTransform
import com.privateplayer.domain.model.HardwareDecoderMode
import com.privateplayer.domain.model.PlaybackSpeedLimits
import com.privateplayer.domain.model.SubtitlePreferences
import com.privateplayer.domain.model.VideoAspect
import dev.jdtech.mpv.MPVLib
import java.io.File
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * libmpv 播放引擎。只接受导入到应用私有目录的媒体与字幕。
 * JNI 回调线程只入队；所有播放器访问和状态变更由同一把锁保护。
 */
class MpvPlaybackEngine(context: Context) : PlaybackEngine {
    private val appContext = context.applicationContext
    /** 串行化创建及销毁，销毁时不持有供 JNI 回调消费使用的状态锁。 */
    private val lifecycleLock = Any()
    private val lock = Any()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val nativeMessages = Channel<NativeMessage>(Channel.UNLIMITED)
    private val _snapshot = MutableStateFlow(PlaybackSnapshot())
    private val _audioTracks = MutableStateFlow<List<MediaTrack>>(emptyList())
    private val _subtitleTracks = MutableStateFlow<List<MediaTrack>>(emptyList())
    private val _chapters = MutableStateFlow<List<MediaChapter>>(emptyList())
    private val _events = MutableSharedFlow<PlaybackEvent>(extraBufferCapacity = 32)

    override val snapshot: StateFlow<PlaybackSnapshot> = _snapshot.asStateFlow()
    override val audioTracks: StateFlow<List<MediaTrack>> = _audioTracks.asStateFlow()
    override val subtitleTracks: StateFlow<List<MediaTrack>> = _subtitleTracks.asStateFlow()
    override val chapters: StateFlow<List<MediaChapter>> = _chapters.asStateFlow()
    override val events: Flow<PlaybackEvent> = _events.asSharedFlow()
    override val backendLabel: String = "libmpv"

    private var player: MPVLib? = null
    /** destroy 失败时保留引用，仅允许再次尝试释放，不允许重新使用。 */
    private var pendingDestroy: MPVLib? = null
    private var released = false
    /** 回调线程读取，避免上一轮已入队的事件覆盖新的播放请求。 */
    @Volatile private var generation = 0L
    private var surface: Surface? = null
    private var surfaceAttached = false
    /** 已绑定原生引用且渲染参数设置成功，区别于部分失败的绑定。 */
    private var surfaceReady = false
    private var surfaceWidth = 0
    private var surfaceHeight = 0
    private var source: LocalSource? = null
    private var fileStarted = false
    private var fileLoaded = false
    private var playbackRestarted = false
    private var desiredPaused = true
    private var requestedSpeed = 1.0f
    private var requestedVolume = 1.0f
    private var requestedAspect = VideoAspect.FIT
    private var requestedSubtitleDelayMs = 0L
    private var requestedSubtitleStyle = SubtitlePreferences()
    private var requestedHwdecMode = HardwareDecoderMode.AUTO
    private var requestedAudioDelayMs = 0L
    private var requestedTransform = VideoTransform()
    private var requestedColor = VideoColorAdjustment()
    private var requestedDeinterlace = false
    private lateinit var subtitleStyle: MpvSubtitleStyle
    private var scaletempoActive = false

    // 增量缓存由 JNI 回调直接推送的属性值，避免高频回调触发全量同步 getProperty* 风暴。
    private var observedSpeed = 1.0f
    private var observedVolume = 1.0f
    private var observedPositionMs = 0L
    private var observedDurationMs = 0L
    private var observedBufferedMs = 0L
    private var observedPaused: Boolean? = null
    private var observedEof = false
    private var lastProgressEmitAt = 0L

    private val observer = object : MPVLib.EventObserver {
        override fun eventProperty(property: String) {
            nativeMessages.trySend(NativeMessage.Property(property, null, generation))
        }

        override fun eventProperty(property: String, value: Long) {
            nativeMessages.trySend(NativeMessage.Property(property, value, generation))
        }

        override fun eventProperty(property: String, value: Double) {
            nativeMessages.trySend(NativeMessage.Property(property, value, generation))
        }

        override fun eventProperty(property: String, value: Boolean) {
            nativeMessages.trySend(NativeMessage.Property(property, value, generation))
        }

        override fun eventProperty(property: String, value: String) {
            nativeMessages.trySend(NativeMessage.Property(property, value, generation))
        }

        override fun event(eventId: Int) {
            nativeMessages.trySend(NativeMessage.Event(eventId, generation))
        }

        override fun eventEndFile(reason: Int, errorCode: Int, errorText: String?) {
            nativeMessages.trySend(NativeMessage.EndFile(reason, errorCode, errorText, generation))
        }
    }

    init {
        scope.launch {
            for (first in nativeMessages) {
                synchronized(lock) {
                    val current = player
                    if (!released && current != null) {
                        var snapshotDirty = false
                        var urgentEmit = false
                        var tracksDirty = false
                        var next: NativeMessage? = first
                        var drained = 0
                        while (next != null) {
                            if (next.generation == generation) {
                                try {
                                    when (handleNativeMessage(current, next)) {
                                        MessageImpact.NONE -> Unit
                                        MessageImpact.PROGRESS -> snapshotDirty = true
                                        MessageImpact.URGENT -> {
                                            snapshotDirty = true
                                            urgentEmit = true
                                        }
                                        MessageImpact.TRACKS -> tracksDirty = true
                                    }
                                } catch (error: Exception) {
                                    failLocked("处理 libmpv 事件失败：${error.detail()}")
                                    snapshotDirty = false
                                    urgentEmit = false
                                    tracksDirty = false
                                    break
                                } catch (error: LinkageError) {
                                    failLocked("处理 libmpv 事件失败：${error.detail()}")
                                    snapshotDirty = false
                                    urgentEmit = false
                                    tracksDirty = false
                                    break
                                }
                            }
                            if (++drained >= MAX_DRAIN_BATCH) break
                            next = nativeMessages.tryReceive().getOrNull()
                        }
                        if (!released && player === current) {
                            try {
                                if (tracksDirty && fileLoaded) refreshTracksLocked(current)
                                if (snapshotDirty) emitObservedSnapshotLocked(force = urgentEmit)
                            } catch (error: Exception) {
                                failLocked("处理 libmpv 事件失败：${error.detail()}")
                            } catch (error: LinkageError) {
                                failLocked("处理 libmpv 事件失败：${error.detail()}")
                            }
                        }
                    }
                }
            }
        }
    }

    override suspend fun initialize() {
        synchronized(lifecycleLock) {
            var created: MPVLib? = null
            try {
                synchronized(lock) {
                    check(!released) { "播放引擎已释放" }
                    if (player != null) return
                    generation++
                    val instance = MPVLib.create(appContext) ?: error("无法创建 libmpv 实例")
                    created = instance
                    instance.addObserver(observer)
                    configure(instance)
                    instance.init()
                    observe(instance)
                    instance.setPropertyDouble("speed", requestedSpeed.toDouble())
                    instance.setPropertyDouble("volume", requestedVolume.toDouble() * 100.0)
                    instance.setPropertyDouble("sub-delay", requestedSubtitleDelayMs / 1000.0)
                    instance.setPropertyDouble("audio-delay", requestedAudioDelayMs / 1000.0)
                    applyVideoTransform(instance, requestedTransform)
                    applyVideoColor(instance, requestedColor)
                    instance.setPropertyString("deinterlace", if (requestedDeinterlace) "yes" else "no")
                    subtitleStyle = MpvSubtitleStyle()
                    subtitleStyle.apply(instance, requestedSubtitleStyle, null)
                    applyAspect(instance, requestedAspect)
                    surface?.let { attachLocked(instance, it) }
                    player = instance
                    _snapshot.value = _snapshot.value.copy(
                        status = PlaybackStatus.IDLE,
                        aspect = requestedAspect,
                        errorMessage = null,
                    )
                }
            } catch (error: Throwable) {
                if (error !is Exception && error !is LinkageError) throw error
                // destroy 会等待 JNI 事件线程退出，不能在持有状态锁时调用。
                created?.removeObserver(observer)
                try {
                    created?.destroy()
                } catch (_: Exception) {
                    // 保留初始化时的原始错误。
                } catch (_: LinkageError) {
                    // 保留初始化时的原始错误。
                }
                val message = "libmpv 初始化失败：${error.detail()}"
                synchronized(lock) {
                    surfaceAttached = false
                    surfaceReady = false
                    if (!released) failLocked(message)
                }
                throw IllegalStateException(message, error)
            }
        }
    }

    override fun attachSurface(surface: Surface?) {
        synchronized(lock) {
            if (released) return
            if (this.surface === surface &&
                (player == null || (surface == null && !surfaceAttached) || (surface != null && surfaceReady))
            ) return
            try {
                val instance = player
                if (instance != null && surfaceAttached) detachLocked(instance)
                if (this.surface !== surface) {
                    surfaceWidth = 0
                    surfaceHeight = 0
                }
                this.surface = surface
                if (surface != null && instance != null) attachLocked(instance, surface)
            } catch (error: Throwable) {
                if (error !is Exception && error !is LinkageError) throw error
                val message = "Surface 切换失败：${error.detail()}"
                failLocked(message)
                throw IllegalStateException(message, error)
            }
        }
    }

    override fun resizeSurface(width: Int, height: Int) {
        synchronized(lock) {
            if (released || width <= 0 || height <= 0) return
            if (width == surfaceWidth && height == surfaceHeight) return
            val instance = player
            if (instance != null && surfaceAttached) {
                try {
                    instance.setPropertyString("android-surface-size", "${width}x$height")
                    // android-surface-size 让 VO 重配 EGL 缓冲。暂停时没有后续解码帧，
                    // 只在新 Surface 首次定尺寸或尺寸确实变化时补交当前帧。
                    // 相对 0 由 mpv 按真实播放时钟解析，不会拿 UI 的旧进度覆盖待执行跳转。
                    if (fileLoaded && playbackRestarted && desiredPaused &&
                        instance.getPropertyBoolean("pause") == true &&
                        instance.getPropertyBoolean("seeking") == false &&
                        instance.getPropertyBoolean("eof-reached") == false
                    ) {
                        instance.command(arrayOf("seek", "0", "relative+exact"))
                    }
                } catch (error: Throwable) {
                    if (error !is Exception && error !is LinkageError) throw error
                    val message = "更新 Surface 尺寸失败：${error.detail()}"
                    failLocked(message)
                    throw IllegalStateException(message, error)
                }
            }
            surfaceWidth = width
            surfaceHeight = height
        }
    }

    override fun diagnostics(): PlaybackDiagnostics = synchronized(lock) {
        val instance = player ?: return@synchronized PlaybackDiagnostics()
        try {
            PlaybackDiagnostics(
                engineVersion = safePropertyString(instance, "mpv-version"),
                hwdecCurrent = safePropertyString(instance, "hwdec-current"),
                videoDecoder = safePropertyString(instance, "current-tracks/video/decoder"),
                videoCodec = safePropertyString(instance, "current-tracks/video/codec"),
                audioCodec = safePropertyString(instance, "current-tracks/audio/codec"),
                videoFps = safePropertyDouble(instance, "estimated-vf-fps")
                    ?: safePropertyDouble(instance, "container-fps"),
                frameDropCount = safePropertyInt(instance, "frame-drop-count"),
                pixelFormat = safePropertyString(instance, "video-params/pixelformat"),
                videoBitrate = safePropertyDouble(instance, "video-bitrate")?.toLong()?.takeIf { it > 0L },
                audioSampleRate = safePropertyInt(instance, "audio-params/samplerate"),
                audioChannels = safePropertyInt(instance, "audio-params/channel-count"),
                width = safePropertyInt(instance, "video-params/w"),
                height = safePropertyInt(instance, "video-params/h"),
            )
        } catch (error: Exception) {
            failLocked("读取 libmpv 诊断失败：${error.detail()}")
            PlaybackDiagnostics()
        } catch (error: LinkageError) {
            failLocked("读取 libmpv 诊断失败：${error.detail()}")
            PlaybackDiagnostics()
        }
    }

    override suspend fun load(source: PlaybackSource, startPositionMs: Long, autoPlay: Boolean) {
        try {
            val hintDuration = source.durationHintMs.coerceAtLeast(0L)
            val initialPosition = startPositionMs.coerceAtLeast(0L).let {
                if (hintDuration > 0L) it.coerceAtMost(hintDuration) else it
            }
            val local = LocalSource(
                path = privateFile(source.absolutePath, "媒体", File(appContext.filesDir, "media")),
                subtitles = source.subtitleFiles.map {
                    privateFile(
                        it,
                        "字幕",
                        File(appContext.filesDir, "subtitles"),
                        File(appContext.filesDir, "media"),
                        File(appContext.cacheDir, SUBTITLE_UTF8_CACHE_DIR),
                    )
                },
                startPositionMs = initialPosition,
                preferredSubtitleTrackId = source.preferredSubtitleTrackId,
                disableInitialSubtitle = source.disableInitialSubtitle,
            )
            synchronized(lock) {
                check(!released) { "播放引擎已释放" }
                val instance = checkNotNull(player) { "播放引擎尚未初始化" }
                generation++
                this.source = local
                fileStarted = false
                fileLoaded = false
                playbackRestarted = false
                desiredPaused = !autoPlay
                observedPositionMs = initialPosition
                observedDurationMs = hintDuration
                observedBufferedMs = 0L
                observedPaused = true
                observedEof = false
                lastProgressEmitAt = 0L
                requestedAudioDelayMs = 0L
                _audioTracks.value = emptyList()
                _subtitleTracks.value = emptyList()
                _chapters.value = emptyList()
                instance.setPropertyDouble("audio-delay", 0.0)
                instance.setPropertyString("secondary-sid", "no")
                instance.setPropertyString("ab-loop-a", "no")
                instance.setPropertyString("ab-loop-b", "no")
                _snapshot.value = _snapshot.value.copy(
                    status = PlaybackStatus.LOADING,
                    mediaId = source.mediaId,
                    playWhenReady = autoPlay,
                    positionMs = initialPosition,
                    durationMs = hintDuration,
                    bufferedMs = 0L,
                    errorMessage = null,
                )
                // 初始断点属于本次 loadfile；不能先启动零秒处，再用 FILE_LOADED 的异步 seek 补救。
                // 新文件的默认轨由解复用器选定，在获知 codec 前不沿用上一轨的 ASS 覆盖。
                subtitleStyle.apply(instance, requestedSubtitleStyle, null)
                // 换片且当前为常速时静默卸载变速滤镜，避免新片起播时带着无用的重采样滤镜。
                unloadScaletempoIfUnityLocked(instance)
                instance.setPropertyBoolean("pause", true)
                loadFileAt(instance, local)
            }
        } catch (error: Exception) {
            val message = "加载媒体失败：${error.detail()}"
            synchronized(lock) {
                if (!released) {
                    _snapshot.value = _snapshot.value.copy(mediaId = source.mediaId)
                    stopAfterLoadFailureLocked()
                    failLocked(message)
                }
            }
            throw IllegalStateException(message, error)
        } catch (error: LinkageError) {
            val message = "加载媒体失败：${error.detail()}"
            synchronized(lock) {
                if (!released) {
                    _snapshot.value = _snapshot.value.copy(mediaId = source.mediaId)
                    stopAfterLoadFailureLocked()
                    failLocked(message)
                }
            }
            throw IllegalStateException(message, error)
        }
    }

    override fun play() {
        synchronized(lock) {
            if (released) return
            desiredPaused = false
            val instance = player ?: return
            val local = source ?: return
            _snapshot.value = _snapshot.value.copy(playWhenReady = true)
            nativeActionLocked("播放") {
                if (_snapshot.value.status == PlaybackStatus.ENDED) {
                    playbackRestarted = false
                    _snapshot.value = _snapshot.value.copy(status = PlaybackStatus.LOADING, errorMessage = null)
                    if (fileLoaded) {
                        instance.command(arrayOf("seek", "0", "absolute+exact"))
                    } else {
                        // EOF 后如果原生端已经关闭文件，必须重新装载而不是对已关闭的文件 seek。
                        generation++
                        fileStarted = false
                        instance.setPropertyBoolean("pause", true)
                        loadFileAt(instance, local)
                    }
                }
                if (fileLoaded) instance.setPropertyBoolean("pause", false)
            }
        }
    }

    override fun pause() {
        synchronized(lock) {
            if (released) return
            desiredPaused = true
            val instance = player ?: return
            if (source != null) {
                _snapshot.value = _snapshot.value.copy(
                    playWhenReady = false,
                    positionMs = if (fileLoaded) observedPositionMs else _snapshot.value.positionMs,
                )
                nativeActionLocked("暂停") {
                    instance.setPropertyBoolean("pause", true)
                    // 已暂停且为常速时静默卸载变速滤镜，避免播放途中拆滤镜造成音频微断。
                    unloadScaletempoIfUnityLocked(instance)
                }
            }
        }
    }

    override suspend fun stop() {
        synchronized(lock) {
            if (released) return
            generation++
            source = null
            fileStarted = false
            fileLoaded = false
            playbackRestarted = false
            desiredPaused = true
            observedPositionMs = 0L
            observedDurationMs = 0L
            observedBufferedMs = 0L
            observedPaused = true
            observedEof = false
            lastProgressEmitAt = 0L
            _audioTracks.value = emptyList()
            _subtitleTracks.value = emptyList()
            _chapters.value = emptyList()
            _snapshot.value = _snapshot.value.copy(
                status = PlaybackStatus.IDLE,
                mediaId = null,
                positionMs = 0L,
                durationMs = 0L,
                bufferedMs = 0L,
                playWhenReady = false,
                errorMessage = null,
            )
            player?.let { instance -> nativeActionLocked("停止") { instance.command(arrayOf("stop")) } }
        }
    }

    override fun seekTo(positionMs: Long) = seekTo(positionMs, exact = true)

    override fun seekTo(positionMs: Long, exact: Boolean) {
        synchronized(lock) {
            if (released) return
            val instance = player ?: return
            val duration = _snapshot.value.durationMs
            val target = if (duration > 0L) positionMs.coerceIn(0L, duration) else positionMs.coerceAtLeast(0L)
            if (!fileLoaded) {
                if (_snapshot.value.status == PlaybackStatus.ENDED) {
                    source = source?.copy(startPositionMs = target)
                }
                return
            }
            nativeActionLocked("跳转") {
                if (_snapshot.value.status == PlaybackStatus.ENDED) {
                    playbackRestarted = false
                    _snapshot.value = _snapshot.value.copy(
                        status = if (desiredPaused) PlaybackStatus.PAUSED else PlaybackStatus.LOADING,
                    )
                }
                val mode = if (exact) "absolute+exact" else "absolute+keyframes"
                instance.command(arrayOf("seek", (target / 1000.0).toString(), mode))
            }
        }
    }

    override fun setSpeed(speed: Float) {
        synchronized(lock) {
            if (released || !speed.isFinite()) return
            requestedSpeed = speed.coerceIn(PlaybackSpeedLimits.MIN, PlaybackSpeedLimits.MAX)
            player?.let { instance ->
                nativeActionLocked("设置倍速") {
                    syncScaletempoFilterLocked(instance, requestedSpeed)
                    instance.setPropertyDouble("speed", requestedSpeed.toDouble())
                }
            }
        }
    }

    override fun setVolume(volume: Float) {
        synchronized(lock) {
            if (released || !volume.isFinite()) return
            requestedVolume = volume.coerceIn(0f, 2f)
            player?.let { instance ->
                nativeActionLocked("设置音量") { instance.setPropertyDouble("volume", requestedVolume.toDouble() * 100.0) }
            }
        }
    }

    override fun selectAudioTrack(trackId: String?) = selectTrack(TrackKind.AUDIO, trackId)

    override fun selectSubtitleTrack(trackId: String?) = selectTrack(TrackKind.SUBTITLE, trackId)

    override fun addExternalSubtitle(absolutePath: String, select: Boolean) {
        val validPath = privateFile(
            absolutePath,
            "字幕",
            File(appContext.filesDir, "subtitles"),
            File(appContext.filesDir, "media"),
            File(appContext.cacheDir, SUBTITLE_UTF8_CACHE_DIR),
        )
        synchronized(lock) {
            if (released || !fileLoaded) return
            val instance = player ?: return
            nativeActionLocked("装载外挂字幕") {
                instance.command(arrayOf("sub-add", validPath, if (select) "select" else "auto"))
                refreshTracksLocked(instance)
            }
        }
    }

    override fun setSubtitleDelay(delayMs: Long) {
        synchronized(lock) {
            if (released) return
            requestedSubtitleDelayMs = delayMs
            player?.let { instance ->
                nativeActionLocked("设置字幕延迟") { instance.setPropertyDouble("sub-delay", delayMs / 1000.0) }
            }
        }
    }

    override fun setSubtitleStyle(preferences: SubtitlePreferences) {
        synchronized(lock) {
            if (released) return
            requestedSubtitleStyle = preferences
            player?.let { instance ->
                nativeActionLocked("设置字幕样式") {
                    val codec = if (fileLoaded) instance.getPropertyString("current-tracks/sub/codec") else null
                    subtitleStyle.apply(instance, preferences, codec)
                }
            }
        }
    }

    override fun setAspect(aspect: VideoAspect) {
        synchronized(lock) {
            if (released) return
            requestedAspect = aspect
            player?.let { instance ->
                nativeActionLocked("设置画面比例") {
                    applyAspect(instance, aspect)
                    _snapshot.value = _snapshot.value.copy(aspect = aspect)
                }
            }
        }
    }

    override fun setHardwareDecoderMode(mode: HardwareDecoderMode) {
        synchronized(lock) {
            if (released || mode == requestedHwdecMode) return
            requestedHwdecMode = mode
            player?.let { current ->
                nativeActionLocked("切换解码模式") {
                    current.setPropertyString("hwdec", hwdecOptionValue(mode))
                }
            }
        }
    }

    override fun setAudioDelay(delayMs: Long) {
        synchronized(lock) {
            if (released) return
            val clamped = delayMs.coerceIn(-5_000L, 5_000L)
            requestedAudioDelayMs = clamped
            player?.let { instance ->
                nativeActionLocked("设置音频延迟") {
                    instance.setPropertyDouble("audio-delay", clamped / 1000.0)
                }
            }
        }
    }

    override fun selectSecondarySubtitleTrack(trackId: String?) {
        synchronized(lock) {
            if (released || !fileLoaded) return
            val instance = player ?: return
            if (trackId != null && _subtitleTracks.value.none { it.id == trackId }) {
                _events.tryEmit(PlaybackEvent.Failed("轨道不存在：$trackId"))
                return
            }
            nativeActionLocked("切换副字幕轨道") {
                instance.setPropertyString("secondary-sid", trackId ?: "no")
            }
        }
    }

    override fun setVideoTransform(transform: VideoTransform) {
        synchronized(lock) {
            if (released) return
            requestedTransform = transform
            player?.let { instance ->
                nativeActionLocked("设置画面变换") {
                    applyVideoTransform(instance, transform)
                }
            }
        }
    }

    override fun setVideoColor(adjustment: VideoColorAdjustment) {
        synchronized(lock) {
            if (released) return
            requestedColor = adjustment
            player?.let { instance ->
                nativeActionLocked("设置画面色彩") {
                    applyVideoColor(instance, adjustment)
                }
            }
        }
    }

    override fun setDeinterlace(enabled: Boolean) {
        synchronized(lock) {
            if (released) return
            requestedDeinterlace = enabled
            player?.let { instance ->
                nativeActionLocked("设置去隔行") {
                    instance.setPropertyString("deinterlace", if (enabled) "yes" else "no")
                }
            }
        }
    }

    override fun setAbLoop(aMs: Long?, bMs: Long?) {
        synchronized(lock) {
            if (released) return
            player?.let { instance ->
                nativeActionLocked("设置 A-B 循环") {
                    instance.setPropertyString("ab-loop-a", abLoopPropertyValue(aMs))
                    instance.setPropertyString("ab-loop-b", abLoopPropertyValue(bMs))
                }
            }
        }
    }

    override fun stepFrame(forward: Boolean) {
        synchronized(lock) {
            if (released) return
            val instance = player ?: return
            nativeActionLocked("逐帧步进") {
                instance.command(arrayOf(if (forward) "frame-step" else "frame-back-step"))
            }
        }
    }

    override suspend fun captureScreenshot(outputPath: String, includeSubtitles: Boolean): Result<String> =
        withContext(Dispatchers.IO) {
            try {
                synchronized(lock) {
                    check(!released) { "播放引擎已释放" }
                    val instance = checkNotNull(player) { "播放引擎尚未初始化" }
                    val output = File(outputPath)
                    output.parentFile?.let { parent ->
                        if (!parent.exists() && !parent.mkdirs() && !parent.isDirectory) {
                            error("无法创建截图目录：${parent.path}")
                        }
                    }
                    instance.command(
                        arrayOf("screenshot-to-file", outputPath, if (includeSubtitles) "subtitles" else "video"),
                    )
                    check(output.isFile && output.length() > 0L) { "截图文件未生成：$outputPath" }
                    Result.success(outputPath)
                }
            } catch (error: Exception) {
                Result.failure<String>(error)
            } catch (error: LinkageError) {
                Result.failure<String>(error)
            }
        }

    override suspend fun mediaInfo(): EngineMediaInfo? = synchronized(lock) {
        val instance = player ?: return@synchronized null
        if (!fileLoaded) return@synchronized null
        try {
            EngineMediaInfo(
                durationMs = instance.getPropertyDouble("duration").milliseconds() ?: 0L,
                width = instance.getPropertyInt("video-params/w") ?: 0,
                height = instance.getPropertyInt("video-params/h") ?: 0,
                videoCodec = instance.getPropertyString("current-tracks/video/codec"),
                audioCodec = instance.getPropertyString("current-tracks/audio/codec"),
                container = instance.getPropertyString("file-format"),
                bitrate = null,
            )
        } catch (error: Exception) {
            failLocked("读取媒体信息失败：${error.detail()}")
            null
        } catch (error: LinkageError) {
            failLocked("读取媒体信息失败：${error.detail()}")
            null
        }
    }

    override suspend fun release() {
        synchronized(lifecycleLock) {
            val instance = synchronized(lock) {
                if (released) {
                    pendingDestroy
                } else {
                    released = true
                    val current = player
                    if (current != null && surfaceAttached) {
                        try {
                            detachLocked(current)
                        } catch (_: Exception) {
                            // 后续 destroy 仍会释放原生 Surface 引用。
                        } catch (_: LinkageError) {
                            // 后续 destroy 仍会释放原生 Surface 引用。
                        }
                    }
                    pendingDestroy = current
                    player = null
                    source = null
                    surface = null
                    surfaceAttached = false
                    surfaceReady = false
                    fileLoaded = false
                    _audioTracks.value = emptyList()
                    _subtitleTracks.value = emptyList()
                    _chapters.value = emptyList()
                    _snapshot.value = PlaybackSnapshot()
                    current
                }
            }
            nativeMessages.close()
            scope.cancel()
            // 观察者内部有独立锁，destroy 还会 join 事件线程；都必须在状态锁外进行。
            instance?.removeObserver(observer)
            instance?.destroy()
            synchronized(lock) { pendingDestroy = null }
        }
    }

    private fun configure(instance: MPVLib) {
        val options = listOf(
            "config" to "no",
            "idle" to "yes",
            "keep-open" to "yes",
            "pause" to "yes",
            "vo" to "gpu",
            "gpu-context" to "android",
            "opengl-es" to "yes",
            "hwdec" to hwdecOptionValue(requestedHwdecMode),
            "hwdec-codecs" to "h264,hevc,mpeg4,mpeg2video,vp8,vp9,av1",
            "volume-max" to "200",
            "ao" to "audiotrack,opensles",
            // 移动端私有本地文件不需要 200MiB 桌面默认缓存，收敛到 32+16MiB 降低后台 LMK 风险。
            "demuxer-max-bytes" to "32MiB",
            "demuxer-max-back-bytes" to "16MiB",
            "access-references" to "no",
            "autoload-files" to "no",
            // 字幕保持在视频画面内，不占用屏幕上下黑边。
            "sub-use-margins" to "no",
            // 按实际视频而非整个窗口缩放，避免竖屏黑边令普通字幕被放大并挤出画面。
            "sub-scale-with-window" to "no",
        )
        options.forEach { (name, value) ->
            val result = instance.setOptionString(name, value)
            check(result >= 0) { "无法设置 libmpv 选项 $name=$value（错误码 $result）" }
        }
    }

    private fun observe(instance: MPVLib) {
        val format = MPVLib.MpvFormat
        listOf(
            "time-pos" to format.MPV_FORMAT_DOUBLE,
            "duration" to format.MPV_FORMAT_DOUBLE,
            "demuxer-cache-time" to format.MPV_FORMAT_DOUBLE,
            "pause" to format.MPV_FORMAT_FLAG,
            "eof-reached" to format.MPV_FORMAT_FLAG,
            "speed" to format.MPV_FORMAT_DOUBLE,
            "volume" to format.MPV_FORMAT_DOUBLE,
            "track-list" to format.MPV_FORMAT_NONE,
            "aid" to format.MPV_FORMAT_STRING,
            "sid" to format.MPV_FORMAT_STRING,
            "secondary-sid" to format.MPV_FORMAT_STRING,
            "chapter-list" to format.MPV_FORMAT_NONE,
        ).forEach { (name, type) -> instance.observeProperty(name, type) }
    }

    private fun attachLocked(instance: MPVLib, next: Surface) {
        surfaceReady = false
        check(next.isValid) { "Surface 已失效" }
        instance.attachSurface(next)
        surfaceAttached = true
        if (surfaceWidth > 0 && surfaceHeight > 0) {
            instance.setPropertyString("android-surface-size", "${surfaceWidth}x$surfaceHeight")
        }
        instance.setPropertyString("force-window", "yes")
        instance.setPropertyString("vo", "gpu")
        surfaceReady = true
    }

    private fun detachLocked(instance: MPVLib) {
        surfaceReady = false
        // 先停用视频输出，再释放 JNI 持有的 Surface 引用。
        instance.setPropertyString("vo", "null")
        instance.setPropertyString("force-window", "no")
        instance.detachSurface()
        surfaceAttached = false
    }

    /**
     * 非 1× 时立刻挂载 scaletempo2 保证连续调速无卡顿；
     * 回到常速时保留滤镜，仅在暂停或换片时静默卸载，避免播放途中重建音频滤镜链导致微断。
     */
    private fun syncScaletempoFilterLocked(instance: MPVLib, speed: Float) {
        val needsFilter = abs(speed - 1.0f) > SPEED_UNITY_EPSILON
        if (needsFilter && !scaletempoActive) {
            instance.setPropertyString("af", "scaletempo2")
            scaletempoActive = true
        }
    }

    /** 已暂停或换片且当前为常速时静默卸载变速滤镜；播放途中不调用，防止音频微断。 */
    private fun unloadScaletempoIfUnityLocked(instance: MPVLib) {
        if (!scaletempoActive || abs(requestedSpeed - 1.0f) > SPEED_UNITY_EPSILON) return
        instance.setPropertyString("af", "")
        scaletempoActive = false
    }

    private fun handleNativeMessage(instance: MPVLib, message: NativeMessage): MessageImpact = when (message) {
        is NativeMessage.EndFile -> {
            onEndFileLocked(instance, message)
            MessageImpact.NONE
        }
        is NativeMessage.Event -> when (message.id) {
            MPVLib.MpvEvent.MPV_EVENT_START_FILE -> {
                if (source != null) fileStarted = true
                MessageImpact.NONE
            }
            MPVLib.MpvEvent.MPV_EVENT_FILE_LOADED -> {
                onFileLoadedLocked(instance)
                MessageImpact.NONE
            }
            MPVLib.MpvEvent.MPV_EVENT_PLAYBACK_RESTART -> {
                if (fileLoaded) {
                    playbackRestarted = true
                    refreshSnapshotLocked(instance)
                }
                MessageImpact.NONE
            }
            MPVLib.MpvEvent.MPV_EVENT_VIDEO_RECONFIG,
            MPVLib.MpvEvent.MPV_EVENT_AUDIO_RECONFIG -> if (fileLoaded) MessageImpact.TRACKS else MessageImpact.NONE
            MPVLib.MpvEvent.MPV_EVENT_SHUTDOWN -> {
                failLocked("libmpv 已关闭")
                MessageImpact.NONE
            }
            MPVLib.MpvEvent.MPV_EVENT_QUEUE_OVERFLOW -> {
                failLocked("libmpv 事件队列溢出")
                MessageImpact.NONE
            }
            else -> MessageImpact.NONE
        }
        is NativeMessage.Property -> when (message.name) {
            "track-list", "aid", "sid", "secondary-sid" ->
                if (fileLoaded) MessageImpact.TRACKS else MessageImpact.NONE
            "chapter-list" -> {
                if (fileLoaded) refreshChaptersLocked(instance)
                MessageImpact.NONE
            }
            "time-pos" -> {
                val pos = (message.value as? Double).milliseconds()
                if (pos != null && pos != observedPositionMs) {
                    observedPositionMs = pos
                    // 暂停状态下用户 seek 落帧需要立刻校准控制器与断点，不做进度节流。
                    if (observedPaused == true || _snapshot.value.status == PlaybackStatus.PAUSED) {
                        MessageImpact.URGENT
                    } else {
                        MessageImpact.PROGRESS
                    }
                } else {
                    MessageImpact.NONE
                }
            }
            "demuxer-cache-time" -> {
                val buffered = (message.value as? Double).milliseconds() ?: 0L
                if (buffered != observedBufferedMs) {
                    observedBufferedMs = buffered
                    MessageImpact.PROGRESS
                } else {
                    MessageImpact.NONE
                }
            }
            "duration" -> {
                val duration = (message.value as? Double).milliseconds()
                if (duration != null && duration != observedDurationMs) {
                    observedDurationMs = duration
                    MessageImpact.URGENT
                } else {
                    MessageImpact.NONE
                }
            }
            "speed" -> {
                val speed = (message.value as? Double)?.toFloat()?.takeIf { it.isFinite() }
                if (speed != null && speed != observedSpeed) {
                    observedSpeed = speed
                    MessageImpact.URGENT
                } else {
                    MessageImpact.NONE
                }
            }
            "volume" -> {
                val volume = (message.value as? Double)?.toFloat()?.takeIf { it.isFinite() }?.div(100f)
                if (volume != null && volume != observedVolume) {
                    observedVolume = volume
                    MessageImpact.URGENT
                } else {
                    MessageImpact.NONE
                }
            }
            "pause" -> {
                val paused = message.value as? Boolean
                if (paused != null && paused != observedPaused) {
                    observedPaused = paused
                    MessageImpact.URGENT
                } else {
                    MessageImpact.NONE
                }
            }
            "eof-reached" -> {
                val eof = (message.value as? Boolean) == true
                if (eof != observedEof) {
                    observedEof = eof
                    MessageImpact.URGENT
                } else {
                    MessageImpact.NONE
                }
            }
            else -> MessageImpact.NONE
        }
    }

    private fun onEndFileLocked(instance: MPVLib, event: NativeMessage.EndFile) {
        if (source == null) return
        // loadfile 替换旧媒体时，旧文件的 STOP 不是新文件的结束。
        if (event.reason == END_FILE_STOP && _snapshot.value.status == PlaybackStatus.LOADING) {
            fileStarted = false
            return
        }
        // 旧媒体的 EOF 可能在切换后才到达；异步 ERROR 则必须报告，不能停在 LOADING。
        if (event.reason == END_FILE_EOF && !fileStarted) return
        fileStarted = false
        fileLoaded = false
        playbackRestarted = false
        _audioTracks.value = emptyList()
        _subtitleTracks.value = emptyList()
        _chapters.value = emptyList()
        when (event.reason) {
            END_FILE_EOF -> {
                val current = _snapshot.value
                if (current.status == PlaybackStatus.ERROR) return
                source = source?.copy(startPositionMs = 0L)
                desiredPaused = true
                _snapshot.value = current.copy(status = PlaybackStatus.ENDED, errorMessage = null, playWhenReady = false)
                if (current.status != PlaybackStatus.ENDED) {
                    _events.tryEmit(PlaybackEvent.Ended(current.positionMs))
                }
            }
            END_FILE_STOP, END_FILE_QUIT -> {
                source = null
                _snapshot.value = _snapshot.value.copy(
                    status = PlaybackStatus.IDLE,
                    mediaId = null,
                    positionMs = 0L,
                    durationMs = 0L,
                    bufferedMs = 0L,
                    playWhenReady = false,
                    errorMessage = null,
                )
            }
            END_FILE_ERROR -> {
                val detail = event.errorText?.takeIf { it.isNotBlank() }
                val description = if (detail == null) "错误码 ${event.errorCode}" else "$detail（错误码 ${event.errorCode}）"
                failLocked("媒体播放失败：$description")
            }
            END_FILE_REDIRECT -> {
                // 当前只允许应用私有文件，不继续播放重定向或播放列表条目。
                source = null
                failLocked("媒体被重定向；当前引擎不支持播放列表或外部引用")
                instance.command(arrayOf("stop"))
            }
            else -> failLocked("媒体结束原因未知（mpv reason=${event.reason}，error=${event.errorCode}）")
        }
    }

    private fun loadFileAt(instance: MPVLib, local: LocalSource) {
        val args = if (local.startPositionMs == 0L) {
            arrayOf("loadfile", local.path, "replace")
        } else {
            // mpv 0.41 的第四个参数才是逐文件选项；replace 不使用前面的插入索引。
            arrayOf("loadfile", local.path, "replace", "-1", "start=${local.startPositionMs / 1000.0}")
        }
        instance.command(args)
    }

    private fun onFileLoadedLocked(instance: MPVLib) {
        val local = source ?: return
        // 替换文件期间，迟到的 FILE_LOADED 不能套用到新的播放源。
        if (instance.getPropertyString("path") != local.path) return
        fileLoaded = true
        local.subtitles.forEach { instance.command(arrayOf("sub-add", it, "auto")) }
        // 先刷新轨道列表，再在解暂停前应用初始字幕意图，避免首帧闪现默认字幕后再消失或跳轨。
        refreshTracksLocked(instance)
        if (local.disableInitialSubtitle) {
            instance.setPropertyString("sid", "no")
            refreshTracksLocked(instance)
        } else {
            val preferred = local.preferredSubtitleTrackId
            val preferredTrack = preferred?.let { id -> _subtitleTracks.value.firstOrNull { it.id == id } }
            if (preferredTrack != null) {
                instance.setPropertyString("sid", preferredTrack.id)
                subtitleStyle.apply(instance, requestedSubtitleStyle, preferredTrack.codec)
                refreshTracksLocked(instance)
            }
        }
        instance.setPropertyBoolean("pause", desiredPaused)
        refreshChaptersLocked(instance)
        refreshSnapshotLocked(instance)
    }

    /** 仅在 FILE_LOADED / PLAYBACK_RESTART 等低频关键点做全量 JNI 校准。 */
    private fun refreshSnapshotLocked(instance: MPVLib) {
        instance.getPropertyDouble("speed")?.toFloat()?.takeIf { it.isFinite() }?.let { observedSpeed = it }
        instance.getPropertyDouble("volume")?.toFloat()?.takeIf { it.isFinite() }?.let { observedVolume = it / 100f }
        if (fileLoaded) {
            instance.getPropertyDouble("time-pos").milliseconds()?.let { observedPositionMs = it }
            instance.getPropertyDouble("duration").milliseconds()?.let { observedDurationMs = it }
            observedBufferedMs = instance.getPropertyDouble("demuxer-cache-time").milliseconds() ?: 0L
            observedEof = instance.getPropertyBoolean("eof-reached") == true
            observedPaused = instance.getPropertyBoolean("pause")
        }
        emitObservedSnapshotLocked(force = true)
    }

    private fun emitObservedSnapshotLocked(force: Boolean) {
        var current = _snapshot.value
        val speedVolumeChanged = current.speed != observedSpeed || current.volume != observedVolume
        if (!fileLoaded || current.status == PlaybackStatus.ERROR) {
            if (speedVolumeChanged) {
                _snapshot.value = current.copy(speed = observedSpeed, volume = observedVolume)
            }
            return
        }
        val eof = playbackRestarted && observedEof
        val nextStatus = when {
            !playbackRestarted -> PlaybackStatus.LOADING
            eof -> PlaybackStatus.ENDED
            observedPaused == true -> PlaybackStatus.PAUSED
            observedPaused == false -> PlaybackStatus.PLAYING
            else -> PlaybackStatus.LOADING
        }
        if (eof) desiredPaused = true
        val statusChanged = nextStatus != current.status || current.durationMs != observedDurationMs || speedVolumeChanged
        if (!force && !statusChanged && nextStatus == PlaybackStatus.PLAYING) {
            val now = SystemClock.elapsedRealtime()
            if (now - lastProgressEmitAt < PROGRESS_EMIT_INTERVAL_MS) return
        }
        val endedNow = eof && current.status != PlaybackStatus.ENDED
        current = current.copy(
            status = nextStatus,
            positionMs = observedPositionMs,
            durationMs = observedDurationMs,
            bufferedMs = observedBufferedMs,
            speed = observedSpeed,
            volume = observedVolume,
            playWhenReady = !desiredPaused,
        )
        _snapshot.value = current
        lastProgressEmitAt = SystemClock.elapsedRealtime()
        if (endedNow) {
            source = source?.copy(startPositionMs = 0L)
            _events.tryEmit(PlaybackEvent.Ended(observedPositionMs))
        }
    }

    private fun refreshTracksLocked(instance: MPVLib) {
        val previousAudio = _audioTracks.value.firstOrNull { it.isDefault }?.id
        val previousSubtitle = _subtitleTracks.value.firstOrNull { it.isDefault }?.id
        val secondarySid = instance.getPropertyString("secondary-sid")
            ?.takeIf { it != "no" && it != "auto" && it.isNotBlank() }
        val audio = mutableListOf<MediaTrack>()
        val subtitles = mutableListOf<MediaTrack>()
        val count = instance.getPropertyInt("track-list/count") ?: 0
        for (index in 0 until count) {
            val prefix = "track-list/$index"
            val type = instance.getPropertyString("$prefix/type") ?: continue
            if (type != "audio" && type != "sub") continue
            val id = instance.getPropertyInt("$prefix/id")?.toString() ?: continue
            val language = instance.getPropertyString("$prefix/lang")?.takeIf { it.isNotBlank() }
            val title = instance.getPropertyString("$prefix/title")?.takeIf { it.isNotBlank() }
            val external = instance.getPropertyString("$prefix/external-filename")?.let { File(it).name }
            val label = title ?: external ?: language ?: if (type == "audio") "音轨 $id" else "字幕 $id"
            val track = MediaTrack(
                id = id,
                label = label,
                language = language,
                codec = instance.getPropertyString("$prefix/codec"),
                isDefault = instance.getPropertyBoolean("$prefix/selected") == true,
                externalFileName = external,
                channelCount = if (type == "audio") {
                    instance.getPropertyInt("$prefix/demux-channel-count")?.takeIf { it > 0 }
                } else {
                    null
                },
                isSecondary = type == "sub" && id == secondarySid,
            )
            if (type == "audio") audio.add(track) else subtitles.add(track)
        }
        val selectedSubtitleTrack = subtitles.firstOrNull { it.isDefault }
        subtitleStyle.apply(instance, requestedSubtitleStyle, selectedSubtitleTrack?.codec)
        _audioTracks.value = audio
        _subtitleTracks.value = subtitles
        val selectedAudio = audio.firstOrNull { it.isDefault }?.id
        val selectedSubtitle = selectedSubtitleTrack?.id
        if (previousAudio != selectedAudio) _events.tryEmit(PlaybackEvent.TrackChanged(TrackKind.AUDIO, selectedAudio))
        if (previousSubtitle != selectedSubtitle) _events.tryEmit(PlaybackEvent.TrackChanged(TrackKind.SUBTITLE, selectedSubtitle))
    }

    private fun selectTrack(kind: TrackKind, trackId: String?) {
        synchronized(lock) {
            if (released || !fileLoaded) return
            val instance = player ?: return
            val available = if (kind == TrackKind.AUDIO) _audioTracks.value else _subtitleTracks.value
            val target = available.firstOrNull { it.id == trackId }
            if (trackId != null && target == null) {
                _events.tryEmit(PlaybackEvent.Failed("轨道不存在：$trackId"))
                return
            }
            val property = if (kind == TrackKind.AUDIO) "aid" else "sid"
            nativeActionLocked("切换轨道") {
                if (kind == TrackKind.SUBTITLE) subtitleStyle.apply(instance, requestedSubtitleStyle, target?.codec)
                instance.setPropertyString(property, trackId ?: "no")
            }
        }
    }

    private fun refreshChaptersLocked(instance: MPVLib) {
        val count = (instance.getPropertyInt("chapter-list/count") ?: 0).coerceAtLeast(0)
        _chapters.value = List(count) { index ->
            val title = instance.getPropertyString("chapter-list/$index/title")
                ?.takeIf { it.isNotBlank() }
                ?: "Chapter ${index + 1}"
            val startMs = instance.getPropertyDouble("chapter-list/$index/time")
                ?.let { ((it * 1000.0).toLong()).coerceAtLeast(0L) }
                ?: 0L
            MediaChapter(index = index, title = title, startMs = startMs)
        }
    }

    private fun applyVideoTransform(instance: MPVLib, transform: VideoTransform) {
        instance.setPropertyDouble("video-zoom", transform.zoom.coerceIn(-0.5f, 3.0f).toDouble())
        instance.setPropertyDouble("video-pan-x", transform.panX.coerceIn(-0.5f, 0.5f).toDouble())
        instance.setPropertyDouble("video-pan-y", transform.panY.coerceIn(-0.5f, 0.5f).toDouble())
        instance.setPropertyInt(
            "video-rotate",
            ((transform.rotateDegrees % 360) + 360) % 360,
        )
        instance.setPropertyString("vf", if (transform.mirrorHorizontal) "hflip" else "")
    }

    private fun applyVideoColor(instance: MPVLib, adjustment: VideoColorAdjustment) {
        instance.setPropertyDouble("brightness", adjustment.brightness.coerceIn(-100, 100).toDouble())
        instance.setPropertyDouble("contrast", adjustment.contrast.coerceIn(-100, 100).toDouble())
        instance.setPropertyDouble("saturation", adjustment.saturation.coerceIn(-100, 100).toDouble())
    }

    private fun applyAspect(instance: MPVLib, aspect: VideoAspect) {
        val keepAspect = aspect != VideoAspect.FILL
        val crop = aspect == VideoAspect.CROP
        val ratio = when (aspect) {
            VideoAspect.RATIO_16_9 -> "16:9"
            VideoAspect.RATIO_4_3 -> "4:3"
            else -> "no"
        }
        instance.setPropertyBoolean("keepaspect", keepAspect)
        instance.setPropertyDouble("panscan", if (crop) 1.0 else 0.0)
        instance.setPropertyString("video-aspect-override", ratio)
    }

    private fun privateFile(path: String, label: String, vararg roots: File): String {
        val file = File(path)
        require(file.isAbsolute) { "$label 必须是应用私有目录中的绝对文件路径" }
        val canonical = file.canonicalFile
        val allowed = roots.any { root ->
            canonical.path.startsWith(root.canonicalFile.path + File.separator)
        }
        require(allowed) { "$label 不在应用私有目录中" }
        require(canonical.isFile && canonical.canRead()) { "$label 文件不存在或不可读：${canonical.name}" }
        return canonical.path
    }

    private fun stopAfterLoadFailureLocked() {
        generation++
        source = null
        fileStarted = false
        fileLoaded = false
        playbackRestarted = false
        _audioTracks.value = emptyList()
        _subtitleTracks.value = emptyList()
        _chapters.value = emptyList()
        try {
            player?.command(arrayOf("stop"))
        } catch (_: Exception) {
            // 保留导致加载失败的原始错误。
        } catch (_: LinkageError) {
            // 保留导致加载失败的原始错误。
        }
    }

    private inline fun nativeActionLocked(action: String, block: () -> Unit) {
        try {
            block()
        } catch (error: Exception) {
            failLocked("$action 失败：${error.detail()}")
        } catch (error: LinkageError) {
            failLocked("$action 失败：${error.detail()}")
        }
    }

    private fun failLocked(message: String) {
        desiredPaused = true
        _snapshot.value = _snapshot.value.copy(status = PlaybackStatus.ERROR, errorMessage = message, playWhenReady = false)
        _events.tryEmit(PlaybackEvent.Failed(message))
    }

    private fun safePropertyString(instance: MPVLib, property: String): String? = try {
        instance.getPropertyString(property)
    } catch (_: Exception) {
        null
    } catch (_: LinkageError) {
        null
    }

    private fun safePropertyInt(instance: MPVLib, property: String): Int? = try {
        instance.getPropertyInt(property)
    } catch (_: Exception) {
        null
    } catch (_: LinkageError) {
        null
    }

    private fun safePropertyDouble(instance: MPVLib, property: String): Double? = try {
        instance.getPropertyDouble(property)
    } catch (_: Exception) {
        null
    } catch (_: LinkageError) {
        null
    }

    private fun Double?.milliseconds(): Long? = this
        ?.takeIf { it.isFinite() && it >= 0.0 }
        ?.let { (it * 1000.0).toLong() }

    private fun Throwable.detail(): String = message?.takeIf { it.isNotBlank() } ?: javaClass.simpleName

    private data class LocalSource(
        val path: String,
        val subtitles: List<String>,
        val startPositionMs: Long,
        val preferredSubtitleTrackId: String?,
        val disableInitialSubtitle: Boolean,
    )

    private enum class MessageImpact { NONE, PROGRESS, URGENT, TRACKS }

    private sealed interface NativeMessage {
        val generation: Long

        data class Property(val name: String, val value: Any?, override val generation: Long) : NativeMessage
        data class Event(val id: Int, override val generation: Long) : NativeMessage
        data class EndFile(
            val reason: Int,
            val errorCode: Int,
            val errorText: String?,
            override val generation: Long,
        ) : NativeMessage
    }

    private companion object {
        const val END_FILE_EOF = 0
        const val END_FILE_STOP = 2
        const val END_FILE_QUIT = 3
        const val END_FILE_ERROR = 4
        const val END_FILE_REDIRECT = 5
        const val PROGRESS_EMIT_INTERVAL_MS = 200L
        const val MAX_DRAIN_BATCH = 64
        const val SPEED_UNITY_EPSILON = 0.005f
        const val SUBTITLE_UTF8_CACHE_DIR = "subtitles-utf8"
    }
}

internal fun hwdecOptionValue(mode: HardwareDecoderMode): String = when (mode) {
    HardwareDecoderMode.AUTO -> "mediacodec,mediacodec-copy"
    HardwareDecoderMode.MEDIACODEC -> "mediacodec"
    HardwareDecoderMode.MEDIACODEC_COPY -> "mediacodec-copy"
    HardwareDecoderMode.SOFTWARE -> "no"
}

internal fun abLoopPropertyValue(ms: Long?): String =
    if (ms == null) "no" else (ms.coerceAtLeast(0L) / 1000.0).toString()
