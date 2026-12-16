package com.privateplayer.media

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.request.crossfade
import coil3.memory.MemoryCache
import com.privateplayer.core.common.di.ApplicationScope
import com.privateplayer.data.trash.TrashCleanupWorker
import com.privateplayer.domain.repository.ImportRepository
import com.privateplayer.domain.repository.SettingsRepository
import com.privateplayer.domain.repository.TrashRepository
import dagger.hilt.android.HiltAndroidApp
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * 应用入口。
 *
 * 启动职责：
 * - Hilt 依赖注入；
 * - WorkManager 使用 HiltWorkerFactory，让导入任务可注入仓库；
 * - 启动时对账导入任务，补挂被系统清理或进程终止后遗留的任务；
 * - 配置 Coil 图片加载（缩略图来自本地缓存目录）。
 */
@HiltAndroidApp
class PrivatePlayerApplication : Application(), Configuration.Provider, SingletonImageLoader.Factory {

    @Inject
    lateinit var workerFactory: HiltWorkerFactory

    @Inject
    lateinit var importRepository: ImportRepository

    @Inject
    lateinit var trashRepository: TrashRepository

    @Inject
    lateinit var settingsRepository: SettingsRepository

    @Inject
    @ApplicationScope
    lateinit var applicationScope: CoroutineScope

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .setMinimumLoggingLevel(android.util.Log.INFO)
            .build()

    override fun onCreate() {
        super.onCreate()
        applicationScope.launch {
            runCatching { importRepository.reconcilePendingTasks() }
        }
        applicationScope.launch {
            runCatching {
                val retentionDays = settingsRepository.observeSettings().first().storage.trashRetention.days
                if (retentionDays == null) {
                    trashRepository.empty()
                } else {
                    trashRepository.purgeExpired(retentionDays)
                }
            }
        }
        runCatching {
            val request = PeriodicWorkRequestBuilder<TrashCleanupWorker>(1, TimeUnit.DAYS)
                .setConstraints(
                    Constraints.Builder()
                        .setRequiresBatteryNotLow(true)
                        .build(),
                )
                .build()
            WorkManager.getInstance(this).enqueueUniquePeriodicWork(
                TrashCleanupWorker.UNIQUE_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request,
            )
        }
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader.Builder(context)
            .memoryCache {
                MemoryCache.Builder()
                    .maxSizePercent(context, 0.2)
                    .build()
            }
            // 缩略图本身已持久存放在 cache/thumbnails/*.jpg，关闭 Coil 磁盘缓存避免重复落盘。
            .diskCache(null)
            .crossfade(true)
            .build()
}
