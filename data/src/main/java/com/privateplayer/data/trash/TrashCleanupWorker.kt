package com.privateplayer.data.trash

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.privateplayer.domain.repository.SettingsRepository
import com.privateplayer.domain.repository.TrashRepository
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.flow.first

/** 低电量空闲周期清理过期回收站条目。 */
@HiltWorker
class TrashCleanupWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val trashRepository: TrashRepository,
    private val settingsRepository: SettingsRepository,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        return try {
            val days = settingsRepository.observeSettings().first().storage.trashRetention.days
            if (days != null) trashRepository.purgeExpired(days)
            Result.success()
        } catch (_: Exception) {
            Result.retry()
        }
    }

    companion object {
        const val UNIQUE_NAME = "trash_cleanup"
    }
}
