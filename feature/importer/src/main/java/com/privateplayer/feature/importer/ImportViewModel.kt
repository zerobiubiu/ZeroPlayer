package com.privateplayer.feature.importer

import android.content.Context
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.privateplayer.core.common.di.IoDispatcher
import com.privateplayer.domain.model.ImportEnqueueResult
import com.privateplayer.domain.model.ImportErrorKind
import com.privateplayer.domain.model.ImportPreferences
import com.privateplayer.domain.model.ImportTask
import com.privateplayer.domain.model.ImportTaskState
import com.privateplayer.domain.model.classifyImportError
import com.privateplayer.domain.model.StorageUsage
import com.privateplayer.domain.repository.ImportRepository
import com.privateplayer.domain.repository.StorageRepository
import com.privateplayer.domain.repository.SettingsRepository
import com.privateplayer.domain.repository.TrashRepository
import com.privateplayer.domain.repository.WebUploadController
import com.privateplayer.domain.repository.WebUploadState
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ImportUiState(
    val activeTasks: List<ImportTask> = emptyList(),
    val finishedTasks: List<ImportTask> = emptyList(),
    val usage: StorageUsage = StorageUsage(0, 0, 0, 0, 0),
    val notices: List<String> = emptyList(),
    val enqueuing: Boolean = false,
    val spaceShortage: Boolean = false,
)

@HiltViewModel
class ImportViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val importRepository: ImportRepository,
    storageRepository: StorageRepository,
    private val settingsRepository: SettingsRepository,
    private val webUploadController: WebUploadController,
    private val trashRepository: TrashRepository,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) : ViewModel() {

    private data class Local(
        val notices: List<String> = emptyList(),
        val enqueuing: Boolean = false,
        val spaceShortage: Boolean = false,
    )

    private val local = MutableStateFlow(Local())
    private val mutableTaskActionError = MutableStateFlow<String?>(null)
    val taskActionError: StateFlow<String?> = mutableTaskActionError

    val webUploadState: StateFlow<WebUploadState> = webUploadController.state

    val importPreferences: StateFlow<ImportPreferences> = settingsRepository.observeSettings()
        .map { it.import }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ImportPreferences())

    val wifiRequirePin: StateFlow<Boolean> = settingsRepository.observeSettings()
        .map { it.import.wifiRequirePin }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    /** 仅查询系统可用空间，避免在导入进度高频刷新或打开 Wi-Fi 面板时全量遍历私有目录。 */
    val freeBytes: StateFlow<Long> = storageRepository.observeFreeBytes()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0L)

    /** 回收站占用，用于空间不足时提供一键释放入口。 */
    val trashBytes: StateFlow<Long> = trashRepository.observeEntries()
        .map { entries -> entries.sumOf { it.sizeBytes } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0L)

    val uiState: StateFlow<ImportUiState> = combine(
        importRepository.observeTasks(),
        local,
    ) { tasks, localState ->
        ImportUiState(
            activeTasks = tasks.filter { it.state.isActive },
            finishedTasks = tasks.filter { !it.state.isActive },
            notices = localState.notices,
            enqueuing = localState.enqueuing,
            spaceShortage = localState.spaceShortage,
        )
    }
        .flowOn(ioDispatcher)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ImportUiState())

    /** 供根布局 FAB 订阅的轻量信号，避免任务字节进度变化触发根级导航重组。 */
    val hasActionableTasks: StateFlow<Boolean> = importRepository.observeTasks()
        .map { tasks ->
            tasks.any { it.state.isActive || it.state == ImportTaskState.FAILED || it.canDiscardLocal }
        }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    /** 供宿主 Activity 动态控制返回键保护。 */
    val hasActiveWork: StateFlow<Boolean> = combine(
        importRepository.observeActiveCount(),
        local.map { it.enqueuing }.distinctUntilChanged(),
    ) { activeCount, enqueuing -> activeCount > 0 || enqueuing }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)


    fun startWebUpload(directory: String = "", requirePin: Boolean = false) {
        webUploadController.start(directory, requirePin)
    }

    fun stopWebUpload() {
        webUploadController.stop()
    }

    fun enqueue(uris: List<String>, directory: String = "") {
        if (uris.isEmpty()) return
        enqueueWithResult { importRepository.enqueue(uris, targetDirectory = directory) }
    }

    fun enqueueDirectory(treeUri: String, targetDirectory: String = "") {
        enqueueWithResult { importRepository.enqueueDirectory(treeUri, targetDirectory) }
    }

    private fun enqueueWithResult(request: suspend () -> ImportEnqueueResult) {
        viewModelScope.launch {
            local.update { it.copy(enqueuing = true) }
            try {
                val result = request()
                val notices = buildList {
                    if (result.acceptedTaskIds.isNotEmpty()) {
                        add(context.getString(R.string.import_notice_enqueued, result.acceptedTaskIds.size))
                    }
                    if (result.duplicates.isNotEmpty()) {
                        add(context.getString(R.string.import_notice_duplicates, result.duplicates.joinToString("、")))
                    }
                    result.rejected.forEach { rejected ->
                        add(context.getString(R.string.import_notice_rejected, rejected.displayName, rejected.reason))
                    }
                }
                val spaceShortage = result.rejected.any {
                    classifyImportError(it.reason, isWebUpload = false) == ImportErrorKind.Space
                }
                local.update {
                    it.copy(
                        notices = if (notices.isNotEmpty()) it.notices + notices else it.notices,
                        spaceShortage = spaceShortage,
                    )
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                val reason = error.message ?: context.getString(R.string.import_unknown_error)
                local.update { it.copy(notices = it.notices + context.getString(R.string.import_notice_enqueue_failed, reason)) }
            } finally {
                local.update { it.copy(enqueuing = false) }
            }
        }
    }

    fun setGenerateThumbnails(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setGenerateThumbnails(enabled) }
    }

    fun setDuplicateDetection(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setDuplicateDetection(enabled) }
    }

    fun setWifiRequirePin(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setWifiRequirePin(enabled) }
    }

    fun emptyTrash() {
        viewModelScope.launch {
            try {
                trashRepository.empty()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                val reason = error.message?.takeIf { it.isNotBlank() } ?: context.getString(R.string.import_unknown_error)
                mutableTaskActionError.value = context.getString(R.string.import_notice_enqueue_failed, reason)
            }
        }
    }

    fun dismissNotices() {
        local.update { it.copy(notices = emptyList()) }
    }

    fun cancel(taskId: String) {
        performTaskAction(R.string.import_cancel_failed) { importRepository.cancel(taskId) }
    }

    fun retry(taskId: String) {
        performTaskAction(R.string.import_retry_failed) { importRepository.retry(taskId) }
    }

    /** 批量重试全部失败且可重试的任务。 */
    fun retryAllFailed() {
        val ids = uiState.value.finishedTasks
            .filter { it.failureKind?.canRetry == true }
            .map { it.id }
        if (ids.isEmpty()) return
        viewModelScope.launch {
            for (id in ids) {
                try {
                    importRepository.retry(id)
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (error: Exception) {
                    val reason = error.message?.takeIf { it.isNotBlank() } ?: context.getString(R.string.import_unknown_error)
                    mutableTaskActionError.value = context.getString(R.string.import_retry_failed, reason)
                    break
                }
            }
        }
    }

    fun remove(taskId: String, onRemoved: (String) -> Unit) {
        performTaskAction(R.string.import_remove_failed) {
            importRepository.removeTask(taskId)
            onRemoved(taskId)
        }
    }

    fun discardLocalTask(taskId: String, onDiscarded: (String) -> Unit) {
        performTaskAction(R.string.import_discard_failed) {
            importRepository.discardLocalTask(taskId)
            onDiscarded(taskId)
        }
    }

    fun dismissTaskActionError() {
        mutableTaskActionError.value = null
    }

    private inline fun performTaskAction(@StringRes failure: Int, crossinline action: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                action()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                val reason = error.message?.takeIf { it.isNotBlank() } ?: context.getString(R.string.import_unknown_error)
                mutableTaskActionError.value = context.getString(failure, reason)
            }
        }
    }
}
