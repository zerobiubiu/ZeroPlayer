package com.privateplayer.core.playback.session

import androidx.media3.common.Player
import com.privateplayer.core.playback.PlaybackSnapshot
import com.privateplayer.core.playback.PlaybackStatus
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MpvMedia3PlayerCommandsTest {
    private val media = SessionMedia(mediaId = 7L, title = "标题", durationMs = 50_000L)

    private fun commands(
        status: PlaybackStatus = PlaybackStatus.PLAYING,
        hasPrevious: Boolean,
        hasNext: Boolean,
    ): Set<Int> {
        val mapped = mapSessionPlayback(
            PlaybackSnapshot(
                mediaId = 7L,
                status = status,
                playWhenReady = status == PlaybackStatus.PLAYING,
            ),
            media,
        )
        return availableCommandIds(
            mapped = mapped,
            canSeekBack = true,
            canSeekForward = true,
            hasNext = hasNext,
            hasPrevious = hasPrevious,
        )
    }

    @Test
    fun `首项仅声明下一集命令`() {
        val commands = commands(hasPrevious = false, hasNext = true)
        assertTrue(commands.contains(Player.COMMAND_SEEK_TO_NEXT))
        assertTrue(commands.contains(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM))
        assertFalse(commands.contains(Player.COMMAND_SEEK_TO_PREVIOUS))
        assertFalse(commands.contains(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM))
        assertTrue(commands.contains(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM))
    }

    @Test
    fun `末项仅声明上一集命令`() {
        val commands = commands(hasPrevious = true, hasNext = false)
        assertTrue(commands.contains(Player.COMMAND_SEEK_TO_PREVIOUS))
        assertTrue(commands.contains(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM))
        assertFalse(commands.contains(Player.COMMAND_SEEK_TO_NEXT))
        assertFalse(commands.contains(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM))
    }

    @Test
    fun `中间项同时声明上下集命令`() {
        val commands = commands(hasPrevious = true, hasNext = true)
        assertTrue(commands.contains(Player.COMMAND_SEEK_TO_PREVIOUS))
        assertTrue(commands.contains(Player.COMMAND_SEEK_TO_NEXT))
    }

    @Test
    fun `单项队列不声明切集命令`() {
        val commands = commands(hasPrevious = false, hasNext = false)
        assertFalse(commands.contains(Player.COMMAND_SEEK_TO_PREVIOUS))
        assertFalse(commands.contains(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM))
        assertFalse(commands.contains(Player.COMMAND_SEEK_TO_NEXT))
        assertFalse(commands.contains(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM))
    }

    @Test
    fun `不可控制状态不声明切集命令`() {
        val commands = commands(status = PlaybackStatus.IDLE, hasPrevious = true, hasNext = true)
        assertFalse(commands.contains(Player.COMMAND_SEEK_TO_PREVIOUS))
        assertFalse(commands.contains(Player.COMMAND_SEEK_TO_NEXT))
        assertFalse(commands.contains(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM))
    }
}
