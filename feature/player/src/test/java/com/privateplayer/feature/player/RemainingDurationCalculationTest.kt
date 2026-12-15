package com.privateplayer.feature.player

import org.junit.Assert.assertEquals
import org.junit.Test

class RemainingDurationCalculationTest {

    @Test
    fun `2x speed halves remaining duration`() {
        val tenMinutes = 10 * 60_000L
        assertEquals(5 * 60_000L, calculateRemainingDurationMs(tenMinutes, 0L, 2.0f))
        assertEquals(2 * 60_000L + 30_000L, calculateRemainingDurationMs(tenMinutes, 5 * 60_000L, 2.0f))
    }

    @Test
    fun `half speed doubles remaining duration`() {
        val tenMinutes = 10 * 60_000L
        assertEquals(20 * 60_000L, calculateRemainingDurationMs(tenMinutes, 0L, 0.5f))
    }

    @Test
    fun `1x speed preserves raw remaining duration`() {
        assertEquals(123_456L, calculateRemainingDurationMs(200_000L, 76_544L, 1.0f))
    }

    @Test
    fun `ended or unknown duration returns zero without negative value`() {
        assertEquals(0L, calculateRemainingDurationMs(0L, 0L, 2.0f))
        assertEquals(0L, calculateRemainingDurationMs(600_000L, 300_000L, 2.0f, ended = true))
        assertEquals(0L, calculateRemainingDurationMs(600_000L, 650_000L, 2.0f))
    }

    @Test
    fun `invalid speed falls back to 1x`() {
        assertEquals(300_000L, calculateRemainingDurationMs(600_000L, 300_000L, 0f))
        assertEquals(300_000L, calculateRemainingDurationMs(600_000L, 300_000L, Float.NaN))
    }
}
