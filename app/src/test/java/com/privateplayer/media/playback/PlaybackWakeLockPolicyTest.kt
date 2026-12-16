package com.privateplayer.media.playback

import com.privateplayer.core.playback.PlaybackSnapshot
import com.privateplayer.core.playback.PlaybackStatus
import java.util.concurrent.CancellationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackWakeLockPolicyTest {
    @Test
    fun holdsForPlaybackAndInFlightPlayOnly() {
        assertTrue(requiresPlaybackWakeLock(PlaybackSnapshot(status = PlaybackStatus.PLAYING)))
        assertTrue(requiresPlaybackWakeLock(PlaybackSnapshot(status = PlaybackStatus.LOADING, playWhenReady = true)))
        assertFalse(requiresPlaybackWakeLock(PlaybackSnapshot(status = PlaybackStatus.LOADING, playWhenReady = false)))
        assertTrue(requiresPlaybackWakeLock(PlaybackSnapshot(status = PlaybackStatus.PAUSED, playWhenReady = true)))
        assertFalse(requiresPlaybackWakeLock(PlaybackSnapshot(status = PlaybackStatus.PAUSED, playWhenReady = false)))
        for (status in listOf(PlaybackStatus.IDLE, PlaybackStatus.ENDED, PlaybackStatus.ERROR)) {
            assertFalse(requiresPlaybackWakeLock(PlaybackSnapshot(status = status, playWhenReady = true)))
            assertFalse(requiresPlaybackWakeLock(PlaybackSnapshot(status = status, playWhenReady = false)))
        }
    }

    @Test
    fun cancellingTheWakeLockLoopIsNotAFailure() {
        assertNull(wakeLockFailureDetail(CancellationException("StandaloneCoroutine was cancelled"), "电源锁不可用"))
        assertEquals("wake lock", wakeLockFailureDetail(RuntimeException("wake lock"), "电源锁不可用"))
        assertEquals("电源锁不可用", wakeLockFailureDetail(RuntimeException(), "电源锁不可用"))
    }
}
