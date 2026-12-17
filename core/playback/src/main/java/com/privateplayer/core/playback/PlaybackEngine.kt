package com.privateplayer.core.playback

import com.privateplayer.domain.model.HardwareDecoderMode
import com.privateplayer.domain.model.SubtitlePreferences
import com.privateplayer.domain.model.VideoAspect
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** 播放状态机。任何时刻只有一个状态。 */
enum class PlaybackStatus {
    IDLE,
    LOADING,
    PLAYING,
    PAUSED,
    ENDED,
    ERROR,
}

/** 播放引擎快照。UI 只读该状态，不直接触碰引擎内部。 */
data class PlaybackSnapshot(
    val status: PlaybackStatus = PlaybackStatus.IDLE,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val bufferedMs: Long = 0L,
    val speed: Float = 1.0f,
    val volume: Float = 1.0f,
    val aspect: VideoAspect = VideoAspect.FIT,
    val errorMessage: String? = null,
    /** 用户请求继续播放；加载或缓冲时可为 true，而实际状态仍未进入 PLAYING。 */
    val playWhenReady: Boolean = false,
    /** 当前引擎实际装载的内部媒体 ID；未装载时为 null。 */
    val mediaId: Long? = null,
) {
    val isPlaying: Boolean get() = status == PlaybackStatus.PLAYING
    val progress: Float
        get() = if (durationMs <= 0L) 0f else (positionMs.toFloat() / durationMs).coerceIn(0f, 1f)
}

/** 播放引擎对外暴露的轨道信息（音轨 / 字幕轨）。 */
data class MediaTrack(
    val id: String,
    val label: String,
    val language: String?,
    val codec: String?,
    /** 当前选中的轨道；保留字段名称以兼容既有播放器。 */
    val isDefault: Boolean,
    /** 原生轨道实际对应的外挂文件名；内嵌轨道为 null，不暴露私有绝对路径。 */
    val externalFileName: String? = null,
    /** 音轨声道数（未知为 null）。 */
    val channelCount: Int? = null,
    /** 是否被选为双字幕中的副字幕轨。 */
    val isSecondary: Boolean = false,
)

/** 视频内嵌章节。 */
data class MediaChapter(
    val index: Int,
    val title: String,
    val startMs: Long,
)

/** 画面几何变换参数。 */
data class VideoTransform(
    /** libmpv video-zoom（0 为原始大小，正值放大，负值缩小）。 */
    val zoom: Float = 0f,
    /** libmpv video-pan-x（-0.5..0.5）。 */
    val panX: Float = 0f,
    /** libmpv video-pan-y（-0.5..0.5）。 */
    val panY: Float = 0f,
    /** 画面顺时针旋转角度（0 / 90 / 180 / 270）。 */
    val rotateDegrees: Int = 0,
    /** 水平镜像开关。 */
    val mirrorHorizontal: Boolean = false,
) {
    val isDefault: Boolean
        get() = zoom == 0f && panX == 0f && panY == 0f && rotateDegrees == 0 && !mirrorHorizontal
}

/** 画面色彩调节参数（-100..100，0 为默认）。 */
data class VideoColorAdjustment(
    val brightness: Int = 0,
    val contrast: Int = 0,
    val saturation: Int = 0,
) {
    val isDefault: Boolean get() = brightness == 0 && contrast == 0 && saturation == 0
}

/** A-B 区间循环状态。 */
data class AbLoopState(
    val pointAMs: Long? = null,
    val pointBMs: Long? = null,
) {
    val isActive: Boolean get() = pointAMs != null && pointBMs != null
}

/** 引擎解析出的真实媒体信息；与导入时的探测快照可能不同。 */
data class EngineMediaInfo(
    val durationMs: Long,
    val width: Int,
    val height: Int,
    val videoCodec: String?,
    val audioCodec: String?,
    val container: String?,
    val bitrate: Long?,
)

/** 从实际引擎读取的诊断；无法获取的字段为 null。 */
data class PlaybackDiagnostics(
    val engineVersion: String? = null,
    val hwdecCurrent: String? = null,
    val videoDecoder: String? = null,
    val videoCodec: String? = null,
    val audioCodec: String? = null,
    val videoFps: Double? = null,
    val frameDropCount: Int? = null,
    val pixelFormat: String? = null,
    val videoBitrate: Long? = null,
    val audioSampleRate: Int? = null,
    val audioChannels: Int? = null,
    val width: Int? = null,
    val height: Int? = null,
)

/** 播放事件，用于“自动下一集”、错误提示等一次性动作。 */
sealed interface PlaybackEvent {
    data class Ended(val positionMs: Long) : PlaybackEvent

    data class Failed(val message: String) : PlaybackEvent

    data class TrackChanged(val kind: TrackKind, val trackId: String?) : PlaybackEvent
}

enum class TrackKind { AUDIO, SUBTITLE }

/** 播放源。第一阶段只支持应用私有存储中的本地文件。 */
data class PlaybackSource(
    val mediaId: Long,
    val title: String,
    /** 私有存储中的绝对路径（由 Storage 层解析后传入）。 */
    val absolutePath: String,
    /** 已知时长提示（毫秒），用于起播阶段预填进度，避免先显示 0 再跳真实进度。 */
    val durationHintMs: Long = 0L,
    /** 已导入到私有存储的外挂字幕。 */
    val subtitleFiles: List<String> = emptyList(),
    /** 期望在首帧解暂停前预选的字幕轨 ID；null 表示不指定。 */
    val preferredSubtitleTrackId: String? = null,
    /** 为 true 时在首帧解暂停前直接关闭字幕（sid = "no"）。 */
    val disableInitialSubtitle: Boolean = false,
)

/**
 * 播放引擎统一接口。
 *
 * 设计约束：
 * - 只暴露与具体引擎无关的概念（状态、轨道、倍速、比例）；
 * - 所有方法在主线程调用安全；
 * - [release] 之后实例不可复用；
 * - 真实解码能力由实现负责，UI 不得直接依赖 MPV。
 */
interface PlaybackEngine {

    val snapshot: kotlinx.coroutines.flow.StateFlow<PlaybackSnapshot>

    val audioTracks: kotlinx.coroutines.flow.StateFlow<List<MediaTrack>>

    val subtitleTracks: kotlinx.coroutines.flow.StateFlow<List<MediaTrack>>

    val chapters: StateFlow<List<MediaChapter>> get() = EmptyChapters

    val events: kotlinx.coroutines.flow.Flow<PlaybackEvent>

    /** 引擎名，用于设置页与播放器标识当前后端。 */
    val backendLabel: String

    suspend fun initialize()

    /** 绑定/解绑渲染表面；libmpv 通过 `ANativeWindow` 渲染时由实现转换。 */
    fun attachSurface(surface: android.view.Surface?)

    /** 通知引擎 Surface 的像素尺寸。 */
    fun resizeSurface(width: Int, height: Int)

    /** 只返回实际引擎能够提供的诊断信息。 */
    fun diagnostics(): PlaybackDiagnostics

    suspend fun load(source: PlaybackSource, startPositionMs: Long, autoPlay: Boolean)

    fun play()

    fun pause()

    suspend fun stop()

    fun seekTo(positionMs: Long)

    /** 跳转播放位置；[exact] 为 false 时允许按关键帧快速定位。 */
    fun seekTo(positionMs: Long, exact: Boolean) {
        seekTo(positionMs)
    }

    fun setSpeed(speed: Float)

    fun setVolume(volume: Float)

    fun selectAudioTrack(trackId: String?)

    fun selectSubtitleTrack(trackId: String?)

    /** 播放过程中动态装载私有目录中的外挂字幕文件。 */
    fun addExternalSubtitle(absolutePath: String, select: Boolean = true) {}

    /** 字幕延迟，正数表示字幕延后。 */
    fun setSubtitleDelay(delayMs: Long)

    /** 应用字幕样式；ASS 原始排版不强制覆盖。 */
    fun setSubtitleStyle(preferences: SubtitlePreferences)

    fun setAspect(aspect: VideoAspect)

    /** 运行时切换硬解/软解策略。 */
    fun setHardwareDecoderMode(mode: HardwareDecoderMode) {}

    /** 音频同步偏移（毫秒，正值延后）。 */
    fun setAudioDelay(delayMs: Long) {}

    /** 切换副字幕轨道（双字幕）；null 表示关闭副字幕。 */
    fun selectSecondarySubtitleTrack(trackId: String?) {}

    /** 应用画面缩放、平移、旋转与水平镜像。 */
    fun setVideoTransform(transform: VideoTransform) {}

    /** 应用画面亮度、对比度与饱和度调节。 */
    fun setVideoColor(adjustment: VideoColorAdjustment) {}

    /** 开启或关闭去隔行滤镜。 */
    fun setDeinterlace(enabled: Boolean) {}

    /** 设置或清除 A-B 区间循环（均为空表示取消）。 */
    fun setAbLoop(aMs: Long?, bMs: Long?) {}

    /** 逐帧步进（暂停态或播放态单帧前进/后退）。 */
    fun stepFrame(forward: Boolean) {}

    /** 无损截取当前画面到指定绝对路径。 */
    suspend fun captureScreenshot(outputPath: String, includeSubtitles: Boolean = true): Result<String> =
        Result.failure(UnsupportedOperationException("当前播放后端不支持截图"))

    suspend fun mediaInfo(): EngineMediaInfo?

    suspend fun release()
}

private val EmptyChapters: StateFlow<List<MediaChapter>> = MutableStateFlow(emptyList())
