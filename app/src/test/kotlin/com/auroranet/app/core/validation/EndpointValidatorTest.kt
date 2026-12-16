package com.auroranet.app.core.validation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EndpointValidatorTest {

    @Test
    fun `accepts https with host and path`() {
        val result = EndpointValidator.validateHttps("https://www.gstatic.com/generate_204")
        assertTrue(result is UrlValidation.Valid)
        assertEquals("www.gstatic.com", (result as UrlValidation.Valid).host)
    }

    @Test
    fun `rejects cleartext http`() {
        val result = EndpointValidator.validateHttps("http://example.com/test")
        assertEquals(UrlValidation.Reason.NOT_HTTPS, (result as UrlValidation.Invalid).reason)
    }

    @Test
    fun `rejects empty input`() {
        assertEquals(UrlValidation.Reason.EMPTY, (EndpointValidator.validateHttps("   ") as UrlValidation.Invalid).reason)
    }

    @Test
    fun `rejects credentials embedded in the url`() {
        val result = EndpointValidator.validateHttps("https://user:secret@example.com/file")
        assertEquals(
            UrlValidation.Reason.EMBEDDED_CREDENTIALS,
            (result as UrlValidation.Invalid).reason,
        )
    }

    @Test
    fun `rejects a url without a host`() {
        val result = EndpointValidator.validateHttps("https://")
        assertEquals(UrlValidation.Reason.MISSING_HOST, (result as UrlValidation.Invalid).reason)
    }

    @Test
    fun `rejects malformed urls`() {
        val result = EndpointValidator.validateHttps("https://exa mple.com")
        assertEquals(UrlValidation.Reason.MALFORMED, (result as UrlValidation.Invalid).reason)
    }

    @Test
    fun `accepts ipv4 literals`() {
        val result = EndpointValidator.validateHttps("https://1.1.1.1/cdn-cgi/trace")
        assertTrue(result is UrlValidation.Valid)
    }

    @Test
    fun `rejects out-of-range ipv4 octets`() {
        assertFalse(EndpointValidator.isValidHost("999.1.1.1"))
    }

    @Test
    fun `accepts ipv6 literals`() {
        assertTrue(EndpointValidator.isValidHost("[2606:4700:4700::1111]"))
        assertTrue(EndpointValidator.isValidHost("2606:4700:4700::1111"))
    }

    @Test
    fun `normalizes host input by stripping scheme, path and port`() {
        assertEquals("cloudflare.com", EndpointValidator.normalizeHost("https://cloudflare.com/path?x=1"))
        assertEquals("1.1.1.1", EndpointValidator.normalizeHost("1.1.1.1:443"))
        assertNull(EndpointValidator.normalizeHost("not a host"))
        assertNull(EndpointValidator.normalizeHost(""))
    }

    @Test
    fun `host validation rejects overly long and empty values`() {
        assertFalse(EndpointValidator.isValidHost(""))
        assertFalse(EndpointValidator.isValidHost("a".repeat(300)))
    }
}
