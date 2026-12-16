package com.privateplayer.media

import android.content.Context
import android.system.Os
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.privateplayer.core.database.PrivatePlayerDatabase
import com.privateplayer.core.database.entity.MediaEntity
import com.privateplayer.core.database.entity.TrashEntryEntity
import com.privateplayer.core.storage.PrivateStorage
import com.privateplayer.core.storage.privateIdentity
import com.privateplayer.data.repository.TrashRepositoryImpl
import com.privateplayer.domain.model.OperationOutcome
import com.privateplayer.domain.model.PrivateFileIdentity
import com.privateplayer.domain.repository.FileTreeEntry
import com.privateplayer.domain.repository.FileTreeRepository
import java.io.File
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 真实 Room + PrivateStorage 的回收站仓储验收：文件与媒体路径必须同事务一致。
 *
 * 这些用例必须运行在设备/模拟器上，不能在 JVM 里用替身替代（回收站依赖 Os.lstat 身份校验与 Room 事务）。
 */
@RunWith(AndroidJUnit4::class)
class TrashRepositoryInstrumentedTest {

    private lateinit var context: Context
    private lateinit var database: PrivatePlayerDatabase
    private lateinit var storage: PrivateStorage
    private lateinit var repository: TrashRepositoryImpl
    private val treeChanges = AtomicInteger(0)

    @Before
    fun setUp() {
        context = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext
        database = Room.inMemoryDatabaseBuilder(context, PrivatePlayerDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        storage = PrivateStorage(context)
        check(storage.ensureLayout())
        repository = TrashRepositoryImpl(
            database = database,
            trashDao = database.trashEntryDao(),
            mediaDao = database.mediaDao(),
            playbackHistoryDao = database.playbackHistoryDao(),
            playlistDao = database.playlistDao(),
            importTaskDao = database.importTaskDao(),
            storage = storage,
            fileTreeRepository = object : FileTreeRepository {
                override fun observeChanges(): Flow<Long> = flowOf(0L)
                override fun observeDirectory(path: String): Flow<List<FileTreeEntry>> = flowOf(emptyList())
                override suspend fun list(path: String): List<FileTreeEntry> = emptyList()
                override suspend fun find(path: String): FileTreeEntry? = null
                override suspend fun createDirectory(parent: String, name: String): FileTreeEntry = error("未使用")
                override suspend fun rename(path: String, name: String): FileTreeEntry = error("未使用")
                override suspend fun move(path: String, destination: String): FileTreeEntry = error("未使用")
                override suspend fun delete(path: String, identity: PrivateFileIdentity, isDirectory: Boolean) = Unit
                override suspend fun openForRead(path: String): File = error("未使用")
                override suspend fun requireDirectory(path: String): File = error("未使用")
                override suspend fun ensureMedia(path: String): Long = error("未使用")
                override suspend fun matchingSubtitles(path: String): List<String> = emptyList()
                override fun notifyChanged() {
                    treeChanges.incrementAndGet()
                }
            },
            ioDispatcher = Dispatchers.IO,
        )
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun singleFileMoveRestoreAndTargetCollisionGuard() = runBlocking {
        val name = "trash-single-${UUID.randomUUID()}.mp4"
        val file = File(storage.mediaRoot, name).apply { writeText("payload") }
        val mediaId = insertMedia("media/$name", name)
        val entry = fileTreeEntry(file, name, mediaId)
        var trashId: String? = null
        try {
            val result = repository.moveToTrash(listOf(entry))
            assertEquals(1, result.succeeded.size)
            assertTrue(result.failed.isEmpty())
            trashId = result.succeeded.single().id
            val payload = File(storage.trashRoot, "$trashId/payload")
            assertFalse(file.exists())
            assertTrue(payload.isFile)
            assertEquals("payload", payload.readText())

            val trashedMedia = requireNotNull(database.mediaDao().findById(mediaId))
            assertEquals(".trash/$trashId/payload", trashedMedia.relativePath)
            assertEquals(5000L, trashedMedia.playbackPositionMs)
            assertNotNull(database.trashEntryDao().findById(trashId))
            assertTrue(treeChanges.get() > 0)

            // 原位置出现同名项时禁止覆盖。
            file.writeText("new-file")
            assertTrue(repository.restore(trashId) is OperationOutcome.Failure)
            assertEquals("new-file", file.readText())
            assertTrue(payload.isFile)
            assertNotNull(database.trashEntryDao().findById(trashId))

            file.delete()
            assertTrue(repository.restore(trashId) is OperationOutcome.Success)
            assertTrue(file.isFile)
            assertEquals("payload", file.readText())
            assertEquals("media/$name", requireNotNull(database.mediaDao().findById(mediaId)).relativePath)
            assertNull(database.trashEntryDao().findById(trashId))
            assertFalse(payload.exists())
        } finally {
            file.delete()
            trashId?.let { runCatching { repository.deletePermanently(it) } }
        }
    }

    @Test
    fun directoryMoveAndRestoreKeepsNestedMediaPathConsistent() = runBlocking {
        val folderName = "trash-dir-${UUID.randomUUID()}"
        val folder = File(storage.mediaRoot, folderName).apply { check(mkdirs()) }
        val nested = File(folder, "nested").apply { check(mkdirs()) }
        val nestedFile = File(nested, "clip.mp4").apply { writeText("dir-payload") }
        val mediaId = insertMedia("media/$folderName/nested/clip.mp4", "clip.mp4")
        val entry = fileTreeEntry(folder, folderName, null)
        var trashId: String? = null
        try {
            val result = repository.moveToTrash(listOf(entry))
            assertEquals(1, result.succeeded.size)
            trashId = result.succeeded.single().id
            assertFalse(folder.exists())
            val payloadFile = File(storage.trashRoot, "$trashId/payload/nested/clip.mp4")
            assertTrue(payloadFile.isFile)
            assertEquals("dir-payload", payloadFile.readText())
            assertEquals(
                ".trash/$trashId/payload/nested/clip.mp4",
                requireNotNull(database.mediaDao().findById(mediaId)).relativePath,
            )

            assertTrue(repository.restore(trashId) is OperationOutcome.Success)
            assertTrue(nestedFile.isFile)
            assertEquals("dir-payload", nestedFile.readText())
            assertEquals(
                "media/$folderName/nested/clip.mp4",
                requireNotNull(database.mediaDao().findById(mediaId)).relativePath,
            )
            assertNull(database.trashEntryDao().findById(trashId))
        } finally {
            folder.deleteRecursively()
            trashId?.let { runCatching { repository.deletePermanently(it) } }
        }
    }

    @Test
    fun purgeExpiredDeletesOnlyOldEntriesAndTheirMediaRecords() = runBlocking {
        val now = System.currentTimeMillis()
        val oldId = "old-${UUID.randomUUID()}"
        val activeId = "active-${UUID.randomUUID()}"
        val oldPayload = createPayload(oldId, "old")
        val activePayload = createPayload(activeId, "active")
        val oldMediaId = insertMedia(".trash/$oldId/payload", "old.mp4")
        database.trashEntryDao().insert(
            TrashEntryEntity(
                id = oldId,
                name = "old.mp4",
                originalPath = "old.mp4",
                isDirectory = false,
                sizeBytes = 3,
                deletedAt = now - 10L * 24 * 60 * 60 * 1000,
            ),
        )
        database.trashEntryDao().insert(
            TrashEntryEntity(
                id = activeId,
                name = "active.mp4",
                originalPath = "active.mp4",
                isDirectory = false,
                sizeBytes = 6,
                deletedAt = now,
            ),
        )
        try {
            assertEquals(1, repository.purgeExpired(7))
            assertFalse(oldPayload.exists())
            assertNull(database.trashEntryDao().findById(oldId))
            assertNull(database.mediaDao().findById(oldMediaId))
            assertTrue(activePayload.exists())
            assertNotNull(database.trashEntryDao().findById(activeId))
        } finally {
            oldPayload.parentFile?.deleteRecursively()
            activePayload.parentFile?.deleteRecursively()
        }
    }

    @Test
    fun deletePermanentlyRemovesPayloadAndMediaRecord() = runBlocking {
        val name = "trash-delete-${UUID.randomUUID()}.mp4"
        val file = File(storage.mediaRoot, name).apply { writeText("delete-me") }
        val mediaId = insertMedia("media/$name", name)
        val entry = fileTreeEntry(file, name, mediaId)
        val trashId = repository.moveToTrash(listOf(entry)).succeeded.single().id
        val payload = File(storage.trashRoot, "$trashId/payload")
        try {
            assertTrue(repository.deletePermanently(trashId) is OperationOutcome.Success)
            assertFalse(payload.exists())
            assertNull(database.trashEntryDao().findById(trashId))
            assertNull(database.mediaDao().findById(mediaId))
        } finally {
            file.delete()
            payload.parentFile?.deleteRecursively()
        }
    }

    private suspend fun insertMedia(relativePath: String, fileName: String): Long =
        database.mediaDao().insert(
            MediaEntity(
                displayName = fileName.substringBeforeLast('.'),
                fileName = fileName,
                relativePath = relativePath,
                folderId = null,
                mimeType = "video/mp4",
                sizeBytes = 4,
                durationMs = 60_000L,
                width = 1280,
                height = 720,
                videoCodec = null,
                audioCodec = null,
                bitrate = null,
                audioTrackCount = 0,
                subtitleTrackCount = 0,
                fingerprint = "test-${UUID.randomUUID()}",
                thumbnailPath = null,
                isFavorite = false,
                addedAt = 1L,
                updatedAt = 1L,
                lastPlayedAt = 1L,
                playbackPositionMs = 5_000L,
                playedDurationMs = 5_000L,
                playCount = 1,
            ),
        )

    private fun fileTreeEntry(file: File, path: String, mediaId: Long?): FileTreeEntry =
        FileTreeEntry(
            name = file.name,
            path = path,
            isDirectory = file.isDirectory,
            identity = Os.lstat(file.path).privateIdentity,
            sizeBytes = if (file.isDirectory) 0L else file.length(),
            modifiedAt = file.lastModified(),
            mediaId = mediaId,
            isVideo = file.isFile && file.extension.equals("mp4", ignoreCase = true),
        )

    private fun createPayload(id: String, content: String): File =
        File(storage.trashRoot, "$id/payload").apply {
            parentFile?.mkdirs()
            writeText(content)
        }
}
