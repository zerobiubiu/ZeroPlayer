package com.privateplayer.feature.player

import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerGesturesTest {
    @Test
    fun disabledLongPressDoesNotStartAfterHoldingPastTimeout() = runBlocking {
        var starts = 0
        val watcher = LongPressWatcher(
            scope = this,
            enabled = false,
            timeoutMs = 10L,
            onStart = { starts++ },
        )

        watcher.start()
        delay(60L)

        assertFalse(watcher.fired)
        assertEquals(0, starts)
    }

    @Test
    fun enabledLongPressStartsOnceAfterTimeout() = runBlocking {
        var starts = 0
        val watcher = LongPressWatcher(
            scope = this,
            enabled = true,
            timeoutMs = 10L,
            onStart = { starts++ },
        )

        watcher.start()
        delay(60L)

        assertTrue(watcher.fired)
        assertEquals(1, starts)
    }

    @Test
    fun startingDragCancelsPendingLongPress() = runBlocking {
        var starts = 0
        val watcher = LongPressWatcher(
            scope = this,
            enabled = true,
            timeoutMs = 10L,
            onStart = { starts++ },
        )

        watcher.start()
        watcher.startDrag()
        delay(60L)

        assertFalse(watcher.fired)
        assertEquals(0, starts)
    }
}
