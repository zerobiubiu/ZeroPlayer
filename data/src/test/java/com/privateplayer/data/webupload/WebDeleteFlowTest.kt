package com.privateplayer.data.webupload

import com.privateplayer.domain.model.OperationOutcome
import com.privateplayer.domain.model.PrivateFileIdentity
import com.privateplayer.domain.model.TrashEntry
import com.privateplayer.domain.model.TrashMoveResult
import com.privateplayer.domain.model.TrashRetention
import com.privateplayer.domain.repository.FileTreeEntry
import com.privateplayer.domain.repository.FileTreeEntryChangedException
import com.privateplayer.domain.repository.FileTreeRepository
import com.privateplayer.domain.repository.TrashRepository
import com.privateplayer.domain.usecase.PlaybackStopper
import java.io.File
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class WebDeleteFlowTest {
    private val identity = PrivateFileIdentity(11L, 22L)
    private val targetPath = "电影/影片.mp4"

    private fun targetEntry() = FileTreeEntry(
        name = "影片.mp4",
        path = targetPath,
        isDirectory = false,
        identity = identity,
        sizeBytes = 3L,
        modifiedAt = 0L,
    )

    @Test
    fun `非立即删除模式停止播放后移入回收站`() = runBlocking {
        val events = mutableListOf<String>()
        val entry = targetEntry()
        val tree = FakeWebDeleteTree(listOf(entry), events)
        val trashEntry = TrashEntry("t1", entry.name, targetPath, false, entry.sizeBytes, 0L)
        val trash = FakeWebDeleteTrash(TrashMoveResult(succeeded = listOf(trashEntry)), events)

        deleteWebEntry(
            targetPath = targetPath,
            identity = identity,
            isDirectory = false,
            tree = tree,
            trash = trash,
            retention = TrashRetention.FOURTEEN_DAYS,
            playbackStopper = RecordingPlaybackStopper(events),
        )

        assertEquals(listOf("stop:$targetPath", "list:电影", "trash"), events)
        assertEquals(listOf(entry), trash.moved.single())
        assertTrue(tree.deletedPaths.isEmpty())
    }

    @Test
    fun `settings 缺失时默认按非立即删除处理`() = runBlocking {
        val events = mutableListOf<String>()
        val entry = targetEntry()
        val tree = FakeWebDeleteTree(listOf(entry), events)
        val trashEntry = TrashEntry("t1", entry.name, targetPath, false, entry.sizeBytes, 0L)
        val trash = FakeWebDeleteTrash(TrashMoveResult(succeeded = listOf(trashEntry)), events)

        deleteWebEntry(targetPath, identity, false, tree, trash, null, null)

        assertEquals(1, trash.moved.size)
        assertTrue(tree.deletedPaths.isEmpty())
    }

    @Test
    fun `立即删除模式直接移除文件不进入回收站`() = runBlocking {
        val events = mutableListOf<String>()
        val tree = FakeWebDeleteTree(listOf(targetEntry()), events)
        val trash = FakeWebDeleteTrash(TrashMoveResult(), events)

        deleteWebEntry(
            targetPath = targetPath,
            identity = identity,
            isDirectory = false,
            tree = tree,
            trash = trash,
            retention = TrashRetention.IMMEDIATE,
            playbackStopper = RecordingPlaybackStopper(events),
        )

        assertEquals(listOf("stop:$targetPath", "delete:$targetPath"), events)
        assertEquals(listOf(targetPath), tree.deletedPaths)
        assertTrue(trash.moved.isEmpty())
    }

    @Test
    fun `未注入回收站时保持原有文件树删除`() = runBlocking {
        val events = mutableListOf<String>()
        val tree = FakeWebDeleteTree(emptyList(), events)

        deleteWebEntry(targetPath, identity, false, tree, null, TrashRetention.THIRTY_DAYS, null)

        assertEquals(listOf("delete:$targetPath"), events)
    }

    @Test
    fun `目标身份或类型变化时拒绝移入回收站`() {
        val events = mutableListOf<String>()
        val changedEntry = targetEntry().copy(identity = PrivateFileIdentity(99L, 99L))
        val tree = FakeWebDeleteTree(listOf(changedEntry), events)
        val trash = FakeWebDeleteTrash(TrashMoveResult(), events)

        assertThrows(FileTreeEntryChangedException::class.java) {
            runBlocking {
                deleteWebEntry(targetPath, identity, false, tree, trash, TrashRetention.FOURTEEN_DAYS, null)
            }
        }
        assertTrue(trash.moved.isEmpty())
        assertTrue(tree.deletedPaths.isEmpty())
        assertEquals(listOf("list:电影"), events)
    }

    @Test
    fun `回收站报告目标已变化时返回变化异常且不删除文件`() {
        val events = mutableListOf<String>()
        val tree = FakeWebDeleteTree(listOf(targetEntry()), events)
        val trash = FakeWebDeleteTrash(TrashMoveResult(changedTargets = setOf(targetPath)), events)

        assertThrows(FileTreeEntryChangedException::class.java) {
            runBlocking {
                deleteWebEntry(targetPath, identity, false, tree, trash, TrashRetention.FOURTEEN_DAYS, null)
            }
        }
        assertTrue(tree.deletedPaths.isEmpty())
    }

    @Test
    fun `回收站未成功且给出原因时抛出 IO 异常`() {
        val events = mutableListOf<String>()
        val tree = FakeWebDeleteTree(listOf(targetEntry()), events)
        val trash = FakeWebDeleteTrash(
            TrashMoveResult(failed = listOf(targetPath to "文件仍在导入或等待恢复")),
            events,
        )

        val error = assertThrows(IOException::class.java) {
            runBlocking {
                deleteWebEntry(targetPath, identity, false, tree, trash, TrashRetention.FOURTEEN_DAYS, null)
            }
        }
        assertEquals("文件仍在导入或等待恢复", error.message)
        assertTrue(tree.deletedPaths.isEmpty())
    }
}

private class RecordingPlaybackStopper(private val events: MutableList<String>) : PlaybackStopper {
    override suspend fun stopIfAffected(path: String) {
        events += "stop:$path"
    }
}

private class FakeWebDeleteTrash(
    private val result: TrashMoveResult,
    private val events: MutableList<String>,
) : TrashRepository {
    val moved = mutableListOf<List<FileTreeEntry>>()

    override fun observeEntries(): Flow<List<TrashEntry>> = flowOf(emptyList())
    override suspend fun moveToTrash(entries: List<FileTreeEntry>): TrashMoveResult {
        events += "trash"
        moved += entries
        return result
    }
    override suspend fun restore(id: String): OperationOutcome = error("unused")
    override suspend fun deletePermanently(id: String): OperationOutcome = error("unused")
    override suspend fun empty(): OperationOutcome = error("unused")
    override suspend fun purgeExpired(retentionDays: Int): Int = error("unused")
}

private class FakeWebDeleteTree(
    private val entries: List<FileTreeEntry>,
    private val events: MutableList<String>,
) : FileTreeRepository {
    val deletedPaths = mutableListOf<String>()

    override fun observeChanges(): Flow<Long> = flowOf(0L)
    override fun observeDirectory(path: String): Flow<List<FileTreeEntry>> = flowOf(entries)
    override suspend fun list(path: String): List<FileTreeEntry> {
        events += "list:$path"
        return entries
    }
    override suspend fun find(path: String): FileTreeEntry? = entries.firstOrNull { it.path == path }
    override suspend fun createDirectory(parent: String, name: String): FileTreeEntry = error("unused")
    override suspend fun rename(path: String, name: String): FileTreeEntry = error("unused")
    override suspend fun move(path: String, destination: String): FileTreeEntry = error("unused")
    override suspend fun delete(path: String, identity: PrivateFileIdentity, isDirectory: Boolean) {
        events += "delete:$path"
        deletedPaths += path
    }
    override suspend fun openForRead(path: String): File = error("unused")
    override suspend fun requireDirectory(path: String): File = error("unused")
    override suspend fun ensureMedia(path: String): Long = error("unused")
    override suspend fun matchingSubtitles(path: String): List<String> = emptyList()
    override fun notifyChanged() = Unit
}
