package com.privateplayer.feature.detail

import android.content.ContextWrapper
import androidx.lifecycle.SavedStateHandle
import com.privateplayer.domain.model.LibraryQuery
import com.privateplayer.domain.model.LibraryStats
import com.privateplayer.domain.model.Media
import com.privateplayer.domain.model.MediaFileInfo
import com.privateplayer.domain.model.OperationOutcome
import com.privateplayer.domain.model.PrivateFileIdentity
import com.privateplayer.domain.model.SubtitleFile
import com.privateplayer.domain.repository.FileTreeEntry
import com.privateplayer.domain.repository.FileTreeRepository
import com.privateplayer.domain.repository.MediaFileLocator
import com.privateplayer.domain.repository.MediaRepository
import com.privateplayer.domain.repository.SubtitleStore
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
    override fun observeContinueWatching(limit: Int): Flow<List<Media>> = flowOf(emptyList())
    override fun observeFavorites(limit: Int): Flow<List<Media>> = flowOf(emptyList())
    override fun observeRecentlyPlayed(limit: Int): Flow<List<Media>> = flowOf(emptyList())
    override fun observeLibrary(query: LibraryQuery): Flow<List<Media>> = flowOf(emptyList())
    override fun observeById(id: Long): Flow<Media?> = flow
    override fun observeStats(): Flow<LibraryStats> = flowOf(LibraryStats(0, 0L))
    override suspend fun findById(id: Long): Media? = flow.value
    override suspend fun setFavorite(id: Long, favorite: Boolean): OperationOutcome = OperationOutcome.Success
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
