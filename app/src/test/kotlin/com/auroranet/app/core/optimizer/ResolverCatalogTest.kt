package com.auroranet.app.core.optimizer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import com.auroranet.app.core.validation.EndpointValidator
import java.net.InetAddress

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

    @Test
    fun `required providers are present with their published endpoints`() {
        val expected = mapOf(
            "google" to ("8.8.8.8" to "8.8.4.4"),
            "cloudflare" to ("1.1.1.1" to "1.0.0.1"),
            "quad9" to ("9.9.9.9" to "149.112.112.112"),
            "adguard" to ("94.140.14.14" to "94.140.15.15"),
            "opendns" to ("208.67.222.222" to "208.67.220.220"),
        )
        expected.forEach { (id, endpoints) ->
            val provider = ResolverCatalog.providerFor(id)
            assertNotNull("$id must exist", provider)
            assertEquals("$id primary", endpoints.first, provider!!.primaryIpv4)
            assertEquals("$id secondary", endpoints.second, provider.secondaryIpv4)
            assertNotNull("$id must expose a DoT hostname", provider.dotHost)
            assertEquals("$id bootstrap endpoints", listOf(endpoints.first, endpoints.second), provider.endpoints)
        }
    }

    @Test
    fun `every provider endpoint is a valid distinct IPv4 address`() {
        ResolverCatalog.providers.forEach { provider ->
            val endpoints = provider.endpoints
            assertEquals("${provider.providerId} has two endpoints", 2, endpoints.distinct().size)
            endpoints.forEach { endpoint ->
                assertTrue("$endpoint must be IPv4", EndpointValidator.isValidHost(endpoint) && !endpoint.contains(':'))
                assertEquals("$endpoint must be a literal", endpoint, InetAddress.getByName(endpoint).hostAddress)
            }
        }
    }

    @Test
    fun `every dot hostname is a valid dns name`() {
        ResolverCatalog.providers.forEach { provider ->
            val host = provider.dotHost
            assertNotNull("${provider.providerId} must support DoT", host)
            assertTrue("$host must be a valid DNS name", EndpointValidator.isValidDnsName(host!!))
        }
    }

    @Test
    fun `candidates carry the provider bootstrap addresses`() {
        ResolverCatalog.candidates.forEach { candidate ->
            val provider = ResolverCatalog.providerFor(candidate.providerId)
            assertNotNull(provider)
            assertEquals(provider!!.endpoints, candidate.bootstrapAddresses)
        }
    }

    @Test
    fun `cloudflare alias resolves to the catalog entry`() {
        assertEquals("cloudflare", ResolverCatalog.providerIdFor("one.one.one.one"))
    }
}
