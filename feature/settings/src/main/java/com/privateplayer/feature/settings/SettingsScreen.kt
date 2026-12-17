package com.privateplayer.feature.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.ClosedCaption
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.TouchApp
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.privateplayer.core.common.format.formatBytes
import com.privateplayer.core.design.components.AppTopBar
import com.privateplayer.core.design.components.ConfirmDialog
import com.privateplayer.core.design.components.InfoRow
import com.privateplayer.core.design.components.InlineMessage
import com.privateplayer.core.design.components.SettingSection
import com.privateplayer.core.design.components.SettingsDropdownRow
import com.privateplayer.core.design.components.SubtitleAppearanceActions
import com.privateplayer.core.design.components.SubtitleAppearanceControls
import com.privateplayer.core.design.components.SwitchRow
import com.privateplayer.core.design.theme.Obsidian
import com.privateplayer.core.design.theme.Radius
import com.privateplayer.core.design.theme.Spacing
import com.privateplayer.domain.model.AppLockTimeout
import com.privateplayer.domain.model.HardwareDecoderMode
import com.privateplayer.domain.model.LeavePlayerAction
import com.privateplayer.domain.model.PlayMode
import com.privateplayer.domain.model.PlaybackProgressMode
import com.privateplayer.domain.model.PlayerOrientationMode
import com.privateplayer.core.design.R as DesignR
import com.privateplayer.domain.model.SubtitleBackground
import com.privateplayer.domain.model.SubtitleFont
import com.privateplayer.domain.model.SubtitleFontStyle
import com.privateplayer.domain.model.SubtitlePreferences
import com.privateplayer.domain.model.SubtitleTextColor
import com.privateplayer.domain.model.ThemeMode
import com.privateplayer.domain.model.TrashRetention
import com.privateplayer.domain.model.VideoAspect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/** 设置按观看、文件和应用分组；路由 ID 不依赖可见标题。 */
enum class SettingsSection(
    val id: String,
    @StringRes val titleRes: Int,
    val icon: ImageVector,
) {
    PLAYBACK("playback", R.string.settings_section_playback, Icons.Outlined.PlayCircle),
    SUBTITLE("subtitle", R.string.settings_section_subtitle, Icons.Outlined.ClosedCaption),
    GESTURE("gesture", R.string.settings_section_gesture, Icons.Outlined.TouchApp),
    IMPORT("import", R.string.settings_section_import, Icons.Outlined.FileDownload),
    STORAGE("storage", R.string.settings_section_storage, Icons.Outlined.Storage),
    APPEARANCE("appearance", R.string.settings_section_appearance, Icons.Outlined.Palette),
    PRIVACY("privacy", R.string.settings_section_privacy, Icons.Outlined.Security),
    ABOUT("about", R.string.settings_section_about, Icons.Outlined.Info),
    ;

    companion object {
        internal val groups = listOf(
            R.string.settings_group_watch to listOf(PLAYBACK, SUBTITLE, GESTURE),
            R.string.settings_group_files to listOf(STORAGE),
            R.string.settings_group_app to listOf(PRIVACY, ABOUT),
        )

        fun fromId(id: String?): SettingsSection? = when (id) {
            "import", "data" -> STORAGE
            "appearance", "display" -> PLAYBACK
            else -> entries.firstOrNull { it.id == id }
        }
    }
}

/** 倍速档位预设，覆盖慢放、常规与快速播放；点击即写入，不再手输。 */
private val DEFAULT_SPEED_PRESETS = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f, 3.0f)

/** 字幕延时微调步长预设（毫秒）。 */
private val SUBTITLE_DELAY_STEP_PRESETS = listOf(50, 100, 200, 250, 500, 1000)

/** 双击快进/快退秒数预设。 */
private val SEEK_STEP_PRESETS = listOf(5, 10, 15, 30, 60)

/** 长按临时倍速预设。 */
private val LONG_PRESS_SPEED_PRESETS = listOf(1.5f, 2.0f, 2.5f, 3.0f, 4.0f)

/** 一级设置页：按类型分组的入口列表。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsHubScreen(
    onOpenSection: (SettingsSection) -> Unit,
    modifier: Modifier = Modifier,
    selectedSection: SettingsSection? = null,
    viewModel: SettingsViewModel = hiltViewModel(),
    onBack: (() -> Unit)? = null,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
    val snackbarHostState = remember { SnackbarHostState() }
    val messageText = state.messageRes?.let { stringResource(it, *state.messageArgs.toTypedArray()) }

    LaunchedEffect(messageText) {
        messageText?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.consumeMessage()
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize().nestedScroll(scrollBehavior.nestedScrollConnection),
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            AppTopBar(
                title = stringResource(R.string.settings_title),
                onBack = onBack,
                scrollBehavior = scrollBehavior,
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { innerPadding ->
        Box(
            contentAlignment = Alignment.TopCenter,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),
        ) {
            LazyColumn(
                contentPadding = PaddingValues(bottom = Spacing.contentBottom),
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 720.dp),
            ) {
                SettingsSection.groups.forEach { (heading, sections) ->
                    item(key = heading) {
                        SettingSection(title = stringResource(heading)) {
                            if (heading == R.string.settings_group_app) {
                                SettingsDropdownRow(
                                    title = stringResource(R.string.settings_theme_mode),
                                    value = state.settings.display.themeMode,
                                    options = ThemeMode.entries,
                                    labelRes = ThemeMode::labelRes,
                                    onSelect = viewModel::setTheme,
                                )
                                HorizontalDivider(
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                                    modifier = Modifier.padding(horizontal = Spacing.lg),
                                )
                            }
                            sections.forEach { section ->
                                SettingsEntryRow(
                                    section = section,
                                    detail = sectionDetail(section, state),
                                    selected = selectedSection == section,
                                    onClick = { onOpenSection(section) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsEntryRow(
    section: SettingsSection,
    detail: String?,
    onClick: () -> Unit,
    selected: Boolean = false,
) {
    val title = stringResource(section.titleRes)
    val containerColor = if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent
    val contentColor = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface
    val supportingColor = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
    val leadingTint = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.primary
    val trailingTint = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
        modifier = Modifier
            .fillMaxWidth()
            .background(containerColor)
            .semantics { this.selected = selected }
            .clickable(role = Role.Button, onClickLabel = stringResource(R.string.settings_enter_section, title), onClick = onClick)
            .heightIn(min = 64.dp)
            .padding(horizontal = Spacing.lg, vertical = Spacing.md),
    ) {
        Icon(section.icon, contentDescription = null, tint = leadingTint)
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.xxs)) {
            Text(text = title, style = MaterialTheme.typography.titleMedium, color = contentColor)
            if (detail != null) Text(detail, style = MaterialTheme.typography.bodyMedium, color = supportingColor)
        }
        Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = null, tint = trailingTint)
    }
}

@Composable
private fun SettingsNavigationRow(
    icon: ImageVector,
    title: String,
    detail: String?,
    onClick: () -> Unit,
    enabled: Boolean = true,
) {
    val contentAlpha = if (enabled) 1f else 0.38f
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, role = Role.Button, onClickLabel = title, onClick = onClick)
            .heightIn(min = 64.dp)
            .semantics(mergeDescendants = true) {}
            .padding(horizontal = Spacing.lg, vertical = Spacing.md),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = contentAlpha),
        )
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.xxs)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = contentAlpha),
            )
            if (detail != null) {
                Text(
                    text = detail,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = contentAlpha),
                )
            }
        }
        Icon(
            imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = contentAlpha),
        )
    }
}

/** 二级设置页：只保留该类型的选项。 */
@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun SettingsSectionScreen(
    section: SettingsSection,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    showBack: Boolean = true,
    onOpenTrash: (() -> Unit)? = null,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
    val scrollState = remember(section) { ScrollState(0) }
    val snackbarHostState = remember { SnackbarHostState() }
    val messageText = state.messageRes?.let { stringResource(it, *state.messageArgs.toTypedArray()) }

    LaunchedEffect(messageText) {
        messageText?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.consumeMessage()
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize().nestedScroll(scrollBehavior.nestedScrollConnection),
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            AppTopBar(
                title = stringResource(section.titleRes),
                onBack = if (showBack) onBack else null,
                scrollBehavior = scrollBehavior,
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { innerPadding ->
        Box(
            contentAlignment = Alignment.TopCenter,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 720.dp)
                    .verticalScroll(scrollState)
                    .navigationBarsPadding()
                    .padding(bottom = Spacing.xl),
            ) {
                when (section) {
                    SettingsSection.PLAYBACK -> PlaybackSettings(state, viewModel)
                    SettingsSection.SUBTITLE -> SubtitleSettings(state, viewModel)
                    SettingsSection.GESTURE -> GestureSettings(state, viewModel)
                    SettingsSection.APPEARANCE -> DisplaySettings(state, viewModel)
                    SettingsSection.PRIVACY -> SecuritySettings(state, viewModel)
                    SettingsSection.IMPORT -> ImportSettings(state, viewModel)
                    SettingsSection.STORAGE -> StorageSettings(state, viewModel, onOpenTrash)
                    SettingsSection.ABOUT -> AboutSettings(state)
                }
            }
        }
    }
}

@Composable
private fun PlaybackSettings(state: SettingsUiState, viewModel: SettingsViewModel) {
    val playback = state.settings.playback
    SettingSection(title = stringResource(R.string.settings_playback_behavior)) {
        Column {
            SwitchRow(
                title = stringResource(R.string.settings_auto_play_next),
                description = null,
                checked = playback.autoPlayNext,
                onCheckedChange = viewModel::setAutoPlayNext,
            )
            SwitchRow(
                title = stringResource(R.string.settings_fast_seek),
                description = stringResource(R.string.settings_fast_seek_desc),
                checked = playback.fastSeekEnabled,
                onCheckedChange = viewModel::setFastSeekEnabled,
            )
            SettingsDropdownRow(
                title = stringResource(R.string.settings_progress_mode),
                value = playback.progressMode,
                options = PlaybackProgressMode.entries,
                labelRes = PlaybackProgressMode::labelRes,
                onSelect = viewModel::setPlaybackProgressMode,
            )
            SettingsDropdownRow(
                title = stringResource(R.string.settings_play_mode),
                value = playback.playMode,
                options = PlayMode.entries,
                labelRes = PlayMode::labelRes,
                onSelect = viewModel::setPlayMode,
            )
        }
    }
    SettingSection(title = stringResource(R.string.settings_playback_params)) {
        Column {
            PresetChipsSettingRow(
                title = stringResource(R.string.settings_default_speed),
                value = playback.defaultSpeed,
                presets = DEFAULT_SPEED_PRESETS,
                label = { stringResource(R.string.settings_detail_speed_format, formatSpeedValue(it)) },
                onSelect = viewModel::setDefaultSpeed,
            )
            SettingsDropdownRow(
                title = stringResource(R.string.settings_default_aspect),
                value = playback.defaultAspect,
                options = VideoAspect.entries,
                labelRes = VideoAspect::labelRes,
                onSelect = viewModel::setDefaultAspect,
            )
            SettingsDropdownRow(
                title = stringResource(R.string.settings_hwdec_mode),
                value = playback.hardwareDecoderMode,
                options = HardwareDecoderMode.entries,
                labelRes = HardwareDecoderMode::labelRes,
                onSelect = viewModel::setHardwareDecoderMode,
            )
        }
    }
    SettingSection(title = stringResource(R.string.settings_playback_interaction)) {
        Column {
            SettingsDropdownRow(
                title = stringResource(R.string.settings_player_orientation),
                value = playback.orientationMode,
                options = PlayerOrientationMode.entries,
                labelRes = PlayerOrientationMode::labelRes,
                onSelect = viewModel::setPlayerOrientationMode,
            )
            SettingsDropdownRow(
                title = stringResource(R.string.settings_leave_player_action),
                value = playback.leaveAction,
                options = LeavePlayerAction.entries,
                labelRes = LeavePlayerAction::labelRes,
                onSelect = viewModel::setLeavePlayerAction,
            )
        }
    }
}

@Composable
private fun SubtitleSettings(state: SettingsUiState, viewModel: SettingsViewModel) {
    val subtitle = state.settings.subtitle
    val previewOverride = remember { mutableStateOf<SubtitlePreferences?>(null) }
    LaunchedEffect(subtitle) { previewOverride.value = null }
    SubtitlePreview(
        prefs = previewOverride.value ?: subtitle,
        modifier = Modifier
            .padding(horizontal = Spacing.screenHorizontal)
            .padding(top = Spacing.lg),
    )
    SettingSection(title = stringResource(R.string.settings_subtitle_style)) {
        SubtitleAppearanceControls(subtitle, remember(viewModel) {
            SubtitleAppearanceActions(
                fontScale = viewModel::setSubtitleFontScale,
                font = viewModel::setSubtitleFont,
                fontStyle = viewModel::setSubtitleFontStyle,
                textColor = viewModel::setSubtitleTextColor,
                background = viewModel::setSubtitleBackground,
                verticalOffset = viewModel::setSubtitleVerticalOffset,
                overrideAss = viewModel::setSubtitleOverrideAss,
                preview = { previewOverride.value = it },
                outlineWidth = viewModel::setSubtitleOutlineWidth,
                shadowEnabled = viewModel::setSubtitleShadowEnabled,
            )
        })
    }
    SettingSection(title = stringResource(R.string.settings_subtitle_sync)) {
        Column {
            PresetChipsSettingRow(
                title = stringResource(R.string.settings_subtitle_delay_step),
                value = subtitle.delayStepMs,
                presets = SUBTITLE_DELAY_STEP_PRESETS,
                label = { stringResource(R.string.settings_preset_ms_format, it) },
                onSelect = viewModel::setSubtitleDelayStep,
            )
        }
    }
}

/** 字幕外观实时预览：深底画面内按实际样式与上下位置绘制一行示例字幕。 */
@Composable
private fun SubtitlePreview(
    prefs: SubtitlePreferences,
    modifier: Modifier = Modifier,
) {
    val sample = stringResource(R.string.settings_subtitle_preview_sample)
    val previewHeight = 104.dp
    val textColor = when (prefs.textColor) {
        SubtitleTextColor.WHITE -> Color.White
        SubtitleTextColor.YELLOW -> Color(0xFFFFFF00)
        SubtitleTextColor.CYAN -> Color(0xFF00FFFF)
    }
    val subtitleBackground = when (prefs.background) {
        SubtitleBackground.NONE -> Color.Transparent
        SubtitleBackground.SEMI_TRANSPARENT -> Color.Black.copy(alpha = 0.5f)
        SubtitleBackground.SOLID -> Color.Black
        SubtitleBackground.NAVY -> Color(0xFF14284B)
    }
    val fontFamily = when (prefs.font) {
        SubtitleFont.DEFAULT -> FontFamily.SansSerif
        SubtitleFont.SERIF -> FontFamily.Serif
        SubtitleFont.MONOSPACE -> FontFamily.Monospace
    }
    val bold = prefs.fontStyle == SubtitleFontStyle.BOLD || prefs.fontStyle == SubtitleFontStyle.BOLD_ITALIC
    val italic = prefs.fontStyle == SubtitleFontStyle.ITALIC || prefs.fontStyle == SubtitleFontStyle.BOLD_ITALIC
    val bottomPadding = previewHeight * ((12 + prefs.verticalOffsetPercent.coerceIn(-10, 30)) / 100f)
    val outlineWidth = prefs.outlineWidth.coerceIn(0, 6)
    val outlinePx = with(LocalDensity.current) { (outlineWidth * 0.75f).dp.toPx() }
    val textStyle = TextStyle(
        color = textColor,
        fontFamily = fontFamily,
        fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
        fontStyle = if (italic) FontStyle.Italic else FontStyle.Normal,
        fontSize = (15f * prefs.fontSizeScale.coerceIn(0.6f, 2f)).sp,
        shadow = if (prefs.shadowEnabled) {
            Shadow(color = Color.Black.copy(alpha = 0.85f), offset = Offset(0f, 2f), blurRadius = 4f)
        } else {
            null
        },
    )
    val outlineStyle = textStyle.copy(
        color = Color.Black,
        shadow = null,
        drawStyle = Stroke(width = outlinePx),
    )
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(previewHeight)
            .clip(RoundedCornerShape(Radius.card))
            .background(Brush.linearGradient(listOf(Color(0xFF252332), Obsidian, Color(0xFF07060B)))),
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = Spacing.md)
                .padding(bottom = bottomPadding)
                .clip(RoundedCornerShape(Radius.preview))
                .background(subtitleBackground)
                .padding(horizontal = Spacing.sm, vertical = Spacing.xxs),
        ) {
            if (outlineWidth > 0) {
                Text(
                    text = sample,
                    style = outlineStyle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                )
            }
            Text(
                text = sample,
                style = textStyle,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun GestureSettings(state: SettingsUiState, viewModel: SettingsViewModel) {
    val gesture = state.settings.gesture
    val playback = state.settings.playback
    var showGuide by remember { mutableStateOf(false) }
    SettingSection(title = stringResource(R.string.settings_gesture_double_tap)) {
        Column {
            PresetChipsSettingRow(
                title = stringResource(R.string.settings_seek_step),
                value = playback.seekStepSeconds,
                presets = SEEK_STEP_PRESETS,
                label = { stringResource(R.string.settings_preset_seconds_format, it) },
                onSelect = viewModel::setSeekStep,
            )
            SettingsNote(stringResource(R.string.settings_gesture_double_tap_zones))
        }
    }
    SettingSection(title = stringResource(R.string.settings_gesture_switches)) {
        Column {
            SwitchRow(
                title = stringResource(R.string.settings_gesture_brightness),
                description = null,
                checked = gesture.brightnessGestureEnabled,
                onCheckedChange = viewModel::setBrightnessGesture,
            )
            SwitchRow(
                title = stringResource(R.string.settings_gesture_volume),
                description = null,
                checked = gesture.volumeGestureEnabled,
                onCheckedChange = viewModel::setVolumeGesture,
            )
            SwitchRow(
                title = stringResource(R.string.settings_gesture_seek),
                description = stringResource(R.string.settings_gesture_seek_desc),
                checked = gesture.seekGestureEnabled,
                onCheckedChange = viewModel::setSeekGesture,
            )
        }
    }
    SettingSection(title = stringResource(R.string.settings_gesture_hold)) {
        Column {
            SwitchRow(
                title = stringResource(R.string.settings_gesture_long_press),
                description = null,
                checked = gesture.longPressSpeedEnabled,
                onCheckedChange = viewModel::setLongPressSpeedGesture,
            )
            PresetChipsSettingRow(
                title = stringResource(R.string.settings_long_press_speed),
                value = playback.longPressSpeed,
                presets = LONG_PRESS_SPEED_PRESETS,
                label = { stringResource(R.string.settings_detail_speed_format, formatSpeedValue(it)) },
                onSelect = viewModel::setLongPressSpeed,
                enabled = gesture.longPressSpeedEnabled,
            )
        }
    }
    SettingSection(title = stringResource(R.string.settings_gesture_feedback)) {
        Column {
            SwitchRow(
                title = stringResource(R.string.settings_gesture_haptics),
                description = null,
                checked = gesture.hapticsEnabled,
                onCheckedChange = viewModel::setHapticsEnabled,
            )
        }
    }
    SettingSection(title = stringResource(R.string.settings_gesture_guide_title)) {
        // TextButton 自带 12dp 内容内边距，外补 4dp 使文字与分组行 Spacing.lg 左缘对齐。
        TextButton(
            onClick = { showGuide = true },
            modifier = Modifier.padding(horizontal = Spacing.xs, vertical = Spacing.xs),
        ) { Text(stringResource(R.string.settings_gesture_guide_view)) }
    }
    if (showGuide) {
        AlertDialog(
            onDismissRequest = { showGuide = false },
            title = { Text(stringResource(R.string.settings_gesture_guide_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    listOf(
                        R.string.settings_gesture_guide_brightness,
                        R.string.settings_gesture_guide_volume,
                        R.string.settings_gesture_guide_seek,
                        R.string.settings_gesture_guide_speed,
                    ).forEach { line ->
                        Text(stringResource(line), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showGuide = false }) {
                    Text(stringResource(DesignR.string.design_close))
                }
            },
        )
    }
}

@Composable
private fun DisplaySettings(state: SettingsUiState, viewModel: SettingsViewModel) {
    SettingSection(title = stringResource(R.string.settings_section_appearance)) {
        SettingsDropdownRow(
            title = stringResource(R.string.settings_theme_mode),
            value = state.settings.display.themeMode,
            options = ThemeMode.entries,
            labelRes = ThemeMode::labelRes,
            onSelect = viewModel::setTheme,
        )
    }
}

@Composable
private fun SecuritySettings(state: SettingsUiState, viewModel: SettingsViewModel) {
    val privacy = state.settings.privacy
    SettingSection(title = stringResource(R.string.settings_privacy_screen_title)) {
        Column {
            SwitchRow(
                title = stringResource(R.string.settings_privacy_block_screenshots),
                description = stringResource(R.string.settings_privacy_block_screenshots_desc),
                checked = privacy.blockScreenshots,
                onCheckedChange = viewModel::setBlockScreenshots,
            )
            SwitchRow(
                title = stringResource(R.string.settings_privacy_hide_recents),
                description = stringResource(
                    if (privacy.blockScreenshots) R.string.settings_privacy_hide_recents_with_secure
                    else R.string.settings_privacy_hide_recents_desc,
                ),
                checked = privacy.blockScreenshots || privacy.hideRecentsPreview,
                onCheckedChange = viewModel::setHideRecentsPreview,
                enabled = !privacy.blockScreenshots,
            )
            if (!privacy.blockScreenshots && !privacy.hideRecentsPreview) {
                InlineMessage(
                    text = stringResource(R.string.settings_privacy_secure_prompt),
                    actionLabel = stringResource(R.string.settings_privacy_secure_enable),
                    onAction = { viewModel.setHideRecentsPreview(true) },
                    modifier = Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.sm),
                )
            }
        }
    }
    SettingSection(title = stringResource(R.string.settings_privacy_lock_title)) {
        Column {
            SwitchRow(
                title = stringResource(R.string.settings_privacy_app_lock),
                description = stringResource(R.string.settings_privacy_app_lock_desc),
                checked = privacy.appLockEnabled,
                onCheckedChange = viewModel::setAppLockEnabled,
            )
            SettingsDropdownRow(
                title = stringResource(R.string.settings_privacy_lock_timeout),
                value = privacy.appLockTimeout,
                options = AppLockTimeout.entries,
                labelRes = AppLockTimeout::labelRes,
                onSelect = viewModel::setAppLockTimeout,
                enabled = privacy.appLockEnabled,
            )
        }
    }
    SettingSection(title = stringResource(R.string.settings_privacy_notification_title)) {
        SwitchRow(
            title = stringResource(R.string.settings_privacy_hide_title),
            description = stringResource(R.string.settings_privacy_hide_title_desc),
            checked = privacy.hideNotificationTitle,
            onCheckedChange = viewModel::setHideNotificationTitle,
        )
    }
}

@Composable
private fun ImportSettings(state: SettingsUiState, viewModel: SettingsViewModel) {
    val import = state.settings.import
    SettingSection(title = stringResource(R.string.settings_import_group)) {
        Column {
            SwitchRow(
                title = stringResource(DesignR.string.design_import_thumbnails),
                description = null,
                checked = import.generateThumbnails,
                onCheckedChange = viewModel::setGenerateThumbnails,
            )
            SwitchRow(
                title = stringResource(DesignR.string.design_import_duplicates),
                description = stringResource(DesignR.string.design_import_duplicates_desc),
                checked = import.duplicateDetection,
                onCheckedChange = viewModel::setDuplicateDetection,
            )
        }
    }
}

@Composable
private fun StorageSettings(
    state: SettingsUiState,
    viewModel: SettingsViewModel,
    onOpenTrash: (() -> Unit)?,
) {
    var confirmClearPlayback by remember { mutableStateOf(false) }
    ImportSettings(state, viewModel)
    SettingSection(title = stringResource(R.string.settings_storage_management)) {
        Column(modifier = Modifier.padding(vertical = Spacing.sm)) {
            InfoRow(
                stringResource(R.string.settings_storage_files),
                stringResource(R.string.settings_detail_video_usage_format, state.usage.mediaCount, formatBytes(state.usage.mediaBytes)),
            )
            InfoRow(stringResource(R.string.settings_storage_thumbnail_cache), formatBytes(state.usage.thumbnailBytes))
            InfoRow(stringResource(R.string.settings_storage_temp_files), formatBytes(state.usage.temporaryBytes))
            InfoRow(stringResource(R.string.settings_storage_free), formatBytes(state.usage.freeBytes))
            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant,
                modifier = Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.sm),
            )
            SettingsDropdownRow(
                title = stringResource(R.string.settings_trash_retention),
                value = state.settings.storage.trashRetention,
                options = TrashRetention.entries,
                labelRes = TrashRetention::labelRes,
                onSelect = viewModel::setTrashRetention,
            )
            SettingsNavigationRow(
                icon = Icons.Outlined.DeleteSweep,
                title = stringResource(R.string.settings_manage_trash),
                detail = stringResource(
                    R.string.settings_storage_trash_usage_format,
                    state.trashCount,
                    formatBytes(state.trashBytes),
                ),
                enabled = onOpenTrash != null,
                onClick = { onOpenTrash?.invoke() },
            )
            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant,
                modifier = Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.sm),
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                modifier = Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.xs),
            ) {
                OutlinedButton(
                    onClick = viewModel::clearThumbnailCache,
                    enabled = state.usage.thumbnailBytes > 0L,
                ) { Text(stringResource(R.string.settings_clear_thumbnails)) }
                OutlinedButton(
                    onClick = viewModel::clearTemporaryFiles,
                    enabled = state.usage.temporaryBytes > 0L,
                ) { Text(stringResource(R.string.settings_clear_temp)) }
            }
            SettingsNote(stringResource(R.string.settings_clear_note))
            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant,
                modifier = Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.sm),
            )
            OutlinedButton(
                onClick = { confirmClearPlayback = true },
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                modifier = Modifier
                    .padding(horizontal = Spacing.lg, vertical = Spacing.xs)
                    .fillMaxWidth(),
            ) { Text(stringResource(R.string.settings_clear_playback_history)) }
        }
    }
    if (confirmClearPlayback) {
        ConfirmDialog(
            title = stringResource(R.string.settings_clear_playback_title),
            message = stringResource(R.string.settings_clear_playback_message),
            confirmLabel = stringResource(R.string.settings_clear_playback_confirm),
            destructive = true,
            onConfirm = {
                confirmClearPlayback = false
                viewModel.clearPlaybackProgress()
            },
            onDismiss = { confirmClearPlayback = false },
        )
    }
}

@Composable
private fun AboutSettings(state: SettingsUiState) {
    val context = LocalContext.current
    var showLicenses by remember { mutableStateOf(false) }
    var licenseText by remember { mutableStateOf<String?>(null) }
    val loadFailedText = stringResource(R.string.settings_about_licenses_load_failed)

    LaunchedEffect(showLicenses) {
        if (showLicenses && licenseText == null) {
            licenseText = withContext(Dispatchers.IO) {
                runCatching {
                    context.assets.open("third-party-licenses/NOTICE.txt").bufferedReader().use { it.readText() } +
                        "\n\n" +
                        context.assets.open("third-party-licenses/LICENSE.libmpv-android").bufferedReader().use { it.readText() }
                }.getOrElse { loadFailedText }
            }
        }
    }

    SettingSection(title = stringResource(R.string.settings_about_version_info)) {
        Column {
            InfoRow(stringResource(R.string.settings_about_version), state.versionName)
            InfoRow(stringResource(R.string.settings_about_engine), state.engineLabel)
        }
    }
    SettingSection(title = stringResource(R.string.settings_about_privacy)) {
        Column {
            SettingsNote(stringResource(R.string.settings_about_product_note))
            SettingsNote(stringResource(R.string.settings_about_license_note))
            // TextButton 自带 12dp 内容内边距，外补 4dp 使文字与分组行 Spacing.lg 左缘对齐。
            TextButton(
                onClick = { showLicenses = true },
                modifier = Modifier.padding(horizontal = Spacing.xs, vertical = Spacing.xs),
            ) { Text(stringResource(R.string.settings_about_licenses)) }
        }
    }

    if (showLicenses) {
        AlertDialog(
            onDismissRequest = { showLicenses = false },
            title = { Text(stringResource(R.string.settings_about_licenses_title)) },
            text = {
                val loaded = licenseText
                if (loaded == null) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.fillMaxWidth().padding(vertical = Spacing.lg),
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(32.dp))
                    }
                } else {
                    Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                        Text(
                            text = loaded,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showLicenses = false }) {
                    Text(stringResource(DesignR.string.design_close))
                }
            },
        )
    }
}

@Composable
private fun SettingsNote(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.sm),
    )
}

/** 一级入口的右侧摘要，进入二级页面前就能看到关键状态。 */
@Composable
private fun sectionDetail(section: SettingsSection, state: SettingsUiState): String? = when (section) {
    SettingsSection.PLAYBACK -> listOf(
        stringResource(state.settings.playback.progressMode.labelRes),
        stringResource(R.string.settings_detail_speed_format, formatSpeedValue(state.settings.playback.defaultSpeed)),
    ).joinToString(" · ")
    SettingsSection.SUBTITLE -> stringResource(R.string.settings_detail_font_scale_format, (state.settings.subtitle.fontSizeScale * 100).roundToInt())
    SettingsSection.GESTURE -> listOf(
        stringResource(if (state.settings.gesture.seekGestureEnabled) R.string.settings_detail_seek_on else R.string.settings_detail_seek_off),
        stringResource(if (state.settings.gesture.hapticsEnabled) R.string.settings_detail_haptics_on else R.string.settings_detail_haptics_off),
    ).joinToString(" · ")
    SettingsSection.APPEARANCE -> stringResource(state.settings.display.themeMode.labelRes)
    SettingsSection.PRIVACY -> {
        val privacy = state.settings.privacy
        val enabled = buildList {
            if (privacy.blockScreenshots) add(stringResource(R.string.settings_privacy_block_screenshots))
            if (privacy.hideRecentsPreview) add(stringResource(R.string.settings_privacy_hide_recents))
            if (privacy.appLockEnabled) add(stringResource(R.string.settings_privacy_app_lock))
            if (privacy.hideNotificationTitle) add(stringResource(R.string.settings_privacy_hide_title))
        }
        if (enabled.isEmpty()) stringResource(R.string.settings_privacy_off) else enabled.joinToString(" · ")
    }
    SettingsSection.IMPORT -> listOf(
        stringResource(
            if (state.settings.import.generateThumbnails) R.string.settings_detail_import_thumbnails_on
            else R.string.settings_detail_import_thumbnails_off,
        ),
        stringResource(
            if (state.settings.import.duplicateDetection) R.string.settings_detail_import_duplicates_on
            else R.string.settings_detail_import_duplicates_off,
        ),
    ).joinToString(" · ")
    SettingsSection.STORAGE -> stringResource(
        R.string.settings_detail_video_usage_format, state.usage.mediaCount, formatBytes(state.usage.mediaBytes),
    )
    SettingsSection.ABOUT -> stringResource(R.string.settings_detail_version_format, state.versionName, state.engineLabel)
}
