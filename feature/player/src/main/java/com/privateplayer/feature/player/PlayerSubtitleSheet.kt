package com.privateplayer.feature.player

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.privateplayer.core.design.R as DesignR
import com.privateplayer.core.design.components.ImmersiveSheetWindowEffect
import com.privateplayer.core.design.components.SubtitleAppearanceActions
import com.privateplayer.core.design.components.SubtitleAppearanceControls
import com.privateplayer.core.design.theme.Spacing
import com.privateplayer.core.design.theme.tabular
import com.privateplayer.core.playback.MediaTrack
import com.privateplayer.domain.model.SubtitlePreferences

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SubtitleSheet(
    tracks: List<MediaTrack>,
    selectedTrackId: String?,
    subtitleDelayMs: Long,
    delayStepMs: Int,
    onSelectTrack: (String?) -> Unit,
    onImportSubtitle: () -> Unit,
    onAdjustDelay: (Long) -> Unit,
    onResetDelay: () -> Unit,
    onLiveDelay: () -> Unit,
    onAppearance: () -> Unit,
    onDismiss: () -> Unit,
    secondaryTrackId: String? = null,
    onSelectSecondaryTrack: (String?) -> Unit = {},
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        ImmersiveSheetWindowEffect()
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = Spacing.lg)) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = Spacing.lg),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
            ) {
                Text(stringResource(R.string.player_subtitle), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                TextButton(onClick = onImportSubtitle) {
                    Icon(Icons.Outlined.Add, contentDescription = null)
                    Text(stringResource(R.string.player_subtitle_import))
                }
                TextButton(onClick = onAppearance) { Text(stringResource(R.string.player_edit_subtitle_appearance)) }
            }
            if (tracks.isNotEmpty()) {
                SelectionRow(
                    stringResource(R.string.player_subtitle_off),
                    selectedTrackId == null,
                    onClick = { onSelectTrack(null) },
                )
            }
            tracks.forEach { track ->
                SelectionRow(
                    label = subtitleTrackLabel(track),
                    selected = track.id == selectedTrackId,
                    maxLines = Int.MAX_VALUE,
                    supportingText = subtitleTrackSupportingText(track),
                    onClick = { onSelectTrack(track.id) },
                )
            }
            if (tracks.size >= 2) {
                Text(
                    text = stringResource(R.string.player_subtitle_secondary_section),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(
                        start = Spacing.lg,
                        end = Spacing.lg,
                        top = Spacing.md,
                        bottom = Spacing.xs,
                    ),
                )
                SelectionRow(
                    label = stringResource(R.string.player_subtitle_secondary_off),
                    selected = secondaryTrackId == null || secondaryTrackId == selectedTrackId,
                    onClick = { onSelectSecondaryTrack(null) },
                )
                tracks.filter { it.id != selectedTrackId }.forEach { track ->
                    SelectionRow(
                        label = subtitleTrackLabel(track),
                        selected = secondaryTrackId == track.id && track.id != selectedTrackId,
                        maxLines = Int.MAX_VALUE,
                        supportingText = subtitleTrackSupportingText(track),
                        onClick = { onSelectSecondaryTrack(track.id) },
                    )
                }
            }
            if (tracks.isEmpty()) {
                Text(
                    stringResource(R.string.player_subtitle_none_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.sm),
                )
            }
            Column(Modifier.fillMaxWidth().padding(horizontal = Spacing.lg, vertical = Spacing.sm)) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(stringResource(R.string.player_subtitle_delay), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                    Text(formatSubtitleDelay(subtitleDelayMs), style = MaterialTheme.typography.labelLarge.tabular())
                    TextButton(onClick = onLiveDelay) { Text(stringResource(R.string.player_subtitle_delay_live)) }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = { onAdjustDelay(-delayStepMs.toLong()) }) {
                        Text(stringResource(R.string.player_subtitle_delay_minus, delayStepMs))
                    }
                    TextButton(onClick = { onAdjustDelay(delayStepMs.toLong()) }) {
                        Text(stringResource(R.string.player_subtitle_delay_plus, delayStepMs))
                    }
                    TextButton(onClick = onResetDelay, enabled = subtitleDelayMs != 0L) {
                        Text(stringResource(R.string.player_subtitle_delay_reset))
                    }
                }
            }
        }
    }
}

/** 顶部半透明悬浮延时微调条：实时看到视频底部字幕同步变化，不遮挡字幕。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PlayerSubtitleDelayPanel(
    subtitleDelayMs: Long,
    delayStepMs: Int,
    onAdjustDelay: (Long) -> Unit,
    onResetDelay: () -> Unit,
    onSwitchAppearance: () -> Unit,
    onBack: () -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val title = stringResource(R.string.player_subtitle_delay)
    BackHandler(onBack = onBack)
    Box(
        modifier
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
            .padding(Spacing.sm),
        contentAlignment = Alignment.TopCenter,
    ) {
        Surface(
            modifier = Modifier
                .widthIn(max = 520.dp)
                .fillMaxWidth()
                .semantics { paneTitle = title },
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.88f),
        ) {
            Column(Modifier.padding(bottom = Spacing.sm)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = stringResource(DesignR.string.design_back))
                    }
                    Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    Text(
                        formatSubtitleDelay(subtitleDelayMs),
                        style = MaterialTheme.typography.titleSmall.tabular(),
                        color = MaterialTheme.colorScheme.primary,
                    )
                    TextButton(onClick = onSwitchAppearance) { Text(stringResource(R.string.player_edit_subtitle_appearance)) }
                    TextButton(onClick = onDone) { Text(stringResource(R.string.player_appearance_done)) }
                }
                val fineSteps = rememberFineDelaySteps(delayStepMs)
                FlowRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = Spacing.md),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.xs, Alignment.CenterHorizontally),
                    verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                ) {
                    fineSteps.forEach { step ->
                        FilledTonalButton(onClick = { onAdjustDelay(-step) }) {
                            Text(stringResource(R.string.player_subtitle_delay_minus, step.toInt()))
                        }
                    }
                    TextButton(onClick = onResetDelay, enabled = subtitleDelayMs != 0L) {
                        Text(stringResource(R.string.player_subtitle_delay_reset))
                    }
                    fineSteps.reversed().forEach { step ->
                        FilledTonalButton(onClick = { onAdjustDelay(step) }) {
                            Text(stringResource(R.string.player_subtitle_delay_plus, step.toInt()))
                        }
                    }
                }
            }
        }
    }
}

/** 从顶部半透明悬浮面板实时调外观，画面下方的真实字幕不被遮罩盖住，拖动滑块即时生效。 */
@Composable
internal fun PlayerSubtitleAppearancePanel(
    preferences: SubtitlePreferences,
    actions: SubtitleAppearanceActions,
    onResetAll: () -> Unit,
    onSwitchDelay: () -> Unit,
    onBack: () -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val title = stringResource(DesignR.string.design_subtitle_appearance)
    BackHandler(onBack = onBack)
    BoxWithConstraints(
        modifier
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
            .padding(Spacing.sm),
        contentAlignment = Alignment.TopCenter,
    ) {
        Surface(
            modifier = Modifier
                .widthIn(max = 500.dp)
                .fillMaxWidth()
                .heightIn(max = maxHeight * 0.46f)
                .semantics { paneTitle = title },
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.88f),
        ) {
            Column {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = stringResource(DesignR.string.design_back))
                    }
                    Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    TextButton(onClick = onSwitchDelay) { Text(stringResource(R.string.player_subtitle_delay_live)) }
                    TextButton(onClick = onResetAll, enabled = preferences != SubtitlePreferences(delayStepMs = preferences.delayStepMs)) {
                        Text(stringResource(R.string.player_subtitle_reset_appearance))
                    }
                    TextButton(onClick = onDone) { Text(stringResource(R.string.player_appearance_done)) }
                }
                Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = Spacing.sm)) {
                    SubtitleAppearanceControls(preferences, actions, immersive = true)
                }
            }
        }
    }
}

private fun subtitleTrackLabel(track: MediaTrack): String =
    track.externalFileName?.substringAfterLast('/')?.substringAfterLast('\\') ?: track.label

private fun subtitleTrackSupportingText(track: MediaTrack): String? {
    val parts = listOfNotNull(
        track.language?.takeIf { it.isNotBlank() },
        track.codec?.takeIf { it.isNotBlank() },
    )
    return parts.takeIf { it.isNotEmpty() }?.joinToString(" · ")
}

@Composable
private fun formatSubtitleDelay(delayMs: Long): String = when {
    delayMs > 0L -> stringResource(R.string.player_subtitle_delay_value_signed, "+", delayMs)
    else -> stringResource(R.string.player_subtitle_delay_value, delayMs)
}

private fun rememberFineDelaySteps(delayStepMs: Int): List<Long> {
    val base = delayStepMs.coerceIn(50, 1000).toLong()
    return listOf(1000L, 500L, base).distinct().sortedDescending()
}
