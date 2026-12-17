package com.privateplayer.media

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.privateplayer.core.common.format.formatBytes
import com.privateplayer.core.design.components.ConfirmDialog
import com.privateplayer.core.design.components.InlineMessage
import com.privateplayer.core.design.theme.Radius
import com.privateplayer.core.design.theme.Spacing
import com.privateplayer.core.design.theme.tabular
import com.privateplayer.domain.model.ImportErrorKind
import com.privateplayer.domain.model.ImportTask
import com.privateplayer.domain.model.ImportTaskState
import com.privateplayer.feature.importer.ImportUiState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ImportTasksDialog(
    state: ImportUiState,
    notices: List<String>,
    onDismiss: () -> Unit,
    onCancel: (String) -> Unit,
    onRetry: (String) -> Unit,
    onRemove: (String) -> Unit,
    onDiscardLocal: (String) -> Unit,
    onRetryAllFailed: () -> Unit = {},
    trashBytes: Long = 0L,
    onEmptyTrash: (() -> Unit)? = null,
) {
    var onlyFailed by rememberSaveable { mutableStateOf(false) }
    val allTasks = state.activeTasks + state.finishedTasks
    val tasks = if (onlyFailed) allTasks.filter { it.state == ImportTaskState.FAILED } else allTasks
    val retryableCount = state.finishedTasks.count { it.failureKind?.canRetry == true }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        // 面板底用 surface，任务卡片用 surfaceContainerLow 才能拉开层级。
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 600.dp)
                .align(Alignment.CenterHorizontally),
            contentPadding = PaddingValues(bottom = Spacing.xl),
            verticalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            item(key = "header") {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.screenHorizontal),
                ) {
                    Text(
                        stringResource(R.string.app_import_tasks_title),
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = onDismiss) { Text(stringResource(R.string.app_import_close)) }
                }
            }
            item(key = "filters") {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.screenHorizontal),
                ) {
                    FilterChip(
                        selected = !onlyFailed,
                        onClick = { onlyFailed = false },
                        label = { Text(stringResource(R.string.app_import_filter_all)) },
                    )
                    FilterChip(
                        selected = onlyFailed,
                        onClick = { onlyFailed = true },
                        label = { Text(stringResource(R.string.app_import_filter_failed)) },
                    )
                    if (retryableCount > 0) {
                        Spacer(Modifier.weight(1f))
                        TextButton(onClick = onRetryAllFailed) {
                            Text(stringResource(R.string.app_import_retry_all_failed))
                        }
                    }
                }
            }
            val allNotices = notices + state.notices
            if (trashBytes > 0L && (state.spaceShortage || allTasks.any { it.failureKind == ImportErrorKind.Space })) {
                item(key = "trash-space") {
                    InlineMessage(
                        text = stringResource(R.string.app_import_space_trash_hint),
                        actionLabel = onEmptyTrash?.let { stringResource(R.string.app_import_clear_trash, formatBytes(trashBytes)) },
                        onAction = onEmptyTrash,
                        modifier = Modifier.padding(horizontal = Spacing.screenHorizontal),
                    )
                }
            }
            items(
                count = allNotices.size,
                key = { index -> "notice-$index-${allNotices[index].hashCode()}" },
                contentType = { "notice" },
            ) { index ->
                Text(
                    allNotices[index],
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier
                        .padding(horizontal = Spacing.screenHorizontal)
                        .semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
            if (state.enqueuing) {
                item(key = "creating", contentType = "status") {
                    Text(
                        stringResource(R.string.app_import_creating),
                        modifier = Modifier.padding(horizontal = Spacing.screenHorizontal),
                    )
                }
            }
            if (tasks.isEmpty() && !state.enqueuing && allNotices.isEmpty()) {
                item(key = "empty", contentType = "status") {
                    Text(
                        stringResource(R.string.app_import_empty),
                        modifier = Modifier.padding(horizontal = Spacing.screenHorizontal),
                    )
                }
            }
            items(tasks, key = ImportTask::id, contentType = { "task" }) { task ->
                ImportTaskRow(
                    task = task,
                    onCancel = onCancel,
                    onRetry = onRetry,
                    onRemove = onRemove,
                    onDiscardLocal = onDiscardLocal,
                    modifier = Modifier.padding(horizontal = Spacing.screenHorizontal),
                )
            }
        }
    }
}

@Composable
private fun ImportTaskRow(
    task: ImportTask,
    onCancel: (String) -> Unit,
    onRetry: (String) -> Unit,
    onRemove: (String) -> Unit,
    onDiscardLocal: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(Radius.card),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(Spacing.md),
            verticalArrangement = Arrangement.spacedBy(Spacing.xs),
        ) {
            Text(task.displayName, style = MaterialTheme.typography.titleSmall)
            val failure = task.failureKind
            val raw = task.errorMessage?.takeIf { it.isNotBlank() }
            if (failure != null && raw != null) {
                val summary = stringResource(failure.messageRes)
                Text(
                    summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
                val detail = failure.diagnostic(raw)
                if (detail != null && !summary.contains(detail.trim().trimEnd('。', '.'))) {
                    var expanded by remember(task.id, raw) { mutableStateOf(false) }
                    TextButton(onClick = { expanded = !expanded }) { Text(stringResource(R.string.app_task_error_detail)) }
                    if (expanded) Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else {
                Text(
                    when (task.state) {
                        ImportTaskState.QUEUED -> stringResource(R.string.app_task_queued)
                        ImportTaskState.RUNNING -> stringResource(R.string.app_task_running, formatBytes(task.bytesCopied))
                        ImportTaskState.COMMITTING -> stringResource(R.string.app_task_committing)
                        ImportTaskState.COMPLETED -> stringResource(R.string.app_task_completed)
                        ImportTaskState.CANCELED -> stringResource(R.string.app_task_canceled)
                        ImportTaskState.FAILED -> stringResource(R.string.app_task_failed)
                    },
                    style = MaterialTheme.typography.bodySmall,
                )
                if (raw != null) Text(raw, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (task.state.isActive) {
                val progress = task.progress
                if (progress == null) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                else LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
            }
            Row {
                if (task.state.isActive) TextButton(onClick = { onCancel(task.id) }) { Text(stringResource(R.string.app_task_cancel)) }
                if (failure?.canRetry == true) TextButton(onClick = { onRetry(task.id) }) { Text(stringResource(R.string.app_task_retry)) }
                if (task.state == ImportTaskState.COMPLETED) TextButton(onClick = { onRemove(task.id) }) { Text(stringResource(R.string.app_task_remove)) }
                if (task.canDiscardLocal) DiscardLocalTaskButton(task, onDiscardLocal)
            }
        }
    }
}

@Composable
private fun DiscardLocalTaskButton(task: ImportTask, onDiscardLocal: (String) -> Unit) {
    var confirming by remember(task.id) { mutableStateOf(false) }
    TextButton(onClick = { confirming = true }) {
        Text(stringResource(R.string.app_task_discard), color = MaterialTheme.colorScheme.error)
    }
    if (confirming) {
        ConfirmDialog(
            title = stringResource(R.string.app_task_discard_title),
            message = stringResource(R.string.app_task_discard_message, task.displayName),
            confirmLabel = stringResource(R.string.app_task_discard_confirm),
            destructive = true,
            onDismiss = { confirming = false },
            onConfirm = {
                if (confirming) {
                    confirming = false
                    onDiscardLocal(task.id)
                }
            },
        )
    }
}

@Composable
internal fun ExportProgressDialog(state: FileTransferState, onCancel: () -> Unit) {
    AlertDialog(
        onDismissRequest = {},
        title = { Text(stringResource(R.string.app_exporting_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
                Text(
                    stringResource(R.string.app_exporting_progress, formatBytes(state.copied), formatBytes(state.total)),
                    style = MaterialTheme.typography.bodyMedium.tabular(),
                )
                if (state.total > 0L) {
                    LinearProgressIndicator(
                        progress = { (state.copied.toFloat() / state.total).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
            }
        },
        confirmButton = { TextButton(onClick = onCancel) { Text(stringResource(R.string.app_export_cancel)) } },
    )
}
