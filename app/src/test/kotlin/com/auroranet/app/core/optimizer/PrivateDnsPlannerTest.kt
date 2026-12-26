package com.auroranet.app.core.optimizer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PrivateDnsPlannerTest {

    private fun probe(
        host: String,
        rtt: Double?,
        providerId: String = "cloudflare",
        current: Boolean = false,
    ) = ResolverProbe(
        host = host,
        providerId = providerId,
        reachable = rtt != null,
        rttMillis = rtt,
        isCurrentSetting = current,
    )

    /** A provider that answered only one of three attempts: reachable, but not trustworthy. */
    private fun flakyProbe(host: String, rtt: Double, providerId: String = "cloudflare") = ResolverProbe(
        host = host,
        providerId = providerId,
        reachable = true,
        rttMillis = rtt,
        attempts = 3,
        successes = 1,
        timeouts = 2,
        tlsValidated = true,
    )

    /** A provider that answered every attempt but slowly. */
    private fun slowProbe(host: String, rtt: Double, providerId: String = "cloudflare") = ResolverProbe(
        host = host,
        providerId = providerId,
        reachable = true,
        rttMillis = rtt,
        attempts = 3,
        successes = 3,
        tlsValidated = true,
    )

    @Test
    fun `best validated ignores unreachable and unmeasured candidates`() {
        val best = PrivateDnsPlanner.bestValidated(
            listOf(
                probe("a.example", null),
                probe("b.example", 80.0, "google"),
                probe("c.example", 45.0, "quad9"),
                ResolverProbe("d.example", "custom", reachable = true, rttMillis = null),
            ),
        )

        assertEquals("c.example", best?.host)
    }

    @Test
    fun `best validated is null when nothing answered`() {
        assertNull(PrivateDnsPlanner.bestValidated(listOf(probe("a.example", null))))
        assertNull(PrivateDnsPlanner.bestValidated(emptyList()))
    }

    @Test
    fun `meaningful gain needs both the fraction and the absolute margin`() {
        assertTrue(PrivateDnsPlanner.isMeaningfullyFaster(100.0, 60.0))
        assertFalse("19 ms saved is under the 20 ms floor", PrivateDnsPlanner.isMeaningfullyFaster(60.0, 41.0))
        assertFalse("20 percent is under the 25 percent fraction", PrivateDnsPlanner.isMeaningfullyFaster(200.0, 155.0))
        assertFalse(PrivateDnsPlanner.isMeaningfullyFaster(0.0, 10.0))
        assertFalse(PrivateDnsPlanner.isMeaningfullyFaster(50.0, -1.0))
    }

    @Test
    fun `no measurement keeps the setting untouched`() {
        val decision = PrivateDnsPlanner.decide(
            state = PrivateDnsState(PrivateDnsMode.OPPORTUNISTIC),
            probes = emptyList(),
            dnsMedianMillis = null,
            dnsFailureRate = 0.0,
        )

        assertEquals(PrivateDnsDecision.Keep(ActionReason.NOTHING_TO_CHANGE), decision)
    }

    @Test
    fun `failures take priority over latency`() {
        val decision = PrivateDnsPlanner.decide(
            state = PrivateDnsState(PrivateDnsMode.OPPORTUNISTIC),
            probes = listOf(probe("dns.google", 40.0, "google")),
            dnsMedianMillis = 300.0,
            dnsFailureRate = 0.2,
        )

        val switch = decision as PrivateDnsDecision.SwitchTo
        assertEquals(ActionReason.DNS_FAILURES, switch.reason)
        assertEquals("dns.google", switch.host)
        assertEquals(20.0, switch.measuredValue!!, 0.001)
    }

    @Test
    fun `slow lookups justify a switch to the fastest provider`() {
        val decision = PrivateDnsPlanner.decide(
            state = PrivateDnsState(PrivateDnsMode.OFF),
            probes = listOf(
                probe("dns.google", 60.0, "google"),
                probe("dns.quad9.net", 50.0, "quad9"),
            ),
            dnsMedianMillis = 150.0,
            dnsFailureRate = 0.0,
        )

        val switch = decision as PrivateDnsDecision.SwitchTo
        assertEquals(ActionReason.DNS_SLOW, switch.reason)
        assertEquals("dns.quad9.net", switch.host)
        assertEquals(150.0, switch.measuredValue!!, 0.001)
        assertEquals(OptimizerThresholds.DNS_SLOW_MS, switch.threshold!!, 0.001)
    }

    @Test
    fun `already using the best provider is reported as no change`() {
        val decision = PrivateDnsPlanner.decide(
            state = PrivateDnsState(PrivateDnsMode.HOSTNAME, "dns.google"),
            probes = listOf(probe("dns.google", 30.0, "google", current = true)),
            dnsMedianMillis = 200.0,
            dnsFailureRate = 0.0,
        )

        val keep = decision as PrivateDnsDecision.Keep
        assertEquals(ActionReason.ALREADY_BEST_RESOLVER, keep.reason)
        assertEquals(30.0, keep.measuredValue!!, 0.001)
    }

    @Test
    fun `a broken configured hostname is replaced by a working one`() {
        val decision = PrivateDnsPlanner.decide(
            state = PrivateDnsState(PrivateDnsMode.HOSTNAME, "broken.example"),
            probes = listOf(
                probe("broken.example", null, "custom", current = true),
                probe("dns.google", 55.0, "google"),
            ),
            dnsMedianMillis = null,
            dnsFailureRate = 0.0,
        )

        val switch = decision as PrivateDnsDecision.SwitchTo
        assertEquals(ActionReason.CURRENT_RESOLVER_BROKEN, switch.reason)
        assertEquals("dns.google", switch.host)
    }

    @Test
    fun `pinned to a blocked host with everything blocked suggests automatic`() {
        val decision = PrivateDnsPlanner.decide(
            state = PrivateDnsState(PrivateDnsMode.HOSTNAME, "dns.google"),
            probes = listOf(probe("dns.google", null, "google", current = true)),
            dnsMedianMillis = 500.0,
            dnsFailureRate = 1.0,
        )

        assertEquals(PrivateDnsDecision.TurnOff(ActionReason.NO_RESOLVER_VALIDATED), decision)
    }

    @Test
    fun `a flaky provider is never offered as the fix for slow lookups`() {
        val decision = PrivateDnsPlanner.decide(
            state = PrivateDnsState(PrivateDnsMode.OPPORTUNISTIC),
            probes = listOf(flakyProbe("dns.google", 30.0, "google")),
            dnsMedianMillis = 300.0,
            dnsFailureRate = 0.0,
        )

        assertEquals(PrivateDnsDecision.Keep(ActionReason.NO_RESOLVER_VALIDATED), decision)
    }

    @Test
    fun `a flaky provider is never offered as the fix for a broken pinned hostname`() {
        val decision = PrivateDnsPlanner.decide(
            state = PrivateDnsState(PrivateDnsMode.HOSTNAME, "broken.example"),
            probes = listOf(
                probe("broken.example", null, "custom", current = true),
                flakyProbe("dns.google", 30.0, "google"),
            ),
            dnsMedianMillis = null,
            dnsFailureRate = 0.0,
        )

        assertEquals(PrivateDnsDecision.TurnOff(ActionReason.NO_RESOLVER_VALIDATED), decision)
    }

    @Test
    fun `a slow provider is not suggested when the system lookups are faster`() {
        val decision = PrivateDnsPlanner.decide(
            state = PrivateDnsState(PrivateDnsMode.OPPORTUNISTIC),
            probes = listOf(slowProbe("dns.quad9.net", 400.0, "quad9")),
            dnsMedianMillis = 150.0,
            dnsFailureRate = 0.0,
        )

        val keep = decision as PrivateDnsDecision.Keep
        assertEquals(ActionReason.NOTHING_TO_CHANGE, keep.reason)
        assertEquals(150.0, keep.measuredValue!!, 0.001)
    }

    @Test
    fun `a slow provider still fixes lookups that fail most of the time`() {
        val decision = PrivateDnsPlanner.decide(
            state = PrivateDnsState(PrivateDnsMode.OPPORTUNISTIC),
            probes = listOf(slowProbe("dns.quad9.net", 400.0, "quad9")),
            dnsMedianMillis = 150.0,
            dnsFailureRate = 0.5,
        )

        val switch = decision as PrivateDnsDecision.SwitchTo
        assertEquals(ActionReason.DNS_FAILURES, switch.reason)
        assertEquals("dns.quad9.net", switch.host)
    }

    @Test
    fun `a slow lookup median without a faster provider keeps the setting`() {
        val decision = PrivateDnsPlanner.decide(
            state = PrivateDnsState(PrivateDnsMode.OPPORTUNISTIC),
            probes = listOf(slowProbe("dns.quad9.net", 260.0, "quad9")),
            dnsMedianMillis = 280.0,
            dnsFailureRate = 0.0,
        )

        val keep = decision as PrivateDnsDecision.Keep
        assertEquals(ActionReason.NOTHING_TO_CHANGE, keep.reason)
    }

    @Test
    fun `blocked providers without a pinned hostname keep the setting`() {
        val decision = PrivateDnsPlanner.decide(
            state = PrivateDnsState(PrivateDnsMode.OPPORTUNISTIC),
            probes = listOf(probe("dns.google", null, "google")),
            dnsMedianMillis = 500.0,
            dnsFailureRate = 1.0,
        )

        assertEquals(PrivateDnsDecision.Keep(ActionReason.NO_RESOLVER_VALIDATED), decision)
    }
}
