package com.privateplayer.feature.settings

import android.app.KeyguardManager
import android.content.Context
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.privateplayer.core.common.di.ApplicationScope
import com.privateplayer.core.common.di.IoDispatcher
import com.privateplayer.core.playback.PlaybackEngineProvider
import com.privateplayer.domain.model.AppLockTimeout
import com.privateplayer.domain.model.AppSettings
import com.privateplayer.domain.model.HardwareDecoderMode
import com.privateplayer.domain.model.LeavePlayerAction
import com.privateplayer.domain.model.OperationOutcome
import com.privateplayer.domain.model.PlayMode
import com.privateplayer.domain.model.PlaybackProgressMode
import com.privateplayer.domain.model.PlayerOrientationMode
import com.privateplayer.domain.model.StorageUsage
import com.privateplayer.domain.model.TrashRetention
import com.privateplayer.domain.model.SubtitleBackground
import com.privateplayer.domain.model.SubtitleFont
import com.privateplayer.domain.model.SubtitleFontStyle
import com.privateplayer.domain.model.SubtitleTextColor
import com.privateplayer.domain.model.ThemeMode
import com.privateplayer.domain.model.VideoAspect
import com.privateplayer.domain.repository.MediaRepository
import com.privateplayer.domain.repository.SettingsRepository
import com.privateplayer.domain.repository.StorageRepository
import com.privateplayer.domain.repository.TrashRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** 设置页反馈消息：资源 + 参数，文案由界面解析，逻辑层不持有中文。 */
data class SettingsMessage(@StringRes val res: Int, val args: List<String> = emptyList())

data class SettingsUiState(
    val settings: AppSettings = AppSettings(),
    val usage: StorageUsage = StorageUsage(0, 0, 0, 0, 0),
    val trashBytes: Long = 0L,
    val trashCount: Int = 0,
    val engineLabel: String = "",
    val engineDetail: String = "",
    val versionName: String = "",
    val messageRes: Int? = null,
    val messageArgs: List<String> = emptyList(),
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository,
    private val storageRepository: StorageRepository,
    private val mediaRepository: MediaRepository,
    private val trashRepository: TrashRepository,
    @ApplicationContext private val context: Context,
    engineProvider: PlaybackEngineProvider,
    versionNameProvider: AppVersionNameProvider,
    @ApplicationScope private val applicationScope: CoroutineScope,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) : ViewModel() {
    private val message = MutableStateFlow<SettingsMessage?>(null)

    /**
     * 设置写入队列：所有写入按提交顺序串行执行。
     *
     * 连续修改不会互相覆盖，队列保证最后一次修改最后落盘；
     * 队列消费使用应用级作用域，离开设置页后仍在完成写入。
     */
    private val writeQueue = SettingsWriteQueue(applicationScope) { error ->
        message.value = SettingsMessage(R.string.settings_save_failed, listOf(error.message ?: ""))
    }

    private val engineLabel = engineProvider.backendLabel
    private val engineDetail = engineProvider.backendDetail
    private val versionName: String = versionNameProvider.versionName()

    private data class TrashSummary(val bytes: Long = 0L, val count: Int = 0)

    private val trashSummary = trashRepository.observeEntries()
        .map { entries -> TrashSummary(bytes = entries.sumOf { it.sizeBytes }, count = entries.size) }

    val uiState: StateFlow<SettingsUiState> = combine(
        settingsRepository.observeSettings(),
        storageRepository.observeUsage(),
        trashSummary,
        message,
    ) { settings, usage, trash, messageValue ->
        SettingsUiState(
            settings = settings,
            usage = usage,
            trashBytes = trash.bytes,
            trashCount = trash.count,
            engineLabel = engineLabel,
            engineDetail = engineDetail,
            versionName = versionName,
            messageRes = messageValue?.res,
            messageArgs = messageValue?.args.orEmpty(),
        )
    }
        .flowOn(ioDispatcher)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SettingsUiState())

    override fun onCleared() {
        writeQueue.close()
        super.onCleared()
    }

    fun consumeMessage() {
        message.value = null
    }

    fun setTheme(mode: ThemeMode) = launchSetting { settingsRepository.setThemeMode(mode) }

    fun setAutoPlayNext(enabled: Boolean) = launchSetting { settingsRepository.setAutoPlayNext(enabled) }

    fun setPlaybackProgressMode(mode: PlaybackProgressMode) = launchSetting { settingsRepository.setPlaybackProgressMode(mode) }

    fun setDefaultSpeed(speed: Float) = launchSetting { settingsRepository.setDefaultSpeed(speed) }

    fun setDefaultAspect(aspect: VideoAspect) = launchSetting { settingsRepository.setDefaultAspect(aspect) }

    fun setSeekStep(seconds: Int) = launchSetting { settingsRepository.setSeekStepSeconds(seconds) }

    fun setLongPressSpeed(speed: Float) = launchSetting { settingsRepository.setLongPressSpeed(speed) }

    fun setFastSeekEnabled(enabled: Boolean) = launchSetting { settingsRepository.setFastSeekEnabled(enabled) }

    fun setPlayerOrientationMode(mode: PlayerOrientationMode) =
        launchSetting { settingsRepository.setPlayerOrientationMode(mode) }

    fun setLeavePlayerAction(action: LeavePlayerAction) =
        launchSetting { settingsRepository.setLeavePlayerAction(action) }

    fun setHardwareDecoderMode(mode: HardwareDecoderMode) =
        launchSetting { settingsRepository.setHardwareDecoderMode(mode) }

    fun setPlayMode(mode: PlayMode) =
        launchSetting { settingsRepository.setPlayMode(mode) }

    fun setBlockScreenshots(enabled: Boolean) = launchSetting { settingsRepository.setBlockScreenshots(enabled) }

    fun setHideRecentsPreview(enabled: Boolean) = launchSetting { settingsRepository.setHideRecentsPreview(enabled) }

    fun setAppLockEnabled(enabled: Boolean) {
        if (enabled) {
            val secure = context.getSystemService(KeyguardManager::class.java)?.isDeviceSecure == true
            if (!secure) {
                message.value = SettingsMessage(R.string.settings_privacy_no_lockscreen)
                return
            }
        }
        launchSetting { settingsRepository.setAppLockEnabled(enabled) }
    }

    fun setAppLockTimeout(timeout: AppLockTimeout) =
        launchSetting { settingsRepository.setAppLockTimeout(timeout) }

    fun setHideNotificationTitle(enabled: Boolean) =
        launchSetting { settingsRepository.setHideNotificationTitle(enabled) }

    fun setTrashRetention(retention: TrashRetention) =
        launchSetting { settingsRepository.setTrashRetention(retention) }

    fun clearPlaybackProgress() {
        viewModelScope.launch {
            message.value = mediaRepository.clearAllPlaybackProgress()
                .toMessage(R.string.settings_playback_history_cleared)
        }
    }

    fun setSubtitleFontScale(scale: Float) = launchSetting { settingsRepository.setSubtitleFontScale(scale) }
    fun setSubtitleFont(font: SubtitleFont) = launchSetting { settingsRepository.setSubtitleFont(font) }
    fun setSubtitleFontStyle(style: SubtitleFontStyle) = launchSetting { settingsRepository.setSubtitleFontStyle(style) }
    fun setSubtitleVerticalOffset(percent: Int) = launchSetting { settingsRepository.setSubtitleVerticalOffset(percent) }
    fun setSubtitleOverrideAss(enabled: Boolean) = launchSetting { settingsRepository.setSubtitleOverrideAss(enabled) }
    fun setSubtitleOutlineWidth(width: Int) = launchSetting { settingsRepository.setSubtitleOutlineWidth(width) }
    fun setSubtitleShadowEnabled(enabled: Boolean) = launchSetting { settingsRepository.setSubtitleShadowEnabled(enabled) }

    fun setSubtitleBackground(background: SubtitleBackground) =
        launchSetting { settingsRepository.setSubtitleBackground(background) }

    fun setSubtitleTextColor(color: SubtitleTextColor) =
        launchSetting { settingsRepository.setSubtitleTextColor(color) }

    fun setSubtitleDelayStep(stepMs: Int) = launchSetting { settingsRepository.setSubtitleDelayStep(stepMs) }

    fun setBrightnessGesture(enabled: Boolean) =
        launchSetting { settingsRepository.setBrightnessGesture(enabled) }

    fun setVolumeGesture(enabled: Boolean) = launchSetting { settingsRepository.setVolumeGesture(enabled) }

    fun setSeekGesture(enabled: Boolean) = launchSetting { settingsRepository.setSeekGesture(enabled) }

    fun setLongPressSpeedGesture(enabled: Boolean) =
        launchSetting { settingsRepository.setLongPressSpeedGesture(enabled) }

    fun setHapticsEnabled(enabled: Boolean) = launchSetting { settingsRepository.setHapticsEnabled(enabled) }

    fun setGenerateThumbnails(enabled: Boolean) = launchSetting { settingsRepository.setGenerateThumbnails(enabled) }

    fun setDuplicateDetection(enabled: Boolean) = launchSetting { settingsRepository.setDuplicateDetection(enabled) }

    fun clearThumbnailCache() {
        viewModelScope.launch {
            message.value = storageRepository.clearThumbnailCache()
                .toMessage(R.string.settings_thumbnails_cleared)
        }
    }

    fun clearTemporaryFiles() {
        viewModelScope.launch {
            message.value = storageRepository.clearTemporaryFiles()
                .toMessage(R.string.settings_temp_cleared)
        }
    }

    private fun launchSetting(block: suspend () -> Unit) {
        writeQueue.submit(block)
    }

    /** 成功只反馈结果；失败原因来自数据层，保持可展示文本。 */
    private fun OperationOutcome.toMessage(@StringRes successRes: Int): SettingsMessage = when (this) {
        is OperationOutcome.Success -> SettingsMessage(successRes)
        is OperationOutcome.Failure -> SettingsMessage(R.string.settings_operation_failed, listOf(message))
    }
}
