package com.privateplayer.media

import com.privateplayer.domain.model.LibraryQuery
import com.privateplayer.domain.model.LibraryStats
import com.privateplayer.domain.model.Media
import com.privateplayer.domain.model.MediaFileInfo
import com.privateplayer.domain.model.OperationOutcome
import com.privateplayer.domain.model.SubtitleFile
import com.privateplayer.domain.model.TrashEntry
import com.privateplayer.domain.model.TrashMoveResult
import com.privateplayer.domain.repository.FileTreeEntry
import com.privateplayer.domain.repository.MediaFileLocator
import com.privateplayer.domain.repository.MediaRepository
import com.privateplayer.domain.repository.TrashRepository
import java.io.File
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/** 仅用于旧用例的编译级兼容替身；不移动文件，删除/撤销的真实文件与事务验证见 TrashRepositoryInstrumentedTest。 */
internal class TestMediaRepository : MediaRepository {
    override fun observeRecentlyAdded(limit: Int): Flow<List<Media>> = flowOf(emptyList())
    override fun observeFavorites(limit: Int): Flow<List<Media>> = flowOf(emptyList())
    override fun observeRecentlyPlayed(limit: Int): Flow<List<Media>> = flowOf(emptyList())
    override fun observeLibrary(query: LibraryQuery): Flow<List<Media>> = flowOf(emptyList())
    override fun observeById(id: Long): Flow<Media?> = flowOf(null)
    override fun observeStats(): Flow<LibraryStats> = flowOf(LibraryStats(0, 0L))
    override suspend fun findById(id: Long): Media? = null
    override suspend fun setFavorite(id: Long, favorite: Boolean): OperationOutcome = OperationOutcome.Success
    override suspend fun setFavorite(ids: List<Long>, favorite: Boolean): OperationOutcome = OperationOutcome.Success
    override suspend fun rename(id: Long, newDisplayName: String): OperationOutcome = OperationOutcome.Success
    override suspend fun moveToFolder(ids: List<Long>, folderId: Long?): OperationOutcome = OperationOutcome.Success
    override suspend fun delete(entries: List<FileTreeEntry>): OperationOutcome = OperationOutcome.Success
    override suspend fun recordPlayback(
        mediaId: Long,
        positionMs: Long,
        observedDurationMs: Long,
        watchedMs: Long,
        playIncrement: Int,
    ) = Unit
    override suspend fun setSelectedSubtitleTrack(mediaId: Long, trackId: String?) = Unit
    override suspend fun setSubtitleDelayMs(mediaId: Long, delayMs: Long) = Unit
}

/** 不移动文件的空操作替身；不能替代回收站行为测试。 */
internal class TestTrashRepository : TrashRepository {
    override fun observeEntries(): Flow<List<TrashEntry>> = flowOf(emptyList())
    override suspend fun moveToTrash(entries: List<FileTreeEntry>): TrashMoveResult {
        val moved = entries.map {
            TrashEntry(
                id = "test-${it.path}",
                name = it.name,
                originalPath = it.path,
                isDirectory = it.isDirectory,
                sizeBytes = it.sizeBytes,
                deletedAt = 1L,
            )
        }
        return TrashMoveResult(succeeded = moved)
    }
    override suspend fun restore(id: String): OperationOutcome = OperationOutcome.Success
    override suspend fun deletePermanently(id: String): OperationOutcome = OperationOutcome.Success
    override suspend fun empty(): OperationOutcome = OperationOutcome.Success
    override suspend fun purgeExpired(retentionDays: Int): Int = 0
}

internal object TestMediaFileLocator : MediaFileLocator {
    override fun mediaFile(relativePath: String): MediaFileInfo = MediaFileInfo("/private/$relativePath", true, 0L)
    override fun thumbnailFile(thumbnailPath: String?): File? = null
    override fun subtitlesFor(mediaId: Long): List<SubtitleFile> = emptyList()
}
