package com.auroranet.app.core.smartdns

import com.auroranet.app.core.model.NetworkSnapshot
import com.auroranet.app.core.model.Transport
import com.auroranet.app.core.optimizer.ResolverProbe
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SmartDnsEligibilityTest {

    private fun network(connected: Boolean = true, vpn: Boolean = false) = NetworkSnapshot(
        timestampMillis = 1L,
        connected = connected,
        transport = Transport.CELLULAR,
        vpnActive = vpn,
        validated = true,
        internetCapable = true,
        metered = true,
    )

    private fun probe(
        host: String,
        rtt: Double?,
        provider: String = "cloudflare",
        successRate: Double = 1.0,
    ) = ResolverProbe(
        host = host,
        providerId = provider,
        reachable = rtt != null,
        rttMillis = rtt,
        attempts = 3,
        successes = if (rtt == null) 0 else (successRate * 3).toInt(),
        tlsValidated = true,
        p95Millis = rtt,
        jitterMillis = 5.0,
    )

    @Test
    fun `only reliable resolvers are offered and the measured best is first`() {
        val probes = listOf(
            probe("slow.example", 220.0),
            probe("fast.example", 25.0),
            probe("flaky.example", 10.0, successRate = 0.33),
            probe("dead.example", null),
        )
        val options = SmartDnsEligibility.options(probes)

        assertEquals(listOf("fast.example", "slow.example"), options.map { it.host })
        assertEquals("fast.example", SmartDnsEligibility.best(probes)?.host)
    }

    @Test
    fun `no validated resolver blocks Connect`() {
        assertNull(SmartDnsEligibility.best(emptyList()))
        assertEquals(
            SmartDnsBlocker.NO_RESOLVER,
            SmartDnsEligibility.blocker(network(), null, ownConnectionActive = false),
        )
    }

    @Test
    fun `offline network blocks Connect`() {
        val option = SmartDnsEligibility.best(listOf(probe("dns.google", 30.0)))
        assertEquals(
            SmartDnsBlocker.NO_NETWORK,
            SmartDnsEligibility.blocker(network(connected = false), option, ownConnectionActive = false),
        )
    }

    @Test
    fun `another VPN blocks Connect and is never disabled by the app`() {
        val option = SmartDnsEligibility.best(listOf(probe("dns.google", 30.0)))
        assertEquals(
            SmartDnsBlocker.OTHER_VPN,
            SmartDnsEligibility.blocker(network(vpn = true), option, ownConnectionActive = false),
        )
        // While our own service is the VPN, the same snapshot must not block reconnect.
        assertNull(SmartDnsEligibility.blocker(network(vpn = true), option, ownConnectionActive = true))
    }

    @Test
    fun `eligible Connect passes the blocker check`() {
        val option = SmartDnsEligibility.best(listOf(probe("dns.google", 30.0)))
        assertNull(SmartDnsEligibility.blocker(network(), option, ownConnectionActive = false))
    }

    @Test
    fun `tunnel plan routes only host routes for the virtual resolvers`() {
        assertEquals(listOf("10.111.222.1/32", "fd00:1111:2222::1/128"), SmartDnsTunnelPlan.routes)
        assertFalse(SmartDnsTunnelPlan.routes.any { it.startsWith("0.0.0.0") || it.startsWith("::/0") })
        assertTrue(SmartDnsTunnelPlan.isVirtualDns(SmartDnsTunnelPlan.IPV4_DNS))
        assertTrue(SmartDnsTunnelPlan.isVirtualDns(SmartDnsTunnelPlan.IPV6_DNS))
        assertFalse(SmartDnsTunnelPlan.isVirtualDns(byteArrayOf(8, 8, 8, 8)))
    }

    @Test
    fun `runtime state is active only while the tunnel is really up`() {
        assertFalse(SmartDnsRuntimeState().isActive)
        assertTrue(SmartDnsRuntimeState(connection = SmartDnsConnection.CONNECTED).isActive)
        assertTrue(SmartDnsRuntimeState(connection = SmartDnsConnection.RECONNECTING).isActive)
        assertFalse(SmartDnsRuntimeState(connection = SmartDnsConnection.ERROR).isActive)
        assertFalse(SmartDnsRuntimeState(connection = SmartDnsConnection.IDLE).isActive)
    }
}
