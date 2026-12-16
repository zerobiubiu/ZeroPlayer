package com.privateplayer.domain.model

/** 回收站条目。路径相对于私有文件树根目录。 */
data class TrashEntry(
    val id: String,
    val name: String,
    val originalPath: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val deletedAt: Long,
)

/** 批量移入回收站的结果；失败项保留在文件树中。 */
data class TrashMoveResult(
    val succeeded: List<TrashEntry> = emptyList(),
    val failed: List<Pair<String, String>> = emptyList(),
    val changedTargets: Set<String> = emptySet(),
)
