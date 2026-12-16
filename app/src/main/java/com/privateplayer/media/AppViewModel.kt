package com.privateplayer.media

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.privateplayer.domain.model.PrivacyPreferences
import com.privateplayer.domain.model.ThemeMode
import com.privateplayer.domain.repository.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** 根级状态：只订阅主题模式，避免其它设置项变化触发根路由重组。 */
@HiltViewModel
class AppViewModel @Inject constructor(
    settingsRepository: SettingsRepository,
) : ViewModel() {

    val themeMode: StateFlow<ThemeMode> = settingsRepository.observeSettings()
        .map { it.display.themeMode }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.Eagerly, ThemeMode.SYSTEM)

    /** 首次发出前为 null，应用锁据此避免冷启动闪露一帧内容。 */
    val privacy: StateFlow<PrivacyPreferences?> = settingsRepository.observeSettings()
        .map { it.privacy }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)
}
