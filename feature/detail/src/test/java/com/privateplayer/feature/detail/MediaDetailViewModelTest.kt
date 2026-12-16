package com.privateplayer.feature.detail

import android.content.ContextWrapper
import androidx.lifecycle.SavedStateHandle
import com.privateplayer.domain.model.AppSettings
import com.privateplayer.domain.model.LibraryQuery
import com.privateplayer.domain.model.LibraryStats
import com.privateplayer.domain.model.Media
import com.privateplayer.domain.model.MediaFileInfo
import com.privateplayer.domain.model.OperationOutcome
import com.privateplayer.domain.model.PrivateFileIdentity
import com.privateplayer.domain.model.SubtitleFile
import com.privateplayer.domain.model.TrashEntry
import com.privateplayer.domain.model.TrashMoveResult
import com.privateplayer.domain.repository.FileTreeEntry
import com.privateplayer.domain.repository.FileTreeRepository
import com.privateplayer.domain.repository.MediaFileLocator
import com.privateplayer.domain.repository.MediaRepository
import com.privateplayer.domain.repository.SettingsRepository
import com.privateplayer.domain.repository.SubtitleStore
import com.privateplayer.domain.repository.TrashRepository
import com.privateplayer.domain.usecase.PlaybackStopper
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class MediaDetailViewModelTest {
    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `加载详情按路径查找单条记录并匹配同目录字幕而非全目录扫描`() = runTest(dispatcher) {
        val media = sampleMedia(id = 7L, relativePath = "media/剧集/ep01.mp4")
        val entry = FileTreeEntry(
            name = "ep01.mp4",
            path = "剧集/ep01.mp4",
            isDirectory = false,
            sizeBytes = 2048,
            modifiedAt = 100L,
            identity = PrivateFileIdentity(1, 7),
            isVideo = true,
            mediaId = 7L,
        )
        val tree = DetailFakeFileTreeRepository(
            found = mapOf("剧集/ep01.mp4" to entry),
            subtitles = mapOf("剧集/ep01.mp4" to listOf("/private/media/剧集/ep01.zh.srt")),
        )
        val viewModel = MediaDetailViewModel(
            savedStateHandle = SavedStateHandle(mapOf(DetailRouteArgs.ARG_MEDIA_ID to "7")),
            mediaRepository = DetailFakeMediaRepository(media),
            fileTreeRepository = tree,
            subtitleStore = DetailFakeSubtitleStore(),
            fileLocator = DetailFakeFileLocator(),
            playbackStopper = object : PlaybackStopper {
                override suspend fun stopIfAffected(path: String) = Unit
            },
            trashRepository = DetailFakeTrashRepository(),
            settingsRepository = DetailFakeSettingsRepository(),
            context = ContextWrapper(null),
            ioDispatcher = dispatcher,
        )
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
        runCurrent()

        val state = viewModel.uiState.value
        assertFalse(state.isLoading)
        assertEquals(media, state.media)
        assertEquals(entry, state.fileEntry)
        assertEquals(listOf("ep01.zh.srt"), state.sameDirectorySubtitles.map { it.name })
        assertEquals(0, tree.observeDirectoryCalls)
    }

    @Test
    fun `重命名与导入字幕先停止关联播放并输出正确反馈资源`() = runTest(dispatcher) {
        val media = sampleMedia(id = 9L, relativePath = "media/movie.mp4")
        val entry = FileTreeEntry(
            name = "movie.mp4",
            path = "movie.mp4",
            isDirectory = false,
            sizeBytes = 1024,
            modifiedAt = 10L,
            identity = PrivateFileIdentity(1, 9),
            isVideo = true,
            mediaId = 9L,
        )
        val stopped = mutableListOf<String>()
        val tree = DetailFakeFileTreeRepository(found = mapOf("movie.mp4" to entry))
        val subtitleStore = DetailFakeSubtitleStore()
        val viewModel = MediaDetailViewModel(
            savedStateHandle = SavedStateHandle(mapOf(DetailRouteArgs.ARG_MEDIA_ID to "9")),
            mediaRepository = DetailFakeMediaRepository(media),
            fileTreeRepository = tree,
            subtitleStore = subtitleStore,
            fileLocator = DetailFakeFileLocator(),
            playbackStopper = object : PlaybackStopper {
                override suspend fun stopIfAffected(path: String) { stopped += path }
            },
            trashRepository = DetailFakeTrashRepository(),
            settingsRepository = DetailFakeSettingsRepository(),
            context = ContextWrapper(null),
            ioDispatcher = dispatcher,
        )
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
        runCurrent()

        viewModel.rename(entry, "new.mp4")
        runCurrent()
        assertEquals(listOf("movie.mp4"), stopped)
        assertEquals(R.string.detail_renamed, viewModel.uiState.value.messageRes)

        viewModel.importSubtitle("content://sub/a.srt")
        runCurrent()
        assertEquals(R.string.detail_subtitle_added, viewModel.uiState.value.messageRes)
        assertEquals(1, viewModel.uiState.value.subtitles.size)

        viewModel.reportPickerUnavailable()
        runCurrent()
        assertEquals(R.string.detail_picker_unavailable, viewModel.uiState.value.messageRes)
    }

    @Test
    fun `收藏切换生效且删除移入回收站后可撤销并延迟关闭`() = runTest(dispatcher) {
        val media = sampleMedia(id = 11L, relativePath = "media/movie.mp4")
        val entry = FileTreeEntry(
            name = "movie.mp4",
            path = "movie.mp4",
            isDirectory = false,
            sizeBytes = 1024,
            modifiedAt = 10L,
            identity = PrivateFileIdentity(1, 11),
            isVideo = true,
            mediaId = 11L,
        )
        val trash = DetailFakeTrashRepository()
        val viewModel = MediaDetailViewModel(
            savedStateHandle = SavedStateHandle(mapOf(DetailRouteArgs.ARG_MEDIA_ID to "11")),
            mediaRepository = DetailFakeMediaRepository(media),
            fileTreeRepository = DetailFakeFileTreeRepository(found = mapOf("movie.mp4" to entry)),
            subtitleStore = DetailFakeSubtitleStore(),
            fileLocator = DetailFakeFileLocator(),
            playbackStopper = object : PlaybackStopper {
                override suspend fun stopIfAffected(path: String) = Unit
            },
            trashRepository = trash,
            settingsRepository = DetailFakeSettingsRepository(),
            context = ContextWrapper(null),
            ioDispatcher = dispatcher,
        )
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
        runCurrent()

        viewModel.toggleFavorite()
        runCurrent()
        assertEquals(true, viewModel.uiState.value.media?.isFavorite)

        viewModel.delete(entry)
        runCurrent()
        assertEquals(R.string.detail_trashed, viewModel.uiState.value.messageRes)
        assertEquals(1, trash.entries.value.size)
        assertFalse(viewModel.uiState.value.closeRequested)
        val undoId = requireNotNull(viewModel.uiState.value.undoTrashId)

        // 撤销成功：留在详情页并显示已还原。
        viewModel.restoreTrash(undoId)
        runCurrent()
        assertEquals(R.string.detail_restored, viewModel.uiState.value.messageRes)
        assertNull(viewModel.uiState.value.undoTrashId)
        assertFalse(viewModel.uiState.value.closeRequested)

        // 撤销条关闭或超时后才请求退出详情页。
        viewModel.finishAfterTrash()
        runCurrent()
        assertTrue(viewModel.uiState.value.closeRequested)
    }
}

private fun sampleMedia(id: Long, relativePath: String) = Media(
    id = id,
    fileName = relativePath.substringAfterLast('/'),
    displayName = relativePath.substringAfterLast('/'),
    relativePath = relativePath,
    thumbnailPath = null,
    sizeBytes = 1024,
    durationMs = 60_000,
    width = 1920,
    height = 1080,
    mimeType = "video/mp4",
    videoCodec = "H.264",
    audioCodec = "AAC",
    bitrate = 1_000_000,
    audioTrackCount = 1,
    subtitleTrackCount = 0,
    folderId = null,
    folderName = null,
    isFavorite = false,
    addedAt = 1L,
    lastPlayedAt = null,
    playbackPositionMs = 0L,
    playedDurationMs = 0L,
    playCount = 0,
    selectedSubtitleTrackId = null,
    subtitleDelayMs = 0L,
)

private class DetailFakeMediaRepository(media: Media?) : MediaRepository {
    private val flow = MutableStateFlow(media)
    override fun observeRecentlyAdded(limit: Int): Flow<List<Media>> = flowOf(emptyList())
    override fun observeFavorites(limit: Int): Flow<List<Media>> = flowOf(emptyList())
    override fun observeRecentlyPlayed(limit: Int): Flow<List<Media>> = flowOf(emptyList())
    override fun observeLibrary(query: LibraryQuery): Flow<List<Media>> = flowOf(emptyList())
    override fun observeById(id: Long): Flow<Media?> = flow
    override fun observeStats(): Flow<LibraryStats> = flowOf(LibraryStats(0, 0L))
    override suspend fun findById(id: Long): Media? = flow.value
    override suspend fun setFavorite(id: Long, favorite: Boolean): OperationOutcome {
        flow.value = flow.value?.copy(isFavorite = favorite)
        return OperationOutcome.Success
    }
    override suspend fun setFavorite(ids: List<Long>, favorite: Boolean): OperationOutcome = OperationOutcome.Success
    override suspend fun rename(id: Long, newDisplayName: String): OperationOutcome = OperationOutcome.Success
    override suspend fun moveToFolder(ids: List<Long>, folderId: Long?): OperationOutcome = OperationOutcome.Success
    override suspend fun delete(entries: List<FileTreeEntry>): OperationOutcome = OperationOutcome.Success
    override suspend fun recordPlayback(mediaId: Long, positionMs: Long, observedDurationMs: Long, watchedMs: Long, playIncrement: Int) = Unit
    override suspend fun setSelectedSubtitleTrack(mediaId: Long, trackId: String?) = Unit
    override suspend fun setSubtitleDelayMs(mediaId: Long, delayMs: Long) = Unit
}

private class DetailFakeFileTreeRepository(
    private val found: Map<String, FileTreeEntry> = emptyMap(),
    private val subtitles: Map<String, List<String>> = emptyMap(),
) : FileTreeRepository {
    var observeDirectoryCalls = 0
    private val changes = MutableStateFlow(0L)
    override fun observeChanges(): Flow<Long> = changes
    override fun observeDirectory(path: String): Flow<List<FileTreeEntry>> {
        observeDirectoryCalls++
        return flowOf(emptyList())
    }
    override suspend fun list(path: String): List<FileTreeEntry> = emptyList()
    override suspend fun find(path: String): FileTreeEntry? = found[path]
    override suspend fun createDirectory(parent: String, name: String): FileTreeEntry = error("unused")
    override suspend fun rename(path: String, name: String): FileTreeEntry = found.getValue(path).copy(name = name)
    override suspend fun move(path: String, destination: String): FileTreeEntry = found.getValue(path)
    override suspend fun delete(path: String, identity: PrivateFileIdentity, isDirectory: Boolean) = Unit
    override suspend fun ensureMedia(path: String): Long = 1L
    override suspend fun openForRead(path: String): File = error("unused")
    override suspend fun requireDirectory(path: String): File = error("unused")
    override suspend fun matchingSubtitles(path: String): List<String> = subtitles[path].orEmpty()
    override fun notifyChanged() { changes.value++ }
}

private class DetailFakeSubtitleStore : SubtitleStore {
    private val items = mutableListOf<SubtitleFile>()
    override fun list(mediaId: Long): List<SubtitleFile> = items.toList()
    override suspend fun import(mediaId: Long, uri: String): OperationOutcome {
        items += SubtitleFile(name = "imported.srt", absolutePath = "/sub/imported.srt", format = "srt")
        return OperationOutcome.Success
    }
    override suspend fun delete(absolutePath: String): OperationOutcome {
        items.removeAll { it.absolutePath == absolutePath }
        return OperationOutcome.Success
    }
}

private class DetailFakeFileLocator : MediaFileLocator {
    override fun mediaFile(relativePath: String): MediaFileInfo = MediaFileInfo("/private/$relativePath", true, 1024L)
    override fun thumbnailFile(thumbnailPath: String?): File? = null
    override fun subtitlesFor(mediaId: Long): List<SubtitleFile> = emptyList()
}

private class DetailFakeSettingsRepository : SettingsRepository {
    override fun observeSettings(): Flow<AppSettings> = flowOf(AppSettings())
    override suspend fun setThemeMode(mode: com.privateplayer.domain.model.ThemeMode) = Unit
    override suspend fun setAutoPlayNext(enabled: Boolean) = Unit
    override suspend fun setPlaybackProgressMode(mode: com.privateplayer.domain.model.PlaybackProgressMode) = Unit
    override suspend fun setDefaultSpeed(speed: Float) = Unit
    override suspend fun setDefaultAspect(aspect: com.privateplayer.domain.model.VideoAspect) = Unit
    override suspend fun setSeekStepSeconds(seconds: Int) = Unit
    override suspend fun setLongPressSpeed(speed: Float) = Unit
    override suspend fun setSubtitleFontScale(scale: Float) = Unit
    override suspend fun setSubtitleFont(font: com.privateplayer.domain.model.SubtitleFont) = Unit
    override suspend fun setSubtitleFontStyle(style: com.privateplayer.domain.model.SubtitleFontStyle) = Unit
    override suspend fun setSubtitleVerticalOffset(percent: Int) = Unit
    override suspend fun setSubtitleOverrideAss(enabled: Boolean) = Unit
    override suspend fun setSubtitleBackground(background: com.privateplayer.domain.model.SubtitleBackground) = Unit
    override suspend fun setSubtitleTextColor(color: com.privateplayer.domain.model.SubtitleTextColor) = Unit
    override suspend fun setSubtitleDelayStep(stepMs: Int) = Unit
    override suspend fun setBrightnessGesture(enabled: Boolean) = Unit
    override suspend fun setVolumeGesture(enabled: Boolean) = Unit
    override suspend fun setSeekGesture(enabled: Boolean) = Unit
    override suspend fun setLongPressSpeedGesture(enabled: Boolean) = Unit
    override suspend fun setHapticsEnabled(enabled: Boolean) = Unit
    override suspend fun setGenerateThumbnails(enabled: Boolean) = Unit
    override suspend fun setDuplicateDetection(enabled: Boolean) = Unit
}

private class DetailFakeTrashRepository : TrashRepository {
    val entries = MutableStateFlow<List<TrashEntry>>(emptyList())
    override fun observeEntries(): Flow<List<TrashEntry>> = entries
    override suspend fun moveToTrash(entries: List<FileTreeEntry>): TrashMoveResult {
        val moved = entries.map {
            TrashEntry(
                id = "trash-${it.path}",
                name = it.name,
                originalPath = it.path,
                isDirectory = it.isDirectory,
                sizeBytes = it.sizeBytes,
                deletedAt = 1L,
            )
        }
        this.entries.value = this.entries.value + moved
        return TrashMoveResult(succeeded = moved)
    }
    override suspend fun restore(id: String): OperationOutcome = OperationOutcome.Success
    override suspend fun deletePermanently(id: String): OperationOutcome = OperationOutcome.Success
    override suspend fun empty(): OperationOutcome = OperationOutcome.Success
    override suspend fun purgeExpired(retentionDays: Int): Int = 0
}
