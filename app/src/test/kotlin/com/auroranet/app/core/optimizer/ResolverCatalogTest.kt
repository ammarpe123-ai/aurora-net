package com.auroranet.app.core.optimizer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ResolverCatalogTest {

    @Test
    fun `catalog holds unique, scheme-free hostnames`() {
        val hosts = ResolverCatalog.candidates.map { it.host }

        assertEquals(hosts.size, hosts.distinct().size)
        hosts.forEach { host ->
            assertTrue("$host must be a bare hostname", host.contains('.'))
            assertFalse("$host must not carry a scheme", host.contains("://"))
            assertFalse("$host must not carry a port", host.contains(':'))
            assertFalse("$host must not carry a path", host.contains('/'))
            assertEquals(host, host.lowercase())
        }
    }

    @Test
    fun `catalog providers are distinct`() {
        val ids = ResolverCatalog.candidates.map { it.providerId }

        assertEquals(ids.size, ids.distinct().size)
        assertFalse(ids.contains(ResolverCatalog.PROVIDER_CUSTOM))
    }

    @Test
    fun `provider lookup tolerates case, spaces and a trailing dot`() {
        assertEquals("google", ResolverCatalog.providerIdFor("  DNS.Google. "))
        assertEquals("cloudflare", ResolverCatalog.providerIdFor("1dot1dot1dot1.cloudflare-dns.com"))
    }

    @Test
    fun `unknown hostnames are reported as custom`() {
        assertEquals(ResolverCatalog.PROVIDER_CUSTOM, ResolverCatalog.providerIdFor("dns.example.org"))
        assertEquals(ResolverCatalog.PROVIDER_CUSTOM, ResolverCatalog.providerIdFor(null))
        assertEquals(ResolverCatalog.PROVIDER_CUSTOM, ResolverCatalog.providerIdFor(""))
        assertNull(ResolverCatalog.byHost(""))
    }

    @Test
    fun `probe targets are the catalog when no hostname is configured`() {
        assertEquals(ResolverCatalog.candidates, ResolverCatalog.probeTargets(null))
        assertEquals(ResolverCatalog.candidates, ResolverCatalog.probeTargets("   "))
    }

    @Test
    fun `a configured catalog hostname is not probed twice`() {
        val targets = ResolverCatalog.probeTargets("dns.google")

        assertEquals(ResolverCatalog.candidates.size, targets.size)
        assertNotNull(targets.firstOrNull { it.host == "dns.google" })
    }

    @Test
    fun `a configured custom hostname is added once`() {
        val targets = ResolverCatalog.probeTargets("DNS.Example.org.")

        assertEquals(ResolverCatalog.candidates.size + 1, targets.size)
        val custom = targets.last()
        assertEquals("dns.example.org", custom.host)
        assertEquals(ResolverCatalog.PROVIDER_CUSTOM, custom.providerId)
    }
}
