package com.privateplayer.domain.repository

import com.privateplayer.domain.model.Folder
import com.privateplayer.domain.model.ImportEnqueueResult
import com.privateplayer.domain.model.ImportTask
import com.privateplayer.domain.model.LibraryQuery
import com.privateplayer.domain.model.LibraryStats
import com.privateplayer.domain.model.Media
import com.privateplayer.domain.model.OperationOutcome
import com.privateplayer.domain.model.PlaybackRecord
import com.privateplayer.domain.model.Playlist
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** 首页直接子文件夹的媒体摘要（视频数、总大小、最多两张封面缩略图路径）。 */
data class FolderPreviewSummary(
    val videoCount: Int,
    val totalVideoBytes: Long,
    val coverThumbnailPaths: List<String>,
)

/** 媒体读取与变更。所有变更同时保证磁盘文件与数据库记录一致。 */
interface MediaRepository {

    fun observeRecentlyAdded(limit: Int): Flow<List<Media>>

    fun observeFavorites(limit: Int): Flow<List<Media>>

    fun observeRecentlyPlayed(limit: Int): Flow<List<Media>>

    fun observeLibrary(query: LibraryQuery): Flow<List<Media>>

    fun observeById(id: Long): Flow<Media?>

    fun observeStats(): Flow<LibraryStats>

    suspend fun findById(id: Long): Media?

    suspend fun setFavorite(id: Long, favorite: Boolean): OperationOutcome

    suspend fun setFavorite(ids: List<Long>, favorite: Boolean): OperationOutcome

    suspend fun rename(id: Long, newDisplayName: String): OperationOutcome

    suspend fun moveToFolder(ids: List<Long>, folderId: Long?): OperationOutcome

    /** 删除已选中的媒体文件，并清理其缩略图缓存；失败项返回原因。 */
    suspend fun delete(entries: List<FileTreeEntry>): OperationOutcome

    suspend fun recordPlayback(
        mediaId: Long,
        positionMs: Long,
        observedDurationMs: Long,
        watchedMs: Long,
        playIncrement: Int,
    )

    /** 记住该视频的字幕选择；`trackId` 为 null 表示关闭字幕，"off" 由播放层写入。 */
    suspend fun setSelectedSubtitleTrack(mediaId: Long, trackId: String?)

    suspend fun setSubtitleDelayMs(mediaId: Long, delayMs: Long)

    /** 清除全部播放进度与续播记录，保留视频文件本体。 */
    suspend fun clearAllPlaybackProgress(): OperationOutcome = OperationOutcome.Success

    /** 按直接子文件夹相对路径（如 "旅行" 或 "旅行/2026"）返回其子树内视频摘要。 */
    suspend fun listDirectFolderPreviews(parentDirectory: String): Map<String, FolderPreviewSummary> = emptyMap()
}

interface FolderRepository {
    fun observeFolders(): Flow<List<Folder>>

    fun observeUnfiled(): Flow<com.privateplayer.domain.model.UnfiledBucket>

    fun observeFolder(id: Long): Flow<Folder?>

    suspend fun createFolder(name: String): Result<Long>

    suspend fun renameFolder(id: Long, newName: String): OperationOutcome

    suspend fun deleteFolder(id: Long): OperationOutcome
}

interface PlaylistRepository {
    fun observePlaylists(): Flow<List<Playlist>>

    fun observePlaylistMedia(playlistId: Long): Flow<List<Media>>

    suspend fun createPlaylist(name: String): Result<Long>

    suspend fun renamePlaylist(id: Long, newName: String): OperationOutcome

    suspend fun deletePlaylist(id: Long): OperationOutcome

    suspend fun addToPlaylist(playlistId: Long, mediaIds: List<Long>): OperationOutcome

    suspend fun removeFromPlaylist(playlistId: Long, mediaId: Long): OperationOutcome
}

interface PlaybackHistoryRepository {
    fun observeRecent(limit: Int): Flow<List<PlaybackRecord>>

    suspend fun record(record: PlaybackRecord)

    suspend fun clear()
}

interface SettingsRepository {
    fun observeSettings(): Flow<com.privateplayer.domain.model.AppSettings>

    suspend fun setThemeMode(mode: com.privateplayer.domain.model.ThemeMode)

    suspend fun setHomeSortOption(option: com.privateplayer.domain.model.HomeSortOption) {}

    suspend fun setAutoPlayNext(enabled: Boolean)

    suspend fun setPlaybackProgressMode(mode: com.privateplayer.domain.model.PlaybackProgressMode)

    suspend fun setDefaultSpeed(speed: Float)

    suspend fun setDefaultAspect(aspect: com.privateplayer.domain.model.VideoAspect)

    suspend fun setSeekStepSeconds(seconds: Int)

    suspend fun setLongPressSpeed(speed: Float)

    suspend fun setFastSeekEnabled(enabled: Boolean) {}

    suspend fun setSubtitleFontScale(scale: Float)

    suspend fun setSubtitleFont(font: com.privateplayer.domain.model.SubtitleFont)

    suspend fun setSubtitleFontStyle(style: com.privateplayer.domain.model.SubtitleFontStyle)

    suspend fun setSubtitleVerticalOffset(percent: Int)

    suspend fun setSubtitleOverrideAss(enabled: Boolean)

    suspend fun setSubtitleBackground(background: com.privateplayer.domain.model.SubtitleBackground)

    suspend fun setSubtitleTextColor(color: com.privateplayer.domain.model.SubtitleTextColor)

    suspend fun setSubtitleDelayStep(stepMs: Int)

    suspend fun resetSubtitleAppearance() {}

    suspend fun setBrightnessGesture(enabled: Boolean)

    suspend fun setVolumeGesture(enabled: Boolean)

    suspend fun setSeekGesture(enabled: Boolean)

    suspend fun setLongPressSpeedGesture(enabled: Boolean)

    suspend fun setHapticsEnabled(enabled: Boolean)

    suspend fun setGenerateThumbnails(enabled: Boolean)

    suspend fun setDuplicateDetection(enabled: Boolean)

    suspend fun setHomeViewMode(mode: com.privateplayer.domain.model.HomeViewMode) {}

    suspend fun setPlayerOrientationMode(mode: com.privateplayer.domain.model.PlayerOrientationMode) {}

    suspend fun setLeavePlayerAction(action: com.privateplayer.domain.model.LeavePlayerAction) {}

    suspend fun setBlockScreenshots(enabled: Boolean) {}

    suspend fun setHideRecentsPreview(enabled: Boolean) {}

    suspend fun setAppLockEnabled(enabled: Boolean) {}

    suspend fun setAppLockTimeout(timeout: com.privateplayer.domain.model.AppLockTimeout) {}

    suspend fun setHideNotificationTitle(enabled: Boolean) {}

    suspend fun setTrashRetention(retention: com.privateplayer.domain.model.TrashRetention) {}

    suspend fun setPlaybackGuideSeen(seen: Boolean) {}

    suspend fun setPlayMode(mode: com.privateplayer.domain.model.PlayMode) {}

    suspend fun setWifiRequirePin(enabled: Boolean) {}

    suspend fun setHardwareDecoderMode(mode: com.privateplayer.domain.model.HardwareDecoderMode) {}

    suspend fun setSubtitleOutlineWidth(width: Int) {}

    suspend fun setSubtitleShadowEnabled(enabled: Boolean) {}
}

/** 导入队列。任务持久化后交给 WorkManager 执行，进程被杀后可恢复。 */
interface ImportRepository {
    fun observeTasks(): Flow<List<ImportTask>>

    fun observeActiveCount(): Flow<Int>

    suspend fun enqueue(
        uris: List<String>,
        folderId: Long? = null,
        targetDirectory: String = "",
    ): ImportEnqueueResult

    /** 递归导入 SAF 文件夹树，保留相对子目录结构。 */
    suspend fun enqueueDirectory(
        treeUri: String,
        targetDirectory: String = "",
    ): ImportEnqueueResult = ImportEnqueueResult(emptyList(), emptyList(), emptyList())

    /** 系统打开或分享的来源；MIME 仅用于来源未提供类型时的识别。 */
    suspend fun enqueueExternal(
        uris: List<String>,
        mimeType: String?,
        openForPlayback: Boolean,
        requestTaskId: String? = null,
    ): ImportEnqueueResult

    suspend fun cancel(taskId: String)

    suspend fun retry(taskId: String)

    suspend fun removeTask(taskId: String)

    /** 明确放弃本机失败或取消的任务；不会移除外部来源或已入库文件。 */
    suspend fun discardLocalTask(taskId: String)

    /** 应用启动时对账：补挂丢失的 WorkManager 任务。 */
    suspend fun reconcilePendingTasks()
}

/** 存储占用统计与清理。 */
/** 清理进程内图片内存缓存（由应用层接 Coil，避免设置与数据层反向依赖图片框架）。 */
fun interface ImageMemoryCacheCleaner {
    fun clear()
}

interface StorageRepository {
    fun observeUsage(): Flow<com.privateplayer.domain.model.StorageUsage>

    /** 仅观测剩余可用空间（O(1)），避免触发全树递归扫描。 */
    fun observeFreeBytes(): Flow<Long> = observeUsage().map { it.freeBytes }

    suspend fun clearThumbnailCache(): OperationOutcome

    suspend fun clearTemporaryFiles(): OperationOutcome
}

/**
 * 私有存储定位器。UI 通过该接口拿到可展示的真实路径 / 可交给 coil 的缩略图文件，
 * 从而不直接依赖文件系统实现。
 */
interface MediaFileLocator {
    fun mediaFile(relativePath: String): com.privateplayer.domain.model.MediaFileInfo

    fun thumbnailFile(thumbnailPath: String?): java.io.File?

    fun subtitlesFor(mediaId: Long): List<com.privateplayer.domain.model.SubtitleFile>

    /** 将非 UTF-8 文本字幕规范化为可播放路径；原文件已是 UTF-8 时原样返回。 */
    fun prepareSubtitleForPlayback(absolutePath: String): String = absolutePath
}

/** 外挂字幕导入结果（附带保存后的定位信息，供播放中立即加载）。 */
sealed interface SubtitleImportResult {
    data class Imported(val file: com.privateplayer.domain.model.SubtitleFile) : SubtitleImportResult
    data class Failure(val message: String) : SubtitleImportResult
}

/**
 * 外挂字幕仓库：字幕文件保存在 `files/subtitles/<mediaId>/`，
 * 原字幕文件（外部）不被移动或修改。
 */
interface SubtitleStore {
    fun list(mediaId: Long): List<com.privateplayer.domain.model.SubtitleFile>

    suspend fun import(mediaId: Long, uri: String): OperationOutcome

    suspend fun importAndLocate(mediaId: Long, uri: String): SubtitleImportResult {
        return when (val outcome = import(mediaId, uri)) {
            OperationOutcome.Success -> {
                val latest = list(mediaId).lastOrNull()
                if (latest != null) SubtitleImportResult.Imported(latest)
                else SubtitleImportResult.Failure("字幕已导入但未能定位文件")
            }
            is OperationOutcome.Failure -> SubtitleImportResult.Failure(outcome.message)
        }
    }

    suspend fun delete(absolutePath: String): OperationOutcome
}
