package com.privateplayer.feature.home

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.Circle
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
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
import com.privateplayer.core.design.R as DesignR
import com.privateplayer.core.design.components.FileAction
import com.privateplayer.core.design.components.FileActionMenuContent
import com.privateplayer.core.design.components.MediaThumbnail
import com.privateplayer.core.design.components.rememberFileActionMenuGroups
import com.privateplayer.core.design.theme.Radius
import com.privateplayer.core.design.theme.Spacing
import com.privateplayer.core.design.theme.tabular
import com.privateplayer.domain.model.HomeViewMode
import com.privateplayer.domain.repository.FileTreeEntry
import com.privateplayer.feature.home.fileicons.materialFileIcon
import java.io.File

/**
 * 文件行（F-28/F-41）：普通态单击打开、长按进入多选；多选态单击/长按切换选中。
 * 视频行支持紧凑/缩略图双视图与进度条；非多选态行尾提供收藏标记与操作菜单入口。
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
    thumbnailStamp: Long? = null,
    folderPreview: FolderCoverPreview? = null,
) {
    var menuEntry by remember { mutableStateOf<FileTreeEntry?>(null) }
    val menuLabel = stringResource(R.string.home_row_menu)
    val progressPercent = remember(entry.isDirectory, entry.isVideo, entry.durationMs, entry.playbackPositionMs) {
        videoProgressPercent(entry)
    }
    val isThumbnailVideo = viewMode == HomeViewMode.THUMBNAIL && entry.isVideo
    val folderSummaryPreview = folderPreview?.takeIf { entry.isDirectory && it.videoCount > 0 }

    ListItem(
        colors = if (selected) {
            ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
        } else {
            ListItemDefaults.colors()
        },
        modifier = Modifier
            .fillMaxWidth()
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
                    if (selectionMode) onToggleSelect() else onOpen()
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
                val preview = folderSummaryPreview
                if (preview != null) {
                    val coverModifier = if (viewMode == HomeViewMode.THUMBNAIL) {
                        Modifier.width(112.dp).height(63.dp)
                    } else {
                        Modifier.width(44.dp).height(34.dp)
                    }
                    FolderCoverStack(
                        preview = preview,
                        fallbackKey = entry.path.hashCode().toLong(),
                        modifier = coverModifier,
                    )
                } else {
                    Icon(
                        imageVector = Icons.Outlined.Folder,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            } else if (isThumbnailVideo) {
                MediaThumbnail(
                    thumbnailFile = thumbnailFile,
                    fallbackKey = entry.mediaId ?: entry.path.hashCode().toLong(),
                    cornerRadius = Radius.preview,
                    durationText = if (entry.durationMs > 0L) formatDuration(entry.durationMs) else null,
                    thumbnailStamp = thumbnailStamp,
                    compact = true,
                    modifier = Modifier.width(112.dp).height(63.dp),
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
            Text(
                text = entry.name,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        },
        supportingContent = if (entry.isDirectory) {
            if (folderSummaryPreview != null) {
                {
                    Text(
                        text = stringResource(
                            R.string.home_folder_video_summary,
                            folderSummaryPreview.videoCount,
                            formatBytes(folderSummaryPreview.totalVideoBytes),
                        ),
                        style = MaterialTheme.typography.bodySmall.tabular(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            } else {
                null
            }
        } else {
            {
                VideoMeta(
                    text = if (isThumbnailVideo) {
                        formatBytes(entry.sizeBytes)
                    } else if (entry.isVideo && entry.durationMs > 0L) {
                        stringResource(
                            R.string.home_video_row_duration_size,
                            formatDuration(entry.durationMs),
                            formatBytes(entry.sizeBytes),
                        )
                    } else {
                        stringResource(R.string.home_file_row_format, formatBytes(entry.sizeBytes))
                    },
                    watchedPercent = progressPercent?.takeIf { it in 1..99 },
                )
            }
        },
        trailingContent = if (!selectionMode) {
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
                    Box {
                        IconButton(onClick = { menuEntry = entry }, enabled = enabled) {
                            Icon(
                                imageVector = Icons.Outlined.MoreVert,
                                contentDescription = menuLabel,
                            )
                        }
                        HomeFileMenu(
                            menuEntry,
                            onDismiss = { menuEntry = null },
                            onAction = onAction,
                        )
                    }
                }
            }
        } else {
            null
        },
    )
}

/**
 * 文件夹叠卡封面：背层错层卡片 + 前景主封面，左下角文件夹角标区分于单条视频。
 * 有视频但暂无缩略图时退回圆角暗底与文件夹图标，不伪造封面。
 */
@Composable
private fun FolderCoverStack(
    preview: FolderCoverPreview,
    fallbackKey: Long,
    modifier: Modifier = Modifier,
) {
    val coverFiles = preview.coverFiles
    BoxWithConstraints(modifier = modifier) {
        val compact = maxWidth < 60.dp
        val shape = RoundedCornerShape(Radius.preview)
        val frontCover = coverFiles.firstOrNull()
        if (frontCover == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(shape)
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f), shape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Outlined.Folder,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(if (compact) 18.dp else 24.dp),
                )
            }
        } else {
            val backInset = if (compact) 4.dp else 6.dp
            val frontOffset = if (compact) 3.dp else 5.dp
            val backCover = coverFiles.getOrNull(1)
            // 背层错层卡片：顶部齐平、左右内缩，暗示文件夹内还有更多影片。
            Box(
                modifier = Modifier
                    .padding(horizontal = backInset)
                    .fillMaxWidth()
                    .height(maxHeight * 0.82f)
                    .clip(shape),
            ) {
                if (backCover != null) {
                    MediaThumbnail(
                        thumbnailFile = backCover.first,
                        fallbackKey = fallbackKey + 1,
                        thumbnailStamp = backCover.second,
                        compact = true,
                        cornerRadius = Radius.preview,
                        modifier = Modifier
                            .fillMaxSize()
                            .alpha(0.55f),
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f), shape),
                    )
                }
            }
            // 前景主封面卡片：往下错开并铺满宽度，柔和描边凸显叠放层次。
            Box(
                modifier = Modifier
                    .padding(top = frontOffset)
                    .fillMaxSize()
                    .clip(shape)
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f), shape),
            ) {
                MediaThumbnail(
                    thumbnailFile = frontCover.first,
                    fallbackKey = fallbackKey,
                    thumbnailStamp = frontCover.second,
                    compact = true,
                    cornerRadius = Radius.preview,
                    modifier = Modifier.fillMaxSize(),
                )
                // 左下角文件夹角标：明确区分“文件夹”与单个视频。
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(if (compact) Spacing.xxs else Spacing.xs)
                        .size(18.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.55f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Folder,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(12.dp),
                    )
                }
            }
        }
    }
}

/** 时长和大小在一行，百分比靠右；进度是紧贴这行的细线，铺满文字宽度。 */
@Composable
private fun VideoMeta(text: String, watchedPercent: Int?) {
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.xxs)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            Text(
                text = text,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodySmall.tabular(),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (watchedPercent != null) {
                Text(
                    text = "$watchedPercent%",
                    modifier = Modifier.clearAndSetSemantics {},
                    style = MaterialTheme.typography.bodySmall.tabular(),
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
        if (watchedPercent != null) {
            WatchedTrack(watchedPercent / 100f, stringResource(R.string.home_watched_progress, watchedPercent))
        }
    }
}

@Composable
private fun WatchedTrack(fraction: Float, label: String) {
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .height(2.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
            .semantics { contentDescription = label },
    ) {
        val width = (maxWidth * fraction).coerceAtLeast(6.dp).coerceAtMost(maxWidth)
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .width(width)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.onSurface),
        )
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
