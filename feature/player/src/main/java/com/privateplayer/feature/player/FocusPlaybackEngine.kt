package com.privateplayer.feature.player

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import com.privateplayer.core.playback.MediaChapter
import com.privateplayer.core.playback.PlaybackEngine
import com.privateplayer.core.playback.PlaybackSource
import com.privateplayer.core.playback.VideoColorAdjustment
import com.privateplayer.core.playback.VideoTransform
import com.privateplayer.domain.model.HardwareDecoderMode
import com.privateplayer.core.playback.session.QueueNavigationSource
import com.privateplayer.core.playback.session.QueueNavigationState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** 所有入口共用的焦点策略：短暂失焦暂停并保留前台，恢复焦点时仅恢复此前正在播放的内容；拔耳机/断蓝牙立刻暂停。 */
internal class FocusPlaybackEngine(
    private val context: Context,
    private val delegate: PlaybackEngine,
    private val awaitPreviousRelease: suspend () -> Unit,
    private val onError: (String) -> Unit,
    private val prepareForeground: () -> Boolean,
    private val onFocusAbandoned: () -> Unit,
) : PlaybackEngine by delegate, QueueNavigationSource {
    private val queueNavigationFlow = MutableStateFlow(QueueNavigationState(hasPrevious = false, hasNext = false))
    override val queueNavigation: StateFlow<QueueNavigationState> = queueNavigationFlow
    private val audioManager = context.getSystemService(AudioManager::class.java)
    private val lock = Any()
    private var hasFocus = false
    private var wantsPlayback = false
    private var resumeOnGain = false
    private var noisyRegistered = false
    @Volatile private var closing = false

    /** 是否已进入关闭流程；供会话注册表拒绝继续分发操作。 */
    internal val isClosing: Boolean get() = closing
    private var released = false

    private val becomingNoisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) {
                pause()
            }
        }
    }

    private val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
                .build(),
        )
        .setWillPauseWhenDucked(true)
        .setOnAudioFocusChangeListener({ change -> onFocusChange(change) }, Handler(Looper.getMainLooper()))
        .build()

    private fun registerNoisyLocked() {
        if (noisyRegistered || released) return
        try {
            ContextCompat.registerReceiver(
                context,
                becomingNoisyReceiver,
                IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),
                ContextCompat.RECEIVER_NOT_EXPORTED,
            )
            noisyRegistered = true
        } catch (_: RuntimeException) {
            // 极端环境下注册失败不阻断播放。
        }
    }

    private fun unregisterNoisyLocked() {
        if (!noisyRegistered) return
        noisyRegistered = false
        try {
            context.unregisterReceiver(becomingNoisyReceiver)
        } catch (_: IllegalArgumentException) {
            // 已解绑时忽略。
        }
    }

    private fun requestFocusLocked(): Boolean {
        if (hasFocus) {
            registerNoisyLocked()
            return true
        }
        if (!prepareForeground()) return false
        val granted = try {
            audioManager?.requestAudioFocus(request) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        } catch (error: RuntimeException) {
            onFocusAbandoned()
            onError(context.getString(R.string.player_error_focus_request, error.message ?: error.javaClass.simpleName))
            return false
        }
        hasFocus = granted
        if (granted) {
            registerNoisyLocked()
        } else {
            onFocusAbandoned()
            onError(context.getString(R.string.player_error_focus_denied))
        }
        return granted
    }

    override val chapters: StateFlow<List<MediaChapter>> get() = delegate.chapters

    override fun setHardwareDecoderMode(mode: HardwareDecoderMode) = delegate.setHardwareDecoderMode(mode)

    override fun setAudioDelay(delayMs: Long) = delegate.setAudioDelay(delayMs)

    override fun selectSecondarySubtitleTrack(trackId: String?) = delegate.selectSecondarySubtitleTrack(trackId)

    override fun setVideoTransform(transform: VideoTransform) = delegate.setVideoTransform(transform)

    override fun setVideoColor(adjustment: VideoColorAdjustment) = delegate.setVideoColor(adjustment)

    override fun setDeinterlace(enabled: Boolean) = delegate.setDeinterlace(enabled)

    override fun setAbLoop(aMs: Long?, bMs: Long?) = delegate.setAbLoop(aMs, bMs)

    override fun stepFrame(forward: Boolean) = delegate.stepFrame(forward)

    override suspend fun captureScreenshot(outputPath: String, includeSubtitles: Boolean): Result<String> =
        delegate.captureScreenshot(outputPath, includeSubtitles)

    /** 更新当前队列上下集边界；Media3 适配器据此动态声明切集命令。 */
    fun updateQueueNavigation(state: QueueNavigationState) {
        if (queueNavigationFlow.value != state) queueNavigationFlow.value = state
    }

    /** 不等待 JNI，立即禁止销毁中的旧实例继续开始播放。 */
    fun beginClosing() {
        closing = true
    }

    override suspend fun initialize() {
        if (closing) throw kotlinx.coroutines.CancellationException("播放服务已结束")
        awaitPreviousRelease()
        if (closing) throw kotlinx.coroutines.CancellationException("播放服务已结束")
        delegate.initialize()
    }

    override suspend fun load(source: PlaybackSource, startPositionMs: Long, autoPlay: Boolean) {
        synchronized(lock) {
            if (released || closing) return
            wantsPlayback = autoPlay
            resumeOnGain = false
            if (autoPlay && !requestFocusLocked()) wantsPlayback = false
        }
        // 即使加载期间失焦或收到暂停指令，加载也不能自行开始播放。
        delegate.load(source, startPositionMs, false)
        val shouldStart = synchronized(lock) {
            !released && !closing && wantsPlayback && hasFocus
        }
        if (shouldStart) delegate.play()
    }

    override fun play() {
        val shouldStart = synchronized(lock) {
            if (released || closing) return
            wantsPlayback = true
            resumeOnGain = false
            val granted = requestFocusLocked() && !closing
            if (!granted) wantsPlayback = false
            granted
        }
        if (shouldStart) delegate.play()
    }

    fun setSpeedFromUi(speed: Float) = delegate.setSpeed(speed)

    override fun pause() {
        val shouldPause = synchronized(lock) {
            if (released) return
            wantsPlayback = false
            resumeOnGain = false
            unregisterNoisyLocked()
            onFocusAbandoned()
            abandonFocusLocked()
            true
        }
        if (shouldPause) delegate.pause()
    }

    override suspend fun stop() {
        synchronized(lock) {
            wantsPlayback = false
            resumeOnGain = false
            unregisterNoisyLocked()
            onFocusAbandoned()
            abandonFocusLocked()
        }
        delegate.stop()
    }

    override suspend fun release() {
        synchronized(lock) {
            if (released) return
            released = true
            wantsPlayback = false
            resumeOnGain = false
            unregisterNoisyLocked()
            onFocusAbandoned()
            abandonFocusLocked()
        }
        delegate.release()
    }

    private fun abandonFocusLocked() {
        audioManager?.abandonAudioFocusRequest(request)
        hasFocus = false
    }

    private fun onFocusChange(change: Int) {
        var actionPlay = false
        var actionPause = false
        synchronized(lock) {
            if (released || closing) return
            when (change) {
                AudioManager.AUDIOFOCUS_LOSS_TRANSIENT,
                AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                    hasFocus = false
                    resumeOnGain = wantsPlayback
                    unregisterNoisyLocked()
                    // 仅当不准备自动续播时才降级退出前台，避免 Android 12+/15+ 后台恢复焦点时 startForeground 失败。
                    if (!resumeOnGain) onFocusAbandoned()
                    actionPause = true
                }
                AudioManager.AUDIOFOCUS_LOSS -> {
                    hasFocus = false
                    wantsPlayback = false
                    resumeOnGain = false
                    unregisterNoisyLocked()
                    onFocusAbandoned()
                    abandonFocusLocked()
                    actionPause = true
                }
                AudioManager.AUDIOFOCUS_GAIN -> {
                    hasFocus = true
                    if (resumeOnGain && wantsPlayback) {
                        resumeOnGain = false
                        if (prepareForeground() && !closing) {
                            registerNoisyLocked()
                            actionPlay = true
                        } else {
                            wantsPlayback = false
                            unregisterNoisyLocked()
                            onFocusAbandoned()
                            abandonFocusLocked()
                        }
                    }
                }
            }
        }
        if (actionPause) delegate.pause()
        if (actionPlay) delegate.play()
    }
}
