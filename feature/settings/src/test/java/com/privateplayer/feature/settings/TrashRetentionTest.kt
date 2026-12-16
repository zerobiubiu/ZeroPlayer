package com.privateplayer.feature.settings

import com.privateplayer.domain.model.TrashRetention
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TrashRetentionTest {
    private val day = 86_400_000L
    private val deletedAt = 1_700_000_000_000L

    @Test
    fun `immediate retention has no remaining days`() {
        assertNull(remainingRetentionDays(deletedAt, TrashRetention.IMMEDIATE, deletedAt))
    }

    @Test
    fun `remaining days round up within the retention window`() {
        assertEquals(7, remainingRetentionDays(deletedAt, TrashRetention.SEVEN_DAYS, deletedAt))
        assertEquals(7, remainingRetentionDays(deletedAt, TrashRetention.SEVEN_DAYS, deletedAt + day - 1))
        assertEquals(1, remainingRetentionDays(deletedAt, TrashRetention.SEVEN_DAYS, deletedAt + 6 * day))
        assertEquals(1, remainingRetentionDays(deletedAt, TrashRetention.SEVEN_DAYS, deletedAt + 7 * day - 1))
        assertEquals(14, remainingRetentionDays(deletedAt, TrashRetention.FOURTEEN_DAYS, deletedAt))
        assertEquals(30, remainingRetentionDays(deletedAt, TrashRetention.THIRTY_DAYS, deletedAt))
    }

    @Test
    fun `expired entries clamp to zero days`() {
        assertEquals(0, remainingRetentionDays(deletedAt, TrashRetention.SEVEN_DAYS, deletedAt + 7 * day))
        assertEquals(0, remainingRetentionDays(deletedAt, TrashRetention.SEVEN_DAYS, deletedAt + 8 * day))
        assertEquals(0, remainingRetentionDays(deletedAt, TrashRetention.THIRTY_DAYS, deletedAt + 60 * day))
    }
}
