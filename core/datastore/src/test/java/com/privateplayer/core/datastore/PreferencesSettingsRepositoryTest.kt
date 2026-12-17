package com.privateplayer.core.datastore

import androidx.datastore.core.DataStoreFactory
import androidx.datastore.core.okio.OkioStorage
import androidx.datastore.preferences.core.PreferencesSerializer
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import com.privateplayer.domain.model.AppLockTimeout
import com.privateplayer.domain.model.HardwareDecoderMode
import com.privateplayer.domain.model.HomeSortOption
import com.privateplayer.domain.model.HomeViewMode
import com.privateplayer.domain.model.LeavePlayerAction
import com.privateplayer.domain.model.PlayMode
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
import okio.FileSystem
import okio.Path.Companion.toOkioPath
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
            val store = DataStoreFactory.create(
                storage = OkioStorage(FileSystem.SYSTEM, PreferencesSerializer) {
                    File(dir, "settings.preferences_pb").toOkioPath()
                },
                scope = backgroundScope,
            )
            val repository = PreferencesSettingsRepository(store)

            val initial = repository.observeSettings().first()
            assertEquals(HomeSortOption.NAME_ASC, initial.display.homeSortOption)
            assertFalse(initial.playback.fastSeekEnabled)
            assertEquals(HomeViewMode.THUMBNAIL, initial.display.homeViewMode)
            assertEquals(PlayerOrientationMode.AUTO, initial.playback.orientationMode)
            assertEquals(LeavePlayerAction.BACKGROUND_AUDIO, initial.playback.leaveAction)
            assertFalse(initial.privacy.blockScreenshots)
            assertFalse(initial.privacy.hideRecentsPreview)
            assertFalse(initial.privacy.appLockEnabled)
            assertEquals(AppLockTimeout.AFTER_1M, initial.privacy.appLockTimeout)
            assertEquals(TrashRetention.FOURTEEN_DAYS, initial.storage.trashRetention)
            assertFalse(initial.gesture.playbackGuideSeen)
            assertEquals(PlayMode.SEQUENTIAL, initial.playback.playMode)
            assertEquals(HardwareDecoderMode.AUTO, initial.playback.hardwareDecoderMode)
            assertFalse(initial.import.wifiRequirePin)

            repository.setThemeMode(ThemeMode.DARK)
            repository.setHomeSortOption(HomeSortOption.DURATION_DESC)
            repository.setFastSeekEnabled(true)
            repository.setPlaybackProgressMode(PlaybackProgressMode.RECORD_ONLY)
            repository.setDefaultAspect(VideoAspect.FILL)
            repository.setDefaultSpeed(1.75f)
            repository.setHomeViewMode(HomeViewMode.THUMBNAIL)
            repository.setPlayerOrientationMode(PlayerOrientationMode.LANDSCAPE)
            repository.setLeavePlayerAction(LeavePlayerAction.PIP)
            repository.setPlayMode(PlayMode.REPEAT_ONE)
            repository.setHardwareDecoderMode(HardwareDecoderMode.SOFTWARE)
            repository.setWifiRequirePin(true)
            repository.setBlockScreenshots(true)
            repository.setHideRecentsPreview(true)
            repository.setAppLockEnabled(true)
            repository.setAppLockTimeout(AppLockTimeout.AFTER_5M)
            repository.setHideNotificationTitle(true)
            repository.setTrashRetention(TrashRetention.THIRTY_DAYS)
            repository.setPlaybackGuideSeen(true)

            val updated = repository.observeSettings().first()
            assertEquals(HomeViewMode.THUMBNAIL, updated.display.homeViewMode)
            assertEquals(PlayerOrientationMode.LANDSCAPE, updated.playback.orientationMode)
            assertEquals(LeavePlayerAction.PIP, updated.playback.leaveAction)
            assertEquals(PlayMode.REPEAT_ONE, updated.playback.playMode)
            assertEquals(HardwareDecoderMode.SOFTWARE, updated.playback.hardwareDecoderMode)
            assertTrue(updated.import.wifiRequirePin)
            assertTrue(updated.privacy.blockScreenshots)
            assertTrue(updated.privacy.hideRecentsPreview)
            assertTrue(updated.privacy.appLockEnabled)
            assertEquals(AppLockTimeout.AFTER_5M, updated.privacy.appLockTimeout)
            assertTrue(updated.privacy.hideNotificationTitle)
            assertEquals(TrashRetention.THIRTY_DAYS, updated.storage.trashRetention)
            assertTrue(updated.gesture.playbackGuideSeen)
            assertEquals(ThemeMode.DARK, updated.display.themeMode)
            assertEquals(HomeSortOption.DURATION_DESC, updated.display.homeSortOption)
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
            val store = DataStoreFactory.create(
                storage = OkioStorage(FileSystem.SYSTEM, PreferencesSerializer) {
                    File(dir, "subtitle.preferences_pb").toOkioPath()
                },
                scope = backgroundScope,
            )
            val repository = PreferencesSettingsRepository(store)

            repository.setSubtitleFontScale(1.6f)
            repository.setSubtitleFont(SubtitleFont.SERIF)
            repository.setSubtitleFontStyle(SubtitleFontStyle.BOLD_ITALIC)
            repository.setSubtitleTextColor(SubtitleTextColor.YELLOW)
            repository.setSubtitleBackground(SubtitleBackground.SOLID)
            repository.setSubtitleVerticalOffset(12)
            repository.setSubtitleOverrideAss(true)
            repository.setSubtitleOutlineWidth(5)
            repository.setSubtitleShadowEnabled(false)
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
            assertEquals(defaults.outlineWidth, sub.outlineWidth)
            assertEquals(defaults.shadowEnabled, sub.shadowEnabled)
            assertEquals(250, sub.delayStepMs)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `旧的合并防窥开关拆成两项且可单独关闭截屏限制`() = runTest {
        val dir = Files.createTempDirectory("datastore-privacy-test-").toFile()
        try {
            val store = DataStoreFactory.create(
                storage = OkioStorage(FileSystem.SYSTEM, PreferencesSerializer) {
                    File(dir, "privacy.preferences_pb").toOkioPath()
                },
                scope = backgroundScope,
            )
            store.edit { it[booleanPreferencesKey("privacy_secure_screen")] = true }
            val repository = PreferencesSettingsRepository(store)
            val migrated = repository.observeSettings().first()
            assertTrue(migrated.privacy.blockScreenshots)
            assertTrue(migrated.privacy.hideRecentsPreview)

            repository.setBlockScreenshots(false)
            val screenshotsAllowed = repository.observeSettings().first()
            assertFalse(screenshotsAllowed.privacy.blockScreenshots)
            assertTrue(screenshotsAllowed.privacy.hideRecentsPreview)
        } finally {
            dir.deleteRecursively()
        }
    }
}
