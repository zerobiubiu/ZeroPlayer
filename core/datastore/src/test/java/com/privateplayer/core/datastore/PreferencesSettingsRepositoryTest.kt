package com.privateplayer.core.datastore

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.privateplayer.domain.model.AppLockTimeout
import com.privateplayer.domain.model.HomeSortOption
import com.privateplayer.domain.model.HomeViewMode
import com.privateplayer.domain.model.LeavePlayerAction
import com.privateplayer.domain.model.PlaybackProgressMode
import com.privateplayer.domain.model.PlayerOrientationMode
import com.privateplayer.domain.model.SubtitleBackground
import com.privateplayer.domain.model.SubtitleFont
import com.privateplayer.domain.model.SubtitleFontStyle
import com.privateplayer.domain.model.SubtitlePreferences
import com.privateplayer.domain.model.SubtitleTextColor
import com.privateplayer.domain.model.ThemeMode
import com.privateplayer.domain.model.TrashRetention
import com.privateplayer.domain.model.VideoAspect
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PreferencesSettingsRepositoryTest {

    @Test
    fun `读写播放首页排序与快速拖动偏好可正确持久化`() = runTest {
        val dir = Files.createTempDirectory("datastore-test-").toFile()
        try {
            val store = PreferenceDataStoreFactory.create(
                scope = backgroundScope,
                produceFile = { File(dir, "settings.preferences_pb") },
            )
            val repository = PreferencesSettingsRepository(store)

            val initial = repository.observeSettings().first()
            assertEquals(HomeSortOption.NAME_ASC, initial.display.homeSortOption)
            assertFalse(initial.playback.fastSeekEnabled)
            assertEquals(HomeViewMode.COMPACT, initial.display.homeViewMode)
            assertEquals(PlayerOrientationMode.AUTO, initial.playback.orientationMode)
            assertEquals(LeavePlayerAction.BACKGROUND_AUDIO, initial.playback.leaveAction)
            assertFalse(initial.privacy.secureScreen)
            assertFalse(initial.privacy.appLockEnabled)
            assertEquals(AppLockTimeout.AFTER_1M, initial.privacy.appLockTimeout)
            assertEquals(TrashRetention.FOURTEEN_DAYS, initial.storage.trashRetention)
            assertFalse(initial.gesture.playbackGuideSeen)

            repository.setThemeMode(ThemeMode.DARK)
            repository.setHomeSortOption(HomeSortOption.PROGRESS_DESC)
            repository.setFastSeekEnabled(true)
            repository.setPlaybackProgressMode(PlaybackProgressMode.RECORD_ONLY)
            repository.setDefaultAspect(VideoAspect.FILL)
            repository.setDefaultSpeed(1.75f)
            repository.setHomeViewMode(HomeViewMode.THUMBNAIL)
            repository.setPlayerOrientationMode(PlayerOrientationMode.LANDSCAPE)
            repository.setLeavePlayerAction(LeavePlayerAction.PIP)
            repository.setSecureScreen(true)
            repository.setAppLockEnabled(true)
            repository.setAppLockTimeout(AppLockTimeout.AFTER_5M)
            repository.setHideNotificationTitle(true)
            repository.setTrashRetention(TrashRetention.THIRTY_DAYS)
            repository.setPlaybackGuideSeen(true)

            val updated = repository.observeSettings().first()
            assertEquals(HomeViewMode.THUMBNAIL, updated.display.homeViewMode)
            assertEquals(PlayerOrientationMode.LANDSCAPE, updated.playback.orientationMode)
            assertEquals(LeavePlayerAction.PIP, updated.playback.leaveAction)
            assertTrue(updated.privacy.secureScreen)
            assertTrue(updated.privacy.appLockEnabled)
            assertEquals(AppLockTimeout.AFTER_5M, updated.privacy.appLockTimeout)
            assertTrue(updated.privacy.hideNotificationTitle)
            assertEquals(TrashRetention.THIRTY_DAYS, updated.storage.trashRetention)
            assertTrue(updated.gesture.playbackGuideSeen)
            assertEquals(ThemeMode.DARK, updated.display.themeMode)
            assertEquals(HomeSortOption.PROGRESS_DESC, updated.display.homeSortOption)
            assertTrue(updated.playback.fastSeekEnabled)
            assertEquals(PlaybackProgressMode.RECORD_ONLY, updated.playback.progressMode)
            assertEquals(VideoAspect.FILL, updated.playback.defaultAspect)
            assertEquals(1.75f, updated.playback.defaultSpeed, 0.001f)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `重置字幕外观恢复样式默认值且保留同步步长`() = runTest {
        val dir = Files.createTempDirectory("datastore-sub-test-").toFile()
        try {
            val store = PreferenceDataStoreFactory.create(
                scope = backgroundScope,
                produceFile = { File(dir, "subtitle.preferences_pb") },
            )
            val repository = PreferencesSettingsRepository(store)

            repository.setSubtitleFontScale(1.6f)
            repository.setSubtitleFont(SubtitleFont.SERIF)
            repository.setSubtitleFontStyle(SubtitleFontStyle.BOLD_ITALIC)
            repository.setSubtitleTextColor(SubtitleTextColor.YELLOW)
            repository.setSubtitleBackground(SubtitleBackground.SOLID)
            repository.setSubtitleVerticalOffset(12)
            repository.setSubtitleOverrideAss(true)
            repository.setSubtitleDelayStep(250)

            repository.resetSubtitleAppearance()

            val sub = repository.observeSettings().first().subtitle
            val defaults = SubtitlePreferences()
            assertEquals(defaults.fontSizeScale, sub.fontSizeScale, 0.001f)
            assertEquals(defaults.font, sub.font)
            assertEquals(defaults.fontStyle, sub.fontStyle)
            assertEquals(defaults.textColor, sub.textColor)
            assertEquals(defaults.background, sub.background)
            assertEquals(defaults.verticalOffsetPercent, sub.verticalOffsetPercent)
            assertEquals(defaults.overrideAss, sub.overrideAss)
            assertEquals(250, sub.delayStepMs)
        } finally {
            dir.deleteRecursively()
        }
    }
}
