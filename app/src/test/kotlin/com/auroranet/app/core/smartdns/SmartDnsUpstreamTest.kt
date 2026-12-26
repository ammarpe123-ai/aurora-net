package com.auroranet.app.core.smartdns

import com.auroranet.app.core.optimizer.ResolverCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SmartDnsUpstreamTest {

    @Test
    fun `every catalog provider maps to its own host and bootstrap endpoints`() {
        ResolverCatalog.providers.forEach { provider ->
            val plan = SmartDnsUpstream.planFor(provider.dotHost!!, provider.providerId)

            assertEquals(provider.dotHost, plan?.dotHost)
            assertEquals(provider.endpoints, plan?.bootstrapAddresses)
            assertFalse(plan!!.needsResolution)
        }
    }

    @Test
    fun `a documented alias maps to the canonical host`() {
        val plan = SmartDnsUpstream.planFor("one.one.one.one", "cloudflare")

        assertEquals("1dot1dot1dot1.cloudflare-dns.com", plan?.dotHost)
        assertEquals(listOf("1.1.1.1", "1.0.0.1"), plan?.bootstrapAddresses)
    }

    @Test
    fun `a provider cannot be paired with another provider host`() {
        assertNull(SmartDnsUpstream.planFor("dns.google", "cloudflare"))
        assertNull(SmartDnsUpstream.planFor("dns.quad9.net", "adguard"))
    }

    @Test
    fun `a custom host is resolved by the caller`() {
        val plan = SmartDnsUpstream.planFor("DNS.Example.org.", ResolverCatalog.PROVIDER_CUSTOM)

        assertEquals("dns.example.org", plan?.dotHost)
        assertTrue(plan!!.needsResolution)
    }

    @Test
    fun `malformed or empty hosts are rejected`() {
        assertNull(SmartDnsUpstream.planFor("not a host", "custom"))
        assertNull(SmartDnsUpstream.planFor("", "google"))
        assertNull(SmartDnsUpstream.planFor("   ", "google"))
    }
}
