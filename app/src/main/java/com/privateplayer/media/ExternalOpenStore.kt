package com.privateplayer.media

import android.content.Context
import com.privateplayer.core.common.di.IoDispatcher
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

/** 外部打开请求独立持久化，进程被系统回收时仍可关联导入任务及播放目标。 */
@Singleton
open class ExternalOpenStore @Inject constructor(
    @ApplicationContext private val context: Context,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) {
    data class State(val taskId: String?, val uri: String?, val mimeType: String?, val readyMediaId: Long?)

    private val preferences by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        context.getSharedPreferences("external_open", Context.MODE_PRIVATE)
    }

    open suspend fun read(): State = withContext(ioDispatcher) {
        State(
            taskId = preferences.getString("task_id", null),
            uri = preferences.getString("uri", null),
            mimeType = preferences.getString("mime_type", null),
            readyMediaId = if (preferences.contains("media_id")) preferences.getLong("media_id", 0L) else null,
        )
    }

    open suspend fun pending(taskId: String, uri: String, mimeType: String?) = withContext(ioDispatcher) {
        val edit = preferences.edit().clear().putString("task_id", taskId).putString("uri", uri)
        if (mimeType != null) edit.putString("mime_type", mimeType)
        if (!edit.commit()) throw IOException(context.getString(R.string.app_external_store_pending_failed))
    }

    open suspend fun ready(mediaId: Long) = withContext(ioDispatcher) {
        if (!preferences.edit().remove("task_id").putLong("media_id", mediaId).commit()) {
            throw IOException(context.getString(R.string.app_external_store_ready_failed))
        }
    }

    open suspend fun clear() = withContext(ioDispatcher) {
        if (!preferences.edit().clear().commit()) throw IOException(context.getString(R.string.app_external_store_clear_failed))
    }
}
