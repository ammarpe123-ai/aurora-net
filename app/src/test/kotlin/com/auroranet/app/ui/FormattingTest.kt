package com.auroranet.app.ui

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.Locale

class FormattingTest {

    private lateinit var previous: Locale

    @Before
    fun setUp() {
        previous = Locale.getDefault()
        Locale.setDefault(Locale.US)
    }

    @After
    fun tearDown() {
        Locale.setDefault(previous)
    }

    @Test
    fun `decimal formatting rounds and handles null`() {
        assertEquals("12.3", formatDecimal(12.34, 1))
        assertEquals("12", formatDecimal(12.4, 0))
        assertEquals("—", formatDecimal(null))
        assertEquals("—", formatDecimal(Double.NaN))
    }

    @Test
    fun `percent formatting converts a fraction`() {
        assertEquals("26%", formatPercent(0.256, 0))
        assertEquals("100%", formatPercent(1.0, 0))
        assertEquals("—", formatPercent(null))
    }

    @Test
    fun `mbps formatting divides bits by one million`() {
        assertEquals("8.0", formatMbps(8_000_000.0))
        assertEquals("—", formatMbps(null))
    }

    @Test
    fun `kbps formatting switches to mbps above one thousand`() {
        assertEquals("1.5 Mbps", formatKbps(1_500))
        assertEquals("800 kbps", formatKbps(800))
        assertEquals("—", formatKbps(null))
        assertEquals("—", formatKbps(0))
    }

    @Test
    fun `byte formatting uses binary units`() {
        assertEquals("2.00 MB", formatBytes(2L * 1024 * 1024))
        assertEquals("1.0 KB", formatBytes(1024))
        assertEquals("512 B", formatBytes(512))
        assertEquals("0 B", formatBytes(0))
    }

    @Test
    fun `timestamp formatting produces a non-empty localized string`() {
        assertTrue(formatTimestamp(1_700_000_000_000).isNotBlank())
    }

    @Test
    fun `signal formatting appends the unit or shows a dash`() {
        assertEquals("-95 dBm", formatSignalValue(-95, "dBm"))
        assertEquals("—", formatSignalValue(null, "dBm"))
    }
}
