package com.privateplayer.core.design.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import com.privateplayer.core.design.R
import com.privateplayer.core.design.theme.Spacing
import com.privateplayer.core.design.theme.tabular
import com.privateplayer.domain.model.SubtitleBackground
import com.privateplayer.domain.model.SubtitleFont
import com.privateplayer.domain.model.SubtitleFontStyle
import com.privateplayer.domain.model.SubtitlePreferences
import com.privateplayer.domain.model.SubtitleTextColor
import kotlin.math.abs
import kotlin.math.roundToInt

/** 设置与播放器使用同一组外观操作；每次只更改用户编辑的一个属性，并可选支持拖动实时预览。 */
class SubtitleAppearanceActions(
    val fontScale: (Float) -> Unit,
    val font: (SubtitleFont) -> Unit,
    val fontStyle: (SubtitleFontStyle) -> Unit,
    val textColor: (SubtitleTextColor) -> Unit,
    val background: (SubtitleBackground) -> Unit,
    val verticalOffset: (Int) -> Unit,
    val overrideAss: (Boolean) -> Unit,
    val preview: ((SubtitlePreferences) -> Unit)? = null,
    val outlineWidth: ((Int) -> Unit)? = null,
    val shadowEnabled: ((Boolean) -> Unit)? = null,
)

@Composable
fun SubtitleAppearanceControls(
    prefs: SubtitlePreferences,
    actions: SubtitleAppearanceActions,
    immersive: Boolean = false,
    fontSizeRow: @Composable () -> Unit = {
        SubtitlePercentRow(
            title = stringResource(R.string.design_subtitle_size),
            value = (prefs.fontSizeScale * 100).roundToInt(),
            range = 60..200,
            default = 100,
            step = 5,
            label = { stringResource(R.string.design_subtitle_percent, it) },
            onPreview = actions.preview?.let { preview ->
                { percent -> preview(prefs.copy(fontSizeScale = percent / 100f)) }
            },
            onCommit = { actions.fontScale(it / 100f) },
        )
    },
) {
    Column {
        fontSizeRow()
        SettingsDropdownRow(stringResource(R.string.design_subtitle_font), prefs.font, SubtitleFont.entries, SubtitleFont::labelRes, actions.font, immersive = immersive)
        SettingsDropdownRow(stringResource(R.string.design_subtitle_font_style), prefs.fontStyle, SubtitleFontStyle.entries, SubtitleFontStyle::labelRes, actions.fontStyle, immersive = immersive)
        SettingsDropdownRow(stringResource(R.string.design_subtitle_text_color), prefs.textColor, SubtitleTextColor.entries, SubtitleTextColor::labelRes, actions.textColor, immersive = immersive)
        SettingsDropdownRow(stringResource(R.string.design_subtitle_background), prefs.background, SubtitleBackground.entries, SubtitleBackground::labelRes, actions.background, immersive = immersive)
        SubtitlePercentRow(
            title = stringResource(R.string.design_subtitle_position),
            value = prefs.verticalOffsetPercent,
            range = -10..30,
            default = 0,
            step = 1,
            label = { percent ->
                when {
                    percent > 0 -> stringResource(R.string.design_subtitle_position_up, percent)
                    percent < 0 -> stringResource(R.string.design_subtitle_position_down, abs(percent))
                    else -> stringResource(R.string.design_subtitle_position_default)
                }
            },
            onPreview = actions.preview?.let { preview ->
                { offset -> preview(prefs.copy(verticalOffsetPercent = offset)) }
            },
            onCommit = actions.verticalOffset,
        )
        actions.outlineWidth?.let { onOutlineCommit ->
            SubtitlePercentRow(
                title = stringResource(R.string.design_subtitle_outline_width),
                value = prefs.outlineWidth,
                range = 0..6,
                default = 2,
                step = 1,
                label = { stringResource(R.string.design_subtitle_outline_value, it) },
                onPreview = actions.preview?.let { preview ->
                    { width -> preview(prefs.copy(outlineWidth = width)) }
                },
                onCommit = onOutlineCommit,
            )
        }
        actions.shadowEnabled?.let { onShadowChange ->
            SwitchRow(
                title = stringResource(R.string.design_subtitle_shadow),
                description = null,
                checked = prefs.shadowEnabled,
                onCheckedChange = onShadowChange,
            )
        }
        SwitchRow(
            stringResource(R.string.design_subtitle_override_ass),
            stringResource(R.string.design_subtitle_format_note),
            prefs.overrideAss,
            actions.overrideAss,
        )
    }
}

/** 拖动时实时显示并可选即时预览到引擎，松手落盘；两侧步进按钮支持逐档精细微调；重置键恢复基线。 */
@Composable
private fun SubtitlePercentRow(
    title: String,
    value: Int,
    range: IntRange,
    default: Int,
    step: Int = 1,
    label: @Composable (Int) -> String,
    onPreview: ((Int) -> Unit)? = null,
    onCommit: (Int) -> Unit,
) {
    var dragging by remember { mutableStateOf(false) }
    var draft by remember { mutableFloatStateOf(value.toFloat()) }
    val shown = if (dragging) draft.roundToInt() else value
    val shownLabel = label(shown)
    Column(Modifier.fillMaxWidth().padding(horizontal = Spacing.lg)) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            Text(shownLabel, style = MaterialTheme.typography.labelLarge.tabular())
            TextButton(onClick = { onCommit(default) }, enabled = shown != default) {
                Text(stringResource(R.string.design_subtitle_reset))
            }
        }
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
        ) {
            IconButton(
                onClick = {
                    val next = (shown - step).coerceIn(range)
                    if (next != shown) onCommit(next)
                },
                enabled = shown > range.first,
            ) {
                Icon(
                    Icons.Outlined.Remove,
                    contentDescription = stringResource(R.string.design_subtitle_decrease, title),
                )
            }
            Slider(
                value = if (dragging) draft else value.toFloat(),
                valueRange = range.first.toFloat()..range.last.toFloat(),
                onValueChange = { next ->
                    val prevInt = if (dragging) draft.roundToInt() else value
                    draft = next
                    dragging = true
                    val nextInt = next.roundToInt()
                    if (nextInt != prevInt) onPreview?.invoke(nextInt)
                },
                onValueChangeFinished = {
                    dragging = false
                    val committed = draft.roundToInt().coerceIn(range)
                    if (committed != value) onCommit(committed)
                },
                modifier = Modifier
                    .weight(1f)
                    .semantics {
                        contentDescription = title
                        stateDescription = shownLabel
                    },
            )
            IconButton(
                onClick = {
                    val next = (shown + step).coerceIn(range)
                    if (next != shown) onCommit(next)
                },
                enabled = shown < range.last,
            ) {
                Icon(
                    Icons.Outlined.Add,
                    contentDescription = stringResource(R.string.design_subtitle_increase, title),
                )
            }
        }
    }
}
