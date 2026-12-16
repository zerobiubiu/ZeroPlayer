package com.privateplayer.feature.home

import androidx.annotation.StringRes

/**
 * 首页用户可见消息。
 *
 * ViewModel 只产出消息类型与参数（纯逻辑、可 JVM 单测），
 * 文案统一由界面从 `feature/home` 资源解析，避免在逻辑层硬编码中文。
 */
sealed interface HomeMessage {
    /** 不支持播放的文件：点名文件并给出下一步（F-03）。 */
    data class UnsupportedFile(val name: String) : HomeMessage

    /** 无法打开视频。 */
    data object OpenVideoFailed : HomeMessage

    /** 新建文件夹失败。 */
    data object CreateFolderFailed : HomeMessage

    /** 文件夹已创建。 */
    data object FolderCreated : HomeMessage

    /** 重命名失败。 */
    data object RenameFailed : HomeMessage

    /** 已重命名。 */
    data object Renamed : HomeMessage

    /** 移动失败。 */
    data object MoveFailed : HomeMessage

    /** 已移动。 */
    data object Moved : HomeMessage

    /** 删除失败。 */
    data object DeleteFailed : HomeMessage

    /** 用户确认的条目已经被移除或替换。 */
    data object DeleteTargetChanged : HomeMessage

    /** 已删除。 */
    data object Deleted : HomeMessage

    /** 已移入回收站，可撤销。 */
    data class Trashed(val ids: List<String>) : HomeMessage

    /** 撤销结果。 */
    data class RestoreDone(val restored: Int, val failed: Int) : HomeMessage

    /** 批量操作结果（F-41）：按成功/部分失败/全失败汇总。 */
    data class BatchDone(val result: BatchResult) : HomeMessage
}

/** 消息对应的文案资源；界面用 `Context.getString` 解析，参数按资源占位符传入。 */
@StringRes
fun HomeMessage.labelRes(): Int = when (this) {
    is HomeMessage.UnsupportedFile -> R.string.home_unsupported_file
    HomeMessage.OpenVideoFailed -> R.string.home_open_video_failed
    HomeMessage.CreateFolderFailed -> R.string.home_create_folder_failed
    HomeMessage.FolderCreated -> R.string.home_folder_created
    HomeMessage.RenameFailed -> R.string.home_rename_failed
    HomeMessage.Renamed -> R.string.home_renamed
    HomeMessage.MoveFailed -> R.string.home_move_failed
    HomeMessage.Moved -> R.string.home_moved
    HomeMessage.DeleteFailed -> R.string.home_delete_failed
    HomeMessage.DeleteTargetChanged -> R.string.home_delete_target_changed
    HomeMessage.Deleted -> R.string.home_deleted
    is HomeMessage.Trashed -> R.string.home_trashed
    is HomeMessage.RestoreDone -> when {
        this.failed == 0 -> R.string.home_restore_done
        this.restored == 0 -> R.string.home_restore_failed
        else -> R.string.home_restore_partial
    }
    is HomeMessage.BatchDone -> when {
        this.result.allSucceeded -> R.string.home_batch_result_all_success
        this.result.allFailed -> R.string.home_batch_result_all_failed
        else -> R.string.home_batch_result_partial
    }
}

/** 消息的格式化参数；批量结果按成功/失败数填充。 */
fun HomeMessage.formatArgs(): Array<Any> = when (this) {
    is HomeMessage.UnsupportedFile -> arrayOf(name)
    is HomeMessage.Trashed -> arrayOf(ids.size)
    is HomeMessage.RestoreDone -> arrayOf(restored, failed)
    is HomeMessage.BatchDone -> when {
        result.allSucceeded -> arrayOf(result.succeeded.size)
        result.allFailed -> arrayOf(result.failed.size)
        else -> arrayOf(result.succeeded.size, result.failed.size)
    }
    else -> emptyArray()
}
