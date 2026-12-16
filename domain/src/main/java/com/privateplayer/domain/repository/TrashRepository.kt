package com.privateplayer.domain.repository

import com.privateplayer.domain.model.OperationOutcome
import com.privateplayer.domain.model.TrashEntry
import com.privateplayer.domain.model.TrashMoveResult
import kotlinx.coroutines.flow.Flow

/** 私有回收站：原子移入、还原、永久删除与过期清理。 */
interface TrashRepository {
    fun observeEntries(): Flow<List<TrashEntry>>

    suspend fun moveToTrash(entries: List<FileTreeEntry>): TrashMoveResult

    suspend fun restore(id: String): OperationOutcome

    suspend fun deletePermanently(id: String): OperationOutcome

    suspend fun empty(): OperationOutcome

    /** 清理超过 [retentionDays] 天的条目，返回清理数量。 */
    suspend fun purgeExpired(retentionDays: Int): Int
}
