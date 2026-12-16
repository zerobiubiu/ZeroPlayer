package com.privateplayer.feature.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.Circle
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.SelectAll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.privateplayer.core.common.format.formatBytes
import com.privateplayer.core.common.format.formatDateTime
import com.privateplayer.core.design.components.AppTopBar
import com.privateplayer.core.design.components.ConfirmDialog
import com.privateplayer.core.design.components.EmptyState
import com.privateplayer.core.design.components.SelectionTopBar
import com.privateplayer.core.design.theme.Spacing
import com.privateplayer.core.design.theme.tabular
import com.privateplayer.domain.model.TrashEntry
import com.privateplayer.domain.model.TrashRetention

private val VIDEO_EXTENSIONS = setOf(
    "mp4", "mkv", "avi", "mov", "wmv", "flv", "webm", "m4v", "ts", "m2ts", "mpg", "mpeg", "3gp", "rmvb", "vob",
)

private fun isVideoFileName(name: String): Boolean =
    name.substringAfterLast('.', missingDelimiterValue = "").lowercase() in VIDEO_EXTENSIONS

/** 回收站管理：还原、彻底删除与清空；只有不可逆操作保留红色二次确认。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrashScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: TrashViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val messageText = state.messageRes?.let { stringResource(it, *state.messageArgs.toTypedArray()) }
    var deleteTarget by remember { mutableStateOf<TrashEntry?>(null) }
    var confirmEmpty by remember { mutableStateOf(false) }
    var confirmBatchDelete by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    val selectionMode = selectedIds.isNotEmpty()
    val allSelected = state.entries.isNotEmpty() && state.entries.all { it.id in selectedIds }
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()

    LaunchedEffect(messageText) {
        messageText?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.consumeMessage()
        }
    }
    LaunchedEffect(state.entries) {
        if (selectedIds.isNotEmpty()) {
            val validIds = state.entries.mapTo(mutableSetOf()) { it.id }
            selectedIds = selectedIds.intersect(validIds)
        }
    }

    fun toggleSelection(entry: TrashEntry) {
        if (state.working) return
        selectedIds = if (entry.id in selectedIds) selectedIds - entry.id else selectedIds + entry.id
    }

    fun enterSelection(entry: TrashEntry) {
        if (state.working) return
        selectedIds = if (selectionMode) {
            if (entry.id in selectedIds) selectedIds - entry.id else selectedIds + entry.id
        } else {
            setOf(entry.id)
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize().nestedScroll(scrollBehavior.nestedScrollConnection),
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            Column {
                if (selectionMode) {
                    SelectionTopBar(
                        selectedCount = selectedIds.size,
                        onClose = { selectedIds = emptySet() },
                        actions = {
                            IconButton(
                                onClick = {
                                    selectedIds = if (allSelected) {
                                        emptySet()
                                    } else {
                                        state.entries.mapTo(mutableSetOf()) { it.id }
                                    }
                                },
                                enabled = !state.working && state.entries.isNotEmpty(),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.SelectAll,
                                    contentDescription = stringResource(
                                        if (allSelected) R.string.trash_deselect_all else R.string.trash_select_all,
                                    ),
                                )
                            }
                        },
                    )
                } else {
                    AppTopBar(
                        title = stringResource(R.string.trash_title),
                        onBack = onBack,
                        scrollBehavior = scrollBehavior,
                        actions = {
                            if (state.entries.isNotEmpty()) {
                                TextButton(
                                    onClick = { confirmEmpty = true },
                                    enabled = !state.working,
                                ) {
                                    Text(
                                        text = stringResource(R.string.trash_empty_action),
                                        color = MaterialTheme.colorScheme.error.copy(
                                            alpha = if (state.working) 0.38f else 1f,
                                        ),
                                    )
                                }
                            }
                        },
                    )
                }
                if (state.working) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
            }
        },
        bottomBar = {
            if (selectionMode) {
                TrashSelectionBar(
                    enabled = !state.working && selectedIds.isNotEmpty(),
                    onRestore = {
                        val targets = state.entries.filter { it.id in selectedIds }
                        selectedIds = emptySet()
                        viewModel.restoreBatch(targets)
                    },
                    onDelete = { confirmBatchDelete = true },
                )
            }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        Box(
            contentAlignment = Alignment.TopCenter,
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),
        ) {
            if (state.entries.isEmpty()) {
                Column(
                    modifier = Modifier.fillMaxSize().padding(Spacing.xl),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    EmptyState(
                        icon = Icons.Outlined.DeleteSweep,
                        title = stringResource(R.string.trash_empty),
                    )
                    if (state.retention == TrashRetention.IMMEDIATE) {
                        Text(
                            text = stringResource(R.string.trash_empty_immediate_retention),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            } else {
                val totalBytes = state.entries.sumOf { it.sizeBytes }
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 720.dp)
                        .navigationBarsPadding(),
                    contentPadding = PaddingValues(bottom = Spacing.xxl),
                ) {
                    item(key = "summary") {
                        Text(
                            text = stringResource(R.string.trash_summary, state.entries.size, formatBytes(totalBytes)),
                            style = MaterialTheme.typography.labelLarge.tabular(),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = Spacing.screenHorizontal, vertical = Spacing.md),
                        )
                    }
                    items(state.entries, key = TrashEntry::id) { entry ->
                        TrashRow(
                            entry = entry,
                            retention = state.retention,
                            selected = entry.id in selectedIds,
                            selectionMode = selectionMode,
                            enabled = !state.working,
                            onToggleSelect = { toggleSelection(entry) },
                            onLongPress = { enterSelection(entry) },
                            onRestore = { viewModel.restore(entry) },
                            onDelete = { deleteTarget = entry },
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                    }
                }
            }
        }
    }

    deleteTarget?.let { entry ->
        ConfirmDialog(
            title = stringResource(R.string.trash_delete_title),
            message = stringResource(R.string.trash_delete_message, entry.name),
            confirmLabel = stringResource(R.string.trash_delete_confirm),
            destructive = true,
            onConfirm = {
                deleteTarget = null
                viewModel.deletePermanently(entry)
            },
            onDismiss = { deleteTarget = null },
        )
    }
    if (confirmBatchDelete) {
        ConfirmDialog(
            title = stringResource(R.string.trash_batch_delete_title),
            message = stringResource(R.string.trash_batch_delete_message, selectedIds.size),
            confirmLabel = stringResource(R.string.trash_delete_confirm),
            destructive = true,
            onConfirm = {
                val targets = state.entries.filter { it.id in selectedIds }
                confirmBatchDelete = false
                selectedIds = emptySet()
                viewModel.deletePermanentlyBatch(targets)
            },
            onDismiss = { confirmBatchDelete = false },
        )
    }
    if (confirmEmpty) {
        ConfirmDialog(
            title = stringResource(R.string.trash_empty_title),
            message = stringResource(R.string.trash_empty_message, state.entries.size),
            confirmLabel = stringResource(R.string.trash_empty_confirm),
            destructive = true,
            onConfirm = {
                confirmEmpty = false
                viewModel.empty()
            },
            onDismiss = { confirmEmpty = false },
        )
    }
}

@Composable
private fun TrashSelectionBar(
    enabled: Boolean,
    onRestore: () -> Unit,
    onDelete: () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        tonalElevation = 3.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(
                    WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal),
                )
                .padding(horizontal = Spacing.lg, vertical = Spacing.sm),
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FilledTonalButton(
                onClick = onRestore,
                enabled = enabled,
                modifier = Modifier.weight(1f),
            ) { Text(stringResource(R.string.trash_restore)) }
            OutlinedButton(
                onClick = onDelete,
                enabled = enabled,
                border = BorderStroke(
                    1.dp,
                    MaterialTheme.colorScheme.error.copy(alpha = if (enabled) 1f else 0.38f),
                ),
                colors = ButtonDefaults.outlinedButtonColors(
                    contentColor = MaterialTheme.colorScheme.error,
                    disabledContentColor = MaterialTheme.colorScheme.error.copy(alpha = 0.38f),
                ),
                modifier = Modifier.weight(1f),
            ) { Text(stringResource(R.string.trash_delete_forever)) }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TrashRow(
    entry: TrashEntry,
    retention: TrashRetention,
    selected: Boolean,
    selectionMode: Boolean,
    enabled: Boolean,
    onToggleSelect: () -> Unit,
    onLongPress: () -> Unit,
    onRestore: () -> Unit,
    onDelete: () -> Unit,
) {
    val remainingDays = remainingRetentionDays(entry.deletedAt, retention)
    val retentionHint = when {
        remainingDays == null -> null
        remainingDays <= 0 -> stringResource(R.string.trash_retention_soon)
        else -> stringResource(R.string.trash_remaining_days, remainingDays)
    }
    val baseMeta = stringResource(
        R.string.trash_entry_meta,
        entry.originalPath.ifEmpty { "/" },
        formatBytes(entry.sizeBytes),
        formatDateTime(entry.deletedAt),
    )
    val meta = if (retentionHint != null) {
        stringResource(R.string.trash_entry_meta_with_retention, baseMeta, retentionHint)
    } else {
        baseMeta
    }
    val contentColor = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface
    val supportingColor = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
    val entryIcon: ImageVector = when {
        entry.isDirectory -> Icons.Outlined.Folder
        isVideoFileName(entry.name) -> Icons.Outlined.Movie
        else -> Icons.Outlined.Description
    }
    val restoreDescription = stringResource(R.string.trash_restore_item, entry.name)
    val deleteDescription = stringResource(R.string.trash_delete_item, entry.name)
    val clickLabel = if (selectionMode) {
        stringResource(
            if (selected) R.string.trash_deselect_item else R.string.trash_select_item,
            entry.name,
        )
    } else {
        null
    }
    val longClickLabel = stringResource(R.string.trash_select_item, entry.name)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
            .semantics { this.selected = selected }
            .combinedClickable(
                enabled = enabled,
                role = if (selectionMode) Role.Checkbox else null,
                onClickLabel = clickLabel,
                onLongClickLabel = longClickLabel,
                onClick = { if (selectionMode) onToggleSelect() },
                onLongClick = onLongPress,
            )
            .padding(horizontal = Spacing.screenHorizontal, vertical = Spacing.sm),
        verticalArrangement = Arrangement.spacedBy(Spacing.xs),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            if (selectionMode) {
                Icon(
                    imageVector = if (selected) Icons.Filled.CheckCircle else Icons.Outlined.Circle,
                    contentDescription = null,
                    tint = if (selected) MaterialTheme.colorScheme.primary else supportingColor,
                    modifier = Modifier.size(24.dp),
                )
            }
            Icon(
                imageVector = entryIcon,
                contentDescription = null,
                tint = supportingColor,
                modifier = Modifier.size(24.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = entry.name,
                    style = MaterialTheme.typography.titleSmall,
                    color = contentColor,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = meta,
                    style = MaterialTheme.typography.bodySmall.tabular(),
                    color = supportingColor,
                )
            }
        }
        if (!selectionMode) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(
                    onClick = onRestore,
                    enabled = enabled,
                    modifier = Modifier.semantics { contentDescription = restoreDescription },
                ) { Text(stringResource(R.string.trash_restore)) }
                TextButton(
                    onClick = onDelete,
                    enabled = enabled,
                    modifier = Modifier.semantics { contentDescription = deleteDescription },
                ) {
                    Text(
                        text = stringResource(R.string.trash_delete_forever),
                        color = MaterialTheme.colorScheme.error.copy(alpha = if (enabled) 1f else 0.38f),
                    )
                }
            }
        }
    }
}
