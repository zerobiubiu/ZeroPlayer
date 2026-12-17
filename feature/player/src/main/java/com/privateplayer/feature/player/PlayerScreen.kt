package com.privateplayer.feature.player

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.media.AudioManager
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.ViewTreeObserver
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.PlaylistPlay
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.AspectRatio
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.Brightness6
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Repeat
import androidx.compose.material.icons.outlined.RepeatOne
import androidx.compose.material.icons.outlined.ScreenRotation
import androidx.compose.material.icons.outlined.Shuffle
import androidx.compose.material.icons.outlined.SkipNext
import androidx.compose.material.icons.outlined.SkipPrevious
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.privateplayer.core.common.format.formatDuration
import com.privateplayer.core.design.components.SheetAction
import com.privateplayer.core.design.components.SheetActionKind
import com.privateplayer.core.design.theme.PrivatePlayerTheme
import com.privateplayer.core.design.theme.Radius
import com.privateplayer.core.design.theme.Spacing
import com.privateplayer.core.design.theme.tabular
import com.privateplayer.core.playback.PlaybackStatus
import com.privateplayer.domain.model.LeavePlayerAction
import com.privateplayer.domain.model.PlayerOrientationMode
import com.privateplayer.domain.model.VideoAspect
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

private enum class DragMode { SEEK, VOLUME, BRIGHTNESS, PAN, IGNORED }

private data class MeterFeedback(
    val icon: ImageVector,
    val label: String,
    val fraction: Float,
    val accent: Color,
)

private data class DoubleTapRippleState(
    val rewind: Boolean,
    val accumulatedSeconds: Int,
    val revision: Int,
)

private const val NIGHT_MODE_BRIGHTNESS_CAP = 0.35f
private const val PAN_ZOOM_THRESHOLD = 0.02f

/** 沉浸式播放器页面：外层固定暗色主题域，避免浅色应用主题下弹层眩光。 */
@Composable
fun PlayerScreen(
    onBack: () -> Unit,
    viewModel: PlayerViewModel = hiltViewModel(),
) {
    PrivatePlayerTheme(darkTheme = true) {
        PlayerScreenContent(onBack = onBack, viewModel = viewModel)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PlayerScreenContent(
    onBack: () -> Unit,
    viewModel: PlayerViewModel,
) {
    val state by viewModel.chromeState.collectAsStateWithLifecycle()
    val currentState = rememberUpdatedState(state)
    val view = LocalView.current
    val context = LocalView.current.context
    val activity = remember(context) { context.findActivity() }
    val lifecycleOwner = LocalLifecycleOwner.current
    val audioManager = remember(context) { context.getSystemService(AudioManager::class.java) }
    val surfaceOwner = remember(viewModel) { Any() }
    // 手势反馈文案在组合期解析模板，回调中只做格式化，配置变化后仍取最新资源。
    val volumeLabel = stringResource(R.string.player_gesture_volume_label)
    val brightnessLabel = stringResource(R.string.player_gesture_brightness_label)
    val loadingDescription = stringResource(R.string.player_loading)
    val unlockLayerLabel = stringResource(R.string.player_unlock_layer_label)
    val seekDeltaFormat = stringResource(R.string.player_seek_delta_format)
    val pickerUnavailableText = stringResource(R.string.player_subtitle_picker_unavailable)
    val sleepPausedText = stringResource(R.string.player_sleep_paused_hint)
    val aspectEntries = VideoAspect.entries.map { it to stringResource(it.labelRes) }
    val aspectLabels = remember(aspectEntries) { aspectEntries.toMap() }
    val screenshotSavedText = stringResource(R.string.player_screenshot_saved)
    val screenshotFailedFormat = stringResource(R.string.player_screenshot_failed)
    val screenshotUnknownErrorText = stringResource(R.string.player_unknown_error)
    val percentFeedbackFormat = stringResource(R.string.player_percent_format)
    val nightModeOnText = stringResource(R.string.player_night_mode_on)
    val nightModeOffText = stringResource(R.string.player_night_mode_off)
    val density = LocalDensity.current.density

    var brightness by remember { mutableFloatStateOf(readBrightness(activity)) }
    var brightnessBeforeNightMode by remember { mutableStateOf<Float?>(null) }
    var volume by remember { mutableIntStateOf(audioManager?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: 0) }
    var maxVolume by remember { mutableIntStateOf((audioManager?.getStreamMaxVolume(AudioManager.STREAM_MUSIC) ?: 1).coerceAtLeast(1)) }

    var dragMode by remember { mutableStateOf<DragMode?>(null) }
    var baseBrightness by remember { mutableFloatStateOf(brightness) }
    var dragOnLeftHalf by remember { mutableStateOf(false) }
    var dragContainerSize by remember { mutableStateOf(IntSize.Zero) }
    var lastPanDxDp by remember { mutableFloatStateOf(0f) }
    var lastPanDyDp by remember { mutableFloatStateOf(0f) }
    var baseVolume by remember { mutableIntStateOf(volume) }
    var baseSeekMs by remember { mutableLongStateOf(0L) }
    var baseSeekMediaId by remember { mutableLongStateOf(0L) }
    var seekTracker by remember { mutableStateOf<IncrementalSeekTracker?>(null) }
    var seekPreview by remember { mutableStateOf<SeekGesturePreview?>(null) }
    var seekActive by remember { mutableStateOf(false) }
    var lastSeekHapticTarget by remember { mutableStateOf<Long?>(null) }
    var lastSeekHapticAt by remember { mutableLongStateOf(0L) }
    var gestureMessage by remember { mutableStateOf<String?>(null) }
    var gestureMessageRevision by remember { mutableIntStateOf(0) }
    var meterFeedback by remember { mutableStateOf<MeterFeedback?>(null) }
    var meterFeedbackRevision by remember { mutableIntStateOf(0) }
    var doubleTapRipple by remember { mutableStateOf<DoubleTapRippleState?>(null) }
    fun showFeedback(text: String) {
        gestureMessage = text
        gestureMessageRevision++
        meterFeedback = null
        doubleTapRipple = null
    }
    fun showMeter(icon: ImageVector, label: String, fraction: Float, accent: Color) {
        meterFeedback = MeterFeedback(icon, label, fraction, accent)
        meterFeedbackRevision++
        gestureMessage = null
        doubleTapRipple = null
    }
    fun toggleNightMode(enabled: Boolean) {
        viewModel.setNightMode(enabled)
        if (enabled) {
            if (brightness > NIGHT_MODE_BRIGHTNESS_CAP) {
                brightnessBeforeNightMode = brightness
                brightness = NIGHT_MODE_BRIGHTNESS_CAP
                applyBrightness(activity, NIGHT_MODE_BRIGHTNESS_CAP)
            } else {
                brightnessBeforeNightMode = null
            }
            showFeedback(nightModeOnText)
        } else {
            val saved = brightnessBeforeNightMode
            brightnessBeforeNightMode = null
            if (saved != null) {
                brightness = saved
                applyBrightness(activity, saved)
            }
            showFeedback(nightModeOffText)
        }
    }
    var showSubtitleSheet by remember { mutableStateOf(false) }
    var editingSubtitleAppearance by remember { mutableStateOf(false) }
    var editingSubtitleDelay by remember { mutableStateOf(false) }
    var showAudioSheet by remember { mutableStateOf(false) }
    var showAspectSheet by remember { mutableStateOf(false) }
    var showMoreSheet by remember { mutableStateOf(false) }
    var showSleepSheet by remember { mutableStateOf(false) }
    var showQueueSheet by remember { mutableStateOf(false) }
    var showChapterSheet by remember { mutableStateOf(false) }
    var showDecoderSheet by remember { mutableStateOf(false) }
    var showVideoToolsSheet by remember { mutableStateOf(false) }
    var showAbLoopSheet by remember { mutableStateOf(false) }
    var showStatsSheet by remember { mutableStateOf(false) }
    var sliderScrubbing by remember { mutableStateOf(false) }
    val currentSliderScrubbing = rememberUpdatedState(sliderScrubbing)
    var previewFrame by remember { mutableStateOf<ImageBitmap?>(null) }
    val framePreviewer = remember(state.mediaFilePath) {
        state.mediaFilePath?.takeIf { it.isNotBlank() }?.let(::VideoFramePreviewer)
    }
    DisposableEffect(framePreviewer) {
        onDispose {
            framePreviewer?.close()
            previewFrame = null
        }
    }
    DisposableEffect(viewModel) {
        onDispose {
            if (currentState.value.nightModeEnabled) {
                viewModel.setNightMode(false)
            }
        }
    }
    var interactionRevision by remember { mutableIntStateOf(0) }
    var previousOverlayOpen by remember { mutableStateOf(false) }
    var lockedHintVisible by remember { mutableStateOf(true) }
    var lockedHintRevision by remember { mutableIntStateOf(0) }
    var manualOrientation by rememberSaveable { mutableStateOf<Int?>(null) }
    var inPip by remember { mutableStateOf(false) }
    var guideDismissed by rememberSaveable { mutableStateOf(false) }
    var muteSnapshot by remember { mutableIntStateOf(-1) }
    val seekTapAccumulator = remember { SeekTapAccumulator() }
    val focusRequester = remember { FocusRequester() }
    val subtitlePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            viewModel.importExternalSubtitle(uri.toString()) { message -> showFeedback(message) }
        }
    }
    val anyOverlayOpen = showSubtitleSheet || editingSubtitleAppearance || editingSubtitleDelay ||
        showAudioSheet || showAspectSheet || showMoreSheet || showSleepSheet || showQueueSheet ||
        showChapterSheet || showDecoderSheet || showVideoToolsSheet || showAbLoopSheet || showStatsSheet
    val showGuide = !guideDismissed && !state.gesturePrefs.playbackGuideSeen &&
        state.mediaId > 0L && !inPip
    val controlsVisible = state.controlsVisible && !state.locked && !inPip
    val topBarVisible = controlsVisible && !editingSubtitleAppearance && !editingSubtitleDelay
    val speedMediaId = state.mediaId
    // 不把 controlsVisible 放进 key，避免每次点屏显隐控制栏都重建倍速状态机与手势协程。
    val speedControl = remember(viewModel, view, speedMediaId) {
        PlayerSpeedControlState(
            beginPreview = { viewModel.beginSpeedPreview(surfaceOwner, speedMediaId) },
            hapticsEnabled = { viewModel.uiState.value.gesturePrefs.hapticsEnabled },
            haptic = { feedback ->
                view.performHapticFeedback(if (feedback == SpeedHaptic.LongPress) HapticFeedbackConstants.LONG_PRESS else HapticFeedbackConstants.CLOCK_TICK)
            },
        )
    }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) {
        speedControl.dismiss()
        viewModel.endTemporarySpeed()
    }
    DisposableEffect(view, speedControl) {
        val listener = ViewTreeObserver.OnWindowFocusChangeListener { focused ->
            if (!focused) {
                speedControl.dismiss()
                viewModel.endTemporarySpeed()
            }
        }
        view.viewTreeObserver.addOnWindowFocusChangeListener(listener)
        onDispose {
            if (view.viewTreeObserver.isAlive) view.viewTreeObserver.removeOnWindowFocusChangeListener(listener)
            speedControl.dismiss()
        }
    }

    // 关闭播放页即结束播放；按主页键退到桌面不触发返回，后台播放保留。
    val closePlayer = remember(viewModel, onBack) {
        {
            viewModel.closePlayback()
            onBack()
        }
    }
    BackHandler { if (speedControl.active) speedControl.dismiss() else closePlayer() }

    val desiredOrientation = manualOrientation ?: orientationFor(
        state.playbackPrefs.orientationMode,
        state.mediaInfo?.width,
        state.mediaInfo?.height,
    )
    LaunchedEffect(activity, desiredOrientation) {
        if (activity != null && activity.requestedOrientation != desiredOrientation) {
            activity.requestedOrientation = desiredOrientation
        }
    }
    val cycleOrientation = {
        val landscape = activity?.resources?.configuration?.orientation == Configuration.ORIENTATION_LANDSCAPE
        manualOrientation = if (landscape) {
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
        } else {
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        }
    }
    val pipSupported = remember(context) { supportsPictureInPicture(context) }
    val enterPip = {
        val snapshot = currentState.value
        runCatching {
            activity?.enterPictureInPictureMode(buildPlayerPipParams(context, snapshot)) == true
        }.getOrDefault(false)
    }
    DisposableEffect(activity, context) {
        val host = activity as? PlayerVolumeKeyHost
        host?.setPipModeListener { inPip = it }
        host?.setPlayerLeaveHintHandler {
            val snapshot = currentState.value
            when (snapshot.playbackPrefs.leaveAction) {
                LeavePlayerAction.PIP -> enterPip()
                LeavePlayerAction.PAUSE -> {
                    if (snapshot.playback.status == PlaybackStatus.PLAYING) viewModel.playPause()
                }
                LeavePlayerAction.BACKGROUND_AUDIO -> Unit
            }
        }
        onDispose {
            host?.setPlayerLeaveHintHandler(null)
            host?.setPipModeListener(null)
        }
    }
    LaunchedEffect(inPip) {
        if (inPip) {
            showSubtitleSheet = false
            editingSubtitleAppearance = false
            editingSubtitleDelay = false
            showAudioSheet = false
            showAspectSheet = false
            showMoreSheet = false
            showSleepSheet = false
            showQueueSheet = false
            showChapterSheet = false
            showDecoderSheet = false
            showVideoToolsSheet = false
            showAbLoopSheet = false
            showStatsSheet = false
            speedControl.dismiss()
            viewModel.setControlsVisible(false)
        }
    }
    // PiP 浮窗动作图标必须跟随当前播放状态刷新；宽高取自 buildPlayerPipParams 读取的媒体信息。
    LaunchedEffect(
        inPip,
        state.playback.status,
        state.playback.playWhenReady,
        state.playbackPrefs.seekStepSeconds,
        state.mediaInfo?.width,
        state.mediaInfo?.height,
    ) {
        val host = activity
        if (inPip && host != null) {
            runCatching { host.setPictureInPictureParams(buildPlayerPipParams(context, state)) }
        }
    }

    // 沉浸式：隐藏系统栏 + 允许画面进入缺口；离开页面时恢复亮度、方向、缺口模式与系统栏。
    DisposableEffect(Unit) {
        val window = activity?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        val originalOrientation = activity?.requestedOrientation
        val originalBrightness = window?.attributes?.screenBrightness
        var originalCutout: Int? = null
        if (window != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            originalCutout = window.attributes.layoutInDisplayCutoutMode
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                } else {
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                }
            }
        }
        controller?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller?.hide(WindowInsetsCompat.Type.systemBars())
        onDispose {
            controller?.show(WindowInsetsCompat.Type.systemBars())
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            if (originalBrightness != null) applyBrightness(activity, originalBrightness)
            if (originalOrientation != null) activity?.requestedOrientation = originalOrientation
            val restoreCutout = originalCutout
            if (window != null && restoreCutout != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                window.attributes = window.attributes.apply { layoutInDisplayCutoutMode = restoreCutout }
            }
        }
    }

    // 仅在播放或加载态保持屏幕常亮，暂停/播完/出错时允许系统按设置息屏防烧屏耗电。
    val keepScreenOn = state.playback.status == PlaybackStatus.PLAYING || state.playback.status == PlaybackStatus.LOADING
    DisposableEffect(activity, keepScreenOn) {
        val window = activity?.window
        if (keepScreenOn) window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose { window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
    }

    DisposableEffect(activity, audioManager) {
        val host = activity as? PlayerVolumeKeyHost
        host?.setPlayerVolumeKeyHandler { event ->
            val direction = when (event.keyCode) {
                KeyEvent.KEYCODE_VOLUME_UP -> AudioManager.ADJUST_RAISE
                KeyEvent.KEYCODE_VOLUME_DOWN -> AudioManager.ADJUST_LOWER
                else -> null
            }
            if (direction == null || audioManager == null) {
                false
            } else {
                if (event.action == KeyEvent.ACTION_DOWN) {
                    audioManager.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, 0)
                    maxVolume = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                    volume = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).coerceIn(0, maxVolume)
                    showMeter(
                        Icons.AutoMirrored.Outlined.VolumeUp,
                        volumeLabel,
                        volume.toFloat() / maxVolume,
                        PlayerTokens.Accent,
                    )
                    if (!seekActive) seekPreview = null
                }
                true
            }
        }
        onDispose { host?.setPlayerVolumeKeyHandler(null) }
    }
    DisposableEffect(viewModel, surfaceOwner) {
        viewModel.activateSurfaceOwner(surfaceOwner)
        onDispose { viewModel.detachSurface(surfaceOwner) }
    }


    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_START) viewModel.onStart()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // 独立面板由各自窗口维持沉浸式；选速板与视频共用窗口，不改系统栏。

    LaunchedEffect(gestureMessage, gestureMessageRevision) {
        if (gestureMessage != null) {
            delay(1200)
            gestureMessage = null
        }
    }

    LaunchedEffect(meterFeedback, meterFeedbackRevision) {
        if (meterFeedback != null) {
            delay(1200)
            meterFeedback = null
        }
    }

    LaunchedEffect(doubleTapRipple?.revision) {
        if (doubleTapRipple != null) {
            delay(680)
            doubleTapRipple = null
        }
    }

    LaunchedEffect(seekPreview, seekActive) {
        if (seekPreview != null && !seekActive) {
            delay(1200)
            seekPreview = null
        }
    }

    LaunchedEffect(state.mediaId, state.locked, state.gesturePrefs.seekGestureEnabled, state.playback.durationMs > 0L) {
        if (state.locked || !state.gesturePrefs.seekGestureEnabled ||
            state.playback.durationMs <= 0L || baseSeekMediaId != state.mediaId
        ) {
            seekPreview = null
            seekActive = false
            if (dragMode == DragMode.SEEK) dragMode = DragMode.IGNORED
        }
    }

    // 播放中 4 秒后自动隐藏控制层；拖动进度条、调速或展开任意面板时暂停倒计时。
    LaunchedEffect(
        controlsVisible,
        state.playback.status,
        seekActive,
        sliderScrubbing,
        speedControl.active,
        anyOverlayOpen,
        showGuide,
        interactionRevision,
    ) {
        if (controlsVisible && state.playback.status == PlaybackStatus.PLAYING &&
            !seekActive && !sliderScrubbing && !speedControl.active && !anyOverlayOpen && !showGuide
        ) {
            delay(4_000)
            if (!speedControl.active && !sliderScrubbing && !anyOverlayOpen && !showGuide) viewModel.setControlsVisible(false)
        }
    }

    // 锁屏后默认 3 秒淡出解锁键，避免遮挡画面；单击任意位置可再次呼出。
    LaunchedEffect(state.locked, lockedHintRevision) {
        if (state.locked) {
            lockedHintVisible = true
            delay(3_000)
            lockedHintVisible = false
        } else {
            lockedHintVisible = true
        }
    }

    LaunchedEffect(state.error) {
        if (state.error != null) {
            speedControl.dismiss()
            viewModel.setControlsVisible(true)
        }
    }
    LaunchedEffect(state.mediaId) {
        seekTapAccumulator.reset()
        runCatching { focusRequester.requestFocus() }
    }
    LaunchedEffect(anyOverlayOpen) {
        if (previousOverlayOpen && !anyOverlayOpen) {
            runCatching { focusRequester.requestFocus() }
        }
        previousOverlayOpen = anyOverlayOpen
    }

    fun adjustVolumeBy(delta: Int) {
        val manager = audioManager ?: return
        val max = manager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        maxVolume = max
        val next = (manager.getStreamVolume(AudioManager.STREAM_MUSIC) + delta).coerceIn(0, max)
        manager.setStreamVolume(AudioManager.STREAM_MUSIC, next, 0)
        volume = next
        showMeter(Icons.AutoMirrored.Outlined.VolumeUp, volumeLabel, next.toFloat() / max, PlayerTokens.Accent)
    }

    fun toggleMute() {
        val manager = audioManager ?: return
        val max = manager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        maxVolume = max
        val current = manager.getStreamVolume(AudioManager.STREAM_MUSIC)
        val next = if (current > 0) {
            muteSnapshot = current
            0
        } else {
            (if (muteSnapshot > 0) muteSnapshot else max / 2).coerceIn(0, max)
        }
        manager.setStreamVolume(AudioManager.STREAM_MUSIC, next, 0)
        volume = next
        showMeter(Icons.AutoMirrored.Outlined.VolumeUp, volumeLabel, next.toFloat() / max, PlayerTokens.Accent)
    }

    val handleGesture: (PlayerGesture) -> Unit = { gesture ->
        when (gesture) {
                    PlayerGesture.SingleTap -> viewModel.toggleControls()

                    PlayerGesture.DoubleTap.PlayPause -> if (!state.locked) viewModel.playPause()

                    PlayerGesture.DoubleTap.Rewind, PlayerGesture.DoubleTap.Forward -> {
                        if (!state.locked && state.playback.durationMs > 0L) {
                            val rewind = gesture == PlayerGesture.DoubleTap.Rewind
                            val seconds = state.playbackPrefs.seekStepSeconds
                            val accumulatedSeconds = seekTapAccumulator.add(
                                stepDirection = if (rewind) -1 else 1,
                                stepSeconds = seconds,
                                nowMs = SystemClock.uptimeMillis(),
                            )
                            viewModel.seekBy((if (rewind) -seconds else seconds) * 1_000L)
                            seekPreview = null
                            gestureMessage = null
                            meterFeedback = null
                            doubleTapRipple = DoubleTapRippleState(
                                rewind = rewind,
                                accumulatedSeconds = accumulatedSeconds,
                                revision = (doubleTapRipple?.revision ?: 0) + 1,
                            )
                        }
                    }

                    is PlayerGesture.DragStart -> {
                        dragMode = null
                        baseBrightness = brightness
                        maxVolume = (audioManager?.getStreamMaxVolume(AudioManager.STREAM_MUSIC) ?: 1).coerceAtLeast(1)
                        volume = (audioManager?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: volume).coerceIn(0, maxVolume)
                        baseVolume = volume
                        dragOnLeftHalf = gesture.position.x < gesture.size.width / 2f
                        dragContainerSize = IntSize(
                            gesture.size.width.roundToInt().coerceAtLeast(1),
                            gesture.size.height.roundToInt().coerceAtLeast(1),
                        )
                        lastPanDxDp = 0f
                        lastPanDyDp = 0f
                        baseSeekMs = viewModel.currentPositionMs()
                        baseSeekMediaId = state.mediaId
                        seekTapAccumulator.reset()
                        seekPreview = null
                        seekActive = false
                        seekTracker = IncrementalSeekTracker(baseSeekMs, state.playback.durationMs)
                        lastSeekHapticTarget = null
                        lastSeekHapticAt = 0L
                    }

                    is PlayerGesture.Drag -> {
                        val mode = dragMode ?: run {
                            val horizontal = abs(gesture.dxDp) > abs(gesture.dyDp)
                            when {
                                // 双指放大态下单指滑动直接平移画面，不误触进退或亮/音量。
                                !state.locked && state.videoTransform.zoom > PAN_ZOOM_THRESHOLD -> DragMode.PAN
                                horizontal && state.gesturePrefs.seekGestureEnabled &&
                                    !state.locked && state.playback.durationMs > 0L -> DragMode.SEEK
                                !horizontal && dragOnLeftHalf && state.gesturePrefs.brightnessGestureEnabled -> DragMode.BRIGHTNESS
                                !horizontal && !dragOnLeftHalf && state.gesturePrefs.volumeGestureEnabled -> DragMode.VOLUME
                                else -> DragMode.IGNORED
                            }
                        }.also { dragMode = it }

                        when (mode) {
                            DragMode.PAN -> {
                                val deltaXPx = (gesture.dxDp - lastPanDxDp) * density
                                val deltaYPx = (gesture.dyDp - lastPanDyDp) * density
                                lastPanDxDp = gesture.dxDp
                                lastPanDyDp = gesture.dyDp
                                val next = applyPinchToTransform(
                                    current = currentState.value.videoTransform,
                                    zoomFactor = 1f,
                                    panDelta = Offset(deltaXPx, deltaYPx),
                                    containerSize = dragContainerSize,
                                )
                                viewModel.updateVideoTransform(next)
                            }

                            DragMode.SEEK -> {
                                if (!state.locked && state.gesturePrefs.seekGestureEnabled &&
                                    state.playback.durationMs > 0L && state.mediaId == baseSeekMediaId
                                ) {
                                    val tracker = seekTracker ?: IncrementalSeekTracker(baseSeekMs, state.playback.durationMs)
                                        .also { seekTracker = it }
                                    val preview = tracker.update(
                                        dxDp = gesture.dxDp,
                                        dyDp = gesture.dyDp,
                                        elapsedMs = gesture.elapsedMs,
                                    )
                                    if (preview != null) {
                                        seekPreview = preview
                                        seekActive = true
                                        gestureMessage = null
                                        doubleTapRipple = null
                                        val now = SystemClock.uptimeMillis()
                                        if (state.gesturePrefs.hapticsEnabled &&
                                            !preview.cancelled &&
                                            lastSeekHapticTarget != preview.targetMs &&
                                            (lastSeekHapticTarget == null || now - lastSeekHapticAt >= 70L)
                                        ) {
                                            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                            lastSeekHapticTarget = preview.targetMs
                                            lastSeekHapticAt = now
                                        }
                                    }
                                } else {
                                    seekPreview = null
                                    seekActive = false
                                    seekTracker = null
                                    dragMode = DragMode.IGNORED
                                }
                            }

                            DragMode.BRIGHTNESS -> {
                                // 亮度最低锁定在 0.01f，避免暗室滑到底突然切回系统自动亮度造成刺眼突亮。
                                val next = (baseBrightness - gesture.dyFraction).coerceIn(0.01f, 1f)
                                if (abs(next - brightness) >= 0.005f || meterFeedback == null) {
                                    brightness = next
                                    // 夜间模式下若用户手调亮度，尊重当前手调，不再记录旧值复原。
                                    if (currentState.value.nightModeEnabled) brightnessBeforeNightMode = null
                                    applyBrightness(activity, next)
                                    showMeter(Icons.Outlined.Brightness6, brightnessLabel, next, PlayerTokens.Warning)
                                }
                            }

                            DragMode.VOLUME -> {
                                val nextVolume = (baseVolume - gesture.dyFraction * maxVolume * 1.5f).roundToInt()
                                    .coerceIn(0, maxVolume)
                                if (nextVolume != volume || meterFeedback == null) {
                                    volume = nextVolume
                                    audioManager?.setStreamVolume(AudioManager.STREAM_MUSIC, nextVolume, 0)
                                    showMeter(
                                        Icons.AutoMirrored.Outlined.VolumeUp,
                                        volumeLabel,
                                        nextVolume.toFloat() / maxVolume,
                                        PlayerTokens.Accent,
                                    )
                                }
                            }
                            DragMode.IGNORED -> Unit
                        }
                    }

                    PlayerGesture.DragEnd -> {
                        val preview = seekPreview
                        val duration = state.playback.durationMs
                        if (dragMode == DragMode.SEEK && preview != null && !preview.cancelled &&
                            preview.deltaMs != 0L &&
                            !state.locked && state.gesturePrefs.seekGestureEnabled &&
                            state.mediaId == baseSeekMediaId && duration > 0L
                        ) {
                            val target = preview.targetMs.coerceIn(0L, duration)
                            if (target != baseSeekMs.coerceIn(0L, duration)) viewModel.seekTo(target)
                        } else if (dragMode == DragMode.SEEK) {
                            seekPreview = null
                        }
                        seekActive = false
                        seekTracker = null
                        dragMode = null
                    }

                    PlayerGesture.DragCancel -> {
                        seekPreview = null
                        seekActive = false
                        seekTracker = null
                        dragMode = null
                    }

                    PlayerGesture.LongPressStart -> {
                        if (state.gesturePrefs.longPressSpeedEnabled) {
                            if (state.gesturePrefs.hapticsEnabled) {
                                view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                            }
                            viewModel.beginTemporarySpeed(state.playbackPrefs.longPressSpeed)
                        }
                    }

                    PlayerGesture.LongPressEnd -> {
                        viewModel.endTemporarySpeed()
                    }

                    is PlayerGesture.PinchZoom -> {
                        val current = currentState.value.videoTransform
                        val next = applyPinchToTransform(
                            current = current,
                            zoomFactor = gesture.zoomFactor,
                            panDelta = gesture.panDelta,
                            containerSize = gesture.containerSize,
                        )
                        viewModel.updateVideoTransform(next)
                        val percent = (2.0.pow(next.zoom.toDouble()) * 100.0).roundToInt()
                        showFeedback(percentFeedbackFormat.format(percent))
                    }

                    PlayerGesture.PinchEnd -> Unit
                }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(PlayerTokens.Scrim)
            .focusRequester(focusRequester)
            .focusable()
            .onKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
                if (state.locked) {
                    if (event.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_BACK) return@onKeyEvent false
                    lockedHintRevision++
                    return@onKeyEvent true
                }
                val step = state.playbackPrefs.seekStepSeconds
                when (event.nativeKeyEvent.keyCode) {
                    KeyEvent.KEYCODE_SPACE, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                        viewModel.playPause()
                        true
                    }
                    KeyEvent.KEYCODE_DPAD_LEFT -> {
                        viewModel.seekBy(-step * 1_000L)
                        showFeedback(seekDeltaFormat.format("−", step.toString()))
                        true
                    }
                    KeyEvent.KEYCODE_DPAD_RIGHT -> {
                        viewModel.seekBy(step * 1_000L)
                        showFeedback(seekDeltaFormat.format("+", step.toString()))
                        true
                    }
                    KeyEvent.KEYCODE_DPAD_UP -> {
                        adjustVolumeBy(1)
                        true
                    }
                    KeyEvent.KEYCODE_DPAD_DOWN -> {
                        adjustVolumeBy(-1)
                        true
                    }
                    KeyEvent.KEYCODE_M -> {
                        toggleMute()
                        true
                    }
                    KeyEvent.KEYCODE_F -> {
                        val aspects = VideoAspect.entries
                        val next = aspects[(state.playback.aspect.ordinal + 1) % aspects.size]
                        viewModel.setAspect(next)
                        showFeedback(aspectLabels[next].orEmpty())
                        true
                    }
                    KeyEvent.KEYCODE_ESCAPE -> {
                        when {
                            showGuide -> {
                                guideDismissed = true
                                viewModel.markPlaybackGuideSeen()
                            }
                            showSubtitleSheet -> showSubtitleSheet = false
                            editingSubtitleAppearance -> editingSubtitleAppearance = false
                            editingSubtitleDelay -> editingSubtitleDelay = false
                            showAudioSheet -> showAudioSheet = false
                            showAspectSheet -> showAspectSheet = false
                            showMoreSheet -> showMoreSheet = false
                            showSleepSheet -> showSleepSheet = false
                            showQueueSheet -> showQueueSheet = false
                            showChapterSheet -> showChapterSheet = false
                            showDecoderSheet -> showDecoderSheet = false
                            showVideoToolsSheet -> showVideoToolsSheet = false
                            showAbLoopSheet -> showAbLoopSheet = false
                            showStatsSheet -> showStatsSheet = false
                            speedControl.active -> speedControl.dismiss()
                            else -> closePlayer()
                        }
                        true
                    }
                    else -> false
                }
            },
    ) {
    PlayerSpeedMenuHost(speedControl, state.playback.speed, feedback = { candidate ->
        val error = state.error
        val fromFan = candidate >= SpeedFanGeometry.Origin
        val actual = state.playback.speed
        val confirmed = state.playback.mediaId == state.mediaId &&
            (if (fromFan) SpeedPresets[candidate] == actual else state.surfaceHoldSpeed == actual)
        if (error != null || confirmed) PlayerFeedbackLayer(avoidFan = if (fromFan && error == null) speedControl.geometry else null) {
            if (error != null) PlayerErrorBanner(error, onDismiss = viewModel::consumeError)
            else PlayerTemporarySpeedHud(actual, describedByFan = fromFan, modifier = if (fromFan) Modifier.onGloballyPositioned {
                speedControl.bubble.hudInRoot = it.boundsInRoot()
            } else Modifier)
        }
    }) {
        // 手势只盖在视频画面上：按钮所在的控件层在它之上，不会被滑动识别抢走点击。
        Box(
            modifier = Modifier
                .fillMaxSize()
                .playerGestures(
                    enabled = !state.locked && !speedControl.active,
                    longPressEnabled = state.gesturePrefs.longPressSpeedEnabled,
                    controlsVisible = controlsVisible,
                ) { gesture ->
                    handleGesture(gesture)
                },
        ) {
            PlayerVideoLayer(
                onSurfaceCreated = { viewModel.attachSurface(surfaceOwner, it) },
                onSurfaceChanged = { surface, width, height -> viewModel.resizeSurface(surfaceOwner, surface, width, height) },
                onSurfaceDestroyed = { viewModel.detachSurface(surfaceOwner, it) },
            )

            if (state.isLoading && !controlsVisible) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(
                        color = PlayerTokens.Text,
                        modifier = Modifier.semantics { contentDescription = loadingDescription },
                    )
                }
            }
        }
        val ripple = doubleTapRipple
        AnimatedVisibility(
            visible = ripple != null && state.error == null && !speedControl.expanded && !inPip,
            enter = fadeIn(tween(110)),
            exit = fadeOut(tween(180)),
        ) {
            if (ripple != null) {
                DoubleTapRippleOverlay(
                    rewind = ripple.rewind,
                    accumulatedSeconds = ripple.accumulatedSeconds,
                    revision = ripple.revision,
                )
            }
        }
        val preview = seekPreview
        val message = gestureMessage
        val meter = meterFeedback
        val showReplay = state.playback.status == PlaybackStatus.ENDED && state.controlsVisible && !state.locked
        val showFeedbackLayer = state.error == null && state.surfaceHoldSpeed == null && !speedControl.expanded &&
            (preview != null || meter != null || message != null || showReplay)
        AnimatedVisibility(
            visible = showFeedbackLayer,
            enter = fadeIn(tween(140)),
            exit = fadeOut(tween(120)),
        ) {
            PlayerFeedbackLayer {
                when {
                    preview != null -> PlayerSeekGestureOverlay(preview)
                    meter != null -> PlayerMeterHud(meter.icon, meter.label, meter.fraction, accent = meter.accent)
                    message != null -> PlayerFeedbackPill(message)
                    else -> Surface(
                        color = PlayerTokens.ReplayScrim,
                        shape = MaterialTheme.shapes.medium,
                        border = BorderStroke(1.dp, PlayerTokens.LockBorder),
                        onClick = viewModel::playPause,
                        modifier = Modifier.defaultMinSize(
                            minWidth = PlayerTokens.MinTouchTarget,
                            minHeight = PlayerTokens.MinTouchTarget,
                        ),
                    ) {
                        Text(
                            stringResource(R.string.player_ended_replay),
                            style = MaterialTheme.typography.titleSmall,
                            color = PlayerTokens.Text,
                            modifier = Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.md),
                        )
                    }
                }
            }
        }

        // 控件层独立：顶部、底部与浮层按钮优先接收触摸；扇面展开时柔和淡隐，避免与扇面叠字同时保留已建立的指针链。
        val chromeAlpha by animateFloatAsState(
            targetValue = if (speedControl.expanded) 0f else 1f,
            animationSpec = tween(130),
            label = "playerChromeAlpha",
        )
        Box(modifier = Modifier.fillMaxSize().graphicsLayer { alpha = chromeAlpha }) {
            Column(modifier = Modifier.fillMaxSize()) {
                AnimatedVisibility(visible = topBarVisible, enter = fadeIn(tween(150)), exit = fadeOut(tween(120))) {
                    PlayerTopBar(
                        title = state.title,
                        onBack = { interactionRevision++; closePlayer() },
                        onRotate = { interactionRevision++; cycleOrientation() },
                        onOpenSubtitle = { interactionRevision++; showSubtitleSheet = true },
                        onOpenMore = { interactionRevision++; showMoreSheet = true },
                        onEnterPip = if (pipSupported) ({ interactionRevision++; enterPip(); Unit }) else null,
                        hasNonDefaultState = state.sleepTimer != SleepTimerState.Off ||
                            state.nightModeEnabled ||
                            state.playback.aspect != state.playbackPrefs.defaultAspect ||
                            !state.videoTransform.isDefault ||
                            !state.videoColor.isDefault ||
                            state.deinterlace ||
                            state.abLoop.pointAMs != null ||
                            state.audioDelayMs != 0L ||
                            state.softwareVolume != 1.0f,
                        hasSubtitleState = state.subtitleDelayMs != 0L,
                    )
                }
                AnimatedVisibility(
                    visible = !state.videoTransform.isDefault && controlsVisible && !state.locked && !inPip,
                    enter = fadeIn(tween(150)),
                    exit = fadeOut(tween(120)),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = Spacing.xs),
                        contentAlignment = Alignment.Center,
                    ) {
                        Surface(
                            onClick = {
                                interactionRevision++
                                viewModel.resetVideoTransform()
                            },
                            shape = PlayerTokens.PillShape,
                            color = PlayerTokens.LockScrim,
                            border = BorderStroke(1.dp, PlayerTokens.LockBorder),
                            contentColor = PlayerTokens.Text,
                            modifier = Modifier.heightIn(min = PlayerTokens.MinTouchTarget),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = Spacing.md, vertical = Spacing.xs),
                            ) {
                                Icon(Icons.Outlined.Refresh, contentDescription = null, tint = PlayerTokens.Text)
                                Spacer(Modifier.width(Spacing.xs))
                                Text(
                                    text = stringResource(R.string.player_reset_video_transform),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = PlayerTokens.Text,
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.weight(1f))
                AnimatedVisibility(visible = controlsVisible, enter = fadeIn(tween(150)), exit = fadeOut(tween(120))) {
                    PlayerBottomControlsHost(
                        progressFlow = viewModel.progressState,
                        status = state.playback.status,
                        seekStepSeconds = state.playbackPrefs.seekStepSeconds,
                        onSeekPreview = { seekPreview = null },
                        onSeekCommit = { fraction ->
                            val duration = state.playback.durationMs
                            if (duration > 0) viewModel.seekTo((fraction * duration).toLong())
                        },
                        onScrubbingChanged = {
                            sliderScrubbing = it
                            if (!it) {
                                previewFrame = null
                                interactionRevision++
                            }
                        },
                        onSeekBack = {
                            interactionRevision++
                            viewModel.seekBy(-state.playbackPrefs.seekStepSeconds * 1_000L)
                        },
                        onSeekForward = {
                            interactionRevision++
                            viewModel.seekBy(state.playbackPrefs.seekStepSeconds * 1_000L)
                        },
                        onPlayPause = {
                            interactionRevision++
                            viewModel.playPause()
                        },
                        speedControl = { modifier -> PlayerSpeedButton(state.playback.speed, speedControl, modifier) },
                        onOpenQueue = { interactionRevision++; showQueueSheet = true },
                        onLock = { interactionRevision++; viewModel.toggleLock() },
                        chapters = state.chapters,
                        abLoop = state.abLoop,
                        previewFrame = if (sliderScrubbing) previewFrame else null,
                        onRequestPreviewFrame = if (framePreviewer != null) {
                            { targetMs ->
                                framePreviewer.requestFrame(targetMs) { _, frame ->
                                    view.post {
                                        if (currentSliderScrubbing.value) {
                                            previewFrame = frame
                                        }
                                    }
                                }
                            }
                        } else {
                            null
                        },
                        onChapterSnapHaptic = {
                            if (currentState.value.gesturePrefs.hapticsEnabled) {
                                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            }
                        },
                    )
                }
            }
        }

        AnimatedVisibility(
            visible = editingSubtitleAppearance,
            enter = fadeIn(tween(150)),
            exit = fadeOut(tween(120)),
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            PlayerSubtitleAppearancePanel(
                preferences = state.subtitlePrefs,
                actions = remember(viewModel) {
                    com.privateplayer.core.design.components.SubtitleAppearanceActions(
                        fontScale = viewModel::setSubtitleFontScale,
                        font = viewModel::setSubtitleFont,
                        fontStyle = viewModel::setSubtitleFontStyle,
                        textColor = viewModel::setSubtitleTextColor,
                        background = viewModel::setSubtitleBackground,
                        verticalOffset = viewModel::setSubtitleVerticalOffset,
                        overrideAss = viewModel::setSubtitleOverrideAss,
                        preview = viewModel::previewSubtitleStyle,
                        outlineWidth = viewModel::setSubtitleOutlineWidth,
                        shadowEnabled = viewModel::setSubtitleShadowEnabled,
                    )
                },
                onResetAll = viewModel::resetSubtitleAppearance,
                onSwitchDelay = { editingSubtitleAppearance = false; editingSubtitleDelay = true },
                onBack = { editingSubtitleAppearance = false; showSubtitleSheet = true },
                onDone = { editingSubtitleAppearance = false },
            )
        }

        AnimatedVisibility(
            visible = editingSubtitleDelay,
            enter = fadeIn(tween(150)),
            exit = fadeOut(tween(120)),
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            PlayerSubtitleDelayPanel(
                subtitleDelayMs = state.subtitleDelayMs,
                delayStepMs = state.subtitlePrefs.delayStepMs,
                onAdjustDelay = viewModel::adjustSubtitleDelay,
                onResetDelay = viewModel::resetSubtitleDelay,
                onSwitchAppearance = { editingSubtitleDelay = false; editingSubtitleAppearance = true },
                onBack = { editingSubtitleDelay = false; showSubtitleSheet = true },
                onDone = { editingSubtitleDelay = false },
            )
        }

        if (state.locked && !inPip) {
            // 锁屏态捕获单击呼出解锁键，不放行其他手势；解锁浮标位于左下拇指区并避开系统手势边。
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClickLabel = unlockLayerLabel,
                    ) { lockedHintRevision++ },
            ) {
                AnimatedVisibility(
                    visible = lockedHintVisible,
                    enter = fadeIn(),
                    exit = fadeOut(),
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .windowInsetsPadding(
                            WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Start),
                        )
                        .padding(start = Spacing.xl, bottom = Spacing.xl),
                ) {
                    LockedIndicator(onUnlock = viewModel::toggleLock)
                }
            }
        }
    }
    if (showGuide) {
        GestureGuideOverlay(
            onDismiss = {
                guideDismissed = true
                viewModel.markPlaybackGuideSeen()
            },
        )
    }

    if (showAspectSheet) {
        PlayerAdaptiveSheet(
            title = stringResource(R.string.player_aspect),
            onDismiss = { showAspectSheet = false },
            onBack = { showAspectSheet = false; showMoreSheet = true },
        ) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = Spacing.lg)) {
                VideoAspect.entries.forEach { aspect ->
                    SelectionRow(
                        label = stringResource(aspect.labelRes),
                        selected = aspect == state.playback.aspect,
                        icon = Icons.Outlined.AspectRatio,
                        onClick = {
                            viewModel.setAspect(aspect)
                            showAspectSheet = false
                        },
                    )
                }
            }
        }
    }

    if (showAudioSheet) {
        AudioControlSheet(
            tracks = state.audioTracks,
            selectedTrackId = state.selectedAudioTrackId,
            audioDelayMs = state.audioDelayMs,
            softwareVolume = state.softwareVolume,
            onSelectTrack = { trackId ->
                viewModel.selectAudioTrack(trackId)
                showAudioSheet = false
            },
            onAdjustDelay = viewModel::adjustAudioDelay,
            onResetDelay = viewModel::resetAudioDelay,
            onVolumeChange = viewModel::setSoftwareVolume,
            onBack = { showAudioSheet = false; showMoreSheet = true },
            onDismiss = { showAudioSheet = false },
        )
    }

    if (showMoreSheet) {
        val liveSleepTimer by viewModel.sleepTimerState.collectAsStateWithLifecycle()
        val moreState = remember(state, liveSleepTimer) { state.copy(sleepTimer = liveSleepTimer) }
        val screenshotAction = {
            showMoreSheet = false
            viewModel.captureScreenshot { result ->
                result.fold(
                    onSuccess = { _ -> showFeedback(screenshotSavedText) },
                    onFailure = { error ->
                        val reason = error.message?.takeIf { it.isNotBlank() } ?: screenshotUnknownErrorText
                        showFeedback(screenshotFailedFormat.format(reason))
                    },
                )
            }
        }
        val abLoopLabel = stringResource(R.string.player_ab_loop)
        val screenshotLabel = stringResource(R.string.player_screenshot)
        val moreActions = moreSheetActions(
            state = moreState,
            onLock = {
                viewModel.toggleLock()
                showMoreSheet = false
            },
            onOpenAudio = {
                showMoreSheet = false
                showAudioSheet = true
            },
            onOpenAspect = {
                showMoreSheet = false
                showAspectSheet = true
            },
            onOpenSleepTimer = {
                showMoreSheet = false
                showSleepSheet = true
            },
            onOpenChapters = {
                showMoreSheet = false
                showChapterSheet = true
            },
            onOpenDecoder = {
                showMoreSheet = false
                showDecoderSheet = true
            },
            onOpenVideoTools = {
                showMoreSheet = false
                showVideoToolsSheet = true
            },
            onOpenAbLoop = {
                showMoreSheet = false
                showAbLoopSheet = true
            },
            onScreenshot = screenshotAction,
            onOpenStats = {
                showMoreSheet = false
                viewModel.refreshDiagnostics()
                showStatsSheet = true
            },
        )
        // A-B 循环与截图已提至顶部 4 格快捷磁贴，下方列表去重保持精炼。
        val listActions = moreActions.filter { it.label != abLoopLabel && it.label != screenshotLabel }
        PlayerAdaptiveSheet(
            title = stringResource(R.string.player_more),
            onDismiss = { showMoreSheet = false },
        ) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = Spacing.lg)) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = Spacing.lg, vertical = Spacing.md),
                ) {
                    MoreQuickTile(
                        icon = Icons.Outlined.Bedtime,
                        label = stringResource(R.string.player_night_mode),
                        active = state.nightModeEnabled,
                        activeColor = PlayerTokens.Accent,
                        onClick = {
                            toggleNightMode(!state.nightModeEnabled)
                            showMoreSheet = false
                        },
                        modifier = Modifier.weight(1f),
                    )
                    val aspectLabel = aspectLabels[state.playback.aspect]
                        ?: stringResource(R.string.player_quick_aspect)
                    MoreQuickTile(
                        icon = Icons.Outlined.AspectRatio,
                        label = aspectLabel,
                        active = state.playback.aspect != state.playbackPrefs.defaultAspect,
                        activeColor = PlayerTokens.Accent,
                        onClick = {
                            val entries = VideoAspect.entries
                            val next = entries[(state.playback.aspect.ordinal + 1) % entries.size]
                            viewModel.setAspect(next)
                            showFeedback(aspectLabels[next].orEmpty())
                        },
                        modifier = Modifier.weight(1f),
                    )
                    MoreQuickTile(
                        icon = Icons.Outlined.CameraAlt,
                        label = stringResource(R.string.player_quick_screenshot),
                        active = false,
                        activeColor = PlayerTokens.Accent,
                        onClick = screenshotAction,
                        modifier = Modifier.weight(1f),
                    )
                    MoreQuickTile(
                        icon = Icons.Outlined.Repeat,
                        label = stringResource(R.string.player_quick_ab_loop),
                        active = state.abLoop.pointAMs != null || state.abLoop.pointBMs != null,
                        activeColor = PlayerTokens.Warning,
                        onClick = {
                            showMoreSheet = false
                            showAbLoopSheet = true
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
                HorizontalDivider()
                listActions.forEach { action ->
                    SelectionRow(
                        label = action.label,
                        selected = false,
                        icon = action.icon,
                        supportingText = action.supportingText,
                        onClick = action.onClick,
                    )
                }
            }
        }
    }

    if (showChapterSheet) {
        ChapterSheet(
            chapters = state.chapters,
            onSelectChapter = { chapter ->
                viewModel.jumpToChapter(chapter)
                showChapterSheet = false
            },
            onBack = { showChapterSheet = false; showMoreSheet = true },
            onDismiss = { showChapterSheet = false },
        )
    }

    if (showDecoderSheet) {
        DecoderModeSheet(
            current = state.playbackPrefs.hardwareDecoderMode,
            onSelect = { mode ->
                viewModel.setHardwareDecoderMode(mode)
                showDecoderSheet = false
            },
            onBack = { showDecoderSheet = false; showMoreSheet = true },
            onDismiss = { showDecoderSheet = false },
        )
    }

    AnimatedVisibility(
        visible = showVideoToolsSheet,
        enter = fadeIn(tween(150)),
        exit = fadeOut(tween(120)),
    ) {
        VideoToolsSheet(
            transform = state.videoTransform,
            color = state.videoColor,
            deinterlace = state.deinterlace,
            onRotate90 = viewModel::rotateVideo90,
            onToggleMirror = viewModel::toggleVideoMirror,
            onDeinterlaceChange = viewModel::setDeinterlace,
            onColorChange = viewModel::updateVideoColor,
            onResetTransform = viewModel::resetVideoTransform,
            onResetColor = viewModel::resetVideoColor,
            onStepFrame = viewModel::stepFrame,
            onBack = { showVideoToolsSheet = false; showMoreSheet = true },
            onDismiss = { showVideoToolsSheet = false },
            nightModeEnabled = state.nightModeEnabled,
            onToggleNightMode = ::toggleNightMode,
        )
    }

    AnimatedVisibility(
        visible = showAbLoopSheet,
        enter = fadeIn(tween(150)),
        exit = fadeOut(tween(120)),
    ) {
        AbLoopSheet(
            abLoop = state.abLoop,
            onSetPointA = viewModel::setAbLoopPointA,
            onSetPointB = viewModel::setAbLoopPointB,
            onClear = viewModel::clearAbLoop,
            onBack = { showAbLoopSheet = false; showMoreSheet = true },
            onDismiss = { showAbLoopSheet = false },
        )
    }

    if (showStatsSheet) {
        PlayerStatsSheet(
            diagnostics = state.diagnostics,
            onBack = { showStatsSheet = false; showMoreSheet = true },
            onDismiss = { showStatsSheet = false },
        )
    }

    if (showSleepSheet) {
        // 睡眠定时面板独立订阅实时倒计时，避免主播放页每秒全量重组。
        val liveSleepTimer by viewModel.sleepTimerState.collectAsStateWithLifecycle()
        val currentOption = when (val timer = liveSleepTimer) {
            SleepTimerState.Off -> SleepTimerOption.OFF
            SleepTimerState.EndOfEpisode -> SleepTimerOption.END_OF_EPISODE
            is SleepTimerState.Countdown -> timer.option
        }
        PlayerAdaptiveSheet(
            title = stringResource(R.string.player_sleep_timer),
            onDismiss = { showSleepSheet = false },
            onBack = { showSleepSheet = false; showMoreSheet = true },
        ) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = Spacing.lg)) {
                SleepTimerOption.entries.forEach { option ->
                    val remaining = if (option == currentOption && liveSleepTimer is SleepTimerState.Countdown) {
                        stringResource(
                            R.string.player_sleep_remaining,
                            formatDuration((liveSleepTimer as SleepTimerState.Countdown).remainingSeconds * 1_000L),
                        )
                    } else {
                        null
                    }
                    SelectionRow(
                        label = stringResource(option.labelRes),
                        selected = option == currentOption,
                        icon = Icons.Outlined.Bedtime,
                        supportingText = remaining,
                        onClick = {
                            viewModel.setSleepTimer(option) { showFeedback(sleepPausedText) }
                            showSleepSheet = false
                        },
                    )
                }
            }
        }
    }

    if (showQueueSheet) {
        PlaybackQueueSheet(
            state = state,
            onSelectItem = { index ->
                viewModel.playQueueItem(index)
                showQueueSheet = false
            },
            onPlayPrevious = {
                viewModel.playPrevious()
                showQueueSheet = false
            },
            onPlayNext = {
                viewModel.playNext()
                showQueueSheet = false
            },
            onSelectMode = { mode ->
                viewModel.setPlayMode(mode)
            },
            onDismiss = { showQueueSheet = false },
        )
    }

    if (showSubtitleSheet) {
        SubtitleSheet(
            tracks = state.subtitleTracks,
            selectedTrackId = state.selectedSubtitleTrackId,
            secondaryTrackId = state.secondarySubtitleTrackId,
            subtitleDelayMs = state.subtitleDelayMs,
            delayStepMs = state.subtitlePrefs.delayStepMs,
            onSelectTrack = viewModel::selectSubtitleTrack,
            onSelectSecondaryTrack = viewModel::selectSecondarySubtitleTrack,
            onImportSubtitle = {
                showSubtitleSheet = false
                try {
                    subtitlePicker.launch(arrayOf("*/*"))
                } catch (_: ActivityNotFoundException) {
                    showFeedback(pickerUnavailableText)
                }
            },
            onAdjustDelay = viewModel::adjustSubtitleDelay,
            onResetDelay = viewModel::resetSubtitleDelay,
            onLiveDelay = { showSubtitleSheet = false; editingSubtitleDelay = true },
            onAppearance = { showSubtitleSheet = false; editingSubtitleAppearance = true },
            onDismiss = { showSubtitleSheet = false },
        )
    }
    }
}


/** 播放模式各自使用语义相符的图标，避免四种模式共用同一个图标。 */
private val PlayMode.icon: ImageVector
    get() = when (this) {
        PlayMode.SEQUENTIAL -> Icons.AutoMirrored.Outlined.PlaylistPlay
        PlayMode.REPEAT_ONE -> Icons.Outlined.RepeatOne
        PlayMode.REPEAT_ALL -> Icons.Outlined.Repeat
        PlayMode.SHUFFLE -> Icons.Outlined.Shuffle
    }

/**
 * “画面比例”面板的条目（F-19：与“旋转屏幕”完全分离）。
 * 抽成共享构建器，保证页面与仪器化测试断言同一份内容。
 */
@Composable
fun aspectSheetActions(current: VideoAspect, onPick: (VideoAspect) -> Unit): List<SheetAction> =
    VideoAspect.entries.map { aspect ->
        SheetAction(
            label = stringResource(aspect.labelRes),
            icon = Icons.Outlined.AspectRatio,
            kind = SheetActionKind.SingleChoice,
            selected = aspect == current,
            onClick = { onPick(aspect) },
        )
    }

/**
 * “更多”面板的条目：音轨、画面比例、定时、章节与专业工具导航。
 * 锁屏已置于底栏独立按钮、旋转屏幕已置于顶栏独立按钮，此处不再重复。
 */
@Composable
fun moreSheetActions(
    state: PlayerUiState,
    onLock: () -> Unit = {},
    onOpenAudio: () -> Unit,
    onOpenAspect: () -> Unit,
    onOpenSleepTimer: (() -> Unit)? = null,
    onOpenChapters: () -> Unit = {},
    onOpenDecoder: () -> Unit = {},
    onOpenVideoTools: () -> Unit = {},
    onOpenAbLoop: () -> Unit = {},
    onScreenshot: () -> Unit = {},
    onOpenStats: () -> Unit = {},
): List<SheetAction> = buildList {
    @Suppress("UNUSED_EXPRESSION")
    onLock
    add(
        SheetAction(
            label = stringResource(R.string.player_audio_sheet_title),
            icon = Icons.AutoMirrored.Outlined.VolumeUp,
            kind = SheetActionKind.Navigation,
            supportingText = state.audioTracks.firstOrNull { it.id == state.selectedAudioTrackId }?.label,
            onClick = onOpenAudio,
        ),
    )
    add(
        SheetAction(
            label = stringResource(R.string.player_aspect),
            icon = Icons.Outlined.AspectRatio,
            kind = SheetActionKind.Navigation,
            supportingText = stringResource(state.playback.aspect.labelRes),
            onClick = onOpenAspect,
        ),
    )
    if (onOpenSleepTimer != null) {
        val sleepSummary = when (val timer = state.sleepTimer) {
            SleepTimerState.Off -> stringResource(R.string.player_sleep_off)
            SleepTimerState.EndOfEpisode -> stringResource(R.string.player_sleep_end_of_episode)
            is SleepTimerState.Countdown -> stringResource(
                R.string.player_sleep_remaining,
                formatDuration(timer.remainingSeconds * 1_000L),
            )
        }
        add(
            SheetAction(
                label = stringResource(R.string.player_sleep_timer),
                icon = Icons.Outlined.Bedtime,
                kind = SheetActionKind.Navigation,
                supportingText = sleepSummary,
                onClick = onOpenSleepTimer,
            ),
        )
    }
    if (state.chapters.isNotEmpty()) {
        add(
            SheetAction(
                label = stringResource(R.string.player_chapters),
                icon = Icons.AutoMirrored.Outlined.PlaylistPlay,
                kind = SheetActionKind.Navigation,
                onClick = onOpenChapters,
            ),
        )
    }
    add(
        SheetAction(
            label = stringResource(R.string.player_decoder_mode),
            icon = Icons.Outlined.Memory,
            kind = SheetActionKind.Navigation,
            supportingText = stringResource(state.playbackPrefs.hardwareDecoderMode.labelRes),
            onClick = onOpenDecoder,
        ),
    )
    val videoToolsAdjusted = !state.videoTransform.isDefault ||
        !state.videoColor.isDefault ||
        state.deinterlace
    add(
        SheetAction(
            label = stringResource(R.string.player_video_tools),
            icon = Icons.Outlined.Tune,
            kind = SheetActionKind.Navigation,
            supportingText = if (videoToolsAdjusted) stringResource(R.string.player_video_tools_adjusted) else null,
            onClick = onOpenVideoTools,
        ),
    )
    add(
        SheetAction(
            label = stringResource(R.string.player_ab_loop),
            icon = Icons.Outlined.Repeat,
            kind = SheetActionKind.Navigation,
            onClick = onOpenAbLoop,
        ),
    )
    add(
        SheetAction(
            label = stringResource(R.string.player_screenshot),
            icon = Icons.Outlined.CameraAlt,
            kind = SheetActionKind.Action,
            onClick = onScreenshot,
        ),
    )
    add(
        SheetAction(
            label = stringResource(R.string.player_media_stats),
            icon = Icons.Outlined.Info,
            kind = SheetActionKind.Navigation,
            onClick = onOpenStats,
        ),
    )
}


/**
 * 单选行：字幕轨、播放队列条目与播放模式共用。
 *
 * 当前项显示勾选并用容器色高亮，读屏播报“已选中”，与其它面板的
 * 单选语义保持一致（F-16）。
 */
@Composable
internal fun SelectionRow(
    label: String,
    selected: Boolean,
    maxLines: Int = 1,
    icon: ImageVector? = null,
    supportingText: String? = null,
    onClick: () -> Unit,
) {
    val containerColor = if (selected) {
        MaterialTheme.colorScheme.secondaryContainer
    } else {
        Color.Transparent
    }
    val titleColor = if (selected) {
        MaterialTheme.colorScheme.onSecondaryContainer
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(containerColor)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = PlayerTokens.MinTouchTarget)
                .padding(horizontal = Spacing.lg, vertical = Spacing.sm),
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = titleColor,
                    modifier = Modifier.padding(end = Spacing.md),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodyMedium,
                    color = titleColor,
                    maxLines = maxLines,
                    overflow = TextOverflow.Ellipsis,
                )
                if (supportingText != null) {
                    Text(
                        text = supportingText,
                        style = MaterialTheme.typography.bodySmall.tabular(),
                        color = titleColor.copy(alpha = 0.72f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (selected) {
                Icon(
                    Icons.Outlined.Check,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                )
            }
        }
    }
}

/**
 * 播放队列面板（F-20）。
 *
 * 上半部渲染真实队列：仅当前播放项高亮并带勾选（沿用 F-16 单选语义），
 * 点击其它条目只表达跳转意图，受理与执行由播放会话负责（[PlayerViewModel.playQueueItem]）。
 * 下半部保留上一集/下一集与播放模式。队列限高懒加载，打开或当前项变化时定位到当前项。
 * 面板窗口复用 [ImmersiveSheetWindowEffect] 保持沉浸式（F-38）。
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PlaybackQueueSheet(
    state: PlayerUiState,
    onSelectItem: (Int) -> Unit,
    onPlayPrevious: () -> Unit,
    onPlayNext: () -> Unit,
    onSelectMode: (PlayMode) -> Unit,
    onDismiss: () -> Unit,
) {
    val listState = rememberLazyListState()
    LaunchedEffect(state.queueIndex) {
        if (state.queueIndex in state.queue.indices) {
            listState.scrollToItem(state.queueIndex)
        }
    }
    val title = when {
        state.queue.isEmpty() -> stringResource(R.string.player_queue_empty_title)
        state.queueIndex in state.queue.indices -> stringResource(R.string.player_queue_title, state.queueIndex + 1, state.queue.size)
        else -> stringResource(R.string.player_queue)
    }
    PlayerAdaptiveSheet(
        title = title,
        onDismiss = onDismiss,
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(bottom = Spacing.md)) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Spacing.lg, vertical = Spacing.sm),
            ) {
                QueueActionButton(
                    label = stringResource(R.string.player_previous),
                    icon = Icons.Outlined.SkipPrevious,
                    enabled = state.hasPrevious,
                    onClick = onPlayPrevious,
                    modifier = Modifier.weight(1f),
                )
                QueueActionButton(
                    label = stringResource(R.string.player_next),
                    icon = Icons.Outlined.SkipNext,
                    enabled = state.hasNext,
                    onClick = onPlayNext,
                    modifier = Modifier.weight(1f),
                )
            }
            HorizontalDivider()
            if (state.queue.isNotEmpty()) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .heightIn(max = 300.dp)
                        .testTag("播放队列列表"),
                ) {
                    itemsIndexed(state.queue, key = { index, item -> "${item.mediaId}:${item.path}:$index" }) { index, item ->
                        // 隐私：只展示文件名，不展示完整路径。
                        SelectionRow(
                            label = item.path.substringAfterLast('/').ifBlank { item.path },
                            selected = index == state.queueIndex,
                            onClick = { onSelectItem(index) },
                        )
                    }
                }
            }
            HorizontalDivider()
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Spacing.lg, vertical = Spacing.sm),
            ) {
                PlayMode.entries.forEach { mode ->
                    val selected = mode == state.playMode
                    FilterChip(
                        selected = selected,
                        onClick = { onSelectMode(mode) },
                        leadingIcon = {
                            Icon(mode.icon, contentDescription = null)
                        },
                        label = { Text(stringResource(mode.labelRes)) },
                    )
                }
            }
        }
    }
}

/** 「更多」抽屉顶部 4 格圆角磨砂快捷磁贴：高频操作一步直达。 */
@Composable
private fun MoreQuickTile(
    icon: ImageVector,
    label: String,
    active: Boolean,
    activeColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val containerColor = if (active) {
        activeColor.copy(alpha = 0.22f)
    } else {
        MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val borderColor = if (active) activeColor.copy(alpha = 0.65f) else PlayerTokens.LockBorder
    val contentColor = if (active) PlayerTokens.Text else MaterialTheme.colorScheme.onSurface
    val iconColor = if (active) activeColor else MaterialTheme.colorScheme.onSurfaceVariant
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(Radius.card),
        color = containerColor,
        contentColor = contentColor,
        border = BorderStroke(1.dp, borderColor),
        modifier = modifier.heightIn(min = 68.dp),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(Spacing.xs, Alignment.CenterVertically),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing.xs, vertical = Spacing.sm),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconColor,
                modifier = Modifier.size(22.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = contentColor,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** 队列面板中的上一集/下一集动作行：是动作不是选择，不带任何勾选标记。 */
@Composable
private fun QueueActionButton(
    label: String,
    icon: ImageVector,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val contentAlpha = if (enabled) 1f else 0.38f
    val contentColor = MaterialTheme.colorScheme.onSurface.copy(alpha = contentAlpha)
    val iconColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = contentAlpha)
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(Radius.thumbnail),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = contentColor,
        modifier = modifier.heightIn(min = Spacing.xxxl),
    ) {
        Row(
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = Spacing.md, vertical = Spacing.md),
        ) {
            Icon(icon, contentDescription = null, tint = iconColor)
            Spacer(Modifier.width(Spacing.sm))
            Text(text = label, style = MaterialTheme.typography.bodyMedium, color = contentColor)
        }
    }
}

// ---------------------------------------------------------------- 系统能力

private fun Context.findActivity(): Activity? {
    var current: Context? = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return null
}

internal fun orientationFor(mode: PlayerOrientationMode, width: Int?, height: Int?): Int = when (mode) {
    PlayerOrientationMode.PORTRAIT -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
    PlayerOrientationMode.LANDSCAPE -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
    PlayerOrientationMode.SYSTEM -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
    PlayerOrientationMode.AUTO -> when {
        width != null && height != null && width > 0 && height > 0 && width > height ->
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        width != null && height != null && width > 0 && height > 0 && height > width ->
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
        else -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
    }
}

private fun readBrightness(activity: Activity?): Float {
    val windowValue = activity?.window?.attributes?.screenBrightness ?: -1f
    if (windowValue >= 0f) return windowValue
    val resolver = activity?.contentResolver ?: return 0.5f
    val system = runCatching {
        Settings.System.getInt(resolver, Settings.System.SCREEN_BRIGHTNESS)
    }.getOrDefault(128)
    return (system / 255f).coerceIn(0.05f, 1f)
}

private fun applyBrightness(activity: Activity?, value: Float) {
    val window = activity?.window ?: return
    val attributes = window.attributes
    attributes.screenBrightness = value
    window.attributes = attributes
}
