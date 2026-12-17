package com.privateplayer.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.RawQuery
import androidx.room.Update
import androidx.sqlite.db.SupportSQLiteQuery
import com.privateplayer.core.database.entity.ImportTaskEntity
import com.privateplayer.core.database.entity.MediaEntity
import kotlinx.coroutines.flow.Flow

/** 首页子文件夹封面聚合所需的轻量媒体投影，避免读取整行实体。 */
data class FolderMediaRow(
    val relativePath: String,
    val sizeBytes: Long,
    val thumbnailPath: String?,
    val sortTime: Long,
)

/**
 * 媒体表访问。
 *
 * 列表页通过 [observeQuery] 接收动态 SQL（搜索 / 排序 / 筛选组合），
 * 其余场景使用语义明确的固定查询，避免把业务规则散落在 SQL 字符串里。
 */
@Dao
interface MediaDao {

    @Query("SELECT * FROM media WHERE relativePath NOT LIKE '.trash/%' ORDER BY addedAt DESC LIMIT :limit")
    fun observeRecentlyAdded(limit: Int): Flow<List<MediaEntity>>

    @Query("SELECT * FROM media WHERE lastPlayedAt IS NOT NULL AND relativePath NOT LIKE '.trash/%' ORDER BY lastPlayedAt DESC LIMIT :limit")
    fun observeRecentlyPlayed(limit: Int): Flow<List<MediaEntity>>

    @Query("SELECT * FROM media WHERE isFavorite = 1 AND relativePath NOT LIKE '.trash/%' ORDER BY addedAt DESC LIMIT :limit")
    fun observeFavorites(limit: Int): Flow<List<MediaEntity>>

    @Query("SELECT * FROM media WHERE id = :id")
    fun observeById(id: Long): Flow<MediaEntity?>

    @Query("SELECT * FROM media WHERE id = :id")
    suspend fun findById(id: Long): MediaEntity?

    @Query("SELECT * FROM media WHERE id IN (:ids)")
    suspend fun findByIds(ids: List<Long>): List<MediaEntity>

    @Query("SELECT * FROM media WHERE relativePath = :relativePath LIMIT 1")
    suspend fun findByRelativePath(relativePath: String): MediaEntity?

    /** 用于触发文件树刷新；Room 在媒体表变更后重新执行查询。 */
    @Query("SELECT COUNT(*) FROM media")
    fun observeTreeChanges(): Flow<Int>

    /** 走 relativePath 唯一 B-Tree 索引的范围查询（prefix = "$directory/", prefixEnd = "${directory}0"）。 */
    @Query(
        """
        SELECT * FROM media
        WHERE relativePath >= :prefix
          AND relativePath < :prefixEnd
          AND instr(substr(relativePath, length(:prefix) + 1), '/') = 0
        """,
    )
    suspend fun findDirectChildrenRange(prefix: String, prefixEnd: String): List<MediaEntity>

    /** 轻量读取指定目录树下的全部视频元数据，供首页直接子文件夹汇总封面与大小，不扫描磁盘。 */
    @Query(
        """
        SELECT relativePath, sizeBytes, thumbnailPath, COALESCE(lastPlayedAt, addedAt) AS sortTime
        FROM media
        WHERE relativePath >= :prefix AND relativePath < :prefixEnd
        ORDER BY sortTime DESC
        """,
    )
    suspend fun listSubtreePreviewRows(prefix: String, prefixEnd: String): List<FolderMediaRow>

    /** 仅观测指定目录的直接子视频记录变更（如播放进度更新），避免触发全目录磁盘 lstat。 */
    @Query(
        """
        SELECT * FROM media
        WHERE relativePath >= :prefix
          AND relativePath < :prefixEnd
          AND instr(substr(relativePath, length(:prefix) + 1), '/') = 0
        """,
    )
    fun observeDirectChildrenRange(prefix: String, prefixEnd: String): Flow<List<MediaEntity>>

    @Query(
        """
        SELECT * FROM media
        WHERE relativePath = :path
           OR (relativePath >= :prefix AND relativePath < :prefixEnd)
        """,
    )
    suspend fun findInTreeRange(path: String, prefix: String, prefixEnd: String): List<MediaEntity>

    @Query(
        """
        SELECT * FROM media
        WHERE substr(relativePath, 1, length(:directory) + 1) = :directory || '/'
          AND instr(substr(relativePath, length(:directory) + 2), '/') = 0
        """,
    )
    suspend fun findDirectChildren(directory: String): List<MediaEntity>

    @Query(
        """
        SELECT * FROM media
        WHERE relativePath = :path
           OR substr(relativePath, 1, length(:path) + 1) = :path || '/'
        """,
    )
    suspend fun findInTree(path: String): List<MediaEntity>

    /** 防止移动尚未完成入库但已重命名到文件树的导入目标。 */
    @Query(
        """
        SELECT * FROM import_tasks
        WHERE state != 'COMPLETED'
          AND (targetFileName = :path OR (targetFileName >= :prefix AND targetFileName < :prefixEnd))
        """,
    )
    suspend fun findUnfinishedImportsInTreeRange(path: String, prefix: String, prefixEnd: String): List<ImportTaskEntity>

    /** 兼容保留的旧签名。 */
    @Query(
        """
        SELECT * FROM import_tasks
        WHERE state != 'COMPLETED'
          AND (targetFileName = :path OR substr(targetFileName, 1, length(:path) + 1) = :path || '/')
        """,
    )
    suspend fun findUnfinishedImportsInTree(path: String): List<ImportTaskEntity>

    @RawQuery(observedEntities = [MediaEntity::class])
    fun observeQuery(query: SupportSQLiteQuery): Flow<List<MediaEntity>>

    @RawQuery(observedEntities = [MediaEntity::class])
    fun observeCount(query: SupportSQLiteQuery): Flow<Int>

    @Query("SELECT * FROM media WHERE fingerprint = :fingerprint LIMIT 1")
    suspend fun findByFingerprint(fingerprint: String): MediaEntity?

    @Query("SELECT relativePath FROM media")
    suspend fun allRelativePaths(): List<String>

    @Query("SELECT COUNT(*) FROM media WHERE relativePath NOT LIKE '.trash/%'")
    fun observeTotalCount(): Flow<Int>

    @Query("SELECT COALESCE(SUM(sizeBytes), 0) FROM media WHERE relativePath NOT LIKE '.trash/%'")
    fun observeTotalBytes(): Flow<Long>

    @Insert
    suspend fun insert(media: MediaEntity): Long

    @Update
    suspend fun update(media: MediaEntity)

    @Query("UPDATE media SET isFavorite = :favorite, updatedAt = :now WHERE id = :id")
    suspend fun setFavorite(id: Long, favorite: Boolean, now: Long)

    /** 记住单个视频的字幕选择；`off` 表示关闭字幕，null 表示没有偏好。 */
    @Query("UPDATE media SET selectedSubtitleTrackId = :trackId, updatedAt = :now WHERE id = :id")
    suspend fun setSelectedSubtitleTrack(id: Long, trackId: String?, now: Long)

    @Query("UPDATE media SET subtitleDelayMs = :delayMs WHERE id = :id")
    suspend fun setSubtitleDelayMs(id: Long, delayMs: Long)

    @Query(
        """
        UPDATE media
        SET playbackPositionMs = 0, playedDurationMs = 0, lastPlayedAt = NULL,
            playCount = 0, updatedAt = :now
        """,
    )
    suspend fun clearAllPlaybackProgress(now: Long)

    @Query("DELETE FROM playback_history")
    suspend fun clearPlaybackHistory()

    @Query("UPDATE media SET relativePath = :newPath, updatedAt = :now WHERE relativePath = :oldPath")
    suspend fun applyTrashFileMove(oldPath: String, newPath: String, now: Long)

    @Query(
        """
        UPDATE media
        SET relativePath = :newPrefix || substr(relativePath, length(:oldPrefix) + 1),
            updatedAt = :now
        WHERE relativePath >= :oldPrefix AND relativePath < :oldPrefixEnd
        """,
    )
    suspend fun applyTrashPrefixMove(oldPrefix: String, oldPrefixEnd: String, newPrefix: String, now: Long)

    @Query(
        """
        UPDATE media
        SET displayName = :displayName, fileName = :fileName, relativePath = :relativePath, updatedAt = :now
        WHERE id = :id
        """,
    )
    suspend fun applyRename(
        id: Long,
        displayName: String,
        fileName: String,
        relativePath: String,
        now: Long,
    )

    @Query(
        """
        UPDATE media
        SET folderId = :folderId, relativePath = :relativePath, updatedAt = :now
        WHERE id = :id
        """,
    )
    suspend fun applyMove(id: Long, folderId: Long?, relativePath: String, now: Long)

    @Query(
        """
        UPDATE media
        SET playbackPositionMs = :positionMs,
            durationMs = CASE WHEN durationMs <= 0 AND :observedDurationMs > 0
                              THEN :observedDurationMs ELSE durationMs END,
            playedDurationMs = playedDurationMs + :watchedMs,
            lastPlayedAt = :now,
            playCount = playCount + :playIncrement,
            updatedAt = :now
        WHERE id = :id
        """,
    )
    suspend fun recordProgress(
        id: Long,
        positionMs: Long,
        observedDurationMs: Long,
        watchedMs: Long,
        playIncrement: Int,
        now: Long,
    )

    @Query("UPDATE media SET thumbnailPath = :thumbnailPath, updatedAt = :now WHERE id = :id")
    suspend fun setThumbnail(id: Long, thumbnailPath: String?, now: Long)

    @Query("SELECT COUNT(*) FROM media WHERE thumbnailPath = :thumbnailPath")
    suspend fun countByThumbnailPath(thumbnailPath: String): Int

    /** 文件夹整体移动/重命名时的批量前缀更新，替代 N 条逐行 UPDATE。 */
    @Query(
        """
        UPDATE media
        SET relativePath = :newPrefix || substr(relativePath, length(:oldPrefix) + 1),
            updatedAt = :now
        WHERE relativePath >= :oldPrefix AND relativePath < :oldPrefixEnd
        """,
    )
    suspend fun applyTreePrefixMove(oldPrefix: String, oldPrefixEnd: String, newPrefix: String, now: Long)

    @Query("DELETE FROM media WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM media WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<Long>)
}
