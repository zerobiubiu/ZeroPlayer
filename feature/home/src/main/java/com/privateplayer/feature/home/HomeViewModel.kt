package com.privateplayer.feature.home

import androidx.annotation.StringRes
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.privateplayer.core.common.di.IoDispatcher
import com.privateplayer.domain.model.HomeSortOption
import com.privateplayer.domain.model.HomeViewMode
import com.privateplayer.domain.model.LibraryQuery
import com.privateplayer.domain.model.Media
import com.privateplayer.domain.model.MediaSort
import com.privateplayer.domain.model.TrashRetention
import com.privateplayer.domain.repository.FileTreeEntry
import com.privateplayer.domain.repository.FileTreeEntryChangedException
import com.privateplayer.domain.repository.FileTreeRepository
import com.privateplayer.domain.repository.FolderPreviewSummary
import com.privateplayer.domain.repository.MediaFileLocator
import com.privateplayer.domain.repository.MediaRepository
import com.privateplayer.domain.repository.SettingsRepository
import com.privateplayer.domain.repository.TrashRepository
import com.privateplayer.domain.usecase.PlaybackStopper
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.File
import javax.inject.Inject
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 搜索范围。 */
enum class HomeSearchScope { CURRENT, GLOBAL }

/** 搜索类型筛选。 */
enum class HomeSearchType { ALL, VIDEO, UNWATCHED, FAVORITE }

/** 跨目录搜索结果。 */
data class HomeSearchResult(
    val media: Media,
    val thumbnailFile: File?,
    val parentPath: String,
    val thumbnailStamp: Long? = null,
)

/** 首页文件夹叠卡封面数据（所有文件定位与时间戳已在 IO 线程解析完成）。 */
data class FolderCoverPreview(
    val videoCount: Int,
    val totalVideoBytes: Long,
    val coverFiles: List<Pair<File, Long>>,
)

/** 当前目录的文件树状态，路径均相对于私有文件树根目录。 */
data class HomeUiState(
    val currentDirectory: String = "",
    val entries: List<FileTreeEntry> = emptyList(),
    val sortOption: HomeSortOption = HomeSortOption.NAME_ASC,
    val viewMode: HomeViewMode = HomeViewMode.THUMBNAIL,
    val searching: Boolean = false,
    val searchQuery: String = "",
    val searchScope: HomeSearchScope = HomeSearchScope.CURRENT,
    val searchType: HomeSearchType = HomeSearchType.ALL,
    val globalResults: List<HomeSearchResult> = emptyList(),
    val thumbnailsByMediaId: Map<Long, File> = emptyMap(),
    val thumbnailStampsByMediaId: Map<Long, Long> = emptyMap(),
    val folderPreviewsByPath: Map<String, FolderCoverPreview> = emptyMap(),
    val trashRetention: TrashRetention = TrashRetention.FOURTEEN_DAYS,
    val isLoading: Boolean = true,
    val isWorking: Boolean = false,
    @StringRes val errorRes: Int? = null,
    val errorReason: String? = null,
)

/** 计算视频播放进度百分比（1–100）；非视频、未知时长或未播放返回 null。 */
fun videoProgressPercent(entry: FileTreeEntry): Int? {
    if (entry.isDirectory || !entry.isVideo) return null
    if (entry.durationMs <= 0L || entry.playbackPositionMs <= 0L) return null
    if (entry.playbackPositionMs >= entry.durationMs - entry.durationMs / 50) return 100
    return ((entry.playbackPositionMs * 100.0) / entry.durationMs).roundToInt().coerceIn(1, 100)
}

private fun FileTreeEntry.isUnfinished(): Boolean {
    val percent = videoProgressPercent(this) ?: return false
    return durationMs > 0L && percent in 2..95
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
        HomeSortOption.DURATION_DESC -> if (left.isDirectory) {
            nameAsc
        } else {
            right.durationMs.compareTo(left.durationMs).takeIf { it != 0 } ?: nameAsc
        }
        HomeSortOption.DURATION_ASC -> if (left.isDirectory) {
            nameAsc
        } else {
            val leftKnown = left.isVideo && left.durationMs > 0L
            val rightKnown = right.isVideo && right.durationMs > 0L
            when {
                leftKnown && rightKnown ->
                    left.durationMs.compareTo(right.durationMs).takeIf { it != 0 } ?: nameAsc
                leftKnown -> -1
                rightKnown -> 1
                else -> nameAsc
            }
        }
        HomeSortOption.LAST_PLAYED_DESC -> if (left.isDirectory) {
            nameAsc
        } else {
            (right.lastPlayedAt ?: Long.MIN_VALUE)
                .compareTo(left.lastPlayedAt ?: Long.MIN_VALUE)
                .takeIf { it != 0 } ?: nameAsc
        }
    }
}

private val nameAscOrder = comparatorFor(HomeSortOption.NAME_ASC)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class HomeViewModel @Inject constructor(
    private val fileTreeRepository: FileTreeRepository,
    private val mediaRepository: MediaRepository,
    private val trashRepository: TrashRepository,
    private val mediaFileLocator: MediaFileLocator,
    private val settingsRepository: SettingsRepository,
    private val playbackStopper: PlaybackStopper,
    private val savedStateHandle: SavedStateHandle,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) : ViewModel() {
    private val currentDirectory = MutableStateFlow(savedStateHandle.get<String>(KEY_DIRECTORY).orEmpty())
    private val reload = MutableStateFlow(0L)
    private val working = MutableStateFlow(false)
    private val searching = MutableStateFlow(savedStateHandle.get<Boolean>(KEY_SEARCHING) ?: false)
    private val searchQuery = MutableStateFlow(savedStateHandle.get<String>(KEY_QUERY).orEmpty())
    private val searchScope = MutableStateFlow(
        savedStateHandle.get<String>(KEY_SCOPE)?.let { runCatching { HomeSearchScope.valueOf(it) }.getOrNull() }
            ?: HomeSearchScope.CURRENT,
    )
    private val searchType = MutableStateFlow(
        savedStateHandle.get<String>(KEY_TYPE)?.let { runCatching { HomeSearchType.valueOf(it) }.getOrNull() }
            ?: HomeSearchType.ALL,
    )
    private val messageChannel = Channel<HomeMessage>(Channel.BUFFERED)
    val messages = messageChannel.receiveAsFlow()

    private data class DirectoryLoad(
        val currentDirectory: String = "",
        val rawEntries: List<FileTreeEntry> = emptyList(),
        val isLoading: Boolean = true,
        @StringRes val errorRes: Int? = null,
        val errorReason: String? = null,
    )

    private data class QueryState(
        val query: String,
        val searching: Boolean,
        val scope: HomeSearchScope,
        val type: HomeSearchType,
    )

    private data class ViewPreferences(
        val sort: HomeSortOption,
        val viewMode: HomeViewMode,
        val retention: TrashRetention,
    )

    private data class DirectoryUi(
        val load: DirectoryLoad,
        val query: QueryState,
        val preferences: ViewPreferences,
    )

    private data class GlobalQuery(
        val active: Boolean,
        val query: String,
        val scope: HomeSearchScope,
        val type: HomeSearchType,
    )

    private var lastDirectoryLoad: DirectoryLoad? = null

    private val directoryState = combine(currentDirectory, reload) { path, generation -> path to generation }
        .flatMapLatest { (path, _) ->
            val previous = lastDirectoryLoad
            flow {
                if (previous == null) {
                    // 冷启动首次加载才显示全屏加载态。
                    emit(DirectoryLoad(currentDirectory = path))
                } else if (previous.currentDirectory != path || previous.errorRes != null) {
                    // 已加载过数据时切换目录保留当前列表，等待新目录内容到达，避免清屏闪烁。
                    emit(
                        previous.copy(
                            currentDirectory = path,
                            errorRes = null,
                            errorReason = null,
                        ),
                    )
                }
                emitAll(
                    fileTreeRepository.observeDirectory(path)
                        .map { entries -> DirectoryLoad(currentDirectory = path, rawEntries = entries, isLoading = false) },
                )
            }.catch { error ->
                if (error is CancellationException) throw error
                val errorRes = if (path.isEmpty()) R.string.home_error_root else R.string.home_error_directory
                emit(DirectoryLoad(currentDirectory = path, isLoading = false, errorRes = errorRes, errorReason = error.localizedMessage))
            }
        }
        .onEach { lastDirectoryLoad = it }
        .flowOn(ioDispatcher)

    private val queryState = combine(searchQuery, searching, searchScope, searchType) { query, searchingValue, scope, type ->
        QueryState(query = query, searching = searchingValue, scope = scope, type = type)
    }

    private val viewPreferences = settingsRepository.observeSettings()
        .map { ViewPreferences(it.display.homeSortOption, it.display.homeViewMode, it.storage.trashRetention) }
        .distinctUntilChanged()

    private val directoryUi = combine(directoryState, queryState, viewPreferences) { load, query, preferences ->
        DirectoryUi(load, query, preferences)
    }

    private val globalResultsFlow: Flow<List<HomeSearchResult>> = combine(
        searching,
        searchQuery,
        searchScope,
        searchType,
    ) { active, query, scope, type ->
        GlobalQuery(active, query.trim(), scope, type)
    }
        .distinctUntilChanged()
        .flatMapLatest { (active, query, scope, type) ->
            if (!active || scope != HomeSearchScope.GLOBAL || query.isEmpty()) {
                flowOf(emptyList())
            } else {
                mediaRepository.observeLibrary(
                    LibraryQuery(
                        search = query,
                        favoritesOnly = type == HomeSearchType.FAVORITE,
                        sort = MediaSort.LAST_PLAYED_DESC,
                    ),
                ).map { list ->
                    list.asSequence()
                        .filter { media ->
                            when (type) {
                                HomeSearchType.ALL, HomeSearchType.VIDEO, HomeSearchType.FAVORITE -> true
                                HomeSearchType.UNWATCHED ->
                                    media.durationMs > 0L && media.progress >= 0.02f && media.progress < 0.95f
                            }
                        }
                        .map { media ->
                            val file = mediaFileLocator.thumbnailFile(media.thumbnailPath)
                            HomeSearchResult(
                                media = media,
                                thumbnailFile = file,
                                parentPath = media.relativePath
                                    .removePrefix("media/")
                                    .substringBeforeLast('/', ""),
                                thumbnailStamp = file?.lastModified(),
                            )
                        }
                        .toList()
                }
            }
        }
        .flowOn(ioDispatcher)

    val uiState: StateFlow<HomeUiState> = combine(
        directoryUi,
        working,
        globalResultsFlow,
    ) { directory, isWorking, globalResults ->
        val trimmed = directory.query.query.trim()
        val nameFiltered = if (trimmed.isEmpty()) {
            directory.load.rawEntries
        } else {
            directory.load.rawEntries.filter { it.name.contains(trimmed, ignoreCase = true) }
        }
        // 搜索类型筛选仅在搜索态生效，非搜索态始终展示全部目录项，防止遗留幽灵过滤。
        val filtered = if (!directory.query.searching) {
            nameFiltered
        } else {
            nameFiltered.filter { entry ->
                when (directory.query.type) {
                    HomeSearchType.ALL -> true
                    HomeSearchType.VIDEO -> entry.isVideo
                    HomeSearchType.UNWATCHED -> entry.isUnfinished()
                    HomeSearchType.FAVORITE -> entry.isFavorite
                }
            }
        }
        val sorted = filtered.sortedWith(comparatorFor(directory.preferences.sort))
        val thumbnails = sorted.mapNotNull { entry ->
            entry.mediaId?.let { id -> mediaFileLocator.thumbnailFile(entry.thumbnailPath)?.let { id to it } }
        }.toMap()
        val thumbnailStamps = thumbnails.mapValues { (_, file) -> file.lastModified() }
        // 仅当界面存在子文件夹时才查询封面聚合；局部查询失败不阻塞主列表加载。
        val folderPreviews: Map<String, FolderCoverPreview> = if (sorted.any { it.isDirectory }) {
            val summaries: Map<String, FolderPreviewSummary> = try {
                mediaRepository.listDirectFolderPreviews(directory.load.currentDirectory)
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                emptyMap()
            }
            summaries.filterValues { it.videoCount > 0 }.mapValues { (_, summary) ->
                FolderCoverPreview(
                    videoCount = summary.videoCount,
                    totalVideoBytes = summary.totalVideoBytes,
                    coverFiles = summary.coverThumbnailPaths.mapNotNull { path ->
                        mediaFileLocator.thumbnailFile(path)?.let { file -> file to file.lastModified() }
                    },
                )
            }
        } else {
            emptyMap()
        }
        HomeUiState(
            currentDirectory = directory.load.currentDirectory,
            entries = sorted,
            sortOption = directory.preferences.sort,
            viewMode = directory.preferences.viewMode,
            searching = directory.query.searching,
            searchQuery = directory.query.query,
            searchScope = directory.query.scope,
            searchType = directory.query.type,
            globalResults = globalResults,
            thumbnailsByMediaId = thumbnails,
            thumbnailStampsByMediaId = thumbnailStamps,
            folderPreviewsByPath = folderPreviews,
            trashRetention = directory.preferences.retention,
            isLoading = directory.load.isLoading,
            isWorking = isWorking,
            errorRes = directory.load.errorRes,
            errorReason = directory.load.errorReason,
        )
    }
        .flowOn(ioDispatcher)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeUiState())

    private fun persistState() {
        savedStateHandle[KEY_DIRECTORY] = currentDirectory.value
        savedStateHandle[KEY_SEARCHING] = searching.value
        savedStateHandle[KEY_QUERY] = searchQuery.value
        savedStateHandle[KEY_SCOPE] = searchScope.value.name
        savedStateHandle[KEY_TYPE] = searchType.value.name
    }

    fun openDirectory(path: String) {
        searchQuery.value = ""
        searching.value = false
        searchScope.value = HomeSearchScope.CURRENT
        searchType.value = HomeSearchType.ALL
        currentDirectory.value = path
        persistState()
    }

    fun navigateUp() {
        val path = currentDirectory.value
        if (path.isNotEmpty()) {
            searchQuery.value = ""
            searching.value = false
            searchScope.value = HomeSearchScope.CURRENT
            searchType.value = HomeSearchType.ALL
            currentDirectory.value = path.substringBeforeLast('/', "")
            persistState()
        }
    }

    fun setSortOption(option: HomeSortOption) {
        viewModelScope.launch { settingsRepository.setHomeSortOption(option) }
    }

    fun setViewMode(mode: HomeViewMode) {
        viewModelScope.launch { settingsRepository.setHomeViewMode(mode) }
    }

    fun setSearching(value: Boolean) {
        searching.value = value
        if (!value) {
            searchQuery.value = ""
            searchScope.value = HomeSearchScope.CURRENT
            searchType.value = HomeSearchType.ALL
        }
        persistState()
    }

    fun setSearchQuery(query: String) {
        searchQuery.value = query
        persistState()
    }

    fun setSearchScope(scope: HomeSearchScope) {
        searchScope.value = scope
        persistState()
    }

    fun setSearchType(type: HomeSearchType) {
        searchType.value = type
        persistState()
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

    /** 删除默认移入回收站；立即永久删除模式下直接清理。 */
    fun delete(entry: FileTreeEntry) {
        if (!working.compareAndSet(expect = false, update = true)) return
        viewModelScope.launch {
            try {
                val outcome = withContext(ioDispatcher) {
                    playbackStopper.stopIfAffected(entry.path)
                    val result = trashRepository.moveToTrash(listOf(entry))
                    val moved = result.succeeded
                    when {
                        moved.isEmpty() && entry.path in result.changedTargets -> DeleteOutcome.Changed
                        moved.isEmpty() -> DeleteOutcome.Failed
                        else -> {
                            val retention = settingsRepository.observeSettings().first().storage.trashRetention
                            if (retention == TrashRetention.IMMEDIATE) {
                                moved.forEach { trashRepository.deletePermanently(it.id) }
                                DeleteOutcome.Immediate
                            } else {
                                DeleteOutcome.Trashed(moved.map { it.id })
                            }
                        }
                    }
                }
                when (outcome) {
                    DeleteOutcome.Changed -> messageChannel.send(HomeMessage.DeleteTargetChanged)
                    DeleteOutcome.Failed -> messageChannel.send(HomeMessage.DeleteFailed)
                    DeleteOutcome.Immediate -> messageChannel.send(HomeMessage.Deleted)
                    is DeleteOutcome.Trashed -> messageChannel.send(HomeMessage.Trashed(outcome.ids))
                }
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                messageChannel.send(HomeMessage.DeleteFailed)
            } finally {
                working.value = false
            }
        }
    }

    private sealed interface DeleteOutcome {
        data object Changed : DeleteOutcome
        data object Failed : DeleteOutcome
        data object Immediate : DeleteOutcome
        data class Trashed(val ids: List<String>) : DeleteOutcome
    }

    /** 批量删除移入回收站；部分失败保留失败项，成功项可撤销。 */
    fun deleteBatch(entries: List<FileTreeEntry>, onResult: (BatchResult) -> Unit) {
        if (entries.isEmpty()) return
        if (!working.compareAndSet(expect = false, update = true)) return
        viewModelScope.launch {
            val result = try {
                withContext(ioDispatcher) {
                    entries.forEach { playbackStopper.stopIfAffected(it.path) }
                    val outcome = trashRepository.moveToTrash(entries)
                    var succeeded = outcome.succeeded.map { it.originalPath }
                    var trashedIds = outcome.succeeded.map { it.id }
                    val failures = outcome.failed.toMutableList()
                    val retention = settingsRepository.observeSettings().first().storage.trashRetention
                    if (retention == TrashRetention.IMMEDIATE) {
                        outcome.succeeded.forEach { entry ->
                            val deleted = trashRepository.deletePermanently(entry.id)
                            if (deleted is com.privateplayer.domain.model.OperationOutcome.Failure) {
                                failures += entry.originalPath to deleted.message
                                succeeded = succeeded.filterNot { it == entry.originalPath }
                            }
                        }
                        trashedIds = emptyList()
                    }
                    BatchResult(
                        succeeded = succeeded,
                        failed = failures,
                        changedTargets = outcome.changedTargets,
                        trashedIds = trashedIds,
                    )
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                BatchResult(emptyList(), entries.map { it.path to (error.message ?: "") }, entries.map { it.path }.toSet())
            } finally {
                working.value = false
            }
            onResult(result)
        }
    }

    /** 撤销回收站条目（Snackbar 操作）。 */
    fun restoreTrash(ids: List<String>) {
        if (ids.isEmpty()) return
        viewModelScope.launch {
            var restored = 0
            var failed = 0
            withContext(ioDispatcher) {
                ids.forEach { id ->
                    when (trashRepository.restore(id)) {
                        is com.privateplayer.domain.model.OperationOutcome.Success -> restored++
                        is com.privateplayer.domain.model.OperationOutcome.Failure -> failed++
                    }
                }
            }
            messageChannel.send(HomeMessage.RestoreDone(restored, failed))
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

    private companion object {
        const val KEY_DIRECTORY = "home_directory"
        const val KEY_SEARCHING = "home_searching"
        const val KEY_QUERY = "home_query"
        const val KEY_SCOPE = "home_search_scope"
        const val KEY_TYPE = "home_search_type"
    }
}
