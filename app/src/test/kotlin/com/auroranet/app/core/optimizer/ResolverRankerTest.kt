package com.auroranet.app.core.optimizer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ResolverRankerTest {

    private fun attempt(rtt: Double?, error: String? = null, handshake: Double? = 80.0, bytes: Int = 120) =
        ResolverAttempt(queryMillis = rtt, errorCode = error, handshakeMillis = handshake, bytes = bytes)

    private fun measure(vararg attempts: ResolverAttempt, current: Boolean = false) =
        ResolverRanker.measure("dns.example", "custom", current, attempts.toList())

    @Test
    fun `three answers produce a validated resolver with a median query time`() {
        val probe = measure(attempt(50.0), attempt(30.0), attempt(40.0))

        assertEquals(3, probe.attempts)
        assertEquals(3, probe.successes)
        assertEquals(40.0, probe.rttMillis!!, 0.001)
        assertEquals(1.0, probe.successRate, 0.001)
        assertTrue(probe.tlsValidated)
        assertEquals(ResolverVerdict.VALIDATED, ResolverRanker.verdict(probe))
        assertTrue(ResolverRanker.isReliable(probe))
        assertEquals(360, probe.bytesTransferred)
        assertEquals(80.0, probe.handshakeMillis!!, 0.001)
    }

    @Test
    fun `one answer out of three is unreliable and never recommended`() {
        val probe = measure(
            attempt(40.0),
            attempt(null, ResolverProbe.ERROR_TIMEOUT, handshake = null),
            attempt(null, ResolverProbe.ERROR_TIMEOUT, handshake = null),
        )

        assertEquals(1, probe.successes)
        assertEquals(2, probe.timeouts)
        assertEquals(ResolverVerdict.UNSTABLE, ResolverRanker.verdict(probe))
        assertFalse(ResolverRanker.isReliable(probe))
        assertNull(ResolverRanker.recommended(listOf(probe)))
    }

    @Test
    fun `two answers out of three still count as reliable`() {
        val probe = measure(
            attempt(60.0),
            attempt(50.0),
            attempt(null, ResolverProbe.ERROR_TLS_FAILED, handshake = null),
        )

        assertEquals(2, probe.successes)
        assertEquals(ResolverVerdict.VALIDATED, ResolverRanker.verdict(probe))
        assertTrue(ResolverRanker.isReliable(probe))
    }

    @Test
    fun `a hostname mismatch disqualifies a provider even when other attempts answered`() {
        val probe = measure(
            attempt(30.0),
            attempt(35.0),
            attempt(null, ResolverProbe.ERROR_HOSTNAME_MISMATCH, handshake = null),
        )

        assertTrue(probe.hostnameMismatch)
        assertFalse(probe.tlsValidated)
        assertEquals(ResolverVerdict.HOSTNAME_MISMATCH, ResolverRanker.verdict(probe))
        assertFalse(ResolverRanker.isReliable(probe))
    }

    @Test
    fun `no answers at all is unreachable and keeps the timeout count`() {
        val probe = measure(
            attempt(null, ResolverProbe.ERROR_TIMEOUT, handshake = null),
            attempt(null, ResolverProbe.ERROR_TIMEOUT, handshake = null),
            attempt(null, ResolverProbe.ERROR_TIMEOUT, handshake = null),
        )

        assertFalse(probe.reachable)
        assertEquals(3, probe.timeouts)
        assertEquals(ResolverProbe.ERROR_TIMEOUT, probe.errorCode)
        assertEquals(ResolverVerdict.UNREACHABLE, ResolverRanker.verdict(probe))
    }

    @Test
    fun `an answered but slow provider is reliable without being the first choice`() {
        val slow = measure(attempt(420.0), attempt(400.0), attempt(410.0))
        val fast = ResolverRanker.measure(
            "fast.example",
            "custom",
            false,
            listOf(attempt(40.0), attempt(35.0), attempt(38.0)),
        )

        assertEquals(ResolverVerdict.SLOW, ResolverRanker.verdict(slow))
        assertTrue(ResolverRanker.isReliable(slow))
        assertEquals("fast.example", ResolverRanker.rank(listOf(slow, fast)).first().host)
    }

    @Test
    fun `ranking puts validated before slow before unreliable before unreachable`() {
        val validated = ResolverRanker.measure("v.example", "custom", false, listOf(attempt(90.0)))
        val slow = ResolverRanker.measure("s.example", "custom", false, listOf(attempt(400.0)))
        val unstable = ResolverRanker.measure(
            "u.example",
            "custom",
            false,
            listOf(attempt(20.0), attempt(null, ResolverProbe.ERROR_BLOCKED, handshake = null)),
        )
        val unreachable = ResolverRanker.measure(
            "x.example",
            "custom",
            false,
            listOf(attempt(null, ResolverProbe.ERROR_BLOCKED, handshake = null)),
        )

        val ranked = ResolverRanker.rank(listOf(unreachable, unstable, slow, validated))

        assertEquals(listOf("v.example", "s.example", "u.example", "x.example"), ranked.map { it.host })
        assertEquals("v.example", ResolverRanker.recommended(ranked)?.host)
    }

    @Test
    fun `a single-shot probe keeps the legacy semantics`() {
        val probe = ResolverProbe("dns.google", "google", reachable = true, rttMillis = 42.0)

        assertEquals(1, probe.attempts)
        assertEquals(1, probe.successes)
        assertEquals(ResolverVerdict.VALIDATED, ResolverRanker.verdict(probe))
    }

    @Test
    fun `nothing measured is reported as not measured instead of a guess`() {
        val probe = ResolverProbe(
            host = "dns.google",
            providerId = "google",
            reachable = false,
            attempts = 0,
            successes = 0,
            tlsValidated = false,
        )

        assertEquals(0, probe.attempts)
        assertEquals(ResolverVerdict.NOT_MEASURED, ResolverRanker.verdict(probe))
        assertFalse(ResolverRanker.isReliable(probe))
    }

    @Test
    fun `a failed single probe is unreachable, not unmeasured`() {
        val probe = ResolverProbe("dns.google", "google", reachable = false, errorCode = ResolverProbe.ERROR_BLOCKED)

        assertEquals(ResolverVerdict.UNREACHABLE, ResolverRanker.verdict(probe))
    }
}
