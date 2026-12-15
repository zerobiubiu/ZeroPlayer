package com.privateplayer.feature.home

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.privateplayer.core.common.di.IoDispatcher
import com.privateplayer.domain.model.HomeSortOption
import com.privateplayer.domain.repository.FileTreeEntry
import com.privateplayer.domain.repository.FileTreeEntryChangedException
import com.privateplayer.domain.repository.FileTreeRepository
import com.privateplayer.domain.repository.SettingsRepository
import com.privateplayer.domain.usecase.PlaybackStopper
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 当前目录的文件树状态，路径均相对于私有文件树根目录。 */
data class HomeUiState(
    val currentDirectory: String = "",
    val entries: List<FileTreeEntry> = emptyList(),
    val sortOption: HomeSortOption = HomeSortOption.NAME_ASC,
    val searchQuery: String = "",
    val isLoading: Boolean = true,
    val isWorking: Boolean = false,
    @StringRes val errorRes: Int? = null,
    val errorReason: String? = null,
)

/** 计算视频播放进度百分比（0–100）；非视频返回 null，未知时长返回 0。 */
fun videoProgressPercent(entry: FileTreeEntry): Int? {
    if (entry.isDirectory || !entry.isVideo) return null
    if (entry.durationMs <= 0L || entry.playbackPositionMs <= 0L) return 0
    if (entry.playbackPositionMs >= entry.durationMs - entry.durationMs / 50) return 100
    return ((entry.playbackPositionMs * 100.0) / entry.durationMs).roundToInt().coerceIn(0, 100)
}

internal fun comparatorFor(option: HomeSortOption): Comparator<FileTreeEntry> = Comparator { left, right ->
    // 文件夹始终置顶分组。
    if (left.isDirectory != right.isDirectory) return@Comparator if (left.isDirectory) -1 else 1
    val nameAsc = left.name.compareTo(right.name, ignoreCase = true)
        .takeIf { it != 0 } ?: left.name.compareTo(right.name)
    when (option) {
        HomeSortOption.NAME_ASC -> nameAsc
        HomeSortOption.NAME_DESC -> -nameAsc
        HomeSortOption.MODIFIED_DESC -> right.modifiedAt.compareTo(left.modifiedAt).takeIf { it != 0 } ?: nameAsc
        HomeSortOption.MODIFIED_ASC -> left.modifiedAt.compareTo(right.modifiedAt).takeIf { it != 0 } ?: nameAsc
        HomeSortOption.SIZE_DESC -> if (left.isDirectory) nameAsc else right.sizeBytes.compareTo(left.sizeBytes).takeIf { it != 0 } ?: nameAsc
        HomeSortOption.SIZE_ASC -> if (left.isDirectory) nameAsc else left.sizeBytes.compareTo(right.sizeBytes).takeIf { it != 0 } ?: nameAsc
        HomeSortOption.PROGRESS_DESC -> if (left.isDirectory) {
            nameAsc
        } else {
            val lp = videoProgressPercent(left) ?: -1
            val rp = videoProgressPercent(right) ?: -1
            rp.compareTo(lp).takeIf { it != 0 } ?: nameAsc
        }
    }
}

private val nameAscOrder = comparatorFor(HomeSortOption.NAME_ASC)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class HomeViewModel @Inject constructor(
    private val fileTreeRepository: FileTreeRepository,
    private val settingsRepository: SettingsRepository,
    private val playbackStopper: PlaybackStopper,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) : ViewModel() {
    private val currentDirectory = MutableStateFlow("")
    private val reload = MutableStateFlow(0L)
    private val working = MutableStateFlow(false)
    private val searchQuery = MutableStateFlow("")
    private val messageChannel = Channel<HomeMessage>(Channel.BUFFERED)
    val messages = messageChannel.receiveAsFlow()

    private val sortOptionFlow = settingsRepository.observeSettings()
        .map { it.display.homeSortOption }
        .distinctUntilChanged()

    private data class DirectoryLoad(
        val currentDirectory: String = "",
        val rawEntries: List<FileTreeEntry> = emptyList(),
        val isLoading: Boolean = true,
        @StringRes val errorRes: Int? = null,
        val errorReason: String? = null,
    )

    private val directoryState = combine(currentDirectory, reload) { path, generation -> path to generation }
        .flatMapLatest { (path, _) ->
            flow { emitAll(fileTreeRepository.observeDirectory(path)) }
                .map { entries -> DirectoryLoad(currentDirectory = path, rawEntries = entries, isLoading = false) }
                .onStart { emit(DirectoryLoad(currentDirectory = path)) }
                .catch { error ->
                    if (error is CancellationException) throw error
                    val errorRes = if (path.isEmpty()) R.string.home_error_root else R.string.home_error_directory
                    emit(DirectoryLoad(currentDirectory = path, isLoading = false, errorRes = errorRes, errorReason = error.localizedMessage))
                }
        }
        .flowOn(ioDispatcher)

    val uiState: StateFlow<HomeUiState> = combine(
        directoryState,
        sortOptionFlow,
        searchQuery,
        working,
    ) { load, sortOption, query, isWorking ->
        val trimmed = query.trim()
        val filtered = if (trimmed.isEmpty()) {
            load.rawEntries
        } else {
            load.rawEntries.filter { it.name.contains(trimmed, ignoreCase = true) }
        }
        val sorted = filtered.sortedWith(comparatorFor(sortOption))
        HomeUiState(
            currentDirectory = load.currentDirectory,
            entries = sorted,
            sortOption = sortOption,
            searchQuery = query,
            isLoading = load.isLoading,
            isWorking = isWorking,
            errorRes = load.errorRes,
            errorReason = load.errorReason,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeUiState())

    fun openDirectory(path: String) {
        searchQuery.value = ""
        currentDirectory.value = path
    }

    fun navigateUp() {
        val path = currentDirectory.value
        if (path.isNotEmpty()) {
            searchQuery.value = ""
            currentDirectory.value = path.substringBeforeLast('/', "")
        }
    }

    fun setSortOption(option: HomeSortOption) {
        viewModelScope.launch { settingsRepository.setHomeSortOption(option) }
    }

    fun setSearchQuery(query: String) {
        searchQuery.value = query
    }

    fun retry() {
        reload.update { it + 1 }
    }

    fun showUnsupportedFileMessage(entry: FileTreeEntry) {
        messageChannel.trySend(HomeMessage.UnsupportedFile(entry.name))
    }

    fun resolveVideo(entry: FileTreeEntry, onResolved: (Long) -> Unit) {
        if (entry.isDirectory || !entry.isVideo) {
            showUnsupportedFileMessage(entry)
            return
        }
        perform(
            failureMessage = HomeMessage.OpenVideoFailed,
            action = { entry.mediaId ?: fileTreeRepository.ensureMedia(entry.path) },
            onSuccess = onResolved,
        )
    }

    fun createDirectory(parent: String, name: String) {
        perform(
            failureMessage = HomeMessage.CreateFolderFailed,
            successMessage = HomeMessage.FolderCreated,
            action = { fileTreeRepository.createDirectory(parent, name) },
        )
    }

    fun rename(entry: FileTreeEntry, name: String) {
        perform(
            failureMessage = HomeMessage.RenameFailed,
            successMessage = HomeMessage.Renamed,
            action = {
                playbackStopper.stopIfAffected(entry.path)
                fileTreeRepository.rename(entry.path, name)
            },
        )
    }

    fun move(entry: FileTreeEntry, destination: String) {
        perform(
            failureMessage = HomeMessage.MoveFailed,
            successMessage = HomeMessage.Moved,
            action = {
                playbackStopper.stopIfAffected(entry.path)
                fileTreeRepository.move(entry.path, destination)
            },
        )
    }

    fun delete(entry: FileTreeEntry) {
        perform(
            failureMessage = HomeMessage.DeleteFailed,
            successMessage = HomeMessage.Deleted,
            action = {
                playbackStopper.stopIfAffected(entry.path)
                fileTreeRepository.delete(entry)
            },
        )
    }

    /**
     * 批量删除（F-41）：逐项执行，先停播放再删文件；成功项移除、失败项保留并汇总原因。
     * 播放安全沿用单项路径的 [PlaybackStopper]，不改变 MediaSession 生命周期契约。
     */
    fun deleteBatch(entries: List<FileTreeEntry>, onResult: (BatchResult) -> Unit) {
        performBatch(entries, onResult) { entry ->
            playbackStopper.stopIfAffected(entry.path)
            fileTreeRepository.delete(entry)
        }
    }

    /** 批量移动（F-41）：逐项执行，先停播放再移动；部分失败保留失败项。 */
    fun moveBatch(entries: List<FileTreeEntry>, destination: String, onResult: (BatchResult) -> Unit) {
        performBatch(entries, onResult) { entry ->
            playbackStopper.stopIfAffected(entry.path)
            fileTreeRepository.move(entry.path, destination)
        }
    }

    private fun performBatch(
        entries: List<FileTreeEntry>,
        onResult: (BatchResult) -> Unit,
        action: suspend (FileTreeEntry) -> Unit,
    ) {
        if (entries.isEmpty()) return
        if (!working.compareAndSet(expect = false, update = true)) return
        viewModelScope.launch {
            val succeeded = mutableListOf<String>()
            val failed = mutableListOf<Pair<String, String>>()
            val changedTargets = mutableSetOf<String>()
            withContext(ioDispatcher) {
                entries.forEach { entry ->
                    try {
                        action(entry)
                        succeeded += entry.path
                    } catch (error: CancellationException) {
                        throw error
                    } catch (error: Exception) {
                        if (error is FileTreeEntryChangedException) changedTargets += entry.path
                        failed += entry.path to (error.message ?: "")
                    }
                }
            }
            working.value = false
            onResult(BatchResult(succeeded, failed, changedTargets))
        }
    }

    /** 目标选择器只能浏览实际存在的文件夹，且不能进入正在移动的任意文件夹或其子树。 */
    suspend fun directoriesForMove(path: String, entry: FileTreeEntry): List<FileTreeEntry> =
        directoriesForMove(path, if (entry.isDirectory) setOf(entry.path) else emptySet())

    suspend fun directoriesForMove(path: String, excludedDirectories: Set<String>): List<FileTreeEntry> =
        withContext(ioDispatcher) {
            fileTreeRepository.list(path)
                .filter { dir ->
                    dir.isDirectory && excludedDirectories.none { excluded ->
                        dir.path == excluded || dir.path.startsWith("$excluded/")
                    }
                }
                .sortedWith(nameAscOrder)
        }

    private fun <T> perform(
        failureMessage: HomeMessage,
        successMessage: HomeMessage? = null,
        action: suspend () -> T,
        onSuccess: (T) -> Unit = {},
    ) {
        if (!working.compareAndSet(expect = false, update = true)) return
        viewModelScope.launch {
            try {
                val result = withContext(ioDispatcher) { action() }
                onSuccess(result)
                if (successMessage != null) messageChannel.send(successMessage)
            } catch (error: CancellationException) {
                throw error
            } catch (_: FileTreeEntryChangedException) {
                messageChannel.send(HomeMessage.DeleteTargetChanged)
            } catch (_: Exception) {
                messageChannel.send(failureMessage)
            } finally {
                working.value = false
            }
        }
    }
}
