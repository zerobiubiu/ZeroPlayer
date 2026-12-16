package com.privateplayer.feature.player

import android.view.Surface
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.privateplayer.core.playback.PlaybackSnapshot
import com.privateplayer.core.playback.PlaybackStatus
import com.privateplayer.domain.model.SubtitleBackground
import com.privateplayer.domain.model.SubtitleFont
import com.privateplayer.domain.model.SubtitleFontStyle
import com.privateplayer.domain.model.SubtitlePreferences
import com.privateplayer.domain.model.SubtitleTextColor
import com.privateplayer.domain.model.VideoAspect
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** 高频进度切片：仅由可见的底部进度条订阅，避免全屏观影与面板随每帧进度重组。 */
data class PlayerProgressState(
    val status: PlaybackStatus = PlaybackStatus.IDLE,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val bufferedMs: Long = 0L,
    val speed: Float = 1.0f,
)

/** 页面只借用播放服务；离开页面不会暂停或释放共享引擎。 */
@HiltViewModel
class PlayerViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val coordinator: PlaybackCoordinator,
) : ViewModel() {
    private val initialMediaId = savedStateHandle.get<String>(PlayerRouteArgs.ARG_MEDIA_ID)?.toLongOrNull() ?: -1L
    private var requestedMedia = false
    val uiState: StateFlow<PlayerUiState> = coordinator.uiState

    /** 剥离高频 positionMs / bufferedMs 后的界面骨架状态，供 PlayerScreen 顶层收集。 */
    val chromeState: StateFlow<PlayerUiState> = coordinator.uiState
        .map { state ->
            state.copy(
                playback = state.playback.copy(positionMs = 0L, bufferedMs = 0L),
            )
        }
        .distinctUntilChanged()
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5_000),
            coordinator.uiState.value.let { it.copy(playback = it.playback.copy(positionMs = 0L, bufferedMs = 0L)) },
        )

    /** 仅含进度条所需的高频字段，只在底部进度区可见时收集。 */
    val progressState: StateFlow<PlayerProgressState> = coordinator.uiState
        .map { state ->
            PlayerProgressState(
                status = state.playback.status,
                positionMs = state.playback.positionMs,
                durationMs = state.playback.durationMs,
                bufferedMs = state.playback.bufferedMs,
                speed = state.playback.speed,
            )
        }
        .distinctUntilChanged()
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5_000),
            coordinator.uiState.value.playback.let {
                PlayerProgressState(
                    status = it.status,
                    positionMs = it.positionMs,
                    durationMs = it.durationMs,
                    bufferedMs = it.bufferedMs,
                    speed = it.speed,
                )
            },
        )

    fun currentPositionMs(): Long = coordinator.uiState.value.playback.positionMs

    fun onStart() {
        if (coordinator.openFromVisibleUi(initialMediaId, !requestedMedia)) requestedMedia = true
    }

    fun activateSurfaceOwner(owner: Any) = coordinator.activateSurfaceOwner(owner)
    fun attachSurface(owner: Any, surface: Surface) = coordinator.attachSurface(owner, surface)
    fun resizeSurface(owner: Any, surface: Surface, width: Int, height: Int) =
        coordinator.resizeSurface(owner, surface, width, height)
    fun detachSurface(owner: Any, surface: Surface? = null) = coordinator.detachSurface(owner, surface)
    fun playPause() = coordinator.playPause()
    fun seekTo(positionMs: Long) = coordinator.seekTo(positionMs)
    fun seekBy(deltaMs: Long) = coordinator.seekBy(deltaMs)
    fun setSpeed(speed: Float) = coordinator.setSpeed(speed)
    internal fun beginSpeedPreview(owner: Any, mediaId: Long) = coordinator.beginSpeedPreview(owner, mediaId)
    fun setAspect(aspect: VideoAspect) = coordinator.setAspect(aspect)
    fun selectAudioTrack(id: String?) = coordinator.selectAudioTrack(id)
    fun selectSubtitleTrack(id: String?) = coordinator.selectSubtitleTrack(id)
    fun importExternalSubtitle(uri: String, onMessage: (String) -> Unit) =
        coordinator.importExternalSubtitle(uri, onMessage)
    fun previewSubtitleStyle(preferences: SubtitlePreferences) = coordinator.previewSubtitleStyle(preferences)
    fun resetSubtitleAppearance() = coordinator.resetSubtitleAppearance()
    fun setSleepTimer(option: SleepTimerOption, onExpired: (() -> Unit)? = null) =
        coordinator.setSleepTimer(option, onExpired)
    fun adjustSubtitleDelay(deltaMs: Long) = coordinator.adjustSubtitleDelay(deltaMs)
    fun resetSubtitleDelay() = coordinator.resetSubtitleDelay()
    fun setSubtitleFontScale(scale: Float) = coordinator.setSubtitleFontScale(scale)
    fun setSubtitleFont(font: SubtitleFont) = coordinator.setSubtitleFont(font)
    fun setSubtitleFontStyle(style: SubtitleFontStyle) = coordinator.setSubtitleFontStyle(style)
    fun setSubtitleTextColor(color: SubtitleTextColor) = coordinator.setSubtitleTextColor(color)
    fun setSubtitleBackground(background: SubtitleBackground) = coordinator.setSubtitleBackground(background)
    fun setSubtitleVerticalOffset(percent: Int) = coordinator.setSubtitleVerticalOffset(percent)
    fun setSubtitleOverrideAss(enabled: Boolean) = coordinator.setSubtitleOverrideAss(enabled)
    fun toggleControls() = coordinator.toggleControls()
    fun setControlsVisible(visible: Boolean) = coordinator.setControlsVisible(visible)
    fun toggleLock() = coordinator.toggleLock()
    fun markPlaybackGuideSeen() = coordinator.markPlaybackGuideSeen()
    fun setPlayMode(mode: PlayMode) = coordinator.setPlayMode(mode)
    fun playNext() = coordinator.playNext()
    fun playPrevious() = coordinator.playPrevious()
    /** 队列面板点击跳转：UI 只表达意图，受理与执行由播放会话负责。 */
    fun playQueueItem(index: Int) = coordinator.playQueueItem(index)
    fun beginTemporarySpeed(speed: Float) = coordinator.beginTemporarySpeed(speed)
    fun endTemporarySpeed() = coordinator.endTemporarySpeed()
    fun consumeError() = coordinator.consumeError()

    /** 关闭播放页：结束引擎与会话，避免离开页面后继续出声。 */
    fun closePlayback() = coordinator.closeFromPlayerUi()
}
