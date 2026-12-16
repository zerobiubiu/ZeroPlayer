package com.privateplayer.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.privateplayer.core.common.format.formatBytes
import com.privateplayer.core.common.format.formatDateTime
import com.privateplayer.core.design.components.AppTopBar
import com.privateplayer.core.design.components.ConfirmDialog
import com.privateplayer.core.design.components.EmptyState
import com.privateplayer.core.design.theme.Spacing
import com.privateplayer.core.design.theme.tabular
import com.privateplayer.domain.model.TrashEntry

/** 回收站管理：还原、彻底删除与清空；只有不可逆操作保留红色二次确认。 */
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

    LaunchedEffect(messageText) {
        messageText?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.consumeMessage()
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            AppTopBar(
                title = stringResource(R.string.trash_title),
                onBack = onBack,
                actions = {
                    if (state.entries.isNotEmpty()) {
                        TextButton(
                            onClick = { confirmEmpty = true },
                            enabled = !state.working,
                        ) { Text(stringResource(R.string.trash_empty_action)) }
                    }
                },
            )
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
                }
            } else {
                val totalBytes = state.entries.sumOf { it.sizeBytes }
                LazyColumn(
                    modifier = Modifier.fillMaxSize().widthIn(max = 720.dp),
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
                            enabled = !state.working,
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
private fun TrashRow(
    entry: TrashEntry,
    enabled: Boolean,
    onRestore: () -> Unit,
    onDelete: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.screenHorizontal, vertical = Spacing.sm),
        verticalArrangement = Arrangement.spacedBy(Spacing.xs),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.md)) {
            Icon(
                imageVector = if (entry.isDirectory) Icons.Outlined.Folder else Icons.Outlined.Movie,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(24.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = entry.name,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 2,
                )
                Text(
                    text = stringResource(
                        R.string.trash_entry_meta,
                        entry.originalPath.ifEmpty { "/" },
                        formatBytes(entry.sizeBytes),
                        formatDateTime(entry.deletedAt),
                    ),
                    style = MaterialTheme.typography.bodySmall.tabular(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
        ) {
            TextButton(
                onClick = onRestore,
                enabled = enabled,
            ) { Text(stringResource(R.string.trash_restore)) }
            TextButton(
                onClick = onDelete,
                enabled = enabled,
            ) { Text(stringResource(R.string.trash_delete_forever), color = MaterialTheme.colorScheme.error) }
        }
    }
}
