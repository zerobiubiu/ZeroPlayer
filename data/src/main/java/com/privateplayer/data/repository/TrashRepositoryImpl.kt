package com.privateplayer.data.repository

import android.system.OsConstants
import androidx.room.withTransaction
import com.privateplayer.core.common.di.IoDispatcher
import com.privateplayer.core.common.files.baseNameOf
import com.privateplayer.core.database.PrivatePlayerDatabase
import com.privateplayer.core.database.dao.ImportTaskDao
import com.privateplayer.core.database.dao.MediaDao
import com.privateplayer.core.database.dao.PlaybackHistoryDao
import com.privateplayer.core.database.dao.PlaylistDao
import com.privateplayer.core.database.dao.TrashEntryDao
import com.privateplayer.core.database.entity.TrashEntryEntity
import com.privateplayer.core.storage.PrivateStorage
import com.privateplayer.core.storage.deleteTree
import com.privateplayer.core.storage.hasIdentity
import com.privateplayer.core.storage.moveNoOverwrite
import com.privateplayer.core.storage.privateIdentity
import com.privateplayer.core.storage.resolveFileInMediaRoot
import com.privateplayer.domain.model.OperationOutcome
import com.privateplayer.domain.model.PrivateFileIdentity
import com.privateplayer.domain.model.TrashEntry
import com.privateplayer.domain.model.TrashMoveResult
import com.privateplayer.domain.repository.FileTreeEntry
import com.privateplayer.domain.repository.FileTreeEntryChangedException
import com.privateplayer.domain.repository.FileTreeRepository
import com.privateplayer.domain.repository.TrashRepository
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

/**
 * 私有回收站实现。
 *
 * 文件原子移动到 `files/.trash/<id>/payload`，媒体记录改为回收站路径但不删除，
 * 因此还原可保留播放进度、缩略图与外挂字幕绑定；只有彻底删除时才清理媒体记录与附属资源。
 */
@Singleton
class TrashRepositoryImpl @Inject constructor(
    private val database: PrivatePlayerDatabase,
    private val trashDao: TrashEntryDao,
    private val mediaDao: MediaDao,
    private val playbackHistoryDao: PlaybackHistoryDao,
    private val playlistDao: PlaylistDao,
    private val importTaskDao: ImportTaskDao,
    private val storage: PrivateStorage,
    private val fileTreeRepository: FileTreeRepository,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) : TrashRepository {

    override fun observeEntries(): Flow<List<TrashEntry>> =
        trashDao.observeEntries().map { list -> list.map { it.toDomain() } }

    override suspend fun moveToTrash(entries: List<FileTreeEntry>): TrashMoveResult = withContext(ioDispatcher) {
        if (entries.isEmpty()) return@withContext TrashMoveResult()
        val succeeded = mutableListOf<TrashEntry>()
        val failed = mutableListOf<Pair<String, String>>()
        val changed = mutableSetOf<String>()
        storage.withMediaTreeLock {
            storage.ensureTrashRoot()
            entries.forEach { entry ->
                try {
                    succeeded += moveEntryLocked(entry)
                } catch (error: FileTreeEntryChangedException) {
                    changed += entry.path
                    failed += entry.path to (error.message ?: "文件或文件夹已变化，请重新选择后再删除")
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    failed += entry.path to (error.message ?: "删除失败")
                }
            }
        }
        if (succeeded.isNotEmpty()) fileTreeRepository.notifyChanged()
        TrashMoveResult(succeeded, failed, changed)
    }

    private suspend fun moveEntryLocked(entry: FileTreeEntry): TrashEntry {
        require(entry.path.isNotEmpty()) { "不能删除根目录" }
        ensureNoPendingImport(entry.path)
        val source = try {
            storage.resolveMediaFile(entry.path)
        } catch (error: IllegalArgumentException) {
            throw FileTreeEntryChangedException(error)
        }
        val stat = storage.fileStat(source) ?: throw FileTreeEntryChangedException()
        val sameType = if (entry.isDirectory) {
            OsConstants.S_ISDIR(stat.st_mode)
        } else {
            OsConstants.S_ISREG(stat.st_mode)
        }
        if (!sameType || !stat.hasIdentity(entry.identity)) throw FileTreeEntryChangedException()
        val id = UUID.randomUUID().toString()
        val trashDir = resolveFileInMediaRoot(storage.trashRoot, id)
        val payload = File(trashDir, PAYLOAD_NAME)
        if (!trashDir.mkdirs()) throw IOException("无法创建回收站条目")
        val originalDb = storage.mediaRelativePath(entry.path)
        val trashRel = "${PrivateStorage.TRASH_DIR}/$id/$PAYLOAD_NAME"
        val sizeBytes = if (entry.isDirectory) storage.directoryBytes(source) else stat.st_size
        try {
            moveNoOverwrite(source, payload)
            try {
                database.withTransaction {
                    trashDao.insert(
                        TrashEntryEntity(
                            id = id,
                            name = entry.name,
                            originalPath = entry.path,
                            isDirectory = entry.isDirectory,
                            sizeBytes = sizeBytes,
                            deletedAt = System.currentTimeMillis(),
                        ),
                    )
                    val now = System.currentTimeMillis()
                    if (entry.isDirectory) {
                        val oldPrefix = "$originalDb/"
                        mediaDao.applyTrashPrefixMove(oldPrefix, prefixEndOf(oldPrefix), "$trashRel/", now)
                    } else {
                        mediaDao.applyTrashFileMove(originalDb, trashRel, now)
                    }
                }
            } catch (error: Throwable) {
                runCatching {
                    if (Files.exists(payload.toPath(), LinkOption.NOFOLLOW_LINKS) &&
                        !Files.exists(source.toPath(), LinkOption.NOFOLLOW_LINKS)
                    ) {
                        moveNoOverwrite(payload, source)
                    }
                    cleanupTrashDir(trashDir)
                }
                throw error
            }
        } catch (error: Throwable) {
            cleanupTrashDir(trashDir)
            throw error
        }
        return TrashEntry(
            id = id,
            name = entry.name,
            originalPath = entry.path,
            isDirectory = entry.isDirectory,
            sizeBytes = sizeBytes,
            deletedAt = System.currentTimeMillis(),
        )
    }

    override suspend fun restore(id: String): OperationOutcome = withContext(ioDispatcher) {
        try {
            val outcome: OperationOutcome = storage.withMediaTreeLock {
                storage.ensureLayout()
                val entity = trashDao.findById(id) ?: return@withMediaTreeLock OperationOutcome.Failure("回收站项目不存在")
                val payload = resolvePayload(id)
                if (!Files.exists(payload.toPath(), LinkOption.NOFOLLOW_LINKS)) {
                    return@withMediaTreeLock OperationOutcome.Failure("回收站文件已丢失")
                }
                val target = storage.resolveMediaFile(entity.originalPath)
                if (Files.exists(target.toPath(), LinkOption.NOFOLLOW_LINKS)) {
                    return@withMediaTreeLock OperationOutcome.Failure("原位置已有同名项目")
                }
                val parentPath = entity.originalPath.substringBeforeLast('/', "")
                if (parentPath.isNotEmpty()) {
                    val parent = storage.resolveMediaFile(parentPath)
                    Files.createDirectories(parent.toPath())
                }
                moveNoOverwrite(payload, target)
                try {
                    database.withTransaction {
                        val now = System.currentTimeMillis()
                        val trashRel = "${PrivateStorage.TRASH_DIR}/$id/$PAYLOAD_NAME"
                        val originalDb = storage.mediaRelativePath(entity.originalPath)
                        if (entity.isDirectory) {
                            val oldPrefix = "$trashRel/"
                            mediaDao.applyTrashPrefixMove(oldPrefix, prefixEndOf(oldPrefix), "$originalDb/", now)
                        } else {
                            mediaDao.applyTrashFileMove(trashRel, originalDb, now)
                        }
                        trashDao.deleteById(id)
                    }
                } catch (error: Throwable) {
                    runCatching {
                        if (Files.exists(target.toPath(), LinkOption.NOFOLLOW_LINKS) &&
                            !Files.exists(payload.toPath(), LinkOption.NOFOLLOW_LINKS)
                        ) {
                            moveNoOverwrite(target, payload)
                        }
                    }
                    throw error
                }
                cleanupTrashDir(File(storage.trashRoot, id))
                OperationOutcome.Success
            }
            if (outcome is OperationOutcome.Success) fileTreeRepository.notifyChanged()
            outcome
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            OperationOutcome.Failure(error.message ?: "无法还原")
        }
    }

    override suspend fun deletePermanently(id: String): OperationOutcome = withContext(ioDispatcher) {
        try {
            val outcome: OperationOutcome = storage.withMediaTreeLock {
                val entity = trashDao.findById(id) ?: return@withMediaTreeLock OperationOutcome.Failure("回收站项目不存在")
                val payload = resolvePayload(id)
                val trashRel = "${PrivateStorage.TRASH_DIR}/$id/$PAYLOAD_NAME"
                val prefix = "$trashRel/"
                val records = mediaDao.findInTreeRange(trashRel, prefix, prefixEndOf(prefix))
                database.withTransaction {
                    records.map { it.id }.chunked(SQL_BATCH_SIZE).forEach { chunk ->
                        playbackHistoryDao.deleteForMediaIds(chunk)
                        playlistDao.removeMediaFromAll(chunk)
                        mediaDao.deleteByIds(chunk)
                    }
                    trashDao.deleteById(entity.id)
                }
                if (Files.exists(payload.toPath(), LinkOption.NOFOLLOW_LINKS)) {
                    deleteTree(payload.toPath())
                }
                cleanupTrashDir(File(storage.trashRoot, id))
                records.forEach { storage.deleteSubtitleDir(it.id) }
                records.mapNotNull { it.thumbnailPath }.distinct().forEach { thumbnail ->
                    if (mediaDao.countByThumbnailPath(thumbnail) == 0) storage.deleteCacheFile(thumbnail)
                }
                OperationOutcome.Success
            }
            if (outcome is OperationOutcome.Success) fileTreeRepository.notifyChanged()
            outcome
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            OperationOutcome.Failure(error.message ?: "无法彻底删除")
        }
    }

    override suspend fun empty(): OperationOutcome = withContext(ioDispatcher) {
        val entries = trashDao.findAll()
        var failed = 0
        entries.forEach { entry ->
            when (deletePermanently(entry.id)) {
                is OperationOutcome.Success -> Unit
                is OperationOutcome.Failure -> failed++
            }
        }
        if (failed == 0) OperationOutcome.Success else OperationOutcome.Failure("有 $failed 项未能彻底删除")
    }

    override suspend fun purgeExpired(retentionDays: Int): Int = withContext(ioDispatcher) {
        val cutoff = System.currentTimeMillis() - retentionDays.coerceAtLeast(0) * DAY_MILLIS
        val expired = trashDao.findAll().filter { it.deletedAt <= cutoff }
        var purged = 0
        expired.forEach { entry ->
            if (deletePermanently(entry.id) is OperationOutcome.Success) purged++
        }
        purged
    }

    private suspend fun ensureNoPendingImport(path: String) {
        val prefix = "$path/"
        importTaskDao.findNonTerminal().forEach { task ->
            val target = task.targetFileName
            if (target == path || target.startsWith(prefix)) {
                throw IOException("文件仍在导入或等待恢复，请先处理导入任务")
            }
        }
    }

    private fun resolvePayload(id: String): File =
        resolveFileInMediaRoot(storage.trashRoot, "$id/$PAYLOAD_NAME")

    private fun cleanupTrashDir(directory: File) {
        if (Files.exists(directory.toPath(), LinkOption.NOFOLLOW_LINKS)) {
            runCatching { deleteTree(directory.toPath()) }
        }
    }

    private fun TrashEntryEntity.toDomain() = TrashEntry(
        id = id,
        name = name,
        originalPath = originalPath,
        isDirectory = isDirectory,
        sizeBytes = sizeBytes,
        deletedAt = deletedAt,
    )

    private companion object {
        const val PAYLOAD_NAME = "payload"
        const val DAY_MILLIS = 24L * 60 * 60 * 1000
        const val SQL_BATCH_SIZE = 500
    }
}
