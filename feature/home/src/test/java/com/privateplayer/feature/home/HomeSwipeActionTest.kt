package com.privateplayer.feature.home

import com.privateplayer.domain.model.TrashRetention
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeSwipeActionTest {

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
