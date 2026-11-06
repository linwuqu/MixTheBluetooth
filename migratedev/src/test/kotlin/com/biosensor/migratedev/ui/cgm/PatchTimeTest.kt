package com.biosensor.migratedev.ui.cgm

import org.junit.Assert.assertEquals
import org.junit.Test

/** 贴片卡上的时长格式（07 §9）：`2h15m`、`14d`，最多两级单位。 */
class PatchTimeTest {

    private fun minutes(value: Long): String = formatDuration(value * 60_000L)

    @Test
    fun `under a minute is spelled out`() {
        assertEquals("不足 1m", formatDuration(30_000L))
        assertEquals("不足 1m", formatDuration(0L))
        assertEquals("不足 1m", formatDuration(-5_000L))
    }

    @Test
    fun `minutes only below an hour`() {
        assertEquals("1m", minutes(1))
        assertEquals("59m", minutes(59))
    }

    @Test
    fun `hours keep the minutes remainder`() {
        assertEquals("2h15m", minutes(135))
        assertEquals("2h", minutes(120))
        assertEquals("23h59m", minutes(23 * 60 + 59))
    }

    @Test
    fun `days keep the hours remainder`() {
        assertEquals("14d", minutes(14 * 24 * 60))
        assertEquals("1d1h", minutes(24 * 60 + 60))
    }
}
