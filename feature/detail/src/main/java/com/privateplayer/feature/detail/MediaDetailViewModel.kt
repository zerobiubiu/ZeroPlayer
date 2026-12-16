package com.privateplayer.feature.detail

import android.content.Context
import androidx.annotation.StringRes
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.privateplayer.core.common.di.IoDispatcher
import com.privateplayer.domain.model.Media
import com.privateplayer.domain.model.MediaFileInfo
import com.privateplayer.domain.model.OperationOutcome
import com.privateplayer.domain.model.SubtitleFile
import com.privateplayer.domain.repository.FileTreeRepository
import com.privateplayer.domain.repository.MediaFileLocator
import com.privateplayer.domain.repository.MediaRepository
import com.privateplayer.domain.repository.SubtitleStore
import com.privateplayer.domain.repository.FileTreeEntry
import com.privateplayer.domain.repository.FileTreeEntryChangedException
import com.privateplayer.domain.repository.TrashRepository
import com.privateplayer.domain.model.TrashRetention
import com.privateplayer.domain.usecase.PlaybackStopper
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.File
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

object DetailRouteArgs {
    const val ARG_MEDIA_ID = "mediaId"
}

/** 详情页反馈消息：资源 + 参数，文案由界面解析。 */
data class DetailMessage(@StringRes val res: Int, val args: List<String> = emptyList())

data class MediaDetailUiState(
    val isLoading: Boolean = true,
    val media: Media? = null,
    val fileEntry: FileTreeEntry? = null,
    val thumbnailFile: File? = null,
    val fileInfo: MediaFileInfo? = null,
    val subtitles: List<SubtitleFile> = emptyList(),
    val sameDirectorySubtitles: List<SubtitleFile> = emptyList(),
    @StringRes val sameDirectorySubtitleErrorRes: Int? = null,
    val messageRes: Int? = null,
    val messageArgs: List<String> = emptyList(),
    val showFileInfo: Boolean = false,
    /** 文件操作进行中：禁用更多菜单，避免并发操作同一文件。 */
    val isWorking: Boolean = false,
    /** 删除成功要求页面退出（回收站保留媒体记录，不能依赖 media 为空判断）。 */
    val closeRequested: Boolean = false,
    /** 最近移入回收站的条目，供 5 秒撤销使用。 */
    val undoTrashId: String? = null,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class MediaDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val mediaRepository: MediaRepository,
    private val fileTreeRepository: FileTreeRepository,
    private val subtitleStore: SubtitleStore,
    private val fileLocator: MediaFileLocator,
    private val playbackStopper: PlaybackStopper,
    private val trashRepository: TrashRepository,
    private val settingsRepository: com.privateplayer.domain.repository.SettingsRepository,
    @ApplicationContext private val context: Context,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) : ViewModel() {

    private val selectedMediaId = MutableStateFlow(
        savedStateHandle.get<String>(DetailRouteArgs.ARG_MEDIA_ID)?.toLongOrNull() ?: -1L,
    )

    private data class Local(
        val message: DetailMessage? = null,
        val showFileInfo: Boolean = false,
        val subtitles: List<SubtitleFile> = emptyList(),
        val isWorking: Boolean = false,
        val closeRequested: Boolean = false,
        val undoTrashId: String? = null,
    )

    private data class SameDirectorySubtitles(
        val mediaPath: String? = null,
        val fileEntry: FileTreeEntry? = null,
        val subtitles: List<SubtitleFile> = emptyList(),
        @StringRes val errorRes: Int? = null,
    )

    private data class MediaFileSnapshot(
        val thumbnailFile: File? = null,
        val fileInfo: MediaFileInfo? = null,
    )

    private val local = MutableStateFlow(Local())
    private val subtitleMutex = Mutex()

    private val mediaFlow = selectedMediaId
        .flatMapLatest { id -> mediaRepository.observeById(id) }
    private val mediaFileSnapshotFlow = mediaFlow
        .map { it?.thumbnailPath to it?.relativePath }
        .distinctUntilChanged()
        .map { (thumbnailPath, relativePath) ->
            MediaFileSnapshot(
                thumbnailFile = fileLocator.thumbnailFile(thumbnailPath),
                fileInfo = relativePath?.let { fileLocator.mediaFile(it) },
            )
        }
    private val sameDirectorySubtitlesFlow = mediaFlow
        .map { it?.relativePath }
        .distinctUntilChanged()
        .flatMapLatest { mediaPath ->
            if (mediaPath == null) {
                flowOf(SameDirectorySubtitles())
            } else {
                val treePath = mediaPath.removePrefix("media/")
                fileTreeRepository.observeChanges()
                    .map {
                        val entry = fileTreeRepository.find(treePath)
                            ?.takeIf { !it.isDirectory && it.mediaId == selectedMediaId.value }
                        try {
                            val subtitles = fileTreeRepository.matchingSubtitles(treePath).map { path ->
                                val file = File(path)
                                SubtitleFile(name = file.name, absolutePath = path, format = file.extension.lowercase())
                            }
                            SameDirectorySubtitles(mediaPath = mediaPath, fileEntry = entry, subtitles = subtitles)
                        } catch (error: CancellationException) {
                            throw error
                        } catch (_: Exception) {
                            SameDirectorySubtitles(mediaPath = mediaPath, fileEntry = entry, errorRes = R.string.detail_same_dir_subtitle_error)
                        }
                    }
                    .catch {
                        emit(SameDirectorySubtitles(mediaPath = mediaPath, errorRes = R.string.detail_same_dir_subtitle_error))
                    }
            }
        }

    init {
        refreshSubtitles()
        viewModelScope.launch {
            selectedMediaId.collect { refreshSubtitles() }
        }
    }

    /** 双栏详情面板切换当前视频；单页路由由 SavedStateHandle 注入。 */
    fun selectMedia(mediaId: Long) {
        if (mediaId > 0L && selectedMediaId.value != mediaId) {
            selectedMediaId.value = mediaId
            local.update { it.copy(closeRequested = false, showFileInfo = false) }
        }
    }

    fun toggleFavorite() {
        val media = uiState.value.media ?: return
        val target = !media.isFavorite
        if (local.value.isWorking) return
        local.update { it.copy(isWorking = true) }
        viewModelScope.launch(ioDispatcher) {
            val outcome = mediaRepository.setFavorite(media.id, target)
            val message = when (outcome) {
                is OperationOutcome.Success -> null
                is OperationOutcome.Failure -> DetailMessage(R.string.detail_favorite_failed, listOf(outcome.message))
            }
            local.update { it.copy(isWorking = false, message = message) }
        }
    }

    val uiState: StateFlow<MediaDetailUiState> = combine(
        mediaFlow,
        mediaFileSnapshotFlow,
        sameDirectorySubtitlesFlow,
        local,
    ) { media, fileSnapshot, sameDirectorySubtitles, localState ->
        val matches = sameDirectorySubtitles.takeIf { it.mediaPath == media?.relativePath }
        MediaDetailUiState(
            isLoading = false,
            media = media,
            fileEntry = matches?.fileEntry,
            thumbnailFile = fileSnapshot.thumbnailFile,
            fileInfo = fileSnapshot.fileInfo,
            subtitles = localState.subtitles,
            sameDirectorySubtitles = matches?.subtitles.orEmpty(),
            sameDirectorySubtitleErrorRes = matches?.errorRes,
            messageRes = localState.message?.res,
            messageArgs = localState.message?.args.orEmpty(),
            showFileInfo = localState.showFileInfo,
            isWorking = localState.isWorking,
            closeRequested = localState.closeRequested,
            undoTrashId = localState.undoTrashId,
        )
    }
        .flowOn(ioDispatcher)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MediaDetailUiState())

    fun consumeMessage() {
        local.update { it.copy(message = null, undoTrashId = null) }
    }

    fun reportPickerUnavailable() {
        local.update { it.copy(message = DetailMessage(R.string.detail_picker_unavailable)) }
    }

    fun setShowFileInfo(show: Boolean) {
        local.update { it.copy(showFileInfo = show) }
    }

    fun rename(entry: FileTreeEntry, name: String) {
        performFileOperation(
            failureMessage = DetailMessage(R.string.detail_rename_failed),
            successMessage = DetailMessage(R.string.detail_renamed),
        ) {
            playbackStopper.stopIfAffected(entry.path)
            fileTreeRepository.rename(entry.path, name)
        }
    }

    fun move(entry: FileTreeEntry, destination: String) {
        performFileOperation(
            failureMessage = DetailMessage(R.string.detail_move_failed),
            successMessage = DetailMessage(R.string.detail_moved),
        ) {
            playbackStopper.stopIfAffected(entry.path)
            fileTreeRepository.move(entry.path, destination)
        }
    }

    fun delete(entry: FileTreeEntry) {
        if (local.value.isWorking) return
        local.update { it.copy(isWorking = true) }
        viewModelScope.launch(ioDispatcher) {
            val message = try {
                playbackStopper.stopIfAffected(entry.path)
                val result = trashRepository.moveToTrash(listOf(entry))
                val moved = result.succeeded
                if (moved.isEmpty()) {
                    if (entry.path in result.changedTargets) {
                        DetailMessage(R.string.detail_delete_target_changed)
                    } else {
                        DetailMessage(R.string.detail_delete_failed)
                    }
                } else {
                    val immediate = settingsRepository.observeSettings().first().storage.trashRetention == TrashRetention.IMMEDIATE
                    if (immediate) {
                        moved.forEach { trashRepository.deletePermanently(it.id) }
                        local.update {
                            it.copy(
                                isWorking = false,
                                message = DetailMessage(R.string.detail_deleted),
                                closeRequested = true,
                                undoTrashId = null,
                            )
                        }
                    } else {
                        local.update {
                            it.copy(
                                isWorking = false,
                                message = DetailMessage(R.string.detail_trashed),
                                closeRequested = false,
                                undoTrashId = moved.first().id,
                            )
                        }
                    }
                    return@launch
                }
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                DetailMessage(R.string.detail_delete_failed)
            }
            local.update { it.copy(isWorking = false, message = message) }
        }
    }

    /** 撤销条超时或被关闭后退出详情页；成功撤销时页面保留并显示已还原。 */
    fun finishAfterTrash() {
        local.update { it.copy(closeRequested = true) }
    }

    fun restoreTrash(id: String) {
        viewModelScope.launch {
            val message = try {
                when (val outcome = withContext(ioDispatcher) { trashRepository.restore(id) }) {
                    is OperationOutcome.Success -> DetailMessage(R.string.detail_restored)
                    is OperationOutcome.Failure -> DetailMessage(R.string.detail_restore_failed, listOf(outcome.message))
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                DetailMessage(R.string.detail_restore_failed, listOf(error.message.orEmpty()))
            }
            local.update { it.copy(message = message, undoTrashId = null) }
        }
    }

    /** 移动目标选择器与首页同一规则：只列真实文件夹，排除自身及其子树。 */
    suspend fun directoriesForMove(path: String, entry: FileTreeEntry): List<FileTreeEntry> =
        withContext(ioDispatcher) {
            fileTreeRepository.list(path)
                .filter { it.isDirectory && (it.path != entry.path && !it.path.startsWith("${entry.path}/")) }
                .sortedWith(compareBy<FileTreeEntry> { it.name.lowercase() }.thenBy { it.name })
        }

    /** 文件操作统一入口：串行执行、先停播放再动文件；结果经消息反馈，媒体记录由观察流自动同步。 */
    private fun performFileOperation(
        failureMessage: DetailMessage,
        successMessage: DetailMessage,
        action: suspend () -> Unit,
    ) {
        if (local.value.isWorking) return
        local.update { it.copy(isWorking = true) }
        viewModelScope.launch(ioDispatcher) {
            val message = try {
                action()
                successMessage
            } catch (error: CancellationException) {
                throw error
            } catch (_: FileTreeEntryChangedException) {
                DetailMessage(R.string.detail_delete_target_changed)
            } catch (_: Exception) {
                failureMessage
            }
            local.update { it.copy(isWorking = false, message = message) }
        }
    }

    private fun refreshSubtitles() {
        val id = selectedMediaId.value
        viewModelScope.launch(ioDispatcher) {
            subtitleMutex.withLock {
                val subtitles = if (id > 0L) subtitleStore.list(id) else emptyList()
                local.update { it.copy(subtitles = subtitles) }
            }
        }
    }

    fun importSubtitle(uri: String) =
        changeSubtitles(DetailMessage(R.string.detail_subtitle_added)) {
            subtitleStore.import(selectedMediaId.value, uri)
        }

    fun deleteSubtitle(subtitle: SubtitleFile) =
        changeSubtitles(DetailMessage(R.string.detail_subtitle_deleted)) { subtitleStore.delete(subtitle.absolutePath) }

    private fun changeSubtitles(success: DetailMessage, action: suspend () -> OperationOutcome) {
        viewModelScope.launch(ioDispatcher) {
            subtitleMutex.withLock {
                val outcome = try {
                    action()
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    OperationOutcome.Failure(error.message ?: context.getString(R.string.detail_unknown_error))
                }
                val subtitles = subtitleStore.list(selectedMediaId.value)
                local.update { it.copy(subtitles = subtitles, message = outcome.toMessage(success)) }
            }
        }
    }

    private fun OperationOutcome.toMessage(success: DetailMessage): DetailMessage = when (this) {
        is OperationOutcome.Success -> success
        is OperationOutcome.Failure -> DetailMessage(R.string.detail_subtitle_op_failed, listOf(message))
    }
}
