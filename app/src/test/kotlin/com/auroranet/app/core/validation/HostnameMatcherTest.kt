package com.auroranet.app.core.validation

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HostnameMatcherTest {

    @Test
    fun `exact names match case-insensitively and ignore a trailing dot`() {
        assertTrue(HostnameMatcher.dnsMatches("dns.google", "dns.google"))
        assertTrue(HostnameMatcher.dnsMatches("DNS.Google", "dns.google"))
        assertTrue(HostnameMatcher.dnsMatches("dns.google.", "dns.google"))
        assertFalse(HostnameMatcher.dnsMatches("dns.google.com", "dns.google"))
    }

    @Test
    fun `a wildcard matches exactly one left-most label`() {
        assertTrue(HostnameMatcher.dnsMatches("foo.example.com", "*.example.com"))
        assertTrue(HostnameMatcher.dnsMatches("a1.example.com", "*.example.com"))
    }

    @Test
    fun `a wildcard never matches the apex`() {
        assertFalse(HostnameMatcher.dnsMatches("example.com", "*.example.com"))
    }

    @Test
    fun `a wildcard never matches multiple labels`() {
        assertFalse(HostnameMatcher.dnsMatches("a.b.example.com", "*.example.com"))
    }

    @Test
    fun `a wildcard respects the label boundary`() {
        assertFalse(HostnameMatcher.dnsMatches("notexample.com", "*.example.com"))
    }

    @Test
    fun `ip literals are recognised and DNS names are not`() {
        assertTrue(HostnameMatcher.isIpLiteral("8.8.8.8"))
        assertTrue(HostnameMatcher.isIpLiteral("2001:4860:4860::8888"))
        assertFalse(HostnameMatcher.isIpLiteral("dns.google"))
        assertFalse(HostnameMatcher.isIpLiteral("999.1.1.1"))
    }

    @Test
    fun `a missing certificate never matches`() {
        assertFalse(HostnameMatcher.matches("dns.google", null))
    }
}
