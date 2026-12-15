package com.privateplayer.feature.home

import com.privateplayer.core.design.components.canConfirmName
import com.privateplayer.domain.model.AppSettings
import com.privateplayer.domain.model.HomeSortOption
import com.privateplayer.domain.model.PlaybackProgressMode
import com.privateplayer.domain.model.PrivateFileIdentity
import com.privateplayer.domain.model.SubtitleBackground
import com.privateplayer.domain.model.SubtitleFont
import com.privateplayer.domain.model.SubtitleFontStyle
import com.privateplayer.domain.model.SubtitleTextColor
import com.privateplayer.domain.model.ThemeMode
import com.privateplayer.domain.model.VideoAspect
import com.privateplayer.domain.repository.FileTreeEntry
import com.privateplayer.domain.repository.FileTreeEntryChangedException
import java.io.File
import com.privateplayer.domain.repository.FileTreeRepository
import com.privateplayer.domain.repository.SettingsRepository
import com.privateplayer.domain.usecase.NoOpPlaybackStopper
import kotlinx.coroutines.Dispatchers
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
        val model = HomeViewModel(repository, FakeSettingsRepository(), NoOpPlaybackStopper, dispatcher)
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
        val model = HomeViewModel(repository, FakeSettingsRepository(), NoOpPlaybackStopper, dispatcher)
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
        val model = HomeViewModel(repository, FakeSettingsRepository(), NoOpPlaybackStopper, dispatcher)

        assertEquals(listOf("目标"), model.directoriesForMove("", source).map { it.name })
    }

    @Test
    fun `当前文件夹被删除时提示返回上级且不显示为空文件夹`() = runTest(dispatcher) {
        val repository = FakeFileTreeRepository().apply {
            directories[""] = listOf(directory("旧目录"))
            directories["旧目录"] = listOf(file("旧目录/视频.mp4", video = true))
        }
        val model = HomeViewModel(repository, FakeSettingsRepository(), NoOpPlaybackStopper, dispatcher)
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
        val model = HomeViewModel(repository, FakeSettingsRepository(), NoOpPlaybackStopper, dispatcher)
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

        repository.failOperations = true
        model.delete(file("a.txt"))
        runCurrent()
        assertEquals(HomeMessage.DeleteFailed, messages.single())
        assertFalse(model.uiState.value.isWorking)
    }

    @Test
    fun `新建文件夹成功只反馈结果`() = runTest(dispatcher) {
        val repository = FakeFileTreeRepository()
        val model = HomeViewModel(repository, FakeSettingsRepository(), NoOpPlaybackStopper, dispatcher)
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
        val repository = FakeFileTreeRepository().apply { failPaths += "b.txt" }
        val model = HomeViewModel(repository, FakeSettingsRepository(), NoOpPlaybackStopper, dispatcher)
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
        val model = HomeViewModel(repository, FakeSettingsRepository(), NoOpPlaybackStopper, dispatcher)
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
        val model = HomeViewModel(repository, FakeSettingsRepository(), NoOpPlaybackStopper, dispatcher)
        var result: BatchResult? = null
        model.moveBatch(listOf(file("a.txt"), file("b.txt")), "目标") { result = it }
        runCurrent()
        assertEquals(listOf("a.txt", "b.txt"), result!!.succeeded)
        assertTrue(result!!.allSucceeded)
    }

    @Test
    fun `批量删除全部失败`() = runTest(dispatcher) {
        val repository = FakeFileTreeRepository().apply { failOperations = true }
        val model = HomeViewModel(repository, FakeSettingsRepository(), NoOpPlaybackStopper, dispatcher)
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
        val model = HomeViewModel(repository, settings, NoOpPlaybackStopper, dispatcher)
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
    fun `目录内搜索不区分大小写且切换目录自动清空`() = runTest(dispatcher) {
        val repository = FakeFileTreeRepository().apply {
            directories[""] = listOf(directory("动漫"), file("Episode01.mp4", video = true), file("movie.mp4", video = true))
            directories["动漫"] = listOf(file("动漫/第1集.mp4", video = true))
        }
        val model = HomeViewModel(repository, FakeSettingsRepository(), NoOpPlaybackStopper, dispatcher)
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
        assertEquals(0, videoProgressPercent(file("未看.mp4", video = true, durationMs = 100_000, playbackPositionMs = 0)))
        assertEquals(50, videoProgressPercent(file("一半.mp4", video = true, durationMs = 100_000, playbackPositionMs = 50_000)))
        assertEquals(100, videoProgressPercent(file("接近结束.mp4", video = true, durationMs = 100_000, playbackPositionMs = 98_500)))
    }

    @Test
    fun `批量移动目标排除全部已选文件夹及其子目录`() = runTest(dispatcher) {
        val dirA = directory("甲")
        val dirB = directory("乙")
        val dirC = directory("丙")
        val repository = FakeFileTreeRepository().apply {
            directories[""] = listOf(dirA, dirB, dirC, file("片.mp4", video = true))
        }
        val model = HomeViewModel(repository, FakeSettingsRepository(), NoOpPlaybackStopper, dispatcher)

        val candidates = model.directoriesForMove("", setOf("甲", "乙"))
        assertEquals(listOf("丙"), candidates.map { it.name })
    }
}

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
) = FileTreeEntry(
    name = path.substringAfterLast('/'), path = path, isDirectory = false, sizeBytes = sizeBytes, modifiedAt = modifiedAt,
    identity = PrivateFileIdentity(1, path.hashCode().toLong()),
    isVideo = video, mediaId = mediaId, durationMs = durationMs, playbackPositionMs = playbackPositionMs,
)

private class FakeSettingsRepository : SettingsRepository {
    private val settings = MutableStateFlow(AppSettings())
    override fun observeSettings(): Flow<AppSettings> = settings
    override suspend fun setThemeMode(mode: ThemeMode) = Unit
    override suspend fun setHomeSortOption(option: HomeSortOption) {
        settings.value = settings.value.copy(display = settings.value.display.copy(homeSortOption = option))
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
