package com.privateplayer.feature.home

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.DriveFileMove
import androidx.compose.material.icons.automirrored.outlined.Sort
import androidx.compose.material.icons.automirrored.outlined.ViewList
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SelectAll
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.ViewAgenda
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.privateplayer.core.common.format.formatBytes
import com.privateplayer.core.common.format.formatDuration
import com.privateplayer.core.design.R as DesignR
import com.privateplayer.core.design.components.ActionSheet
import com.privateplayer.core.design.components.AppTopBar
import com.privateplayer.core.design.components.ConfirmDialog
import com.privateplayer.core.design.components.DeleteDialog
import com.privateplayer.core.design.components.EmptyState
import com.privateplayer.core.design.components.ErrorState
import com.privateplayer.core.design.components.FileAction
import com.privateplayer.core.design.components.LoadingState
import com.privateplayer.core.design.components.MediaThumbnail
import com.privateplayer.core.design.components.MoveDialog
import com.privateplayer.core.design.components.NameDialog
import com.privateplayer.core.design.components.SectionHeader
import com.privateplayer.core.design.components.SelectionTopBar
import com.privateplayer.core.design.components.SheetAction
import com.privateplayer.core.design.components.SheetActionKind
import com.privateplayer.core.design.theme.Radius
import com.privateplayer.core.design.theme.Spacing
import com.privateplayer.core.design.theme.tabular
import com.privateplayer.domain.model.HomeSortOption
import com.privateplayer.domain.model.HomeViewMode
import com.privateplayer.domain.model.TrashRetention
import com.privateplayer.domain.repository.FileTreeEntry
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch

/** 首页与网页共享私有文件树，播放进度等信息由数据层维护。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    onOpenMedia: (Long) -> Unit,
    onPlayMedia: (Long) -> Unit,
    onOpenLocalImport: (String) -> Unit,
    onOpenWifiImport: (String) -> Unit,
    onExportFile: (path: String, name: String) -> Unit,
    onShareFile: (path: String) -> Unit,
    modifier: Modifier = Modifier,
    onSelectionModeChange: (Boolean) -> Unit = {},
    bottomFabInset: Boolean = false,
    openVideoToDetail: Boolean = false,
    onOpenFolderImport: (String) -> Unit = {},
    viewModel: HomeViewModel = hiltViewModel(),
    onOpenSettings: (() -> Unit)? = null,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
    val snackbarHostState = remember { SnackbarHostState() }
    var pendingMessage by remember { mutableStateOf<HomeMessage?>(null) }
    var dialog by remember(state.currentDirectory) { mutableStateOf<HomeDialog?>(null) }
    val selection = rememberSaveable(saver = selectionSaver) { mutableStateMapOf<String, FileTreeEntry>() }
    var selectionDirectory by rememberSaveable { mutableStateOf(state.currentDirectory) }
    val scrollStates = remember { mutableMapOf<String, LazyListState>() }
    val listState = remember(state.currentDirectory, state.searching, state.searchScope, state.searchQuery) {
        if (state.searching) {
            LazyListState()
        } else {
            scrollStates.getOrPut(state.currentDirectory) { LazyListState() }
        }
    }
    val selectionMode = selection.isNotEmpty()
    val allSelected = state.entries.isNotEmpty() && state.entries.all { selection.containsKey(it.path) }
    val undoLabel = stringResource(R.string.home_undo_trash)
    val undoTimeoutMillis = LocalAccessibilityManager.current?.calculateRecommendedTimeoutMillis(
        5_000L,
        containsIcons = false,
        containsText = true,
        containsControls = true,
    ) ?: 5_000L
    val failuresLabel = stringResource(R.string.home_batch_failures)
    val messageText = pendingMessage?.let { message ->
        val summary = stringResource(message.labelRes(), *message.formatArgs())
        if (message is HomeMessage.BatchDone && message.result.changedTargets.isNotEmpty()) {
            stringResource(R.string.home_batch_changed_summary, summary, stringResource(R.string.home_delete_target_changed))
        } else summary
    }

    LaunchedEffect(selectionMode) {
        onSelectionModeChange(selectionMode)
    }
    LaunchedEffect(state.searchScope, state.searchType) {
        if (state.searchScope == HomeSearchScope.GLOBAL && state.searchType == HomeSearchType.VIDEO) {
            viewModel.setSearchType(HomeSearchType.ALL)
        }
    }
    DisposableEffect(Unit) { onDispose { onSelectionModeChange(false) } }

    LaunchedEffect(state.currentDirectory, state.isLoading) {
        if (!state.isLoading && selectionDirectory != state.currentDirectory) {
            selection.clear()
            selectionDirectory = state.currentDirectory
        }
    }

    // 后台 Wi-Fi 删除或刷新后，自动清理已失效的选中项避免顶栏计数失真。
    LaunchedEffect(state.entries, state.isLoading) {
        if (!state.isLoading && selection.isNotEmpty()) {
            val valid = state.entries.associateBy { it.path }
            val iterator = selection.entries.iterator()
            while (iterator.hasNext()) {
                val (path, old) = iterator.next()
                val current = valid[path]
                if (current == null || current.identity != old.identity || current.isDirectory != old.isDirectory) {
                    iterator.remove()
                }
            }
        }
    }

    fun openDirectory(path: String) {
        selection.clear()
        viewModel.openDirectory(path)
    }

    fun navigateUp() {
        selection.clear()
        viewModel.navigateUp()
    }

    fun requestDelete(entry: FileTreeEntry) {
        if (deleteNeedsConfirmation(state.trashRetention)) {
            dialog = HomeDialog.Delete(entry)
        } else {
            viewModel.delete(entry)
        }
    }

    fun handleBatchResult(result: BatchResult) {
        val failures = result.failed.mapTo(mutableSetOf()) { it.first }
        selection.keys.retainAll(failures)
        pendingMessage = HomeMessage.BatchDone(result)
    }

    fun requestBatchDelete(entries: List<FileTreeEntry>) {
        if (deleteNeedsConfirmation(state.trashRetention)) {
            dialog = HomeDialog.BatchDelete(entries)
        } else {
            viewModel.deleteBatch(entries, ::handleBatchResult)
        }
    }

    fun onFileAction(entry: FileTreeEntry, action: FileAction) {
        when (action) {
            FileAction.Details -> viewModel.resolveVideo(entry, onOpenMedia)
            FileAction.Export -> onExportFile(entry.path, entry.name)
            FileAction.Share -> onShareFile(entry.path)
            FileAction.Rename -> dialog = HomeDialog.Rename(entry)
            FileAction.Move -> dialog = HomeDialog.Move(entry)
            FileAction.Delete -> requestDelete(entry)
            FileAction.FileInfo -> error("Unexpected home menu action: $action")
        }
    }

    BackHandler(enabled = selectionMode || state.searching || state.currentDirectory.isNotEmpty()) {
        when {
            selectionMode -> selection.clear()
            state.searching -> viewModel.setSearching(false)
            else -> navigateUp()
        }
    }
    LaunchedEffect(viewModel) {
        viewModel.messages.collect { message -> pendingMessage = message }
    }
    LaunchedEffect(pendingMessage, messageText) {
        val message = pendingMessage
        val text = messageText ?: return@LaunchedEffect
        val undoIds = when (message) {
            is HomeMessage.Trashed -> message.ids
            is HomeMessage.BatchDone -> message.result.trashedIds
            else -> emptyList()
        }
        val failures = (message as? HomeMessage.BatchDone)?.result?.failed.orEmpty()
        val actionLabel = when {
            undoIds.isNotEmpty() -> undoLabel
            failures.isNotEmpty() -> failuresLabel
            else -> null
        }
        val duration = if (undoIds.isNotEmpty()) SnackbarDuration.Indefinite else SnackbarDuration.Short
        val timeoutJob = if (undoIds.isNotEmpty()) {
            launch {
                delay(undoTimeoutMillis)
                snackbarHostState.currentSnackbarData?.dismiss()
            }
        } else null
        val result = snackbarHostState.showSnackbar(
            text,
            actionLabel = actionLabel,
            withDismissAction = actionLabel != null,
            duration = duration,
        )
        timeoutJob?.cancel()
        if (result == SnackbarResult.ActionPerformed) {
            when {
                undoIds.isNotEmpty() -> viewModel.restoreTrash(undoIds)
                failures.isNotEmpty() -> dialog = HomeDialog.BatchFailures(failures)
            }
        }
        pendingMessage = null
    }
    val selectedEntries = selection.values.toList()
    val topBarContainerColor = lerp(
        MaterialTheme.colorScheme.surface,
        MaterialTheme.colorScheme.surfaceContainer,
        scrollBehavior.state.overlappedFraction.coerceIn(0f, 1f),
    )
    val bottomInset = WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom).asPaddingValues().calculateBottomPadding()
    val listBottomInset = if (selectionMode) 0.dp else bottomInset

    Scaffold(
        modifier = modifier.fillMaxSize().nestedScroll(scrollBehavior.nestedScrollConnection),
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = {
            SnackbarHost(
                snackbarHostState,
                modifier = if (selectionMode) {
                    Modifier
                } else {
                    Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom))
                },
            )
        },
        bottomBar = {
            AnimatedVisibility(
                visible = selectionMode,
                enter = fadeIn(tween(160)) + expandVertically(tween(160)),
                exit = fadeOut(tween(140)) + shrinkVertically(tween(140)),
            ) {
                SelectionActionBar(
                    enabled = !state.isWorking,
                    onBatchMove = { dialog = HomeDialog.BatchMove(selectedEntries) },
                    onBatchDelete = { requestBatchDelete(selectedEntries) },
                )
            }
        },
        topBar = {
            Column {
                if (selectionMode) {
                    SelectionTopBar(
                        selectedCount = selection.size,
                        onClose = selection::clear,
                        actions = {
                            IconButton(
                                onClick = {
                                    if (allSelected) selection.clear()
                                    else state.entries.forEach { entry -> selection[entry.path] = entry }
                                },
                                enabled = !state.isWorking && state.entries.isNotEmpty(),
                            ) {
                                Icon(
                                    Icons.Outlined.SelectAll,
                                    contentDescription = stringResource(
                                        if (allSelected) R.string.home_deselect_all else R.string.home_select_all,
                                    ),
                                )
                            }
                        },
                    )
                } else {
                    HomeTopBar(
                        currentDirectory = state.currentDirectory,
                        sortOption = state.sortOption,
                        viewMode = state.viewMode,
                        searching = state.searching,
                        searchQuery = state.searchQuery,
                        searchScope = state.searchScope,
                        scrollBehavior = scrollBehavior,
                        enabled = !state.isWorking,
                        onBack = viewModel::navigateUp,
                        onToggleSearch = viewModel::setSearching,
                        onSearchQueryChange = viewModel::setSearchQuery,
                        onSelectSort = viewModel::setSortOption,
                        onSelectViewMode = viewModel::setViewMode,
                        onCreateDirectory = { dialog = HomeDialog.CreateDirectory(state.currentDirectory) },
                        onLocalImport = { onOpenLocalImport(state.currentDirectory) },
                        onFolderImport = { onOpenFolderImport(state.currentDirectory) },
                        onWifiImport = { onOpenWifiImport(state.currentDirectory) },
                        onOpenSettings = onOpenSettings,
                    )
                }
                AnimatedVisibility(
                    visible = state.searching && !selectionMode,
                    enter = fadeIn(tween(160)) + expandVertically(tween(160)),
                    exit = fadeOut(tween(140)) + shrinkVertically(tween(140)),
                ) {
                    Surface(color = topBarContainerColor, modifier = Modifier.fillMaxWidth()) {
                        SearchFilterBar(
                            scope = state.searchScope,
                            type = state.searchType,
                            onScopeChange = viewModel::setSearchScope,
                            onTypeChange = viewModel::setSearchType,
                        )
                    }
                }
                AnimatedVisibility(
                    visible = !selectionMode && !state.searching && state.currentDirectory.isNotEmpty(),
                    enter = fadeIn(tween(160)) + expandVertically(tween(160)),
                    exit = fadeOut(tween(140)) + shrinkVertically(tween(140)),
                ) {
                    Surface(color = topBarContainerColor, modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.windowInsetsPadding(
                                WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal),
                            ),
                        ) {
                            DirectoryBreadcrumbs(path = state.currentDirectory, onNavigate = ::openDirectory)
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        }
                    }
                }
            }
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .consumeWindowInsets(padding)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),
        ) {
            val showGlobalSearch = state.searching && state.searchScope == HomeSearchScope.GLOBAL
            when {
                state.isLoading -> Box(
                    modifier = Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())
                        .semantics { liveRegion = LiveRegionMode.Polite },
                    contentAlignment = Alignment.Center,
                ) { LoadingState(label = stringResource(R.string.home_loading)) }

                state.errorRes != null -> Box(
                    modifier = Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())
                        .semantics { liveRegion = LiveRegionMode.Polite },
                    contentAlignment = Alignment.Center,
                ) {
                    ErrorState(
                        title = stringResource(state.errorRes!!),
                        reason = state.errorReason,
                        onRetry = viewModel::retry,
                        secondaryActionLabel = if (state.currentDirectory.isNotEmpty()) {
                            stringResource(DesignR.string.design_back_parent)
                        } else null,
                        onSecondaryAction = if (state.currentDirectory.isNotEmpty()) viewModel::navigateUp else null,
                    )
                }

                showGlobalSearch && state.searchQuery.isBlank() -> Box(
                    modifier = Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
                    contentAlignment = Alignment.Center,
                ) {
                    EmptyState(
                        icon = Icons.Outlined.Search,
                        title = stringResource(R.string.home_search_hint_global),
                        modifier = Modifier.padding(horizontal = Spacing.screenHorizontal),
                    )
                }

                showGlobalSearch -> {
                    if (state.globalResults.isEmpty()) {
                        Box(
                            modifier = Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())
                                .semantics { liveRegion = LiveRegionMode.Polite },
                            contentAlignment = Alignment.Center,
                        ) {
                            EmptyState(
                                icon = Icons.Outlined.Search,
                                title = stringResource(R.string.home_search_global_empty),
                                modifier = Modifier.padding(horizontal = Spacing.screenHorizontal),
                            )
                        }
                    } else {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            contentPadding = PaddingValues(
                                bottom = (if (bottomFabInset) Spacing.fabInset else Spacing.xl) + listBottomInset,
                            ),
                        ) {
                            items(state.globalResults, key = { it.media.id }, contentType = { "global" }) { result ->
                                GlobalSearchResultRow(
                                    result = result,
                                    onClick = {
                                        if (openVideoToDetail) onOpenMedia(result.media.id) else onPlayMedia(result.media.id)
                                    },
                                )
                            }
                        }
                    }
                }

                state.entries.isEmpty() -> Box(
                    modifier = Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())
                        .semantics { liveRegion = LiveRegionMode.Polite },
                    contentAlignment = Alignment.Center,
                ) {
                    if (state.searchQuery.isNotBlank()) {
                        EmptyState(
                            icon = Icons.Outlined.Search,
                            title = stringResource(R.string.home_search_empty),
                            actionLabel = stringResource(R.string.home_search_clear),
                            onAction = { viewModel.setSearchQuery("") },
                            modifier = Modifier.padding(horizontal = Spacing.screenHorizontal),
                        )
                    } else {
                        EmptyState(
                            icon = Icons.Outlined.FolderOpen,
                            title = stringResource(R.string.home_empty_title),
                            actionLabel = if (state.isWorking) null else stringResource(R.string.home_import_files),
                            onAction = if (state.isWorking) null else ({ onOpenLocalImport(state.currentDirectory) }),
                            modifier = Modifier.padding(horizontal = Spacing.screenHorizontal),
                        )
                    }
                }

                else -> {
                    val listRows = remember(state.entries) {
                        val hasFolders = state.entries.any { it.isDirectory }
                        val hasFiles = state.entries.any { !it.isDirectory }
                        if (hasFolders && hasFiles) {
                            buildList<HomeListRow> {
                                add(HomeListRow.Section(R.string.home_section_folders))
                                state.entries.filter { it.isDirectory }.forEach { add(HomeListRow.Item(it)) }
                                add(HomeListRow.Section(R.string.home_section_files))
                                state.entries.filterNot { it.isDirectory }.forEach { add(HomeListRow.Item(it)) }
                            }
                        } else {
                            state.entries.map(HomeListRow::Item)
                        }
                    }
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        contentPadding = PaddingValues(
                            bottom = (if (bottomFabInset) Spacing.fabInset else Spacing.xl) + listBottomInset,
                        ),
                    ) {
                        items(
                            items = listRows,
                            key = { row ->
                                when (row) {
                                    is HomeListRow.Section -> "section-${row.titleRes}"
                                    is HomeListRow.Item -> row.entry.path
                                }
                            },
                            contentType = { row ->
                                when (row) {
                                    is HomeListRow.Section -> "section"
                                    is HomeListRow.Item -> when {
                                        row.entry.isDirectory -> 0
                                        row.entry.isVideo -> 1
                                        else -> 2
                                    }
                                }
                            },
                        ) { row ->
                            when (row) {
                                is HomeListRow.Section -> SectionHeader(
                                    title = stringResource(row.titleRes),
                                    modifier = Modifier.padding(top = Spacing.sm, bottom = Spacing.xxs),
                                )

                                is HomeListRow.Item -> {
                                    val entry = row.entry
                                    val selected = selection[entry.path]?.let {
                                        it.identity == entry.identity && it.isDirectory == entry.isDirectory
                                    } == true
                                    FileTreeRow(
                                        entry = entry,
                                        enabled = !state.isWorking,
                                        selectionMode = selectionMode,
                                        selected = selected,
                                        onToggleSelect = {
                                            if (selected) selection.remove(entry.path) else selection[entry.path] = entry
                                        },
                                        onOpen = {
                                            when {
                                                entry.isDirectory -> openDirectory(entry.path)
                                                entry.isVideo -> if (openVideoToDetail) {
                                                    viewModel.resolveVideo(entry, onOpenMedia)
                                                } else {
                                                    viewModel.resolveVideo(entry, onPlayMedia)
                                                }
                                                else -> viewModel.showUnsupportedFileMessage(entry)
                                            }
                                        },
                                        onAction = ::onFileAction,
                                        viewMode = state.viewMode,
                                        thumbnailFile = entry.mediaId?.let { state.thumbnailsByMediaId[it] },
                                        thumbnailStamp = entry.mediaId?.let { state.thumbnailStampsByMediaId[it] },
                                        folderPreview = if (entry.isDirectory) {
                                            state.folderPreviewsByPath[entry.path]
                                        } else {
                                            null
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    when (val active = dialog) {
        is HomeDialog.CreateDirectory -> NameDialog(
            title = stringResource(R.string.home_dialog_create_title),
            initialName = "",
            confirmLabel = stringResource(R.string.home_dialog_create_confirm),
            onDismiss = { dialog = null },
            onConfirm = { name ->
                dialog = null
                viewModel.createDirectory(active.parent, name)
            },
        )

        is HomeDialog.Rename -> NameDialog(
            title = stringResource(R.string.home_dialog_rename_title),
            initialName = active.entry.name,
            originalName = active.entry.path.substringAfterLast('/'),
            confirmLabel = stringResource(R.string.home_dialog_rename_confirm),
            onDismiss = { dialog = null },
            onConfirm = { name ->
                dialog = null
                selection.clear()
                viewModel.rename(active.entry, name)
            },
        )

        is HomeDialog.Move -> MoveDialog(
            entry = active.entry,
            loadDirectories = viewModel::directoriesForMove,
            onDismiss = { dialog = null },
            onConfirm = { destination ->
                dialog = null
                selection.clear()
                viewModel.move(active.entry, destination)
            },
        )

        is HomeDialog.BatchMove -> {
            val excludedDirs = remember(active.entries) {
                active.entries.filter { it.isDirectory }.mapTo(mutableSetOf()) { it.path }
            }
            MoveDialog(
                entry = active.entries.first(),
                title = stringResource(R.string.home_batch_move_title, active.entries.size),
                loadDirectories = { path, _ -> viewModel.directoriesForMove(path, excludedDirs) },
                onDismiss = { dialog = null },
                onConfirm = { destination ->
                    dialog = null
                    viewModel.moveBatch(active.entries, destination, ::handleBatchResult)
                },
            )
        }

        is HomeDialog.Delete -> DeleteDialog(
            entry = active.entry,
            onDismiss = { dialog = null },
            onConfirm = {
                dialog = null
                selection.clear()
                viewModel.delete(active.entry)
            },
        )

        is HomeDialog.BatchDelete -> ConfirmDialog(
            title = stringResource(R.string.home_batch_delete_title, active.entries.size),
            message = stringResource(R.string.home_batch_delete_message),
            confirmLabel = stringResource(R.string.home_batch_delete),
            destructive = true,
            onDismiss = { dialog = null },
            onConfirm = {
                dialog = null
                viewModel.deleteBatch(active.entries, ::handleBatchResult)
            },
        )

        is HomeDialog.BatchFailures -> AlertDialog(
            onDismissRequest = { dialog = null },
            title = { Text(failuresLabel) },
            text = {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    items(active.failures, key = { (path, _) -> path }) { (path, reason) ->
                        Column {
                            Text(path.substringAfterLast('/'), style = MaterialTheme.typography.titleSmall)
                            Text(reason.ifBlank { stringResource(R.string.home_batch_retry) })
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { dialog = null }) { Text(stringResource(R.string.home_close)) } },
        )

        null -> Unit
    }
}

/** 首页列表行：文件夹与文件混合时按分组头分段展示。 */
private sealed interface HomeListRow {
    data class Section(val titleRes: Int) : HomeListRow
    data class Item(val entry: FileTreeEntry) : HomeListRow
}

/** 立即永久删除模式下删除不可逆，必须先确认；其余保留策略移入回收站可撤销。 */
internal fun deleteNeedsConfirmation(retention: TrashRetention): Boolean =
    retention == TrashRetention.IMMEDIATE

private val selectionSaver = listSaver<SnapshotStateMap<String, FileTreeEntry>, String>(
    save = { map -> map.values.map(::encodeSelection) },
    restore = { list ->
        mutableStateMapOf<String, FileTreeEntry>().apply {
            list.forEach { encoded -> decodeSelection(encoded)?.let { put(it.path, it) } }
        }
    },
)

private fun encodeSelection(entry: FileTreeEntry): String = listOf(
    entry.name,
    entry.path,
    entry.identity.device.toString(),
    entry.identity.inode.toString(),
    entry.isDirectory.toString(),
    entry.sizeBytes.toString(),
    entry.modifiedAt.toString(),
    entry.mediaId?.toString().orEmpty(),
    entry.isVideo.toString(),
    entry.thumbnailPath.orEmpty(),
    entry.durationMs.toString(),
    entry.playbackPositionMs.toString(),
    entry.isFavorite.toString(),
).joinToString("\u0000")

private fun decodeSelection(encoded: String): FileTreeEntry? {
    val parts = encoded.split('\u0000', limit = 13)
    if (parts.size != 13) return null
    return runCatching {
        FileTreeEntry(
            name = parts[0],
            path = parts[1],
            isDirectory = parts[4].toBoolean(),
            sizeBytes = parts[5].toLong(),
            modifiedAt = parts[6].toLong(),
            identity = com.privateplayer.domain.model.PrivateFileIdentity(parts[2].toLong(), parts[3].toLong()),
            mediaId = parts[7].takeIf { it.isNotEmpty() }?.toLong(),
            isVideo = parts[8].toBoolean(),
            thumbnailPath = parts[9].takeIf { it.isNotEmpty() },
            durationMs = parts[10].toLong(),
            playbackPositionMs = parts[11].toLong(),
            isFavorite = parts[12].toBoolean(),
        )
    }.getOrNull()
}

@Composable
private fun GlobalSearchResultRow(
    result: HomeSearchResult,
    onClick: () -> Unit,
) {
    val media = result.media
    val location = if (result.parentPath.isBlank()) {
        stringResource(R.string.home_search_result_location_root)
    } else {
        stringResource(
            R.string.home_search_result_location,
            result.parentPath.split('/').joinToString(" / "),
        )
    }
    val meta = "$location · ${formatBytes(media.sizeBytes)}"
    ListItem(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        leadingContent = {
            MediaThumbnail(
                thumbnailFile = result.thumbnailFile,
                fallbackKey = media.id,
                cornerRadius = Radius.preview,
                durationText = if (media.durationMs > 0L) formatDuration(media.durationMs) else null,
                progress = media.progress.takeIf { media.hasProgress },
                thumbnailStamp = result.thumbnailStamp,
                compact = true,
                modifier = Modifier.width(96.dp).height(54.dp),
            )
        },
        headlineContent = {
            Text(
                text = media.displayName,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        },
        supportingContent = {
            Text(
                text = meta,
                style = MaterialTheme.typography.bodySmall.tabular(),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        trailingContent = if (media.isFavorite) {
            {
                Icon(
                    Icons.Filled.Favorite,
                    contentDescription = stringResource(DesignR.string.design_favorite),
                    tint = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.size(18.dp),
                )
            }
        } else null,
        colors = ListItemDefaults.colors(),
    )
}

@Composable
private fun SearchFilterBar(
    scope: HomeSearchScope,
    type: HomeSearchType,
    onScopeChange: (HomeSearchScope) -> Unit,
    onTypeChange: (HomeSearchType) -> Unit,
) {
    val typeOptions = if (scope == HomeSearchScope.GLOBAL) {
        listOf(HomeSearchType.ALL, HomeSearchType.UNWATCHED, HomeSearchType.FAVORITE)
    } else {
        HomeSearchType.entries
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
            .padding(horizontal = Spacing.screenHorizontal, vertical = Spacing.xs),
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FilterChip(
            selected = scope == HomeSearchScope.CURRENT,
            onClick = { onScopeChange(HomeSearchScope.CURRENT) },
            label = { Text(stringResource(R.string.home_search_scope_current)) },
        )
        FilterChip(
            selected = scope == HomeSearchScope.GLOBAL,
            onClick = { onScopeChange(HomeSearchScope.GLOBAL) },
            label = { Text(stringResource(R.string.home_search_scope_all)) },
        )
        Box(
            Modifier
                .height(20.dp)
                .width(1.dp)
                .background(MaterialTheme.colorScheme.outlineVariant),
        )
        typeOptions.forEach { option ->
            FilterChip(
                selected = type == option,
                onClick = { onTypeChange(option) },
                label = {
                    Text(
                        stringResource(
                            when (option) {
                                HomeSearchType.ALL -> R.string.home_search_type_all
                                HomeSearchType.VIDEO -> R.string.home_search_type_video
                                HomeSearchType.UNWATCHED -> R.string.home_search_type_unfinished
                                HomeSearchType.FAVORITE -> R.string.home_search_type_favorite
                            },
                        ),
                    )
                },
            )
        }
    }
}

@Composable
private fun SelectionActionBar(
    enabled: Boolean,
    onBatchMove: () -> Unit,
    onBatchDelete: () -> Unit,
) {
    val barDescription = stringResource(R.string.home_selection_bar_desc)
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        tonalElevation = 3.dp,
        modifier = Modifier.fillMaxWidth().semantics { contentDescription = barDescription },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
                .padding(horizontal = Spacing.sm, vertical = Spacing.xs),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SelectionActionButton(
                label = stringResource(R.string.home_batch_move),
                icon = Icons.AutoMirrored.Outlined.DriveFileMove,
                enabled = enabled,
                onClick = onBatchMove,
            )
            SelectionActionButton(
                label = stringResource(R.string.home_batch_delete),
                icon = Icons.Outlined.Delete,
                enabled = enabled,
                destructive = true,
                onClick = onBatchDelete,
            )
        }
    }
}

@Composable
private fun SelectionActionButton(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    enabled: Boolean,
    destructive: Boolean = false,
    onClick: () -> Unit,
) {
    val tint = when {
        !enabled -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
        destructive -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.onSurface
    }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier
            .defaultMinSize(minWidth = 64.dp, minHeight = 56.dp)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = Spacing.sm, vertical = Spacing.xs),
    ) {
        Icon(icon, contentDescription = null, tint = tint)
        Spacer(Modifier.height(Spacing.xxs))
        Text(label, style = MaterialTheme.typography.labelSmall, color = tint, maxLines = 2)
    }
}

/**
 * 首页顶栏（F-30）：复用 AppTopBar，标题为当前文件夹名（根目录为“文件”），
 * 提供目录内搜索、一键视图切换、底部排序面板、新建文件夹和导入入口；
 * 根目录且提供设置回调时在顶栏最右侧显示设置入口。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HomeTopBar(
    currentDirectory: String,
    sortOption: HomeSortOption,
    viewMode: HomeViewMode,
    searching: Boolean,
    searchQuery: String,
    searchScope: HomeSearchScope,
    scrollBehavior: TopAppBarScrollBehavior,
    enabled: Boolean,
    onBack: () -> Unit,
    onToggleSearch: (Boolean) -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onSelectSort: (HomeSortOption) -> Unit,
    onSelectViewMode: (HomeViewMode) -> Unit,
    onCreateDirectory: () -> Unit,
    onLocalImport: () -> Unit,
    onFolderImport: () -> Unit,
    onWifiImport: () -> Unit,
    onOpenSettings: (() -> Unit)?,
) {
    var importMenuExpanded by remember { mutableStateOf(false) }
    var sortSheetVisible by remember { mutableStateOf(false) }
    val focusRequester = remember { FocusRequester() }
    val rootLabel = stringResource(R.string.home_title)
    val title = homeTitle(currentDirectory, rootLabel)
    LaunchedEffect(searching) {
        if (searching) runCatching { focusRequester.requestFocus() }
    }
    AppTopBar(
        title = title,
        scrollBehavior = scrollBehavior,
        onBack = when {
            searching -> ({ onToggleSearch(false) })
            currentDirectory.isNotEmpty() -> onBack
            else -> null
        },
        titleContent = if (searching) {
            {
                TextField(
                    value = searchQuery,
                    onValueChange = onSearchQueryChange,
                    placeholder = {
                        Text(
                            stringResource(
                                if (searchScope == HomeSearchScope.GLOBAL) R.string.home_search_hint_global
                                else R.string.home_search_hint,
                            ),
                        )
                    },
                    singleLine = true,
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = Color.Transparent,
                        unfocusedContainerColor = Color.Transparent,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                    ),
                    modifier = Modifier.fillMaxWidth().focusRequester(focusRequester),
                )
            }
        } else null,
        actions = {
            if (searching) {
                if (searchQuery.isNotEmpty()) {
                    IconButton(onClick = { onSearchQueryChange("") }) {
                        Icon(Icons.Outlined.Close, contentDescription = stringResource(R.string.home_search_clear))
                    }
                }
            } else {
                IconButton(onClick = { onToggleSearch(true) }, enabled = enabled) {
                    Icon(Icons.Outlined.Search, contentDescription = stringResource(R.string.home_search))
                }
                IconButton(
                    onClick = {
                        onSelectViewMode(
                            if (viewMode == HomeViewMode.THUMBNAIL) HomeViewMode.COMPACT else HomeViewMode.THUMBNAIL,
                        )
                    },
                    enabled = enabled,
                ) {
                    Icon(
                        imageVector = if (viewMode == HomeViewMode.THUMBNAIL) {
                            Icons.AutoMirrored.Outlined.ViewList
                        } else {
                            Icons.Outlined.ViewAgenda
                        },
                        contentDescription = stringResource(
                            if (viewMode == HomeViewMode.THUMBNAIL) {
                                R.string.home_switch_to_compact
                            } else {
                                R.string.home_switch_to_thumbnail
                            },
                        ),
                    )
                }
                IconButton(onClick = { sortSheetVisible = true }, enabled = enabled) {
                    Icon(Icons.AutoMirrored.Outlined.Sort, contentDescription = stringResource(R.string.home_sort))
                }
                Box {
                    IconButton(onClick = { importMenuExpanded = true }, enabled = enabled) {
                        Icon(Icons.Outlined.Add, contentDescription = stringResource(R.string.home_add))
                    }
                    DropdownMenu(expanded = importMenuExpanded, onDismissRequest = { importMenuExpanded = false }) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.home_new_folder)) },
                            onClick = { importMenuExpanded = false; onCreateDirectory() },
                        )
                        HorizontalDivider()
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.home_import_local)) },
                            onClick = { importMenuExpanded = false; onLocalImport() },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.home_import_folder)) },
                            onClick = { importMenuExpanded = false; onFolderImport() },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.home_import_wifi)) },
                            onClick = { importMenuExpanded = false; onWifiImport() },
                        )
                    }
                }
            }
            if (!searching && currentDirectory.isEmpty() && onOpenSettings != null) {
                IconButton(onClick = onOpenSettings) {
                    Icon(Icons.Outlined.Settings, contentDescription = stringResource(R.string.home_settings))
                }
            }
        },
    )
    if (sortSheetVisible) {
        ActionSheet(
            title = stringResource(R.string.home_sort),
            actions = HomeSortOption.entries.map { option ->
                SheetAction(
                    label = stringResource(option.labelRes),
                    icon = Icons.AutoMirrored.Outlined.Sort,
                    kind = SheetActionKind.SingleChoice,
                    selected = option == sortOption,
                    onClick = {
                        sortSheetVisible = false
                        onSelectSort(option)
                    },
                )
            },
            onDismiss = { sortSheetVisible = false },
        )
    }
}

/**
 * 祖先路径面包屑（F-24）：独立于 64dp TopAppBar 的水平条，大字号不裁切，每段垂直居中且热区 ≥48dp。
 */
@Composable
private fun DirectoryBreadcrumbs(path: String, onNavigate: (String) -> Unit) {
    val rootLabel = stringResource(R.string.home_title)
    val segments = remember(path, rootLabel) { breadcrumbSegments(path, rootLabel) }
    val scroll = rememberScrollState()
    LaunchedEffect(path, scroll.maxValue) { scroll.scrollTo(scroll.maxValue) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(scroll)
            .padding(horizontal = Spacing.md),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Start,
    ) {
        segments.forEachIndexed { index, (name, directory) ->
            if (index > 0) {
                Text(
                    text = "/",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 2.dp),
                )
            }
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .clickable { onNavigate(directory) }
                    .padding(horizontal = Spacing.xs),
            ) {
                Text(
                    text = name,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
