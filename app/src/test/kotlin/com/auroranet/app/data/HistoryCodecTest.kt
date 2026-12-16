package com.auroranet.app.data

import com.auroranet.app.core.model.HistoryKind
import com.auroranet.app.core.model.HistoryMetricKeys
import com.auroranet.app.core.model.HistoryRecord
import com.auroranet.app.core.model.HistoryTagKeys
import com.auroranet.app.data.diagnostics.DnsTargets
import com.auroranet.app.data.diagnostics.ProbePresets
import com.auroranet.app.data.local.HistoryCodec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HistoryCodecTest {

    private val record = HistoryRecord(
        id = "abc",
        timestampMillis = 1_700_000_000_000,
        kind = HistoryKind.LATENCY,
        metrics = mapOf(
            HistoryMetricKeys.MEDIAN_MS to 42.5,
            HistoryMetricKeys.FAILURE_RATE to 0.25,
        ),
        tags = mapOf(
            HistoryTagKeys.TRANSPORT to "CELLULAR",
            HistoryTagKeys.VPN to "false",
        ),
    )

    @Test
    fun `round trips records without losing numbers or tags`() {
        val decoded = HistoryCodec.decode(HistoryCodec.encode(listOf(record)))
        assertEquals(1, decoded.size)
        assertEquals(record, decoded.first())
    }

    @Test
    fun `blank and corrupt payloads decode to an empty list`() {
        assertTrue(HistoryCodec.decode(null).isEmpty())
        assertTrue(HistoryCodec.decode("").isEmpty())
        assertTrue(HistoryCodec.decode("not json").isEmpty())
        assertTrue(HistoryCodec.decode("""{"unexpected":true}""").isEmpty())
    }

    @Test
    fun `unknown fields are ignored for forward compatibility`() {
        val raw = """[{"id":"x","timestampMillis":1,"kind":"DNS","metrics":{},"tags":{},"futureField":7}]"""
        val decoded = HistoryCodec.decode(raw)
        assertEquals(1, decoded.size)
        assertEquals(HistoryKind.DNS, decoded.first().kind)
    }

    @Test
    fun `empty list encodes and decodes`() {
        assertTrue(HistoryCodec.decode(HistoryCodec.encode(emptyList())).isEmpty())
    }
}

class ProbePresetsTest {

    @Test
    fun `default preset exists`() {
        assertNotNull(ProbePresets.byId(ProbePresets.DEFAULT_ID))
    }

    @Test
    fun `custom preset resolves a valid host`() {
        val endpoint = ProbePresets.resolve(ProbePresets.CUSTOM_ID, "https://example.com/path")
        assertNotNull(endpoint)
        assertEquals("example.com", endpoint!!.host)
    }

    @Test
    fun `custom preset rejects an invalid host`() {
        assertNull(ProbePresets.resolve(ProbePresets.CUSTOM_ID, "not a host"))
        assertNull(ProbePresets.resolve(ProbePresets.CUSTOM_ID, ""))
    }

    @Test
    fun `unknown preset id falls back to the default endpoint`() {
        val endpoint = ProbePresets.resolve("does_not_exist", "")
        assertEquals(ProbePresets.DEFAULT_ID, endpoint!!.presetId)
    }

    @Test
    fun `dns targets are parsed, normalized, de-duplicated and capped`() {
        val parsed = DnsTargets.parse("cloudflare.com, https://google.com/x, cloudflare.com")
        assertEquals(listOf("cloudflare.com", "google.com"), parsed)

        val many = (1..20).joinToString(",") { "host$it.example.com" }
        assertTrue(DnsTargets.parse(many).size <= 6)
    }

    @Test
    fun `dns targets drop invalid entries`() {
        assertTrue(DnsTargets.parse(" , ,not a host ").isEmpty())
    }
}
