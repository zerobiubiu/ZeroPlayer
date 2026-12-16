package com.privateplayer.feature.home

import com.privateplayer.domain.model.PrivateFileIdentity
import com.privateplayer.domain.model.TrashRetention
import com.privateplayer.domain.repository.FileTreeEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeSwipeActionTest {

    private fun entry(directory: Boolean = false, video: Boolean = false) = FileTreeEntry(
        name = if (directory) "文件夹" else "影片.mp4",
        path = if (directory) "文件夹" else "影片.mp4",
        isDirectory = directory,
        identity = PrivateFileIdentity(1, 1),
        sizeBytes = 0,
        modifiedAt = 0,
        isVideo = video,
    )

    @Test
    fun `视频左滑包含详情移动删除`() {
        assertEquals(
            listOf(SwipeQuickAction.Details, SwipeQuickAction.Move, SwipeQuickAction.Delete),
            swipeQuickActions(entry(video = true), selectionMode = false, enabled = true),
        )
    }

    @Test
    fun `文件夹和非视频文件左滑只有移动删除`() {
        val expected = listOf(SwipeQuickAction.Move, SwipeQuickAction.Delete)
        assertEquals(expected, swipeQuickActions(entry(directory = true), selectionMode = false, enabled = true))
        assertEquals(expected, swipeQuickActions(entry(video = false), selectionMode = false, enabled = true))
        assertEquals(expected, swipeQuickActions(entry(directory = true, video = true), selectionMode = false, enabled = true))
    }

    @Test
    fun `多选或禁用时左滑没有快捷操作`() {
        assertTrue(swipeQuickActions(entry(video = true), selectionMode = true, enabled = true).isEmpty())
        assertTrue(swipeQuickActions(entry(video = true), selectionMode = false, enabled = false).isEmpty())
    }

    @Test
    fun `仅立即永久删除模式需要二次确认`() {
        assertTrue(deleteNeedsConfirmation(TrashRetention.IMMEDIATE))
        listOf(
            TrashRetention.SEVEN_DAYS,
            TrashRetention.FOURTEEN_DAYS,
            TrashRetention.THIRTY_DAYS,
        ).forEach { assertFalse(deleteNeedsConfirmation(it)) }
    }
}
