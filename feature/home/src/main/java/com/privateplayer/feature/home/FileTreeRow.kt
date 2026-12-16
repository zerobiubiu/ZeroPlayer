package com.privateplayer.feature.home

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.DriveFileMove
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.Circle
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.privateplayer.core.common.format.formatBytes
import com.privateplayer.core.common.format.formatDuration
import com.privateplayer.core.design.components.FileAction
import com.privateplayer.core.design.components.FileActionMenuContent
import com.privateplayer.core.design.components.MediaThumbnail
import com.privateplayer.core.design.components.rememberFileActionMenuGroups
import com.privateplayer.core.design.R as DesignR
import com.privateplayer.core.design.theme.Radius
import com.privateplayer.core.design.theme.Spacing
import com.privateplayer.core.design.theme.tabular
import com.privateplayer.domain.model.HomeViewMode
import com.privateplayer.domain.repository.FileTreeEntry
import com.privateplayer.feature.home.fileicons.materialFileIcon
import java.io.File
import kotlinx.coroutines.launch

private data class QuickAction(
    val label: String,
    val icon: ImageVector,
    val destructive: Boolean = false,
    val onClick: () -> Unit,
)

/** 左滑快捷操作项；文件夹与非视频文件不提供“详情”。 */
internal enum class SwipeQuickAction { Details, Move, Delete }

internal fun swipeQuickActions(
    entry: FileTreeEntry,
    selectionMode: Boolean,
    enabled: Boolean,
): List<SwipeQuickAction> {
    if (selectionMode || !enabled) return emptyList()
    return buildList {
        if (entry.isVideo && !entry.isDirectory) add(SwipeQuickAction.Details)
        add(SwipeQuickAction.Move)
        add(SwipeQuickAction.Delete)
    }
}

/**
 * 文件行（F-28/F-41）：普通态单击打开、长按进入多选；多选态单击/长按切换选中。
 * 视频行展示百分比进度与进度条；支持紧凑/缩略图双视图，左滑露出详情/移动/删除。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun FileTreeRow(
    entry: FileTreeEntry,
    enabled: Boolean,
    selectionMode: Boolean,
    selected: Boolean,
    onToggleSelect: () -> Unit,
    onOpen: () -> Unit,
    onAction: (FileTreeEntry, FileAction) -> Unit,
    viewMode: HomeViewMode = HomeViewMode.COMPACT,
    thumbnailFile: File? = null,
    onQuickDetails: (() -> Unit)? = null,
    onQuickMove: (() -> Unit)? = null,
    onQuickDelete: (() -> Unit)? = null,
    swipeOpened: Boolean = false,
    onSwipeOpenChange: (Boolean) -> Unit = {},
) {
    var menuEntry by remember { mutableStateOf<FileTreeEntry?>(null) }
    val menuLabel = stringResource(R.string.home_row_menu)
    val progressPercent = remember(entry.isDirectory, entry.isVideo, entry.durationMs, entry.playbackPositionMs) {
        videoProgressPercent(entry)
    }
    val isThumbnailVideo = viewMode == HomeViewMode.THUMBNAIL && entry.isVideo
    val revealWidth = 56.dp
    val density = LocalDensity.current
    val offset = remember(entry.path) { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val currentOnSwipeOpenChange by rememberUpdatedState(onSwipeOpenChange)
    val detailsLabel = stringResource(R.string.home_swipe_details)
    val moveLabel = stringResource(R.string.home_swipe_move)
    val deleteLabel = stringResource(R.string.home_swipe_delete)
    val quickActions = swipeQuickActions(entry, selectionMode, enabled).map { action ->
        when (action) {
            SwipeQuickAction.Details -> QuickAction(detailsLabel, Icons.Outlined.Info) {
                onQuickDetails?.invoke() ?: onAction(entry, FileAction.Details)
            }
            SwipeQuickAction.Move -> QuickAction(moveLabel, Icons.AutoMirrored.Outlined.DriveFileMove) {
                onQuickMove?.invoke() ?: onAction(entry, FileAction.Move)
            }
            SwipeQuickAction.Delete -> QuickAction(deleteLabel, Icons.Outlined.Delete, destructive = true) {
                onQuickDelete?.invoke() ?: onAction(entry, FileAction.Delete)
            }
        }
    }
    val actionsWidthPx = with(density) { (revealWidth * quickActions.size).toPx() }

    LaunchedEffect(selectionMode, enabled, quickActions.size) {
        if (selectionMode || !enabled || quickActions.isEmpty()) {
            offset.animateTo(0f)
            currentOnSwipeOpenChange(false)
        }
    }
    LaunchedEffect(swipeOpened) {
        if (!swipeOpened && offset.value < 0f) offset.animateTo(0f)
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .pointerInput(entry.path, selectionMode, enabled, quickActions.size) {
                if (selectionMode || !enabled || quickActions.isEmpty()) return@pointerInput
                detectHorizontalDragGestures(
                    onHorizontalDrag = { change, dragAmount ->
                        change.consume()
                        scope.launch {
                            offset.snapTo((offset.value + dragAmount).coerceIn(-actionsWidthPx, 0f))
                        }
                    },
                    onDragEnd = {
                        scope.launch {
                            val open = offset.value < -actionsWidthPx * 0.35f
                            offset.animateTo(if (open) -actionsWidthPx else 0f)
                            currentOnSwipeOpenChange(open)
                        }
                    },
                    onDragCancel = {
                        scope.launch {
                            val open = offset.value < -actionsWidthPx * 0.35f
                            offset.animateTo(if (open) -actionsWidthPx else 0f)
                            currentOnSwipeOpenChange(open)
                        }
                    },
                )
            },
    ) {
        if (quickActions.isNotEmpty()) {
            Row(
                modifier = Modifier.matchParentSize(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                quickActions.forEach { action ->
                    val container = if (action.destructive) {
                        MaterialTheme.colorScheme.errorContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHigh
                    }
                    val content = if (action.destructive) {
                        MaterialTheme.colorScheme.onErrorContainer
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    }
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                        modifier = Modifier
                            .width(revealWidth)
                            .fillMaxHeight()
                            .background(container)
                            .clickable {
                                scope.launch {
                                    offset.animateTo(0f)
                                    currentOnSwipeOpenChange(false)
                                }
                                action.onClick()
                            }
                            .semantics(mergeDescendants = true) { contentDescription = action.label }
                            .padding(horizontal = 2.dp),
                    ) {
                        Icon(action.icon, contentDescription = null, tint = content, modifier = Modifier.size(20.dp))
                        Text(
                            action.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = content,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
        Box(modifier = Modifier.fillMaxWidth().graphicsLayer { translationX = offset.value }) {
            ListItem(
                colors = if (selected) {
                    ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
                } else {
                    ListItemDefaults.colors()
                },
                modifier = Modifier.fillMaxWidth()
                    .semantics {
                        if (selectionMode) {
                            toggleableState = ToggleableState(selected)
                        } else if (enabled) {
                            customActions = listOf(CustomAccessibilityAction(menuLabel) { menuEntry = entry; true })
                        }
                    }
                    .combinedClickable(
                        enabled = enabled,
                        role = if (selectionMode) Role.Checkbox else Role.Button,
                        onClickLabel = stringResource(
                            if (selectionMode) R.string.home_row_toggle_select
                            else if (entry.isDirectory) R.string.home_row_open_folder
                            else if (entry.isVideo) R.string.home_row_play_video
                            else R.string.home_row_open_file,
                        ),
                        onLongClickLabel = stringResource(
                            if (selectionMode) R.string.home_row_toggle_select else R.string.home_row_select,
                        ),
                        onClick = {
                            if (!selectionMode && offset.value < -1f) {
                                scope.launch {
                                    offset.animateTo(0f)
                                    currentOnSwipeOpenChange(false)
                                }
                            } else if (selectionMode) {
                                onToggleSelect()
                            } else {
                                onOpen()
                            }
                        },
                        onLongClick = onToggleSelect,
                    ),
                leadingContent = {
                    if (selectionMode) {
                        Icon(
                            imageVector = if (selected) Icons.Filled.CheckCircle else Icons.Outlined.Circle,
                            contentDescription = null,
                            tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else if (entry.isDirectory) {
                        Icon(
                            imageVector = Icons.Outlined.Folder,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    } else if (isThumbnailVideo) {
                        MediaThumbnail(
                            thumbnailFile = thumbnailFile,
                            fallbackKey = entry.mediaId ?: entry.path.hashCode().toLong(),
                            cornerRadius = Radius.preview,
                            durationText = if (entry.durationMs > 0L) formatDuration(entry.durationMs) else null,
                            progress = progressPercent?.takeIf { it in 1..99 }?.let { it / 100f },
                            modifier = Modifier.width(72.dp).height(40.dp),
                        )
                    } else {
                        val surface = MaterialTheme.colorScheme.surface
                        val drawable = remember(entry.name, entry.path, entry.isVideo, surface) {
                            materialFileIcon(entry.name, entry.path, entry.isVideo, light = surface.luminance() > 0.5f)
                        }
                        Image(
                            painter = painterResource(drawable),
                            contentDescription = null,
                            modifier = Modifier.size(24.dp),
                        )
                    }
                },
                headlineContent = {
                    Text(entry.name, maxLines = 2, overflow = TextOverflow.Ellipsis)
                },
                supportingContent = if (entry.isDirectory) null else {
                    {
                        Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                            if (isThumbnailVideo) {
                                Text(
                                    formatBytes(entry.sizeBytes),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    style = MaterialTheme.typography.bodyMedium.tabular(),
                                )
                            } else {
                                val subtitle = if (entry.isVideo && entry.durationMs > 0L) {
                                    stringResource(
                                        R.string.home_video_row_duration_size,
                                        formatDuration(entry.durationMs),
                                        formatBytes(entry.sizeBytes),
                                    )
                                } else {
                                    stringResource(R.string.home_file_row_format, formatBytes(entry.sizeBytes))
                                }
                                Text(subtitle, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium.tabular())
                                if (progressPercent != null && progressPercent > 0) {
                                    LinearProgressIndicator(
                                        progress = { progressPercent / 100f },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(3.dp)
                                            .clip(RoundedCornerShape(2.dp)),
                                        color = MaterialTheme.colorScheme.primary,
                                        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                    )
                                }
                            }
                        }
                    }
                },
                trailingContent = if (
                    !selectionMode &&
                    (progressPercent != null || (entry.isVideo && entry.isFavorite))
                ) {
                    {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                        ) {
                            if (entry.isVideo && entry.isFavorite) {
                                Icon(
                                    imageVector = Icons.Filled.Favorite,
                                    contentDescription = stringResource(DesignR.string.design_favorite),
                                    tint = MaterialTheme.colorScheme.tertiary,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                            if (progressPercent != null) {
                                val active = progressPercent > 0
                                val progressDescription = stringResource(
                                    R.string.home_video_progress_description,
                                    progressPercent,
                                )
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = if (active) {
                                        MaterialTheme.colorScheme.primaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainerHigh
                                    },
                                    modifier = Modifier.semantics { contentDescription = progressDescription },
                                ) {
                                    Text(
                                        text = stringResource(R.string.home_video_progress_percent, progressPercent),
                                        style = MaterialTheme.typography.labelMedium.tabular(),
                                        color = if (active) {
                                            MaterialTheme.colorScheme.onPrimaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        modifier = Modifier.padding(horizontal = Spacing.sm, vertical = 2.dp),
                                    )
                                }
                            }
                        }
                    }
                } else {
                    null
                },
            )
            HomeFileMenu(menuEntry, onDismiss = { menuEntry = null }, onAction = onAction)
        }
    }
}

// 具体文件类型的可用项由共享 fileActionMenuGroups 筛选，首页不重复定义分类规则。
private val homeActions = FileAction.entries.toSet() - FileAction.FileInfo
private val homeOverflowActions = homeActions - FileAction.Rename

@Composable
internal fun HomeFileMenu(
    entry: FileTreeEntry?,
    renameInToolbar: Boolean = false,
    onDismiss: () -> Unit,
    onAction: (FileTreeEntry, FileAction) -> Unit,
) {
    if (entry == null) return
    val groups = rememberFileActionMenuGroups(entry, if (renameInToolbar) homeOverflowActions else homeActions)
    DropdownMenu(expanded = true, onDismissRequest = onDismiss) {
        FileActionMenuContent(groups) { action ->
            onDismiss()
            onAction(entry, action)
        }
    }
}
