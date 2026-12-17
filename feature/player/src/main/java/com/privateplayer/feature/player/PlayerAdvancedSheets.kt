package com.privateplayer.feature.player

import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.privateplayer.core.common.format.formatBitrate
import com.privateplayer.core.common.format.formatDuration
import com.privateplayer.core.design.components.ImmersiveSheetWindowEffect
import com.privateplayer.core.design.components.InfoRow
import com.privateplayer.core.design.components.SwitchRow
import com.privateplayer.core.design.theme.Obsidian
import com.privateplayer.core.design.theme.Radius
import com.privateplayer.core.design.theme.Spacing
import com.privateplayer.core.design.theme.tabular
import com.privateplayer.core.playback.AbLoopState
import com.privateplayer.core.playback.MediaChapter
import com.privateplayer.core.playback.MediaTrack
import com.privateplayer.core.playback.PlaybackDiagnostics
import com.privateplayer.core.playback.VideoColorAdjustment
import com.privateplayer.core.playback.VideoTransform
import com.privateplayer.domain.model.HardwareDecoderMode
import java.util.Locale
import kotlin.math.roundToInt

/**
 * 播放器自适应面板容器：
 * - 横屏或宽屏下以右侧半透明暗色玻璃抽屉贴边呈现，左侧画面保持清晰无黑幕遮挡；
 * - 竖屏下沿用沉浸式底部面板，均支持从二级面板一键返回「更多」。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PlayerAdaptiveSheet(
    title: String,
    onDismiss: () -> Unit,
    onBack: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE ||
        configuration.screenWidthDp >= 560
    val backLabel = stringResource(R.string.player_panel_back)

    if (isLandscape) {
        BackHandler(onBack = onBack ?: onDismiss)
        Box(Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onDismiss,
                    ),
            )
            Surface(
                shape = RoundedCornerShape(topStart = Radius.card, bottomStart = Radius.card),
                color = Obsidian.copy(alpha = 0.92f),
                border = BorderStroke(1.dp, PlayerTokens.LockBorder),
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .fillMaxHeight()
                    .widthIn(max = 340.dp)
                    .fillMaxWidth(0.48f)
                    .semantics { paneTitle = title },
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .windowInsetsPadding(
                            WindowInsets.safeDrawing.only(
                                WindowInsetsSides.Top + WindowInsetsSides.Bottom + WindowInsetsSides.End,
                            ),
                        ),
                ) {
                    SheetHeaderRow(title = title, backLabel = backLabel, onBack = onBack)
                    HorizontalDivider()
                    content()
                }
            }
        }
    } else {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = onDismiss,
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ) {
            ImmersiveSheetWindowEffect()
            Column(modifier = Modifier.fillMaxWidth()) {
                SheetHeaderRow(title = title, backLabel = backLabel, onBack = onBack)
                HorizontalDivider()
                content()
            }
        }
    }
}

@Composable
private fun SheetHeaderRow(
    title: String,
    backLabel: String,
    onBack: (() -> Unit)?,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = if (onBack != null) Spacing.xs else Spacing.lg,
                end = Spacing.sm,
                top = Spacing.xs,
                bottom = Spacing.xs,
            ),
    ) {
        if (onBack != null) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = backLabel)
            }
        }
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        trailing?.invoke()
    }
}

/**
 * 强依赖实时观察画面的非模态半透明玻璃悬浮控制面板（调色、逐帧、A-B 设点共用）。
 * 不铺全屏暗化遮罩，横屏贴右侧、竖屏贴顶部，确保调校所见即所得。
 */
@Composable
private fun PlayerFloatingToolPanel(
    title: String,
    onDismiss: () -> Unit,
    onBack: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE ||
        configuration.screenWidthDp >= 560
    val backLabel = stringResource(R.string.player_panel_back)
    val doneLabel = stringResource(R.string.player_appearance_done)

    BackHandler(onBack = onBack ?: onDismiss)
    Box(Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .matchParentSize()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss,
                ),
        )
        val panelModifier = if (isLandscape) {
            Modifier
                .align(Alignment.CenterEnd)
                .windowInsetsPadding(
                    WindowInsets.safeDrawing.only(
                        WindowInsetsSides.Top + WindowInsetsSides.Bottom + WindowInsetsSides.End,
                    ),
                )
                .padding(Spacing.sm)
                .widthIn(max = 320.dp)
                .fillMaxWidth(0.45f)
                .heightIn(max = 360.dp)
        } else {
            Modifier
                .align(Alignment.TopCenter)
                .windowInsetsPadding(
                    WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
                )
                .padding(Spacing.sm)
                .widthIn(max = 480.dp)
                .fillMaxWidth()
                .heightIn(max = 360.dp)
        }
        Surface(
            shape = RoundedCornerShape(Radius.card),
            color = Obsidian.copy(alpha = 0.86f),
            border = BorderStroke(1.dp, PlayerTokens.LockBorder),
            modifier = panelModifier.semantics { paneTitle = title },
        ) {
            Column(Modifier.fillMaxWidth()) {
                SheetHeaderRow(
                    title = title,
                    backLabel = backLabel,
                    onBack = onBack,
                    trailing = {
                        TextButton(onClick = onDismiss) { Text(doneLabel) }
                    },
                )
                HorizontalDivider()
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(bottom = Spacing.md),
                    content = content,
                )
            }
        }
    }
}

/** 解码模式单选面板：切换后由调用方负责关闭面板。 */
@Composable
internal fun DecoderModeSheet(
    current: HardwareDecoderMode,
    onSelect: (HardwareDecoderMode) -> Unit,
    onDismiss: () -> Unit,
    onBack: (() -> Unit)? = null,
) {
    PlayerAdaptiveSheet(
        title = stringResource(R.string.player_decoder_mode),
        onDismiss = onDismiss,
        onBack = onBack,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(bottom = Spacing.lg),
        ) {
            HardwareDecoderMode.entries.forEach { mode ->
                SelectionRow(
                    label = stringResource(mode.labelRes),
                    selected = mode == current,
                    icon = Icons.Outlined.Memory,
                    onClick = { onSelect(mode) },
                )
            }
        }
    }
}

/** 音轨与音频增强面板：音轨详情、音频延迟与软件音量增益。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AudioControlSheet(
    tracks: List<MediaTrack>,
    selectedTrackId: String?,
    audioDelayMs: Long,
    softwareVolume: Float,
    onSelectTrack: (String?) -> Unit,
    onAdjustDelay: (Long) -> Unit,
    onResetDelay: () -> Unit,
    onVolumeChange: (Float) -> Unit,
    onDismiss: () -> Unit,
    onBack: (() -> Unit)? = null,
) {
    val title = stringResource(R.string.player_audio_sheet_title)
    val emptyLabel = stringResource(R.string.player_audio_none)
    val delayLabel = stringResource(R.string.player_audio_delay)
    val delayText = formatAudioDelay(audioDelayMs)
    val resetLabel = stringResource(R.string.player_reset)
    val volumeGainLabel = stringResource(R.string.player_audio_volume_gain)
    val volumePercent = stringResource(
        R.string.player_percent_format,
        (softwareVolume.coerceIn(0.5f, 2f) * 100f).roundToInt(),
    )
    val boostHint = stringResource(R.string.player_audio_volume_boost_hint)
    val delayButtonColor = if (audioDelayMs != 0L) PlayerTokens.Warning else MaterialTheme.colorScheme.primary

    PlayerAdaptiveSheet(
        title = title,
        onDismiss = onDismiss,
        onBack = onBack,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(bottom = Spacing.lg),
        ) {
            if (tracks.isEmpty()) {
                Text(
                    text = emptyLabel,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.sm),
                )
            } else {
                tracks.forEach { track ->
                    SelectionRow(
                        label = track.label,
                        selected = track.id == selectedTrackId,
                        icon = Icons.AutoMirrored.Outlined.VolumeUp,
                        supportingText = audioTrackSupportingText(track),
                        onClick = { onSelectTrack(track.id) },
                    )
                }
            }
            HorizontalDivider(modifier = Modifier.padding(top = Spacing.sm))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Spacing.lg, vertical = Spacing.sm),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = delayLabel,
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = delayText,
                        style = MaterialTheme.typography.labelLarge.tabular(),
                        color = delayButtonColor,
                    )
                }
                FlowRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = Spacing.xs),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.xs, Alignment.CenterHorizontally),
                    verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                ) {
                    listOf(-250L, -50L).forEach { delta ->
                        FilledTonalButton(
                            onClick = { onAdjustDelay(delta) },
                            modifier = Modifier.heightIn(min = PlayerTokens.MinTouchTarget),
                        ) {
                            Text(stringResource(R.string.player_audio_delay_minus, (-delta).toInt()))
                        }
                    }
                    TextButton(
                        onClick = onResetDelay,
                        enabled = audioDelayMs != 0L,
                        modifier = Modifier.heightIn(min = PlayerTokens.MinTouchTarget),
                    ) {
                        Text(resetLabel)
                    }
                    listOf(50L, 250L).forEach { delta ->
                        FilledTonalButton(
                            onClick = { onAdjustDelay(delta) },
                            modifier = Modifier.heightIn(min = PlayerTokens.MinTouchTarget),
                        ) {
                            Text(stringResource(R.string.player_audio_delay_plus, delta.toInt()))
                        }
                    }
                }
            }
            HorizontalDivider()
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Spacing.lg, vertical = Spacing.sm),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = volumeGainLabel,
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = volumePercent,
                        style = MaterialTheme.typography.labelLarge.tabular(),
                        color = if (softwareVolume > 1f) PlayerTokens.Warning else MaterialTheme.colorScheme.primary,
                    )
                }
                Slider(
                    value = softwareVolume.coerceIn(0.5f, 2f),
                    onValueChange = { raw -> onVolumeChange((raw * 20f).roundToInt() / 20f) },
                    valueRange = 0.5f..2f,
                    steps = 29,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = PlayerTokens.MinTouchTarget)
                        .semantics {
                            contentDescription = volumeGainLabel
                            stateDescription = volumePercent
                        },
                )
                if (softwareVolume > 1f) {
                    Text(
                        text = boostHint,
                        style = MaterialTheme.typography.labelSmall,
                        color = PlayerTokens.Warning,
                    )
                }
                Row(
                    horizontalArrangement = Arrangement.End,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    TextButton(
                        onClick = { onVolumeChange(1f) },
                        enabled = softwareVolume != 1f,
                        modifier = Modifier.heightIn(min = PlayerTokens.MinTouchTarget),
                    ) {
                        Text(resetLabel)
                    }
                }
            }
        }
    }
}

@Composable
private fun formatAudioDelay(delayMs: Long): String = when {
    delayMs > 0L -> stringResource(R.string.player_audio_delay_value_signed, "+", delayMs)
    else -> stringResource(R.string.player_audio_delay_value, delayMs)
}

@Composable
private fun audioTrackSupportingText(track: MediaTrack): String? {
    val language = track.language?.takeIf { it.isNotBlank() }
    val codec = track.codec?.takeIf { it.isNotBlank() }
    val channels = audioChannelLabel(track.channelCount)
    return listOfNotNull(language, codec, channels)
        .takeIf { it.isNotEmpty() }
        ?.joinToString(" · ")
}

@Composable
private fun audioChannelLabel(count: Int?): String? {
    if (count == null || count <= 0) return null
    return when (count) {
        1 -> stringResource(R.string.player_audio_channels_mono)
        2 -> stringResource(R.string.player_audio_channels_stereo)
        6 -> stringResource(R.string.player_audio_channels_51)
        8 -> stringResource(R.string.player_audio_channels_71)
        else -> stringResource(R.string.player_audio_channels_count, count)
    }
}

/** 章节导航面板：点击章节跳转后由调用方关闭。 */
@Composable
internal fun ChapterSheet(
    chapters: List<MediaChapter>,
    onSelectChapter: (MediaChapter) -> Unit,
    onDismiss: () -> Unit,
    onBack: (() -> Unit)? = null,
) {
    val untitled = stringResource(R.string.player_chapter_untitled)
    val title = stringResource(R.string.player_chapters)

    PlayerAdaptiveSheet(
        title = title,
        onDismiss = onDismiss,
        onBack = onBack,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(bottom = Spacing.lg),
        ) {
            chapters.forEach { chapter ->
                val chapterTitle = chapter.title.ifBlank { untitled }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = PlayerTokens.MinTouchTarget)
                        .clickable { onSelectChapter(chapter) }
                        .padding(horizontal = Spacing.lg, vertical = Spacing.sm),
                ) {
                    Text(
                        text = chapterTitle,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(Spacing.md))
                    Text(
                        text = formatMediaTime(chapter.startMs),
                        style = MaterialTheme.typography.bodyMedium.tabular(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/** 画面与色彩悬浮面板：无全屏黑幕，实时边看视频边调旋转/镜像、去隔行、色彩与逐帧。 */
@Composable
internal fun VideoToolsSheet(
    transform: VideoTransform,
    color: VideoColorAdjustment,
    deinterlace: Boolean,
    onRotate90: () -> Unit,
    onToggleMirror: () -> Unit,
    onDeinterlaceChange: (Boolean) -> Unit,
    onColorChange: (VideoColorAdjustment) -> Unit,
    onResetTransform: () -> Unit,
    onResetColor: () -> Unit,
    onStepFrame: (Boolean) -> Unit,
    onDismiss: () -> Unit,
    onBack: (() -> Unit)? = null,
    nightModeEnabled: Boolean = false,
    onToggleNightMode: ((Boolean) -> Unit)? = null,
) {
    val currentColor by rememberUpdatedState(color)
    val title = stringResource(R.string.player_video_tools)
    val nightModeLabel = stringResource(R.string.player_night_mode)
    val nightModeDesc = stringResource(R.string.player_night_mode_desc)
    val rotateLabel = stringResource(R.string.player_rotate_video_90)
    val mirrorLabel = stringResource(R.string.player_mirror_video)
    val resetLabel = stringResource(R.string.player_reset_video_and_color)
    val deinterlaceLabel = stringResource(R.string.player_deinterlace)
    val colorAdjustLabel = stringResource(R.string.player_color_adjust)
    val brightnessLabel = stringResource(R.string.player_brightness)
    val contrastLabel = stringResource(R.string.player_contrast)
    val saturationLabel = stringResource(R.string.player_saturation)
    val stepFrameLabel = stringResource(R.string.player_step_frame)
    val previousFrameLabel = stringResource(R.string.player_previous_frame)
    val nextFrameLabel = stringResource(R.string.player_next_frame)

    PlayerFloatingToolPanel(
        title = title,
        onDismiss = onDismiss,
        onBack = onBack,
    ) {
        if (onToggleNightMode != null) {
            SwitchRow(
                title = nightModeLabel,
                description = nightModeDesc,
                checked = nightModeEnabled,
                onCheckedChange = onToggleNightMode,
            )
            HorizontalDivider()
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing.lg, vertical = Spacing.sm),
        ) {
            FilledTonalButton(
                onClick = onRotate90,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = PlayerTokens.MinTouchTarget),
            ) {
                Text(rotateLabel)
            }
            FilledTonalButton(
                onClick = onToggleMirror,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = PlayerTokens.MinTouchTarget),
            ) {
                Text(mirrorLabel)
            }
        }
        Row(
            horizontalArrangement = Arrangement.End,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing.lg),
        ) {
            TextButton(
                onClick = {
                    onResetTransform()
                    onResetColor()
                },
                enabled = !transform.isDefault || !color.isDefault,
                modifier = Modifier.heightIn(min = PlayerTokens.MinTouchTarget),
            ) {
                Text(resetLabel)
            }
        }
        HorizontalDivider()
        SwitchRow(
            title = deinterlaceLabel,
            description = null,
            checked = deinterlace,
            onCheckedChange = onDeinterlaceChange,
        )
        HorizontalDivider()
        Text(
            text = colorAdjustLabel,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.sm),
        )
        ColorSliderRow(
            label = brightnessLabel,
            value = color.brightness,
            onValueChange = { onColorChange(currentColor.copy(brightness = it)) },
        )
        ColorSliderRow(
            label = contrastLabel,
            value = color.contrast,
            onValueChange = { onColorChange(currentColor.copy(contrast = it)) },
        )
        ColorSliderRow(
            label = saturationLabel,
            value = color.saturation,
            onValueChange = { onColorChange(currentColor.copy(saturation = it)) },
        )
        HorizontalDivider()
        Text(
            text = stepFrameLabel,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.sm),
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing.lg, vertical = Spacing.xs),
        ) {
            FilledTonalButton(
                onClick = { onStepFrame(false) },
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = PlayerTokens.MinTouchTarget),
            ) {
                Text(previousFrameLabel)
            }
            FilledTonalButton(
                onClick = { onStepFrame(true) },
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = PlayerTokens.MinTouchTarget),
            ) {
                Text(nextFrameLabel)
            }
        }
    }
}

@Composable
private fun ColorSliderRow(
    label: String,
    value: Int,
    onValueChange: (Int) -> Unit,
) {
    val valueLabel = formatSignedValue(value)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.lg, vertical = Spacing.xs),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = valueLabel,
                style = MaterialTheme.typography.labelMedium.tabular(),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Slider(
            value = value.coerceIn(-100, 100).toFloat(),
            onValueChange = { raw -> onValueChange(raw.roundToInt().coerceIn(-100, 100)) },
            valueRange = -100f..100f,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = PlayerTokens.MinTouchTarget)
                .semantics {
                    contentDescription = label
                    stateDescription = valueLabel
                },
        )
    }
}

@Composable
private fun formatSignedValue(value: Int): String =
    if (value > 0) stringResource(R.string.player_value_positive_format, value) else value.toString()

/** A-B 区间循环悬浮面板：无全屏遮罩，实时盯着视频精准踩点设 A/B。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AbLoopSheet(
    abLoop: AbLoopState,
    onSetPointA: () -> Unit,
    onSetPointB: () -> Unit,
    onClear: () -> Unit,
    onDismiss: () -> Unit,
    onBack: (() -> Unit)? = null,
) {
    val title = stringResource(R.string.player_ab_loop)
    val pointALabel = stringResource(R.string.player_ab_point_a)
    val pointBLabel = stringResource(R.string.player_ab_point_b)
    val notSetLabel = stringResource(R.string.player_ab_not_set)
    val setALabel = stringResource(R.string.player_ab_set_a)
    val setBLabel = stringResource(R.string.player_ab_set_b)
    val clearLabel = stringResource(R.string.player_ab_clear)
    val pointAText = formatAbPoint(abLoop.pointAMs, notSetLabel)
    val pointBText = formatAbPoint(abLoop.pointBMs, notSetLabel)

    PlayerFloatingToolPanel(
        title = title,
        onDismiss = onDismiss,
        onBack = onBack,
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(Spacing.xs),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing.lg, vertical = Spacing.sm),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = PlayerTokens.MinTouchTarget),
            ) {
                Text(
                    text = pointALabel,
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = pointAText,
                    style = MaterialTheme.typography.bodyMedium.tabular(),
                    color = if (abLoop.pointAMs != null) PlayerTokens.Warning else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = PlayerTokens.MinTouchTarget),
            ) {
                Text(
                    text = pointBLabel,
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = pointBText,
                    style = MaterialTheme.typography.bodyMedium.tabular(),
                    color = if (abLoop.pointBMs != null) PlayerTokens.Warning else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        HorizontalDivider()
        FlowRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing.lg, vertical = Spacing.sm),
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(Spacing.xs),
        ) {
            FilledTonalButton(
                onClick = onSetPointA,
                modifier = Modifier.heightIn(min = PlayerTokens.MinTouchTarget),
            ) {
                Text(setALabel)
            }
            FilledTonalButton(
                onClick = onSetPointB,
                modifier = Modifier.heightIn(min = PlayerTokens.MinTouchTarget),
            ) {
                Text(setBLabel)
            }
            TextButton(
                onClick = onClear,
                enabled = abLoop.pointAMs != null || abLoop.pointBMs != null,
                modifier = Modifier.heightIn(min = PlayerTokens.MinTouchTarget),
            ) {
                Text(clearLabel)
            }
        }
    }
}

private fun formatAbPoint(positionMs: Long?, notSet: String): String =
    if (positionMs == null) notSet else formatMediaTime(positionMs)

private fun formatMediaTime(positionMs: Long): String =
    if (positionMs <= 0L) "00:00" else formatDuration(positionMs)

/** 媒体与解码信息面板：用键值行展示引擎实时诊断。 */
@Composable
internal fun PlayerStatsSheet(
    diagnostics: PlaybackDiagnostics,
    onDismiss: () -> Unit,
    onBack: (() -> Unit)? = null,
) {
    val title = stringResource(R.string.player_media_stats)
    val unknown = stringResource(R.string.player_stats_unknown)
    val width = diagnostics.width
    val height = diagnostics.height
    val resolution = if (width != null && height != null) {
        stringResource(R.string.player_stats_resolution_value, width, height)
    } else {
        unknown
    }
    val fps = diagnostics.videoFps?.let {
        stringResource(R.string.player_stats_fps_value, String.format(Locale.US, "%.2f", it))
    } ?: unknown
    val bitrate = formatBitrate(diagnostics.videoBitrate) ?: unknown
    val channels = audioChannelLabel(diagnostics.audioChannels) ?: unknown
    val sampleRate = diagnostics.audioSampleRate?.let {
        stringResource(R.string.player_stats_sample_rate_value, it)
    } ?: unknown

    PlayerAdaptiveSheet(
        title = title,
        onDismiss = onDismiss,
        onBack = onBack,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(bottom = Spacing.lg),
        ) {
            InfoRow(
                label = stringResource(R.string.player_stats_resolution),
                value = resolution,
            )
            InfoRow(
                label = stringResource(R.string.player_stats_video_codec),
                value = diagnostics.videoCodec?.takeIf { it.isNotBlank() } ?: unknown,
            )
            InfoRow(
                label = stringResource(R.string.player_stats_video_decoder),
                value = diagnostics.videoDecoder?.takeIf { it.isNotBlank() } ?: unknown,
            )
            InfoRow(
                label = stringResource(R.string.player_stats_hwdec),
                value = diagnostics.hwdecCurrent?.takeIf { it.isNotBlank() } ?: unknown,
            )
            InfoRow(
                label = stringResource(R.string.player_stats_fps),
                value = fps,
            )
            InfoRow(
                label = stringResource(R.string.player_stats_dropped_frames),
                value = diagnostics.frameDropCount?.toString() ?: unknown,
            )
            InfoRow(
                label = stringResource(R.string.player_stats_pixel_format),
                value = diagnostics.pixelFormat?.takeIf { it.isNotBlank() } ?: unknown,
            )
            InfoRow(
                label = stringResource(R.string.player_stats_bitrate),
                value = bitrate,
            )
            InfoRow(
                label = stringResource(R.string.player_stats_audio_codec),
                value = diagnostics.audioCodec?.takeIf { it.isNotBlank() } ?: unknown,
            )
            InfoRow(
                label = stringResource(R.string.player_stats_audio_channels),
                value = channels,
            )
            InfoRow(
                label = stringResource(R.string.player_stats_audio_sample_rate),
                value = sampleRate,
            )
            InfoRow(
                label = stringResource(R.string.player_stats_engine_version),
                value = diagnostics.engineVersion?.takeIf { it.isNotBlank() } ?: unknown,
            )
        }
    }
}
