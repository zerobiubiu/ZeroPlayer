package com.privateplayer.feature.importer

import android.content.ContextWrapper
import com.privateplayer.domain.model.AppSettings
import com.privateplayer.domain.model.HomeSortOption
import com.privateplayer.domain.model.ImportEnqueueResult
import com.privateplayer.domain.model.ImportTask
import com.privateplayer.domain.model.ImportTaskState
import com.privateplayer.domain.model.OperationOutcome
import com.privateplayer.domain.model.PlaybackProgressMode
import com.privateplayer.domain.model.StorageUsage
import com.privateplayer.domain.model.SubtitleBackground
import com.privateplayer.domain.model.SubtitleFont
import com.privateplayer.domain.model.SubtitleFontStyle
import com.privateplayer.domain.model.SubtitleTextColor
import com.privateplayer.domain.model.ThemeMode
import com.privateplayer.domain.model.VideoAspect
import com.privateplayer.domain.repository.ImportRepository
import com.privateplayer.domain.repository.SettingsRepository
import com.privateplayer.domain.repository.StorageRepository
import com.privateplayer.domain.repository.WebUploadController
import com.privateplayer.domain.repository.WebUploadState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ImportViewModelTest {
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
    fun `查询剩余空间和任务状态不触发全量目录扫描且不重复对账`() = runTest(dispatcher) {
        val imports = ImporterFakeRepository()
        val storage = ImporterFakeStorageRepository(freeBytes = 4L * 1024 * 1024 * 1024)
        val viewModel = ImportViewModel(
            context = ContextWrapper(null),
            importRepository = imports,
            storageRepository = storage,
            settingsRepository = ImporterFakeSettingsRepository(),
            webUploadController = ImporterFakeWebController(),
            trashRepository = ImporterFakeTrashRepository(),
            ioDispatcher = dispatcher,
        )
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.freeBytes.collect {} }
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.hasActionableTasks.collect {} }
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.hasActiveWork.collect {} }
        runCurrent()

        assertEquals(0, imports.reconcileCalls)
        assertEquals(0, storage.observeUsageCalls)
        assertEquals(4L * 1024 * 1024 * 1024, viewModel.freeBytes.value)
        assertFalse(viewModel.hasActionableTasks.value)
        assertFalse(viewModel.hasActiveWork.value)

        imports.tasks.value = listOf(task("t1", ImportTaskState.RUNNING))
        runCurrent()
        assertTrue(viewModel.hasActionableTasks.value)
        assertTrue(viewModel.hasActiveWork.value)

        imports.tasks.value = listOf(task("t1", ImportTaskState.FAILED))
        runCurrent()
        assertTrue(viewModel.hasActionableTasks.value)
        assertFalse(viewModel.hasActiveWork.value)

        imports.tasks.value = listOf(task("t1", ImportTaskState.COMPLETED))
        runCurrent()
        assertFalse(viewModel.hasActionableTasks.value)
        assertFalse(viewModel.hasActiveWork.value)
    }

    @Test
    fun `访问口令偏好持久化并暴露给面板`() = runTest(dispatcher) {
        val settings = ImporterFakeSettingsRepository()
        val viewModel = ImportViewModel(
            context = ContextWrapper(null),
            importRepository = ImporterFakeRepository(),
            storageRepository = ImporterFakeStorageRepository(freeBytes = 1024L),
            settingsRepository = settings,
            webUploadController = ImporterFakeWebController(),
            trashRepository = ImporterFakeTrashRepository(),
            ioDispatcher = dispatcher,
        )
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.wifiRequirePin.collect {} }
        runCurrent()
        assertFalse(viewModel.wifiRequirePin.value)

        viewModel.setWifiRequirePin(true)
        runCurrent()
        assertTrue(viewModel.wifiRequirePin.value)
        assertTrue(settings.requirePin)

        viewModel.setWifiRequirePin(false)
        runCurrent()
        assertFalse(viewModel.wifiRequirePin.value)
        assertFalse(settings.requirePin)
    }

    private fun task(id: String, state: ImportTaskState) = ImportTask(
        id = id,
        displayName = "$id.mp4",
        mimeType = "video/mp4",
        sizeBytes = 1000L,
        state = state,
        bytesCopied = 500L,
        errorMessage = null,
        mediaId = null,
        createdAt = 1L,
        updatedAt = 2L,
        isWebUpload = false,
    )
}

private class ImporterFakeRepository : ImportRepository {
    val tasks = MutableStateFlow<List<ImportTask>>(emptyList())
    var reconcileCalls = 0

    override fun observeTasks(): Flow<List<ImportTask>> = tasks
    override fun observeActiveCount(): Flow<Int> = tasks.map { list -> list.count { it.state.isActive } }
    override suspend fun enqueue(uris: List<String>, folderId: Long?, targetDirectory: String) =
        ImportEnqueueResult(emptyList(), emptyList(), emptyList())
    override suspend fun enqueueExternal(uris: List<String>, mimeType: String?, openForPlayback: Boolean, requestTaskId: String?) =
        ImportEnqueueResult(emptyList(), emptyList(), emptyList())
    override suspend fun cancel(taskId: String) = Unit
    override suspend fun retry(taskId: String) = Unit
    override suspend fun removeTask(taskId: String) = Unit
    override suspend fun discardLocalTask(taskId: String) = Unit
    override suspend fun reconcilePendingTasks() { reconcileCalls++ }
}

private class ImporterFakeStorageRepository(private val freeBytes: Long) : StorageRepository {
    var observeUsageCalls = 0
    override fun observeUsage(): Flow<StorageUsage> {
        observeUsageCalls++
        return MutableStateFlow(StorageUsage(0, 0, 0, freeBytes, 0))
    }
    override fun observeFreeBytes(): Flow<Long> = MutableStateFlow(freeBytes)
    override suspend fun clearThumbnailCache(): OperationOutcome = OperationOutcome.Success
    override suspend fun clearTemporaryFiles(): OperationOutcome = OperationOutcome.Success
}

private class ImporterFakeWebController : WebUploadController {
    override val state: StateFlow<WebUploadState> = MutableStateFlow(WebUploadState())
    override fun start(directory: String, requirePin: Boolean) = Unit
    override fun stop() = Unit
}

private class ImporterFakeTrashRepository : com.privateplayer.domain.repository.TrashRepository {
    override fun observeEntries(): Flow<List<com.privateplayer.domain.model.TrashEntry>> = MutableStateFlow(emptyList())
    override suspend fun moveToTrash(entries: List<com.privateplayer.domain.repository.FileTreeEntry>): com.privateplayer.domain.model.TrashMoveResult =
        com.privateplayer.domain.model.TrashMoveResult()
    override suspend fun restore(id: String): OperationOutcome = OperationOutcome.Success
    override suspend fun deletePermanently(id: String): OperationOutcome = OperationOutcome.Success
    override suspend fun empty(): OperationOutcome = OperationOutcome.Success
    override suspend fun purgeExpired(retentionDays: Int): Int = 0
}

private class ImporterFakeSettingsRepository : SettingsRepository {
    private val state = MutableStateFlow(AppSettings())
    var requirePin = false
    override fun observeSettings(): Flow<AppSettings> = state
    override suspend fun setThemeMode(mode: ThemeMode) = Unit
    override suspend fun setHomeSortOption(option: HomeSortOption) = Unit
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
    override suspend fun setWifiRequirePin(enabled: Boolean) {
        requirePin = enabled
        state.value = state.value.copy(import = state.value.import.copy(wifiRequirePin = enabled))
    }
}
