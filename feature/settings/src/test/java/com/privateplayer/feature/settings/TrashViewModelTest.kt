package com.privateplayer.feature.settings

import com.privateplayer.domain.model.AppSettings
import com.privateplayer.domain.model.OperationOutcome
import com.privateplayer.domain.model.PlaybackProgressMode
import com.privateplayer.domain.model.SubtitleBackground
import com.privateplayer.domain.model.SubtitleFont
import com.privateplayer.domain.model.SubtitleFontStyle
import com.privateplayer.domain.model.SubtitleTextColor
import com.privateplayer.domain.model.ThemeMode
import com.privateplayer.domain.model.TrashEntry
import com.privateplayer.domain.model.TrashMoveResult
import com.privateplayer.domain.model.VideoAspect
import com.privateplayer.domain.repository.FileTreeEntry
import com.privateplayer.domain.repository.SettingsRepository
import com.privateplayer.domain.repository.TrashRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class TrashViewModelTest {
    @Test
    fun `batch restore processes entries serially and reports success count`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        try {
            val repository = FakeTrashRepository(listOf(entry("a"), entry("b")))
            val viewModel = TrashViewModel(repository, FakeSettingsRepository(), dispatcher)
            val collector = backgroundScope.launch { viewModel.uiState.collect {} }
            advanceUntilIdle()

            viewModel.restoreBatch(repository.entries)
            advanceUntilIdle()

            assertEquals(listOf("a", "b"), repository.restored)
            assertEquals(R.string.trash_batch_restore_done, viewModel.uiState.value.messageRes)
            assertEquals(listOf("2"), viewModel.uiState.value.messageArgs)
            assertFalse(viewModel.uiState.value.working)
            collector.cancel()
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun `batch delete continues after failure and summarizes partial failure`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        try {
            val repository = FakeTrashRepository(listOf(entry("a"), entry("b"), entry("c")))
            repository.deleteFailures["b"] = "文件被占用"
            val viewModel = TrashViewModel(repository, FakeSettingsRepository(), dispatcher)
            val collector = backgroundScope.launch { viewModel.uiState.collect {} }
            advanceUntilIdle()

            viewModel.deletePermanentlyBatch(repository.entries)
            advanceUntilIdle()

            assertEquals(listOf("a", "b", "c"), repository.deleted)
            assertEquals(R.string.trash_batch_partial_failed, viewModel.uiState.value.messageRes)
            assertEquals(listOf("2", "1", "文件被占用"), viewModel.uiState.value.messageArgs)
            assertFalse(viewModel.uiState.value.working)
            collector.cancel()
        } finally {
            Dispatchers.resetMain()
        }
    }
}

private fun entry(id: String) = TrashEntry(
    id = id,
    name = "$id.mp4",
    originalPath = "videos/$id.mp4",
    isDirectory = false,
    sizeBytes = 1024L,
    deletedAt = 1_000L,
)

private class FakeTrashRepository(initialEntries: List<TrashEntry>) : TrashRepository {
    val entries: List<TrashEntry> = initialEntries
    val restored = mutableListOf<String>()
    val deleted = mutableListOf<String>()
    val deleteFailures = mutableMapOf<String, String>()
    private val entriesFlow = MutableStateFlow(initialEntries)

    override fun observeEntries(): Flow<List<TrashEntry>> = entriesFlow

    override suspend fun moveToTrash(entries: List<FileTreeEntry>): TrashMoveResult = error("批量移入未在本测试使用")

    override suspend fun restore(id: String): OperationOutcome {
        restored += id
        return OperationOutcome.Success
    }

    override suspend fun deletePermanently(id: String): OperationOutcome {
        deleted += id
        return deleteFailures[id]?.let { OperationOutcome.Failure(it) } ?: OperationOutcome.Success
    }

    override suspend fun empty(): OperationOutcome = OperationOutcome.Success

    override suspend fun purgeExpired(retentionDays: Int): Int = 0
}

private class FakeSettingsRepository : SettingsRepository {
    override fun observeSettings(): Flow<AppSettings> = flowOf(AppSettings())

    override suspend fun setThemeMode(mode: ThemeMode) = Unit
    override suspend fun setAutoPlayNext(enabled: Boolean) = Unit
    override suspend fun setPlaybackProgressMode(mode: PlaybackProgressMode) = Unit
    override suspend fun setDefaultSpeed(speed: Float) = Unit
    override suspend fun setDefaultAspect(aspect: VideoAspect) = Unit
    override suspend fun setSeekStepSeconds(seconds: Int) = Unit
    override suspend fun setLongPressSpeed(speed: Float) = Unit
    override suspend fun setSubtitleFontScale(scale: Float) = Unit
    override suspend fun setSubtitleFont(font: SubtitleFont) = Unit
    override suspend fun setSubtitleFontStyle(style: SubtitleFontStyle) = Unit
    override suspend fun setSubtitleVerticalOffset(percent: Int) = Unit
    override suspend fun setSubtitleOverrideAss(enabled: Boolean) = Unit
    override suspend fun setSubtitleBackground(background: SubtitleBackground) = Unit
    override suspend fun setSubtitleTextColor(color: SubtitleTextColor) = Unit
    override suspend fun setSubtitleDelayStep(stepMs: Int) = Unit
    override suspend fun setBrightnessGesture(enabled: Boolean) = Unit
    override suspend fun setVolumeGesture(enabled: Boolean) = Unit
    override suspend fun setSeekGesture(enabled: Boolean) = Unit
    override suspend fun setLongPressSpeedGesture(enabled: Boolean) = Unit
    override suspend fun setHapticsEnabled(enabled: Boolean) = Unit
    override suspend fun setGenerateThumbnails(enabled: Boolean) = Unit
    override suspend fun setDuplicateDetection(enabled: Boolean) = Unit
}
