package com.privateplayer.data.repository

import com.privateplayer.core.common.di.IoDispatcher
import com.privateplayer.core.common.files.sanitizeFileName
import com.privateplayer.core.database.dao.ImportTaskDao
import com.privateplayer.core.database.dao.FolderDao
import com.privateplayer.core.database.dao.PlaybackHistoryDao
import com.privateplayer.core.database.dao.PlaylistDao
import com.privateplayer.core.database.entity.FolderEntity
import com.privateplayer.core.database.entity.PlaybackHistoryEntity
import com.privateplayer.core.database.entity.PlaylistEntity
import com.privateplayer.core.database.entity.PlaylistItemEntity
import com.privateplayer.core.storage.PrivateStorage
import com.privateplayer.data.importer.LOCAL_IMPORT_DIRECTORY
import com.privateplayer.data.importer.WEB_UPLOAD_DIRECTORY
import com.privateplayer.data.mapper.toDomain
import com.privateplayer.data.webupload.WebUploadJournal
import com.privateplayer.domain.model.Folder
import com.privateplayer.domain.model.ImportTaskState
import com.privateplayer.domain.model.Media
import com.privateplayer.domain.model.OperationOutcome
import com.privateplayer.domain.model.PlaybackRecord
import com.privateplayer.domain.model.Playlist
import com.privateplayer.domain.model.StorageUsage
import com.privateplayer.domain.repository.FileTreeRepository
import com.privateplayer.domain.repository.FolderRepository
import com.privateplayer.domain.repository.PlaybackHistoryRepository
import java.io.File
import java.io.IOException
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.attribute.BasicFileAttributes
import java.util.UUID
import com.privateplayer.domain.repository.ImageMemoryCacheCleaner
import com.privateplayer.domain.repository.PlaylistRepository
import com.privateplayer.domain.repository.StorageRepository
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext

@Singleton
class FolderRepositoryImpl @Inject constructor(
    private val folderDao: FolderDao,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) : FolderRepository {

    override fun observeFolders(): Flow<List<Folder>> =
        folderDao.observeFolders().map { list -> list.map { it.toDomain() } }

    override fun observeUnfiled(): Flow<com.privateplayer.domain.model.UnfiledBucket> =
        folderDao.observeUnfiled().map { summary ->
            com.privateplayer.domain.model.UnfiledBucket(
                mediaCount = summary.mediaCount,
                coverThumbnailPath = summary.coverThumbnailPath,
            )
        }

    override fun observeFolder(id: Long): Flow<Folder?> = folderDao.observeById(id).map { entity ->
        entity?.let {
            Folder(
                id = it.id,
                name = it.name,
                createdAt = it.createdAt,
                mediaCount = 0,
                coverThumbnailPath = null,
            )
        }
    }

    override suspend fun createFolder(name: String): Result<Long> = withContext(ioDispatcher) {
        val trimmed = sanitizeFileName(name.trim())
        if (trimmed.isEmpty()) return@withContext Result.failure(IllegalArgumentException("文件夹名称不能为空"))
        if (folderDao.countByName(trimmed) > 0) {
            return@withContext Result.failure(IllegalArgumentException("已存在同名文件夹"))
        }
        val id = folderDao.insert(
            FolderEntity(
                name = trimmed,
                createdAt = System.currentTimeMillis(),
            ),
        )
        Result.success(id)
    }

    override suspend fun renameFolder(id: Long, newName: String): OperationOutcome =
        withContext(ioDispatcher) {
            val trimmed = sanitizeFileName(newName.trim())
            if (trimmed.isEmpty()) return@withContext OperationOutcome.Failure("文件夹名称不能为空")
            if (folderDao.countByName(trimmed, excludeId = id) > 0) {
                return@withContext OperationOutcome.Failure("已存在同名文件夹")
            }
            folderDao.rename(id, trimmed)
            OperationOutcome.Success
        }

    override suspend fun deleteFolder(id: Long): OperationOutcome = withContext(ioDispatcher) {
        // 只解除归档关系，绝不删除视频文件。
        folderDao.detachMedia(id)
        folderDao.deleteById(id)
        OperationOutcome.Success
    }
}

@Singleton
class PlaylistRepositoryImpl @Inject constructor(
    private val playlistDao: PlaylistDao,
    private val folderDao: FolderDao,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) : PlaylistRepository {

    override fun observePlaylists(): Flow<List<Playlist>> =
        playlistDao.observePlaylists().map { list -> list.map { it.toDomain() } }

    override fun observePlaylistMedia(playlistId: Long): Flow<List<Media>> =
        combine(playlistDao.observeMedia(playlistId), folderDao.observeNames()) { entities, folders ->
            val names = folders.associate { it.id to it.name }
            entities.map { entity -> toMedia(entity, names[entity.folderId]) }
        }

    override suspend fun createPlaylist(name: String): Result<Long> = withContext(ioDispatcher) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return@withContext Result.failure(IllegalArgumentException("播放列表名称不能为空"))
        val now = System.currentTimeMillis()
        val id = playlistDao.insertPlaylist(
            PlaylistEntity(
                name = trimmed,
                description = null,
                createdAt = now,
                updatedAt = now,
            ),
        )
        Result.success(id)
    }

    override suspend fun renamePlaylist(id: Long, newName: String): OperationOutcome =
        withContext(ioDispatcher) {
            val trimmed = newName.trim()
            if (trimmed.isEmpty()) return@withContext OperationOutcome.Failure("播放列表名称不能为空")
            playlistDao.rename(id, trimmed, System.currentTimeMillis())
            OperationOutcome.Success
        }

    override suspend fun deletePlaylist(id: Long): OperationOutcome = withContext(ioDispatcher) {
        playlistDao.deleteItems(id)
        playlistDao.deleteById(id)
        OperationOutcome.Success
    }

    override suspend fun addToPlaylist(playlistId: Long, mediaIds: List<Long>): OperationOutcome =
        withContext(ioDispatcher) {
            var position = playlistDao.maxPosition(playlistId) + 1
            val now = System.currentTimeMillis()
            mediaIds.forEach { mediaId ->
                playlistDao.insertItem(
                    PlaylistItemEntity(
                        playlistId = playlistId,
                        mediaId = mediaId,
                        position = position,
                        addedAt = now,
                    ),
                )
                position++
            }
            OperationOutcome.Success
        }

    override suspend fun removeFromPlaylist(playlistId: Long, mediaId: Long): OperationOutcome =
        withContext(ioDispatcher) {
            playlistDao.removeItem(playlistId, mediaId)
            OperationOutcome.Success
        }

    private fun toMedia(
        entity: com.privateplayer.core.database.entity.MediaEntity,
        folderName: String?,
    ): Media = entity.toDomain(folderName)
}

@Singleton
class PlaybackHistoryRepositoryImpl @Inject constructor(
    private val playbackHistoryDao: PlaybackHistoryDao,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) : PlaybackHistoryRepository {

    override fun observeRecent(limit: Int): Flow<List<PlaybackRecord>> =
        playbackHistoryDao.observeRecent(limit).map { list -> list.map { it.toDomain() } }

    override suspend fun record(record: PlaybackRecord) = withContext(ioDispatcher) {
        playbackHistoryDao.insert(
            PlaybackHistoryEntity(
                mediaId = record.mediaId,
                playedAt = record.playedAt,
                positionMs = record.positionMs,
                durationMs = record.durationMs,
            ),
        )
        Unit
    }

    override suspend fun clear() = withContext(ioDispatcher) {
        playbackHistoryDao.clear()
    }
}

@Singleton
class StorageRepositoryImpl @Inject constructor(
    private val mediaDao: com.privateplayer.core.database.dao.MediaDao,
    private val importTaskDao: ImportTaskDao,
    private val fileTreeRepository: FileTreeRepository,
    private val storage: PrivateStorage,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    private val imageMemoryCacheCleaner: ImageMemoryCacheCleaner = ImageMemoryCacheCleaner {},
) : StorageRepository {
    private val refresh = MutableStateFlow(0L)


    override fun observeUsage(): Flow<StorageUsage> =
        combine(
            mediaDao.observeTotalCount().distinctUntilChanged(),
            fileTreeRepository.observeChanges().conflate(),
            refresh,
        ) { count, _, _ ->
            // 首次进入设置页时目录可能尚未创建，先补齐布局再统计。
            // 展示用容量统计不持有全局文件树互斥锁，避免与文件读写和导入提交争锁（directoryBytes 已忽略并发消失条目）。
            storage.ensureLayout()
            fileTreeRepository.requireDirectory("")
            val mediaBytes = storage.directoryBytes(storage.mediaRoot)
            val sizes = storageUsageSizes(
                thumbnailsRoot = storage.thumbnailsRoot,
                subtitleUtf8CacheRoot = storage.subtitleUtf8CacheRoot,
                temporaryRoot = storage.temporaryRoot,
                importStagingRoot = storage.absoluteFile(LOCAL_IMPORT_DIRECTORY),
                webUploadsRoot = storage.absoluteFile(WEB_UPLOAD_DIRECTORY),
                measure = storage::directoryBytes,
            )
            StorageUsage(
                mediaBytes = mediaBytes,
                thumbnailBytes = sizes.thumbnailBytes,
                temporaryBytes = sizes.temporaryBytes,
                freeBytes = storage.freeBytes(),
                mediaCount = count,
            )
        }.conflate().flowOn(ioDispatcher)

    override fun observeFreeBytes(): Flow<Long> =
        combine(fileTreeRepository.observeChanges().conflate(), refresh) { _, _ ->
            storage.freeBytes()
        }.distinctUntilChanged().flowOn(ioDispatcher)

    override suspend fun clearThumbnailCache(): OperationOutcome = withContext(ioDispatcher) {
        val result = try {
            storage.clearDirectory(storage.thumbnailsRoot)
            storage.clearDirectory(storage.subtitleUtf8CacheRoot)
            runCatching { imageMemoryCacheCleaner.clear() }
            OperationOutcome.Success
        } catch (_: IOException) {
            OperationOutcome.Failure("部分缩略图缓存无法清理")
        }
        refresh.update { it + 1 }
        result
    }

    override suspend fun clearTemporaryFiles(): OperationOutcome = withContext(ioDispatcher) {
        if (!storage.ensureLayout()) return@withContext OperationOutcome.Failure("无法打开临时目录")
        val temporaryRoot = storage.temporaryRoot.toPath().toAbsolutePath().normalize()
        if (!Files.isDirectory(temporaryRoot, LinkOption.NOFOLLOW_LINKS)) {
            return@withContext OperationOutcome.Failure("临时目录不可用")
        }
        val importStagingRoot = storage.absoluteFile(LOCAL_IMPORT_DIRECTORY).toPath().toAbsolutePath().normalize()
        val webUploadsRoot = storage.absoluteFile(WEB_UPLOAD_DIRECTORY).toPath().toAbsolutePath().normalize()
        val pendingPaths = importTaskDao.findNonTerminal().map { it.tempRelativePath }
        val protectedTemporary = protectedStagingPaths(
            root = temporaryRoot,
            relativePaths = pendingPaths,
            prefix = "${PrivateStorage.TEMPORARY_DIR}/",
            resolve = { storage.absoluteCacheFile(it).toPath() },
        )
        val protectedImportStaging = protectedStagingPaths(
            root = importStagingRoot,
            relativePaths = pendingPaths,
            prefix = "$LOCAL_IMPORT_DIRECTORY/",
            resolve = { storage.absoluteFile(it).toPath() },
        )
        val protectedWebUploads = protectedStagingPaths(
            root = webUploadsRoot,
            relativePaths = pendingPaths,
            prefix = "$WEB_UPLOAD_DIRECTORY/",
            resolve = { storage.absoluteFile(it).toPath() },
        ) + protectedActiveWebUploadPaths(webUploadsRoot, WebUploadJournal.activeUploadIds())
        var cleared = clearDirectoryWithProtection(temporaryRoot, protectedTemporary)
        if (!clearDirectoryWithProtection(importStagingRoot, protectedImportStaging)) cleared = false
        if (!clearDirectoryWithProtection(webUploadsRoot, protectedWebUploads)) cleared = false
        refresh.update { it + 1 }
        if (!cleared) return@withContext OperationOutcome.Failure("部分临时文件无法清理")
        OperationOutcome.Success
    }
}

internal data class StorageUsageSizes(
    val thumbnailBytes: Long,
    val temporaryBytes: Long,
)

internal fun storageUsageSizes(
    thumbnailsRoot: File,
    subtitleUtf8CacheRoot: File,
    temporaryRoot: File,
    importStagingRoot: File,
    webUploadsRoot: File,
    measure: (File) -> Long,
): StorageUsageSizes = StorageUsageSizes(
    thumbnailBytes = measure(thumbnailsRoot) + measure(subtitleUtf8CacheRoot),
    temporaryBytes = measure(temporaryRoot) + measure(importStagingRoot) + measure(webUploadsRoot),
)

/** 仅纳入对应暂存目录内、以指定前缀开头的任务暂存路径，并保护完成标记 `.ready`。 */
internal fun protectedStagingPaths(
    root: Path,
    relativePaths: Iterable<String>,
    prefix: String,
    resolve: (String) -> Path,
): Set<Path> {
    val normalizedRoot = root.toAbsolutePath().normalize()
    val result = linkedSetOf<Path>()
    relativePaths.forEach { relative ->
        if (!relative.startsWith(prefix)) return@forEach
        val base = resolve(relative).toAbsolutePath().normalize()
        val ready = base.resolveSibling("${base.fileName}.ready")
        if (base.startsWith(normalizedRoot)) result.add(base)
        if (ready.startsWith(normalizedRoot)) result.add(ready)
    }
    return result
}

/** 正在接收、尚未入库的网页上传只有日志与 `.part`，同样不能被临时清理删除。 */
internal fun protectedActiveWebUploadPaths(root: Path, activeIds: Set<String>): Set<Path> {
    val normalizedRoot = root.toAbsolutePath().normalize()
    val result = linkedSetOf<Path>()
    activeIds.forEach { id ->
        if (runCatching { UUID.fromString(id).toString() }.getOrNull() != id) return@forEach
        listOf("$id.part", "$id.part.ready", "$id.json", "$id.json.tmp").forEach { name ->
            val path = normalizedRoot.resolve(name).normalize()
            if (path.startsWith(normalizedRoot)) result.add(path)
        }
    }
    return result
}

/** 清理目录内容但保留目录本身及受保护路径（含其父目录）；不存在视为成功，非目录视为失败。 */
internal fun clearDirectoryWithProtection(root: Path, protected: Set<Path>): Boolean {
    val normalizedRoot = root.toAbsolutePath().normalize()
    if (Files.notExists(normalizedRoot, LinkOption.NOFOLLOW_LINKS)) return true
    if (!Files.isDirectory(normalizedRoot, LinkOption.NOFOLLOW_LINKS)) return false
    val guarded = protected
        .map { it.toAbsolutePath().normalize() }
        .filterTo(linkedSetOf()) { it.startsWith(normalizedRoot) }
    var failed = false
    try {
        Files.walkFileTree(normalizedRoot, object : SimpleFileVisitor<Path>() {
            override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult {
                if (guarded.none { it.startsWith(file) }) {
                    try {
                        Files.deleteIfExists(file)
                    } catch (_: IOException) {
                        failed = true
                    }
                }
                return FileVisitResult.CONTINUE
            }

            override fun visitFileFailed(file: Path, error: IOException): FileVisitResult {
                failed = true
                return FileVisitResult.CONTINUE
            }

            override fun postVisitDirectory(dir: Path, error: IOException?): FileVisitResult {
                if (error != null) failed = true
                if (dir != normalizedRoot && guarded.none { it.startsWith(dir) }) {
                    try {
                        Files.deleteIfExists(dir)
                    } catch (_: IOException) {
                        failed = true
                    }
                }
                return FileVisitResult.CONTINUE
            }
        })
    } catch (_: IOException) {
        failed = true
    }
    return !failed
}
