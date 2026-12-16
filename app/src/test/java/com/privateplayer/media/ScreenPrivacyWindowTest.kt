package com.privateplayer.media

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenPrivacyWindowTest {
    @Test
    fun screenshotsStayAvailableWhenOnlyRecentsPreviewIsHidden() {
        val modern = screenPrivacyWindow(
            blockScreenshots = false,
            hideRecentsPreview = true,
            recentsScreenshotApi = true,
        )
        assertFalse(modern.secureWhileResumed)
        assertFalse(modern.recentsScreenshotEnabled)
        assertFalse(modern.secureWhileStopped)
        assertFalse(secureFlagFor(modern, resumed = true, inPictureInPicture = false))
        assertFalse(secureFlagFor(modern, resumed = false, inPictureInPicture = false))

        val legacy = screenPrivacyWindow(
            blockScreenshots = false,
            hideRecentsPreview = true,
            recentsScreenshotApi = false,
        )
        assertFalse(secureFlagFor(legacy, resumed = true, inPictureInPicture = false))
        assertTrue(secureFlagFor(legacy, resumed = false, inPictureInPicture = false))
        assertFalse(secureFlagFor(legacy, resumed = false, inPictureInPicture = true))
    }

    @Test
    fun blockingScreenshotsKeepsTheSecureFlagAndHidesRecents() {
        val policy = screenPrivacyWindow(
            blockScreenshots = true,
            hideRecentsPreview = false,
            recentsScreenshotApi = true,
        )
        assertTrue(policy.secureWhileResumed)
        assertFalse(policy.recentsScreenshotEnabled)
        assertTrue(secureFlagFor(policy, resumed = true, inPictureInPicture = true))
        assertTrue(secureFlagFor(policy, resumed = false, inPictureInPicture = false))
    }

    @Test
    fun bothOffLeavesScreenshotsAndRecentsPreviewAvailable() {
        val policy = screenPrivacyWindow(
            blockScreenshots = false,
            hideRecentsPreview = false,
            recentsScreenshotApi = true,
        )
        assertFalse(policy.secureWhileResumed)
        assertTrue(policy.recentsScreenshotEnabled)
        assertFalse(secureFlagFor(policy, resumed = false, inPictureInPicture = false))
    }
}
