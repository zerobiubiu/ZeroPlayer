package com.privateplayer.feature.detail

import android.content.ActivityNotFoundException
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Subtitles
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import com.privateplayer.core.common.format.formatBytes
import com.privateplayer.core.common.format.formatBitrate
import com.privateplayer.core.common.format.formatDateTime
import com.privateplayer.core.common.format.formatDuration
import com.privateplayer.core.common.format.formatPercent
import com.privateplayer.core.design.components.AppTopBar
import com.privateplayer.core.design.components.ConfirmDialog
import com.privateplayer.core.design.components.FileAction
import com.privateplayer.core.design.components.FileActionMenuContent
import com.privateplayer.core.design.components.InfoRow
import com.privateplayer.core.design.components.LoadingState
import com.privateplayer.core.design.components.MediaThumbnail
import com.privateplayer.core.design.components.MoveDialog
import com.privateplayer.core.design.components.NameDialog
import com.privateplayer.core.design.components.SectionHeader
import com.privateplayer.core.design.components.rememberFileActionMenuGroups
import com.privateplayer.core.design.theme.PrismAmber
import com.privateplayer.core.design.theme.Radius
import com.privateplayer.core.design.theme.Spacing
import com.privateplayer.core.design.theme.tabular
import com.privateplayer.domain.model.SubtitleFile
import com.privateplayer.domain.repository.FileTreeEntry

/** 视频详情：文件信息、播放、外挂字幕管理与文件操作（F-21）。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MediaDetailScreen(
    onBack: () -> Unit,
    onPlay: (Long) -> Unit,
    onExportFile: (path: String, name: String) -> Unit,
    onShareFile: (path: String) -> Unit,
    modifier: Modifier = Modifier,
    mediaId: Long? = null,
    viewModel: MediaDetailViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(mediaId) {
        if (mediaId != null) viewModel.selectMedia(mediaId)
    }
    LaunchedEffect(state.closeRequested) {
        if (state.closeRequested) onBack()
    }
    val snackbarHostState = remember { SnackbarHostState() }
    val messageText = state.messageRes?.let { stringResource(it, *state.messageArgs.toTypedArray()) }
    val undoLabel = stringResource(R.string.detail_undo)

    var subtitleToDelete by remember { mutableStateOf<SubtitleFile?>(null) }
    var menuEntry by remember { mutableStateOf<FileTreeEntry?>(null) }
    var fileDialog by remember { mutableStateOf<DetailFileDialog?>(null) }

    val subtitlePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) viewModel.importSubtitle(uri.toString())
    }

    LaunchedEffect(messageText, state.undoTrashId) {
        val text = messageText ?: return@LaunchedEffect
        val undoId = state.undoTrashId
        val timeoutJob = if (undoId != null) {
            launch {
                delay(5_000L)
                snackbarHostState.currentSnackbarData?.dismiss()
            }
        } else null
        val result = snackbarHostState.showSnackbar(
            text,
            actionLabel = if (undoId != null) undoLabel else null,
            withDismissAction = undoId != null,
            duration = if (undoId != null) SnackbarDuration.Indefinite else SnackbarDuration.Short,
        )
        timeoutJob?.cancel()
        if (result == SnackbarResult.ActionPerformed && undoId != null) {
            viewModel.restoreTrash(undoId)
        } else if (undoId != null) {
            viewModel.finishAfterTrash()
        }
        viewModel.consumeMessage()
    }

    LaunchedEffect(state.isLoading, state.media, mediaId) {
        if (mediaId == null && !state.isLoading && state.media == null) onBack()
    }

    val media = state.media
    if (state.isLoading) {
        Scaffold(
            modifier = modifier.fillMaxSize(),
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            topBar = { AppTopBar(title = stringResource(R.string.detail_title), onBack = onBack) },
        ) { innerPadding ->
            LoadingState(
                modifier = Modifier
                    .padding(innerPadding)
                    .padding(top = Spacing.xxxl + Spacing.xxl + Spacing.xl),
            )
        }
        return
    }
    if (media == null) {
        return
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            AppTopBar(
                title = stringResource(R.string.detail_title),
                onBack = onBack,
                actions = {
                    IconButton(onClick = { viewModel.setShowFileInfo(true) }) {
                        Icon(Icons.Outlined.Info, contentDescription = stringResource(R.string.detail_file_info))
                    }
                    Box {
                        IconButton(
                            onClick = { menuEntry = state.fileEntry },
                            enabled = !state.isWorking && state.fileEntry != null,
                        ) {
                            Icon(Icons.Outlined.MoreVert, contentDescription = stringResource(R.string.detail_more))
                        }
                        // 详情页取共享分组菜单的子集：不含“视频详情”（已在本页），
                        // “文件信息”保留在顶栏，菜单内不再重复。
                        val entry = menuEntry
                        if (entry != null) {
                            val groups = rememberFileActionMenuGroups(
                                entry,
                                setOf(FileAction.Export, FileAction.Share, FileAction.Rename, FileAction.Move, FileAction.Delete),
                            )
                            DropdownMenu(expanded = true, onDismissRequest = { menuEntry = null }) {
                                FileActionMenuContent(groups) { action ->
                                    menuEntry = null
                                    when (action) {
                                        FileAction.Export -> onExportFile(entry.path, entry.name)
                                        FileAction.Share -> onShareFile(entry.path)
                                        FileAction.Rename -> fileDialog = DetailFileDialog.Rename(entry)
                                        FileAction.Move -> fileDialog = DetailFileDialog.Move(entry)
                                        FileAction.Delete -> viewModel.delete(entry)
                                        FileAction.Details, FileAction.FileInfo -> Unit
                                    }
                                }
                            }
                        }
                    }
                },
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
                contentPadding = PaddingValues(bottom = Spacing.xxl),
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 720.dp)
                    .navigationBarsPadding(),
            ) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = Spacing.screenHorizontal),
                    ) {
                        MediaThumbnail(
                            thumbnailFile = state.thumbnailFile,
                            fallbackKey = media.id,
                            progress = media.progress.takeIf { media.hasProgress },
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(16f / 9f)
                                .heightIn(max = 280.dp),
                            cornerRadius = Radius.card,
                        )
                        Button(
                            onClick = { onPlay(media.id) },
                            modifier = Modifier
                                .align(Alignment.Center)
                                .height(48.dp),
                        ) {
                            Icon(Icons.Filled.PlayArrow, contentDescription = null)
                            Spacer(Modifier.width(Spacing.sm))
                            Text(stringResource(R.string.detail_play))
                        }
                    }
                }

                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = Spacing.screenHorizontal)
                            .padding(top = Spacing.lg),
                    ) {
                        Row(verticalAlignment = Alignment.Top) {
                            Text(
                                text = media.displayName,
                                style = MaterialTheme.typography.headlineSmall,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            IconButton(
                                onClick = viewModel::toggleFavorite,
                                enabled = !state.isWorking,
                                modifier = Modifier.size(48.dp),
                            ) {
                                Icon(
                                    imageVector = if (media.isFavorite) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                                    contentDescription = stringResource(
                                        if (media.isFavorite) R.string.detail_unfavorite else R.string.detail_favorite,
                                    ),
                                    tint = if (media.isFavorite) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        if (media.hasProgress) {
                            Spacer(Modifier.height(Spacing.sm))
                            Text(
                                stringResource(R.string.detail_progress_format, formatPercent(media.progress)),
                                style = MaterialTheme.typography.bodySmall.tabular(),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                item {
                    Spacer(Modifier.height(Spacing.lg))
                    SectionHeader(title = stringResource(R.string.detail_group_file))
                }
                item {
                    Column {
                        InfoRow(stringResource(R.string.detail_file_name), media.fileName)
                        InfoRow(stringResource(R.string.detail_size), formatBytes(media.sizeBytes))
                        InfoRow(stringResource(R.string.detail_added_at), formatDateTime(media.addedAt))
                        if (state.fileInfo?.exists == false) {
                            InfoRow(stringResource(R.string.detail_file_status), stringResource(R.string.detail_file_status_missing))
                        }
                    }
                }
                item {
                    Spacer(Modifier.height(Spacing.lg))
                    SectionHeader(title = stringResource(R.string.detail_group_video))
                }
                item {
                    Column {
                        val resolution = media.width > 0 && media.height > 0
                        val bitrate = formatBitrate(media.bitrate)
                        if (media.durationMs > 0) InfoRow(stringResource(R.string.detail_duration), formatDuration(media.durationMs))
                        if (resolution) InfoRow(stringResource(R.string.detail_resolution), stringResource(R.string.detail_resolution_dimensions, media.width, media.height))
                        media.videoCodec?.let { InfoRow(stringResource(R.string.detail_video_codec), it) }
                        if (bitrate != null) InfoRow(stringResource(R.string.detail_bitrate), bitrate)
                        if (media.durationMs <= 0 && !resolution && media.videoCodec == null && bitrate == null) {
                            Text(
                                stringResource(R.string.detail_not_probed),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = Spacing.screenHorizontal),
                            )
                        }
                    }
                }
                media.audioCodec?.let { codec ->
                    item {
                        Spacer(Modifier.height(Spacing.lg))
                        SectionHeader(title = stringResource(R.string.detail_group_audio))
                        InfoRow(stringResource(R.string.detail_audio_codec), codec)
                    }
                }
                if (media.playCount > 0 || media.lastPlayedAt != null) {
                    item {
                        Spacer(Modifier.height(Spacing.lg))
                        SectionHeader(title = stringResource(R.string.detail_group_playback))
                        media.lastPlayedAt?.let { InfoRow(stringResource(R.string.detail_last_played), formatDateTime(it)) }
                        InfoRow(stringResource(R.string.detail_play_count), "${media.playCount}")
                    }
                }

                item {
                    Spacer(Modifier.height(Spacing.lg))
                    SectionHeader(
                        title = stringResource(R.string.detail_subtitles_header, state.subtitles.size + state.sameDirectorySubtitles.size),
                        actionLabel = stringResource(R.string.detail_subtitles_add),
                        onAction = {
                            try {
                                subtitlePicker.launch(arrayOf("*/*"))
                            } catch (_: ActivityNotFoundException) {
                                viewModel.reportPickerUnavailable()
                            }
                        },
                    )
                }
                item {
                    Column(
                        modifier = Modifier.padding(horizontal = Spacing.screenHorizontal),
                    ) {
                        state.sameDirectorySubtitleErrorRes?.let { errorRes ->
                            Text(
                                text = stringResource(errorRes),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.padding(vertical = Spacing.sm),
                            )
                        }
                        if (state.subtitles.isEmpty() && state.sameDirectorySubtitles.isEmpty() &&
                            state.sameDirectorySubtitleErrorRes == null
                        ) {
                            Text(
                                text = stringResource(R.string.detail_subtitles_empty),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(vertical = Spacing.sm),
                            )
                        }
                        state.sameDirectorySubtitles.forEach { subtitle ->
                            SubtitleRow(subtitle = subtitle, source = stringResource(R.string.detail_subtitle_source_same_dir))
                        }
                        state.subtitles.forEach { subtitle ->
                            SubtitleRow(
                                subtitle = subtitle,
                                source = stringResource(R.string.detail_subtitle_source_private),
                                onDelete = { subtitleToDelete = subtitle },
                            )
                        }
                    }
                }
            }
        }
    }


    subtitleToDelete?.let { subtitle ->
        ConfirmDialog(
            title = stringResource(R.string.detail_subtitle_delete_title),
            message = stringResource(R.string.detail_subtitle_delete_message, subtitle.name),
            confirmLabel = stringResource(R.string.detail_subtitle_delete),
            destructive = true,
            onConfirm = {
                viewModel.deleteSubtitle(subtitle)
                subtitleToDelete = null
            },
            onDismiss = { subtitleToDelete = null },
        )
    }

    if (state.showFileInfo) {
        FileInfoSheet(
            title = media.displayName,
            rows = buildList {
                add(stringResource(R.string.detail_info_relative_path) to media.relativePath)
                state.fileInfo?.let { info ->
                    add(stringResource(R.string.detail_info_absolute_path) to info.absolutePath)
                    add(stringResource(R.string.detail_info_exists) to stringResource(if (info.exists) R.string.detail_info_yes else R.string.detail_info_no))
                    if (info.exists) add(stringResource(R.string.detail_info_disk_size) to formatBytes(info.sizeBytes))
                }
                add(stringResource(R.string.detail_info_mime) to (media.mimeType ?: stringResource(R.string.detail_unknown)))
                add(stringResource(R.string.detail_info_thumbnail) to (media.thumbnailPath ?: stringResource(R.string.detail_info_thumbnail_none)))
                // F-06：导入探测的轨道数移入文件信息并注明来源，主表不再展示。
                add(stringResource(R.string.detail_audio_tracks_probe) to "${media.audioTrackCount}")
                add(
                    stringResource(R.string.detail_subtitle_tracks_probe) to
                        if (media.subtitleTrackCount == 0) stringResource(R.string.detail_subtitle_tracks_unknown) else "${media.subtitleTrackCount}",
                )
                add(stringResource(R.string.detail_probe_source) to formatDateTime(media.addedAt))
            },
            onDismiss = { viewModel.setShowFileInfo(false) },
        )
    }

    when (val active = fileDialog) {
        is DetailFileDialog.Rename -> NameDialog(
            title = stringResource(R.string.detail_rename_title),
            initialName = active.entry.name,
            originalName = active.entry.path.substringAfterLast('/'),
            confirmLabel = stringResource(R.string.detail_rename_confirm),
            onDismiss = { fileDialog = null },
            onConfirm = { name ->
                fileDialog = null
                viewModel.rename(active.entry, name)
            },
        )

        is DetailFileDialog.Move -> MoveDialog(
            entry = active.entry,
            loadDirectories = viewModel::directoriesForMove,
            onDismiss = { fileDialog = null },
            onConfirm = { destination ->
                fileDialog = null
                viewModel.move(active.entry, destination)
            },
        )

        null -> Unit
    }
}

/** 详情页文件操作对话框状态；对话框本体与首页共用 core:design 实现。 */
private sealed interface DetailFileDialog {
    data class Rename(val entry: FileTreeEntry) : DetailFileDialog
    data class Move(val entry: FileTreeEntry) : DetailFileDialog
}

@Composable
private fun SubtitleRow(
    subtitle: SubtitleFile,
    source: String,
    onDelete: (() -> Unit)? = null,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
    ) {
        Icon(
            Icons.Outlined.Subtitles,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(Spacing.sm))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = subtitle.name,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = source,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (onDelete != null) {
            val deleteDescription = stringResource(R.string.detail_subtitle_delete_description, subtitle.name)
            TextButton(
                onClick = onDelete,
                modifier = Modifier.semantics { contentDescription = deleteDescription },
            ) {
                Text(stringResource(R.string.detail_subtitle_delete), color = MaterialTheme.colorScheme.error)
            }
        }
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
}


@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FileInfoSheet(
    title: String,
    rows: List<Pair<String, String>>,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(modifier = Modifier.verticalScroll(rememberScrollState()).padding(bottom = Spacing.xl)) {
            Text(
                text = stringResource(R.string.detail_file_info),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(horizontal = Spacing.screenHorizontal, vertical = Spacing.sm),
            )
            Text(
                text = title,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = Spacing.screenHorizontal),
            )
            Spacer(Modifier.height(Spacing.md))
            rows.forEach { (label, value) ->
                InfoRow(label = label, value = value)
            }
            Text(
                stringResource(R.string.detail_private_storage_note),
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(horizontal = Spacing.screenHorizontal, vertical = Spacing.sm),
            )
        }
    }
}
