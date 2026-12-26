package com.auroranet.app.core.rules

import com.auroranet.app.core.model.NetworkSnapshot
import com.auroranet.app.core.model.SignalAvailability
import com.auroranet.app.core.model.SignalSnapshot
import com.auroranet.app.core.model.Transport
import com.auroranet.app.core.optimizer.PrivateDnsMode
import com.auroranet.app.core.optimizer.PrivateDnsState
import com.auroranet.app.core.optimizer.ResolverProbe
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ConnectionAdvisorTest {

    private fun snapshot(
        transport: Transport = Transport.CELLULAR,
        vpn: Boolean = false,
        metered: Boolean = true,
        validated: Boolean = true,
        available: Set<Transport> = setOf(transport),
        downstreamKbps: Int? = 20_000,
        upstreamKbps: Int? = 5_000,
        connected: Boolean = true,
    ) = NetworkSnapshot(
        timestampMillis = 1L,
        connected = connected,
        transport = transport,
        vpnActive = vpn,
        validated = validated,
        internetCapable = connected,
        metered = metered,
        cellularGeneration = "LTE",
        downstreamKbps = downstreamKbps,
        upstreamKbps = upstreamKbps,
        availableTransports = available,
    )

    private fun signal(rsrp: Int? = -85, availability: SignalAvailability = SignalAvailability.AVAILABLE) =
        SignalSnapshot(timestampMillis = 1L, availability = availability, rsrp = rsrp)

    private fun assess(
        network: NetworkSnapshot? = snapshot(),
        signal: SignalSnapshot? = signal(),
        privateDns: PrivateDnsState? = PrivateDnsState(PrivateDnsMode.OPPORTUNISTIC),
        probes: List<ResolverProbe> = emptyList(),
    ) = ConnectionAdvisor.assess(
        ConnectionAdvisorInput(
            network = network,
            signal = signal,
            privateDns = privateDns,
            resolverProbes = probes,
            latencyMedianMillis = 60.0,
        ),
    )

    @Test
    fun `no network is reported as offline with a fix-first recommendation`() {
        val advice = assess(network = null)

        assertEquals(listOf(AdvisorNote.OFFLINE), advice.notes.map { it.note })
        assertEquals(AdvisorRecommendation.FIX_CONNECTION_FIRST, advice.recommendation)
        assertFalse(advice.comparisonAvailable)
        assertFalse(advice.dataCostDisclosureRequired)
    }

    @Test
    fun `a disconnected snapshot is offline too`() {
        val advice = assess(network = snapshot(connected = false))

        assertEquals(AdvisorNote.OFFLINE, advice.notes.first().note)
        assertEquals(AdvisorRecommendation.FIX_CONNECTION_FIRST, advice.recommendation)
    }

    @Test
    fun `a metered validated cellular link reports its facts and offers no comparison`() {
        val advice = assess()
        val notes = advice.notes.map { it.note }

        assertTrue(notes.contains(AdvisorNote.CELLULAR_ACTIVE))
        assertTrue(notes.contains(AdvisorNote.METERED_LINK))
        assertTrue(notes.contains(AdvisorNote.VALIDATED))
        assertTrue(notes.contains(AdvisorNote.LINK_ESTIMATE))
        assertTrue(notes.contains(AdvisorNote.SIGNAL_MEASURED))
        assertTrue(notes.contains(AdvisorNote.COMPARISON_UNAVAILABLE))
        assertFalse(advice.comparisonAvailable)
        assertEquals(AdvisorRecommendation.STAY_ON_CURRENT_LINK, advice.recommendation)
        assertEquals(-85.0, advice.notes.first { it.note == AdvisorNote.SIGNAL_MEASURED }.measured!!, 0.001)
        assertEquals(20_000.0, advice.notes.first { it.note == AdvisorNote.LINK_ESTIMATE }.measured!!, 0.001)
        assertEquals(5_000.0, advice.notes.first { it.note == AdvisorNote.LINK_ESTIMATE }.secondary!!, 0.001)
    }

    @Test
    fun `a vpn tunnel is reported and never treated as something to change`() {
        val advice = assess(
            network = snapshot(transport = Transport.VPN, vpn = true, available = setOf(Transport.VPN, Transport.CELLULAR)),
        )

        assertTrue(advice.notes.any { it.note == AdvisorNote.VPN_TUNNEL_ACTIVE })
        assertEquals(AdvisorRecommendation.STAY_ON_CURRENT_LINK, advice.recommendation)
    }

    @Test
    fun `both transports available offers a manual comparison and discloses the data cost`() {
        val advice = assess(
            network = snapshot(available = setOf(Transport.CELLULAR, Transport.WIFI), metered = true),
        )

        assertTrue(advice.comparisonAvailable)
        assertTrue(advice.dataCostDisclosureRequired)
        assertTrue(advice.notes.any { it.note == AdvisorNote.COMPARISON_AVAILABLE })
        assertEquals(AdvisorRecommendation.COMPARE_LINKS_MANUALLY, advice.recommendation)
    }

    @Test
    fun `an unmetered comparison needs no data warning`() {
        val advice = assess(
            network = snapshot(transport = Transport.WIFI, available = setOf(Transport.WIFI, Transport.CELLULAR), metered = false),
        )

        assertTrue(advice.comparisonAvailable)
        assertFalse(advice.dataCostDisclosureRequired)
        assertTrue(advice.notes.any { it.note == AdvisorNote.UNMETERED_LINK })
    }

    @Test
    fun `an unvalidated connection is fixed before anything else`() {
        val advice = assess(network = snapshot(validated = false))

        assertTrue(advice.notes.any { it.note == AdvisorNote.NOT_VALIDATED })
        assertEquals(AdvisorRecommendation.FIX_CONNECTION_FIRST, advice.recommendation)
    }

    @Test
    fun `a broken private dns hostname is flagged before comparing links`() {
        val advice = assess(
            privateDns = PrivateDnsState(PrivateDnsMode.HOSTNAME, "broken.example"),
            probes = listOf(
                ResolverProbe("broken.example", "custom", reachable = false, errorCode = "blocked", isCurrentSetting = true),
                ResolverProbe("dns.google", "google", reachable = true, rttMillis = 40.0),
            ),
            network = snapshot(available = setOf(Transport.CELLULAR, Transport.WIFI)),
        )

        assertTrue(advice.notes.any { it.note == AdvisorNote.ENCRYPTED_DNS_NOT_VALIDATED })
        assertEquals(AdvisorRecommendation.VALIDATE_DNS_FIRST, advice.recommendation)
    }

    @Test
    fun `a validated private dns hostname is reported as validated`() {
        val advice = assess(
            privateDns = PrivateDnsState(PrivateDnsMode.HOSTNAME, "dns.google"),
            probes = listOf(ResolverProbe("dns.google", "google", reachable = true, rttMillis = 40.0, isCurrentSetting = true)),
        )

        assertTrue(advice.notes.any { it.note == AdvisorNote.ENCRYPTED_DNS_VALIDATED })
        assertEquals(AdvisorRecommendation.STAY_ON_CURRENT_LINK, advice.recommendation)
    }

    @Test
    fun `unmeasured dns is stated as unmeasured`() {
        val advice = assess(probes = emptyList())

        assertTrue(advice.notes.any { it.note == AdvisorNote.ENCRYPTED_DNS_NOT_MEASURED })
    }

    @Test
    fun `missing signal and link estimate are stated instead of guessed`() {
        val advice = assess(
            network = snapshot(downstreamKbps = null, upstreamKbps = null),
            signal = signal(rsrp = null, availability = SignalAvailability.PERMISSION_REQUIRED),
        )

        assertTrue(advice.notes.any { it.note == AdvisorNote.SIGNAL_UNAVAILABLE })
        assertTrue(advice.notes.any { it.note == AdvisorNote.LINK_ESTIMATE_UNAVAILABLE })
    }

    @Test
    fun `a weak signal is reported as weak`() {
        val advice = assess(signal = signal(rsrp = -118))

        assertTrue(advice.notes.any { it.note == AdvisorNote.SIGNAL_WEAK })
    }
}
