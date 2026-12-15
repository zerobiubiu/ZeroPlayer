package com.privateplayer.media

import android.content.ContextWrapper
import androidx.lifecycle.SavedStateHandle
import com.privateplayer.domain.model.ImportEnqueueResult
import com.privateplayer.domain.model.ImportTask
import com.privateplayer.domain.model.ImportTaskState
import com.privateplayer.domain.repository.ImportRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.StandardTestDispatcher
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
class ExternalIntentViewModelTest {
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
    fun `外部打开入队后完成后自动产出可播放媒体并同步保持宿主状态`() = runTest(dispatcher) {
        val repo = ExternalFakeImportRepository()
        val store = InMemoryExternalOpenStore(dispatcher)
        val viewModel = ExternalIntentViewModel(
            context = ContextWrapper(null),
            importRepository = repo,
            openStore = store,
            savedState = SavedStateHandle(),
        )
        runCurrent()
        assertFalse(viewModel.mustKeepActivityFlow.value)

        viewModel.receive(listOf("content://ext/movie.mp4"), "video/mp4", openForPlayback = true)
        runCurrent()
        val taskId = repo.lastRequestTaskId!!
        assertTrue(viewModel.showImports.value)
        assertTrue(viewModel.mustKeepActivityFlow.value)
        assertEquals(taskId, store.current.taskId)

        repo.tasks.value = listOf(externalTask(taskId, ImportTaskState.COMPLETED, mediaId = 42L))
        runCurrent()

        assertEquals(42L, viewModel.readyMediaId.value)
        assertEquals(42L, store.current.readyMediaId)
        assertFalse(viewModel.mustKeepActivityFlow.value)

        viewModel.consumeReadyMedia()
        runCurrent()
        assertNull(viewModel.readyMediaId.value)
        assertNull(store.current.readyMediaId)
    }

    @Test
    fun `任务取消时清理持久化打开请求`() = runTest(dispatcher) {
        val repo = ExternalFakeImportRepository()
        val store = InMemoryExternalOpenStore(dispatcher)
        val viewModel = ExternalIntentViewModel(
            context = ContextWrapper(null),
            importRepository = repo,
            openStore = store,
            savedState = SavedStateHandle(),
        )
        runCurrent()

        viewModel.receive(listOf("content://ext/cancel.mp4"), "video/mp4", openForPlayback = true)
        runCurrent()
        val taskId = repo.lastRequestTaskId!!

        repo.tasks.value = listOf(externalTask(taskId, ImportTaskState.CANCELED, mediaId = null))
        runCurrent()

        assertNull(store.current.taskId)
        assertNull(viewModel.readyMediaId.value)
    }

    private fun externalTask(id: String, state: ImportTaskState, mediaId: Long?) = ImportTask(
        id = id,
        displayName = "ext.mp4",
        mimeType = "video/mp4",
        sizeBytes = 100L,
        state = state,
        bytesCopied = 100L,
        errorMessage = null,
        mediaId = mediaId,
        createdAt = 1L,
        updatedAt = 2L,
        isWebUpload = false,
    )
}

private class InMemoryExternalOpenStore(
    dispatcher: kotlinx.coroutines.CoroutineDispatcher,
) : ExternalOpenStore(ContextWrapper(null), dispatcher) {
    var current = State(null, null, null, null)

    override suspend fun read(): State = current
    override suspend fun pending(taskId: String, uri: String, mimeType: String?) {
        current = State(taskId = taskId, uri = uri, mimeType = mimeType, readyMediaId = null)
    }
    override suspend fun ready(mediaId: Long) {
        current = current.copy(taskId = null, readyMediaId = mediaId)
    }
    override suspend fun clear() {
        current = State(null, null, null, null)
    }
}

private class ExternalFakeImportRepository : ImportRepository {
    val tasks = MutableStateFlow<List<ImportTask>>(emptyList())
    var lastRequestTaskId: String? = null

    override fun observeTasks(): Flow<List<ImportTask>> = tasks
    override fun observeActiveCount(): Flow<Int> = tasks.map { list -> list.count { it.state.isActive } }
    override suspend fun enqueue(uris: List<String>, folderId: Long?, targetDirectory: String) =
        ImportEnqueueResult(emptyList(), emptyList(), emptyList())
    override suspend fun enqueueExternal(
        uris: List<String>,
        mimeType: String?,
        openForPlayback: Boolean,
        requestTaskId: String?,
    ): ImportEnqueueResult {
        val id = requestTaskId ?: "generated-id"
        lastRequestTaskId = id
        return ImportEnqueueResult(listOf(id), emptyList(), emptyList())
    }
    override suspend fun cancel(taskId: String) = Unit
    override suspend fun retry(taskId: String) = Unit
    override suspend fun removeTask(taskId: String) = Unit
    override suspend fun discardLocalTask(taskId: String) = Unit
    override suspend fun reconcilePendingTasks() = Unit
}
