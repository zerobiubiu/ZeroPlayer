package com.privateplayer.feature.home

import androidx.lifecycle.SavedStateHandle
import com.privateplayer.core.design.components.canConfirmName
import com.privateplayer.domain.model.AppSettings
import com.privateplayer.domain.model.HomeSortOption
import com.privateplayer.domain.model.HomeViewMode
import com.privateplayer.domain.model.LibraryQuery
import com.privateplayer.domain.model.LibraryStats
import com.privateplayer.domain.model.Media
import com.privateplayer.domain.model.MediaFileInfo
import com.privateplayer.domain.model.OperationOutcome
import com.privateplayer.domain.model.PlaybackProgressMode
import com.privateplayer.domain.model.PrivateFileIdentity
import com.privateplayer.domain.model.SubtitleBackground
import com.privateplayer.domain.model.SubtitleFont
import com.privateplayer.domain.model.SubtitleFontStyle
import com.privateplayer.domain.model.SubtitleTextColor
import com.privateplayer.domain.model.ThemeMode
import com.privateplayer.domain.model.TrashEntry
import com.privateplayer.domain.model.TrashMoveResult
import com.privateplayer.domain.model.VideoAspect
import com.privateplayer.domain.repository.FileTreeEntry
import com.privateplayer.domain.repository.FileTreeEntryChangedException
import com.privateplayer.domain.repository.FileTreeRepository
import com.privateplayer.domain.repository.FolderPreviewSummary
import com.privateplayer.domain.repository.MediaFileLocator
import com.privateplayer.domain.repository.MediaRepository
import com.privateplayer.domain.repository.SettingsRepository
import com.privateplayer.domain.repository.TrashRepository
import com.privateplayer.domain.usecase.NoOpPlaybackStopper
import java.io.File
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModelTest {
    private lateinit var dispatcher: TestDispatcher

    @Before
    fun setUp() {
        dispatcher = StandardTestDispatcher()
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `旧文件可以保存显示名作为真实名称`() {
        assertTrue(canConfirmName("旅行.mp4", "旧文件标识.mp4"))
        assertFalse(canConfirmName("旧文件标识.mp4", "旧文件标识.mp4"))
        assertTrue(canConfirmName("旅行.mp4", null))
        assertFalse(canConfirmName("..", null))
    }

    @Test
    fun `目录按类型排序且可以进入多层并返回上级`() = runTest(dispatcher) {
        val repository = FakeFileTreeRepository().apply {
            directories[""] = listOf(file("z.txt"), directory("片段"), file("A.mp4", video = true), directory("Archives"))
            directories["片段"] = listOf(directory("片段/2026"))
            directories["片段/2026"] = listOf(file("片段/2026/电影.mp4", video = true))
        }
        val model = homeViewModel(repository, dispatcher = dispatcher)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.uiState.collect {} }
        runCurrent()

        assertEquals(listOf("Archives", "片段", "A.mp4", "z.txt"), model.uiState.value.entries.map { it.name })
        model.openDirectory("片段")
        runCurrent()
        assertEquals("片段", model.uiState.value.currentDirectory)
        model.openDirectory("片段/2026")
        runCurrent()
        assertEquals("电影.mp4", model.uiState.value.entries.single().name)
        model.navigateUp()
        runCurrent()
        assertEquals("片段", model.uiState.value.currentDirectory)
        model.navigateUp()
        runCurrent()
        assertEquals("", model.uiState.value.currentDirectory)
        repository.directories[""] = listOf(file("网页导入.mp4", video = true))
        repository.notifyChanged()
        runCurrent()
        assertEquals(listOf("网页导入.mp4"), model.uiState.value.entries.map { it.name })
    }

    @Test
    fun `视频按需创建记录并复用已有记录 普通文件不播放`() = runTest(dispatcher) {
        val repository = FakeFileTreeRepository()
        val model = homeViewModel(repository, dispatcher = dispatcher)
        val played = mutableListOf<Long>()
        val messages = mutableListOf<HomeMessage>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.messages.collect { messages += it } }

        model.resolveVideo(file("新片.mp4", video = true)) { played += it }
        runCurrent()
        model.resolveVideo(file("已有.mp4", video = true, mediaId = 23L)) { played += it }
        runCurrent()
        model.resolveVideo(file("说明.txt")) { played += it }
        runCurrent()

        assertEquals(listOf(91L, 23L), played)
        assertEquals(listOf("新片.mp4"), repository.ensuredPaths)
        assertEquals(HomeMessage.UnsupportedFile("说明.txt"), messages.single())

        repository.failOperations = true
        model.resolveVideo(file("已删除.mp4", video = true)) { played += it }
        runCurrent()
        assertEquals(listOf(91L, 23L), played)
        assertEquals(HomeMessage.OpenVideoFailed, messages.last())
    }

    @Test
    fun `移动目标仅包含目录且排除自身`() = runTest(dispatcher) {
        val source = directory("原目录")
        val repository = FakeFileTreeRepository().apply {
            directories[""] = listOf(source, directory("目标"), file("文本.txt"))
        }
        val model = homeViewModel(repository, dispatcher = dispatcher)

        assertEquals(listOf("目标"), model.directoriesForMove("", source).map { it.name })
    }

    @Test
    fun `当前文件夹被删除时提示返回上级且不显示为空文件夹`() = runTest(dispatcher) {
        val repository = FakeFileTreeRepository().apply {
            directories[""] = listOf(directory("旧目录"))
            directories["旧目录"] = listOf(file("旧目录/视频.mp4", video = true))
        }
        val model = homeViewModel(repository, dispatcher = dispatcher)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.uiState.collect {} }
        runCurrent()
        model.openDirectory("旧目录")
        runCurrent()
        assertEquals(1, model.uiState.value.entries.size)

        repository.directories.remove("旧目录")
        repository.directories[""] = emptyList()
        repository.notifyChanged()
        runCurrent()
        assertEquals(R.string.home_error_directory, model.uiState.value.errorRes)
        assertFalse(model.uiState.value.isLoading)
        model.navigateUp()
        runCurrent()
        assertEquals("", model.uiState.value.currentDirectory)
        assertEquals(null, model.uiState.value.errorRes)
        assertTrue(model.uiState.value.entries.isEmpty())
    }

    @Test
    fun `读取失败可重试 操作失败有反馈`() = runTest(dispatcher) {
        val repository = FakeFileTreeRepository().apply { failedDirectories += "" }
        val trash = FakeTrashRepository()
        val model = homeViewModel(repository, trash = trash, dispatcher = dispatcher)
        val messages = mutableListOf<HomeMessage>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.uiState.collect {} }
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.messages.collect { messages += it } }
        runCurrent()
        assertEquals(R.string.home_error_root, model.uiState.value.errorRes)
        assertFalse(model.uiState.value.isLoading)

        repository.failedDirectories.clear()
        repository.directories[""] = listOf(file("a.txt"))
        model.retry()
        runCurrent()
        assertEquals(listOf("a.txt"), model.uiState.value.entries.map { it.name })
        assertEquals(null, model.uiState.value.errorRes)

        trash.failOperations = true
        model.delete(file("a.txt"))
        runCurrent()
        assertEquals(HomeMessage.DeleteFailed, messages.single())
        assertFalse(model.uiState.value.isWorking)
    }

    @Test
    fun `新建文件夹成功只反馈结果`() = runTest(dispatcher) {
        val repository = FakeFileTreeRepository()
        val model = homeViewModel(repository, dispatcher = dispatcher)
        val messages = mutableListOf<HomeMessage>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.messages.collect { messages += it } }

        model.createDirectory("", "旅行")
        runCurrent()
        assertEquals(listOf(HomeMessage.FolderCreated), messages)
        assertFalse(model.uiState.value.isWorking)
    }

    @Test
    fun `消息文案资源映射完整且唯一`() {
        val samples = listOf(
            HomeMessage.UnsupportedFile("x.txt"), HomeMessage.OpenVideoFailed,
            HomeMessage.CreateFolderFailed, HomeMessage.FolderCreated,
            HomeMessage.RenameFailed, HomeMessage.Renamed,
            HomeMessage.MoveFailed, HomeMessage.Moved,
            HomeMessage.DeleteFailed, HomeMessage.DeleteTargetChanged, HomeMessage.Deleted,
        )
        val resources = samples.map { it.labelRes() }
        assertEquals(samples.size, resources.toSet().size)
        assertTrue(resources.all { it != 0 })
    }

    @Test
    fun `批量删除部分失败保留失败项`() = runTest(dispatcher) {
        val repository = FakeFileTreeRepository()
        val trash = FakeTrashRepository().apply { failPaths += "b.txt" }
        val model = homeViewModel(repository, trash = trash, dispatcher = dispatcher)
        var result: BatchResult? = null
        model.deleteBatch(listOf(file("a.txt"), file("b.txt"), file("c.txt"))) { result = it }
        runCurrent()
        assertEquals(listOf("a.txt", "c.txt"), result!!.succeeded)
        assertEquals(listOf("b.txt"), result!!.failed.map { it.first })
        assertFalse(result!!.allSucceeded)
        assertFalse(result!!.allFailed)
        assertFalse(model.uiState.value.isWorking)
    }

    @Test
    fun `同名替代项不会被刷新为删除目标且单项和批量均提示变化`() = runTest(dispatcher) {
        val selected = file("a.txt")
        val replacement = selected.copy(identity = PrivateFileIdentity(1, 2))
        val sibling = file("b.txt")
        val repository = FakeFileTreeRepository().apply { directories[""] = listOf(replacement, sibling) }
        val trash = FakeTrashRepository().apply { changedPaths += selected.path }
        val model = homeViewModel(repository, trash = trash, dispatcher = dispatcher)
        val messages = mutableListOf<HomeMessage>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.messages.collect { messages += it } }
        model.delete(selected)
        runCurrent()
        assertEquals(listOf(HomeMessage.DeleteTargetChanged), messages)
        var result: BatchResult? = null
        model.deleteBatch(listOf(selected, sibling)) { result = it }
        runCurrent()
        assertEquals(setOf(selected.path), result!!.changedTargets)
        assertEquals(listOf(sibling.path), result!!.succeeded)
    }

    @Test
    fun `批量移动全部成功`() = runTest(dispatcher) {
        val repository = FakeFileTreeRepository()
        val model = homeViewModel(repository, dispatcher = dispatcher)
        var result: BatchResult? = null
        model.moveBatch(listOf(file("a.txt"), file("b.txt")), "目标") { result = it }
        runCurrent()
        assertEquals(listOf("a.txt", "b.txt"), result!!.succeeded)
        assertTrue(result!!.allSucceeded)
    }

    @Test
    fun `批量删除全部失败`() = runTest(dispatcher) {
        val repository = FakeFileTreeRepository()
        val trash = FakeTrashRepository().apply { failOperations = true }
        val model = homeViewModel(repository, trash = trash, dispatcher = dispatcher)
        var result: BatchResult? = null
        model.deleteBatch(listOf(file("a.txt"), file("b.txt"))) { result = it }
        runCurrent()
        assertTrue(result!!.allFailed)
        assertEquals(2, result!!.failed.size)
    }

    @Test
    fun `批量结果消息按成功失败数格式化`() {
        val partial = HomeMessage.BatchDone(BatchResult(listOf("a"), listOf("b" to "err")))
        assertEquals(R.string.home_batch_result_partial, partial.labelRes())
        assertEquals(listOf<Any>(1, 1), partial.formatArgs().toList())
        val all = HomeMessage.BatchDone(BatchResult(listOf("a", "b"), emptyList()))
        assertEquals(R.string.home_batch_result_all_success, all.labelRes())
        val none = HomeMessage.BatchDone(BatchResult(emptyList(), listOf("a" to "err")))
        assertEquals(R.string.home_batch_result_all_failed, none.labelRes())
    }

    @Test
    fun `删除默认移入回收站并可撤销还原`() = runTest(dispatcher) {
        val trash = FakeTrashRepository()
        val model = homeViewModel(FakeFileTreeRepository(), trash = trash, dispatcher = dispatcher)
        val messages = mutableListOf<HomeMessage>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.messages.collect { messages += it } }

        model.delete(file("影片.mp4", video = true))
        runCurrent()
        val trashed = messages.single() as HomeMessage.Trashed
        assertEquals(1, trashed.ids.size)
        assertEquals(1, trash.entries.value.size)

        model.restoreTrash(trashed.ids)
        runCurrent()
        assertEquals(HomeMessage.RestoreDone(1, 0), messages.last())
        assertTrue(trash.entries.value.isEmpty())
    }

    @Test
    fun `列表视图偏好持久化与全局筛选正确`() = runTest(dispatcher) {
        val settings = FakeSettingsRepository()
        val mediaRepo = FakeHomeMediaRepository()
        val unwatched = sampleMedia(id = 1L, name = "影片 A", progress = 30_000L, duration = 100_000L, favorite = true)
        val finished = sampleMedia(id = 2L, name = "影片 B", progress = 99_000L, duration = 100_000L, favorite = false)
        mediaRepo.library.value = listOf(unwatched, finished)
        val model = homeViewModel(FakeFileTreeRepository(), settings = settings, media = mediaRepo, dispatcher = dispatcher)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.uiState.collect {} }
        runCurrent()

        model.setViewMode(HomeViewMode.THUMBNAIL)
        runCurrent()
        assertEquals(HomeViewMode.THUMBNAIL, model.uiState.value.viewMode)

        model.setSearching(true)
        model.setSearchScope(HomeSearchScope.GLOBAL)
        model.setSearchQuery("影片")
        model.setSearchType(HomeSearchType.FAVORITE)
        runCurrent()
        assertEquals(listOf(1L), model.uiState.value.globalResults.map { it.media.id })

        model.setSearchType(HomeSearchType.UNWATCHED)
        runCurrent()
        assertEquals(listOf(1L), model.uiState.value.globalResults.map { it.media.id })
    }

    @Test
    fun `搜索上下文保存在SavedStateHandle并可恢复`() = runTest(dispatcher) {
        val saved = SavedStateHandle()
        val repository = FakeFileTreeRepository().apply {
            directories["剧集"] = listOf(file("剧集/第1集.mp4", video = true))
        }
        val model = homeViewModel(repository, savedState = saved, dispatcher = dispatcher)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.uiState.collect {} }
        runCurrent()
        model.openDirectory("剧集")
        model.setSearching(true)
        model.setSearchQuery("第1")
        model.setSearchScope(HomeSearchScope.GLOBAL)
        model.setSearchType(HomeSearchType.VIDEO)
        runCurrent()

        val restored = homeViewModel(repository, savedState = saved, dispatcher = dispatcher)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { restored.uiState.collect {} }
        runCurrent()
        assertEquals("剧集", restored.uiState.value.currentDirectory)
        assertTrue(restored.uiState.value.searching)
        assertEquals("第1", restored.uiState.value.searchQuery)
        assertEquals(HomeSearchScope.GLOBAL, restored.uiState.value.searchScope)
        assertEquals(HomeSearchType.VIDEO, restored.uiState.value.searchType)
    }

    @Test
    fun `首页支持多种排序方式并保持文件夹置顶`() = runTest(dispatcher) {
        val repository = FakeFileTreeRepository().apply {
            directories[""] = listOf(
                directory("B目录", modifiedAt = 100),
                directory("A目录", modifiedAt = 200),
                file("a_small.mp4", video = true, sizeBytes = 100, modifiedAt = 300, durationMs = 100_000, playbackPositionMs = 20_000),
                file("c_large.mp4", video = true, sizeBytes = 500, modifiedAt = 100, durationMs = 100_000, playbackPositionMs = 80_000),
                file("b_mid.txt", sizeBytes = 300, modifiedAt = 200),
            )
        }
        val settings = FakeSettingsRepository()
        val model = homeViewModel(repository, settings = settings, dispatcher = dispatcher)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.uiState.collect {} }
        runCurrent()

        assertEquals(listOf("A目录", "B目录", "a_small.mp4", "b_mid.txt", "c_large.mp4"), model.uiState.value.entries.map { it.name })

        model.setSortOption(HomeSortOption.SIZE_DESC)
        runCurrent()
        assertEquals(listOf("A目录", "B目录", "c_large.mp4", "b_mid.txt", "a_small.mp4"), model.uiState.value.entries.map { it.name })

        model.setSortOption(HomeSortOption.MODIFIED_DESC)
        runCurrent()
        assertEquals(listOf("A目录", "B目录", "a_small.mp4", "b_mid.txt", "c_large.mp4"), model.uiState.value.entries.map { it.name })

        model.setSortOption(HomeSortOption.PROGRESS_DESC)
        runCurrent()
        assertEquals(listOf("A目录", "B目录", "c_large.mp4", "a_small.mp4", "b_mid.txt"), model.uiState.value.entries.map { it.name })
    }

    @Test
    fun `按时长降序排序且文件夹置顶按名称`() {
        val entries = listOf(
            directory("B目录"),
            directory("A目录"),
            file("short.mp4", video = true, durationMs = 10_000),
            file("doc.txt"),
            file("long.mp4", video = true, durationMs = 300_000),
            file("mid.mp4", video = true, durationMs = 60_000),
        )
        assertEquals(
            listOf("A目录", "B目录", "long.mp4", "mid.mp4", "short.mp4", "doc.txt"),
            entries.sortedWith(comparatorFor(HomeSortOption.DURATION_DESC)).map { it.name },
        )
    }

    @Test
    fun `按时长升序排序已知时长视频在前 未知时长与非视频随后按名称`() {
        val entries = listOf(
            directory("B目录"),
            directory("A目录"),
            file("long.mp4", video = true, durationMs = 300_000),
            file("unknown.mp4", video = true, durationMs = 0),
            file("short.mp4", video = true, durationMs = 10_000),
            file("doc.txt"),
        )
        assertEquals(
            listOf("A目录", "B目录", "short.mp4", "long.mp4", "doc.txt", "unknown.mp4"),
            entries.sortedWith(comparatorFor(HomeSortOption.DURATION_ASC)).map { it.name },
        )
    }

    @Test
    fun `按最近播放降序排序 未播放项按名称排在后面`() {
        val entries = listOf(
            directory("B目录"),
            directory("A目录"),
            file("old.mp4", video = true, lastPlayedAt = 100L),
            file("never.mp4", video = true, lastPlayedAt = null),
            file("new.mp4", video = true, lastPlayedAt = 300L),
            file("none.txt", lastPlayedAt = null),
        )
        assertEquals(
            listOf("A目录", "B目录", "new.mp4", "old.mp4", "never.mp4", "none.txt"),
            entries.sortedWith(comparatorFor(HomeSortOption.LAST_PLAYED_DESC)).map { it.name },
        )
    }

    @Test
    fun `目录内搜索不区分大小写且切换目录自动清空`() = runTest(dispatcher) {
        val repository = FakeFileTreeRepository().apply {
            directories[""] = listOf(directory("动漫"), file("Episode01.mp4", video = true), file("movie.mp4", video = true))
            directories["动漫"] = listOf(file("动漫/第1集.mp4", video = true))
        }
        val model = homeViewModel(repository, dispatcher = dispatcher)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.uiState.collect {} }
        runCurrent()

        model.setSearchQuery("episode")
        runCurrent()
        assertEquals(listOf("Episode01.mp4"), model.uiState.value.entries.map { it.name })

        model.openDirectory("动漫")
        runCurrent()
        assertEquals("", model.uiState.value.searchQuery)
        assertEquals(listOf("第1集.mp4"), model.uiState.value.entries.map { it.name })
    }

    @Test
    fun `视频播放进度百分比正确计算`() {
        assertEquals(null, videoProgressPercent(directory("文件夹")))
        assertEquals(null, videoProgressPercent(file("文档.txt")))
        assertEquals(null, videoProgressPercent(file("未看.mp4", video = true, durationMs = 100_000, playbackPositionMs = 0)))
        assertEquals(50, videoProgressPercent(file("一半.mp4", video = true, durationMs = 100_000, playbackPositionMs = 50_000)))
        assertEquals(100, videoProgressPercent(file("接近结束.mp4", video = true, durationMs = 100_000, playbackPositionMs = 98_500)))
    }

    @Test
    fun `未播放或未知时长视频不显示进度百分比`() {
        assertEquals(null, videoProgressPercent(file("未知时长.mp4", video = true, durationMs = 0, playbackPositionMs = 5_000)))
        assertEquals(null, videoProgressPercent(file("未知时长未播.mp4", video = true, durationMs = 0, playbackPositionMs = 0)))
        assertEquals(1, videoProgressPercent(file("刚开始.mp4", video = true, durationMs = 100_000, playbackPositionMs = 100)))
        assertEquals(100, videoProgressPercent(file("接近结束.mp4", video = true, durationMs = 100_000, playbackPositionMs = 99_000)))
    }

    @Test
    fun `退出搜索与切换目录后自动复位搜索范围与类型`() = runTest(dispatcher) {
        val repository = FakeFileTreeRepository().apply {
            directories[""] = listOf(directory("子目录"), file("视频.mp4", video = true), file("说明.txt"))
            directories["子目录"] = listOf(file("子目录/子视频.mp4", video = true))
        }
        val model = homeViewModel(repository, dispatcher = dispatcher)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.uiState.collect {} }
        runCurrent()

        model.setSearching(true)
        model.setSearchScope(HomeSearchScope.GLOBAL)
        model.setSearchType(HomeSearchType.VIDEO)
        runCurrent()
        assertEquals(listOf("视频.mp4"), model.uiState.value.entries.map { it.name })

        model.setSearching(false)
        runCurrent()
        assertEquals(HomeSearchScope.CURRENT, model.uiState.value.searchScope)
        assertEquals(HomeSearchType.ALL, model.uiState.value.searchType)
        assertEquals(setOf("子目录", "视频.mp4", "说明.txt"), model.uiState.value.entries.map { it.name }.toSet())

        model.setSearchScope(HomeSearchScope.GLOBAL)
        model.setSearchType(HomeSearchType.FAVORITE)
        model.openDirectory("子目录")
        runCurrent()
        assertEquals(HomeSearchScope.CURRENT, model.uiState.value.searchScope)
        assertEquals(HomeSearchType.ALL, model.uiState.value.searchType)
        assertEquals(listOf("子视频.mp4"), model.uiState.value.entries.map { it.name })

        model.setSearchScope(HomeSearchScope.GLOBAL)
        model.setSearchType(HomeSearchType.UNWATCHED)
        model.navigateUp()
        runCurrent()
        assertEquals(HomeSearchScope.CURRENT, model.uiState.value.searchScope)
        assertEquals(HomeSearchType.ALL, model.uiState.value.searchType)
        assertTrue(model.uiState.value.entries.any { it.name == "说明.txt" })
    }

    @Test
    fun `已加载根目录后进入子目录不闪现清空态加载`() = runTest(dispatcher) {
        val repository = FakeFileTreeRepository().apply {
            directories[""] = listOf(directory("子目录"), file("根视频.mp4", video = true))
            directories["子目录"] = listOf(file("子目录/子视频.mp4", video = true))
        }
        val model = homeViewModel(repository, dispatcher = dispatcher)
        val states = mutableListOf<HomeUiState>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            model.uiState.collect { states += it }
        }
        runCurrent()
        assertEquals(setOf("子目录", "根视频.mp4"), model.uiState.value.entries.map { it.name }.toSet())

        val beforeSwitch = states.size
        model.openDirectory("子目录")
        runCurrent()

        val transitions = states.drop(beforeSwitch)
        assertTrue(transitions.isNotEmpty())
        assertTrue(transitions.none { it.isLoading })
        assertTrue(transitions.none { it.entries.isEmpty() })
        assertEquals("子目录", model.uiState.value.currentDirectory)
        assertEquals(listOf("子视频.mp4"), model.uiState.value.entries.map { it.name })
    }

    @Test
    fun `首页子文件夹封面预览按路径映射`() = runTest(dispatcher) {
        val repository = FakeFileTreeRepository().apply {
            directories[""] = listOf(directory("旅行"), file("根视频.mp4", video = true))
        }
        val mediaRepo = FakeHomeMediaRepository().apply {
            folderPreviews["旅行"] = FolderPreviewSummary(
                videoCount = 3,
                totalVideoBytes = 4096L,
                coverThumbnailPaths = listOf("thumbnails/a.jpg", "thumbnails/b.jpg"),
            )
        }
        val coverA = File("covers/a.jpg")
        val coverB = File("covers/b.jpg")
        val model = homeViewModel(
            repository = repository,
            media = mediaRepo,
            locator = FakeHomeMediaLocator(
                mapOf("thumbnails/a.jpg" to coverA, "thumbnails/b.jpg" to coverB),
            ),
            dispatcher = dispatcher,
        )
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.uiState.collect {} }
        runCurrent()

        val preview = model.uiState.value.folderPreviewsByPath.getValue("旅行")
        assertEquals(3, preview.videoCount)
        assertEquals(4096L, preview.totalVideoBytes)
        assertEquals(listOf(coverA, coverB), preview.coverFiles.map { it.first })
        assertEquals(listOf(coverA.lastModified(), coverB.lastModified()), preview.coverFiles.map { it.second })
        assertEquals(listOf(""), mediaRepo.previewRequests)
    }

    @Test
    fun `没有子文件夹时不查询且封面预览为空`() = runTest(dispatcher) {
        val repository = FakeFileTreeRepository().apply {
            directories[""] = listOf(file("根视频.mp4", video = true))
        }
        val mediaRepo = FakeHomeMediaRepository().apply {
            folderPreviews["旅行"] = FolderPreviewSummary(
                videoCount = 1,
                totalVideoBytes = 1L,
                coverThumbnailPaths = emptyList(),
            )
        }
        val model = homeViewModel(repository, media = mediaRepo, dispatcher = dispatcher)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.uiState.collect {} }
        runCurrent()

        assertTrue(model.uiState.value.folderPreviewsByPath.isEmpty())
        assertTrue(mediaRepo.previewRequests.isEmpty())
    }

    @Test
    fun `批量移动目标排除全部已选文件夹及其子目录`() = runTest(dispatcher) {
        val dirA = directory("甲")
        val dirB = directory("乙")
        val dirC = directory("丙")
        val repository = FakeFileTreeRepository().apply {
            directories[""] = listOf(dirA, dirB, dirC, file("片.mp4", video = true))
        }
        val model = homeViewModel(repository, dispatcher = dispatcher)

        val candidates = model.directoriesForMove("", setOf("甲", "乙"))
        assertEquals(listOf("丙"), candidates.map { it.name })
    }
}

private fun homeViewModel(
    repository: FileTreeRepository,
    settings: SettingsRepository = FakeSettingsRepository(),
    media: MediaRepository = FakeHomeMediaRepository(),
    trash: TrashRepository = FakeTrashRepository(),
    savedState: SavedStateHandle = SavedStateHandle(),
    locator: MediaFileLocator = FakeHomeMediaLocator(),
    dispatcher: CoroutineDispatcher,
) = HomeViewModel(
    fileTreeRepository = repository,
    mediaRepository = media,
    trashRepository = trash,
    mediaFileLocator = locator,
    settingsRepository = settings,
    playbackStopper = NoOpPlaybackStopper,
    savedStateHandle = savedState,
    ioDispatcher = dispatcher,
)

private fun sampleMedia(
    id: Long,
    name: String,
    progress: Long,
    duration: Long,
    favorite: Boolean,
) = Media(
    id = id,
    displayName = name,
    fileName = "$name.mp4",
    relativePath = "media/$name.mp4",
    folderId = null,
    folderName = null,
    mimeType = "video/mp4",
    sizeBytes = 1024,
    durationMs = duration,
    width = 1920,
    height = 1080,
    videoCodec = "H.264",
    audioCodec = "AAC",
    bitrate = 1_000_000,
    audioTrackCount = 1,
    subtitleTrackCount = 0,
    thumbnailPath = null,
    isFavorite = favorite,
    addedAt = 1L,
    lastPlayedAt = 1L,
    playbackPositionMs = progress,
    playedDurationMs = progress,
    playCount = 1,
)

private fun directory(path: String, modifiedAt: Long = 0) = FileTreeEntry(
    name = path.substringAfterLast('/'), path = path, isDirectory = true, sizeBytes = 0, modifiedAt = modifiedAt,
    identity = PrivateFileIdentity(1, path.hashCode().toLong()),
)

private fun file(
    path: String,
    video: Boolean = false,
    mediaId: Long? = null,
    sizeBytes: Long = 1,
    modifiedAt: Long = 0,
    durationMs: Long = 0,
    playbackPositionMs: Long = 0,
    lastPlayedAt: Long? = null,
) = FileTreeEntry(
    name = path.substringAfterLast('/'), path = path, isDirectory = false, sizeBytes = sizeBytes, modifiedAt = modifiedAt,
    identity = PrivateFileIdentity(1, path.hashCode().toLong()),
    isVideo = video, mediaId = mediaId, durationMs = durationMs, playbackPositionMs = playbackPositionMs,
    lastPlayedAt = lastPlayedAt,
)

private class FakeSettingsRepository : SettingsRepository {
    private val settings = MutableStateFlow(AppSettings())
    override fun observeSettings(): Flow<AppSettings> = settings
    override suspend fun setThemeMode(mode: ThemeMode) = Unit
    override suspend fun setHomeSortOption(option: HomeSortOption) {
        settings.value = settings.value.copy(display = settings.value.display.copy(homeSortOption = option))
    }
    override suspend fun setHomeViewMode(mode: HomeViewMode) {
        settings.value = settings.value.copy(display = settings.value.display.copy(homeViewMode = mode))
    }
    override suspend fun setAutoPlayNext(enabled: Boolean) = Unit
    override suspend fun setPlaybackProgressMode(mode: PlaybackProgressMode) = Unit
    override suspend fun setDefaultSpeed(speed: Float) = Unit
    override suspend fun setDefaultAspect(aspect: VideoAspect) = Unit
    override suspend fun setSeekStepSeconds(seconds: Int) = Unit
    override suspend fun setLongPressSpeed(speed: Float) = Unit
    override suspend fun setFastSeekEnabled(enabled: Boolean) = Unit
    override suspend fun setSubtitleFontScale(scale: Float) = Unit
    override suspend fun setSubtitleFont(font: SubtitleFont) = Unit
    override suspend fun setSubtitleFontStyle(style: SubtitleFontStyle) = Unit
    override suspend fun setSubtitleBackground(background: SubtitleBackground) = Unit
    override suspend fun setSubtitleTextColor(color: SubtitleTextColor) = Unit
    override suspend fun setSubtitleVerticalOffset(percent: Int) = Unit
    override suspend fun setSubtitleOverrideAss(enabled: Boolean) = Unit
    override suspend fun setSubtitleDelayStep(stepMs: Int) = Unit
    override suspend fun resetSubtitleAppearance() = Unit
    override suspend fun setBrightnessGesture(enabled: Boolean) = Unit
    override suspend fun setVolumeGesture(enabled: Boolean) = Unit
    override suspend fun setSeekGesture(enabled: Boolean) = Unit
    override suspend fun setLongPressSpeedGesture(enabled: Boolean) = Unit
    override suspend fun setHapticsEnabled(enabled: Boolean) = Unit
    override suspend fun setGenerateThumbnails(enabled: Boolean) = Unit
    override suspend fun setDuplicateDetection(enabled: Boolean) = Unit
}

private class FakeHomeMediaRepository : MediaRepository {
    val library = MutableStateFlow<List<Media>>(emptyList())
    val folderPreviews = mutableMapOf<String, FolderPreviewSummary>()
    val previewRequests = mutableListOf<String>()
    override fun observeRecentlyAdded(limit: Int): Flow<List<Media>> = flowOf(emptyList())
    override fun observeFavorites(limit: Int): Flow<List<Media>> = flowOf(emptyList())
    override fun observeRecentlyPlayed(limit: Int): Flow<List<Media>> = flowOf(emptyList())
    override fun observeLibrary(query: LibraryQuery): Flow<List<Media>> = library.map { list ->
        list.filter { media ->
            (query.search.isBlank() || media.displayName.contains(query.search, ignoreCase = true)) &&
                (!query.favoritesOnly || media.isFavorite)
        }
    }
    override fun observeById(id: Long): Flow<Media?> = flowOf(null)
    override fun observeStats(): Flow<LibraryStats> = flowOf(LibraryStats(0, 0L))
    override suspend fun findById(id: Long): Media? = null
    override suspend fun setFavorite(id: Long, favorite: Boolean): OperationOutcome = OperationOutcome.Success
    override suspend fun setFavorite(ids: List<Long>, favorite: Boolean): OperationOutcome = OperationOutcome.Success
    override suspend fun rename(id: Long, newDisplayName: String): OperationOutcome = OperationOutcome.Success
    override suspend fun moveToFolder(ids: List<Long>, folderId: Long?): OperationOutcome = OperationOutcome.Success
    override suspend fun delete(entries: List<FileTreeEntry>): OperationOutcome = OperationOutcome.Success
    override suspend fun recordPlayback(mediaId: Long, positionMs: Long, observedDurationMs: Long, watchedMs: Long, playIncrement: Int) = Unit
    override suspend fun setSelectedSubtitleTrack(mediaId: Long, trackId: String?) = Unit
    override suspend fun setSubtitleDelayMs(mediaId: Long, delayMs: Long) = Unit
    override suspend fun listDirectFolderPreviews(parentDirectory: String): Map<String, FolderPreviewSummary> {
        previewRequests += parentDirectory
        return folderPreviews.toMap()
    }
}

private class FakeTrashRepository : TrashRepository {
    val entries = MutableStateFlow<List<TrashEntry>>(emptyList())
    var failOperations = false
    val failPaths = mutableSetOf<String>()
    val changedPaths = mutableSetOf<String>()
    override fun observeEntries(): Flow<List<TrashEntry>> = entries
    override suspend fun moveToTrash(entries: List<FileTreeEntry>): TrashMoveResult {
        val changed = entries.filter { it.path in changedPaths }.map { it.path }.toSet()
        if (failOperations) {
            return TrashMoveResult(
                failed = entries.map { it.path to "删除失败" },
                changedTargets = changed,
            )
        }
        val succeededEntries = entries.filter { it.path !in changed && it.path !in failPaths }
        val failed = entries.filter { it.path in failPaths && it.path !in changed }
            .map { it.path to "删除失败" }
        val moved = succeededEntries.map {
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
        return TrashMoveResult(succeeded = moved, failed = failed, changedTargets = changed)
    }
    override suspend fun restore(id: String): OperationOutcome {
        if (failOperations) return OperationOutcome.Failure("还原失败")
        entries.value = entries.value.filterNot { it.id == id }
        return OperationOutcome.Success
    }
    override suspend fun deletePermanently(id: String): OperationOutcome {
        if (failOperations) return OperationOutcome.Failure("删除失败")
        entries.value = entries.value.filterNot { it.id == id }
        return OperationOutcome.Success
    }
    override suspend fun empty(): OperationOutcome {
        if (failOperations) return OperationOutcome.Failure("清空失败")
        entries.value = emptyList()
        return OperationOutcome.Success
    }
    override suspend fun purgeExpired(retentionDays: Int): Int = 0
}

private class FakeHomeMediaLocator(
    private val thumbnails: Map<String, File> = emptyMap(),
) : MediaFileLocator {
    override fun mediaFile(relativePath: String): MediaFileInfo = MediaFileInfo("/private/$relativePath", true, 1L)
    override fun thumbnailFile(thumbnailPath: String?): File? = thumbnailPath?.let { thumbnails[it] }
    override fun subtitlesFor(mediaId: Long): List<com.privateplayer.domain.model.SubtitleFile> = emptyList()
}

private class FakeFileTreeRepository : FileTreeRepository {
    val directories = mutableMapOf<String, List<FileTreeEntry>>("" to emptyList())
    val failedDirectories = mutableSetOf<String>()
    val ensuredPaths = mutableListOf<String>()
    var failOperations = false
    val failPaths = mutableSetOf<String>()
    private val changes = MutableStateFlow(0L)

    override fun observeChanges(): Flow<Long> = changes
    override fun observeDirectory(path: String): Flow<List<FileTreeEntry>> = changes.map { list(path) }
    override suspend fun list(path: String): List<FileTreeEntry> {
        if (path in failedDirectories) error("读取失败")
        return directories[path] ?: error("目录不存在")
    }
    override suspend fun find(path: String): FileTreeEntry? = directories.values.flatten().find { it.path == path }
    override suspend fun createDirectory(parent: String, name: String): FileTreeEntry {
        if (failOperations) error("创建失败")
        return directory(if (parent.isEmpty()) name else "$parent/$name")
    }
    override suspend fun rename(path: String, name: String): FileTreeEntry {
        if (failOperations) error("重命名失败")
        return directory(name)
    }
    override suspend fun move(path: String, destination: String): FileTreeEntry {
        if (failOperations || path in failPaths) error("移动失败")
        return directory(path)
    }
    override suspend fun delete(path: String, identity: PrivateFileIdentity, isDirectory: Boolean) {
        find(path)?.let {
            if (it.identity != identity || it.isDirectory != isDirectory) throw FileTreeEntryChangedException()
        }
        if (failOperations || path in failPaths) error("删除失败")
    }
    override suspend fun ensureMedia(path: String): Long {
        if (failOperations) error("视频不可用")
        ensuredPaths += path
        return 91L
    }
    override suspend fun openForRead(path: String): File = error("测试不读取文件")
    override suspend fun requireDirectory(path: String): File = error("测试不直接访问目录")
    override suspend fun matchingSubtitles(path: String): List<String> = emptyList()
    override fun notifyChanged() { changes.value++ }
}
