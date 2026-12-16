package com.privateplayer.core.database.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * 回收站条目。
 *
 * 文件移动到 `files/.trash/<id>/payload`；媒体记录暂不删除，
 * 仅把 `relativePath` 改写到回收站前缀，以保留播放进度、缩略图和外挂字幕绑定。
 */
@Entity(tableName = "trash_entries")
data class TrashEntryEntity(
    @PrimaryKey val id: String,
    val name: String,
    /** 原文件树相对路径（相对于 media 根目录）。 */
    val originalPath: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val deletedAt: Long,
)
