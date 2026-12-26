package com.auroranet.app.data.smartdns

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DotResolverClientTest {

    @Test
    fun `protect runs on a bound socket before connect`() = runBlocking {
        var observedBound = false
        var observedConnected = true
        val client = DotResolverClient(
            host = "dns.example",
            addresses = listOf("127.0.0.1"),
            protector = { socket ->
                observedBound = socket.isBound
                observedConnected = socket.isConnected
                false
            },
        )

        val failure = runCatching { client.connect() }.exceptionOrNull()

        assertTrue(failure is SmartDnsUpstreamException)
        assertEquals("protect_failed", failure!!.message)
        assertTrue("protect() needs a bound socket with a valid descriptor", observedBound)
        assertFalse("protect() must run before the socket connects", observedConnected)
        client.close()
    }

    @Test
    fun `a failed protect aborts a query`() = runBlocking {
        val client = DotResolverClient(
            host = "dns.example",
            addresses = listOf("127.0.0.1"),
            protector = { false },
        )

        val failure = runCatching {
            client.query(byteArrayOf(0, 0, 1, 0, 0, 1, 0, 0, 0, 0, 0, 0))
        }.exceptionOrNull()

        assertTrue(failure is SmartDnsUpstreamException)
        assertEquals("protect_failed", failure!!.message)
        client.close()
    }

    @Test
    fun `self test reports false when the upstream cannot be protected`() = runBlocking {
        val client = DotResolverClient(
            host = "dns.example",
            addresses = listOf("127.0.0.1"),
            protector = { false },
        )

        assertFalse(client.selfTest())
        client.close()
    }

    @Test
    fun `no bootstrap address is a connect failure, not a crash`() = runBlocking {
        val client = DotResolverClient(
            host = "dns.example",
            addresses = emptyList(),
            protector = { true },
        )

        val failure = runCatching { client.connect() }.exceptionOrNull()

        assertTrue(failure is SmartDnsUpstreamException)
        assertEquals("connect", failure!!.message)
        client.close()
    }
}
