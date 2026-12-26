package com.auroranet.app.core.diagnostics

import com.auroranet.app.core.model.DnsSummary
import com.auroranet.app.core.model.LatencySummary
import com.auroranet.app.core.model.NetworkSnapshot
import com.auroranet.app.core.model.SignalAvailability
import com.auroranet.app.core.model.SignalSnapshot
import com.auroranet.app.core.model.Transport
import com.auroranet.app.core.optimizer.ResolverProbe
import com.auroranet.app.core.rules.StabilityAssessment
import com.auroranet.app.core.rules.StabilityState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DiagnosticEngineTest {

    private fun network(
        connected: Boolean = true,
        transport: Transport = Transport.CELLULAR,
        validated: Boolean = true,
        vpn: Boolean = false,
        metered: Boolean = true,
        internetCapable: Boolean = true,
    ) = NetworkSnapshot(
        timestampMillis = 1L,
        connected = connected,
        transport = transport,
        vpnActive = vpn,
        validated = validated,
        internetCapable = internetCapable,
        metered = metered,
        cellularGeneration = "LTE",
    )

    private fun signal(rsrp: Int? = -85) = SignalSnapshot(
        timestampMillis = 1L,
        availability = SignalAvailability.AVAILABLE,
        rsrp = rsrp,
    )

    private fun latency(
        attempts: Int = 8,
        failures: Int = 0,
        median: Double? = 60.0,
        jitter: Double? = 10.0,
    ) = LatencySummary(
        attempts = attempts,
        successes = attempts - failures,
        failures = failures,
        failureRate = if (attempts > 0) failures.toDouble() / attempts else 0.0,
        minMillis = median,
        medianMillis = median,
        p95Millis = median,
        maxMillis = median,
        jitterMillis = jitter,
    )

    private fun dns(queries: Int = 4, failures: Int = 0, median: Double? = 40.0) = DnsSummary(
        queries = queries,
        successes = queries - failures,
        failures = failures,
        failureRate = if (queries > 0) failures.toDouble() / queries else 0.0,
        minMillis = median,
        medianMillis = median,
        p95Millis = median,
        maxMillis = median,
    )

    private fun input(
        network: NetworkSnapshot? = network(),
        signal: SignalSnapshot? = signal(),
        latency: LatencySummary? = latency(),
        dns: DnsSummary? = dns(),
        throughput: Double? = null,
        probes: List<ResolverProbe> = listOf(
            ResolverProbe("1.1.1.1", "cloudflare", reachable = true, rttMillis = 35.0),
        ),
        drops: Int = 0,
        stability: StabilityAssessment? = null,
    ) = DiagnosticInput(network, signal, latency, dns, throughput, probes, stability, drops)

    @Test
    fun `offline link is the only cause and no score is invented`() {
        val report = DiagnosticEngine.evaluate(
            input(network = network(connected = false), latency = null, dns = null),
        )

        assertEquals(BottleneckCause.OFFLINE, report.primaryCause?.cause)
        assertEquals(Confidence.HIGH, report.primaryCause?.confidence)
        assertNull(report.score.score)
        assertTrue(report.notes.contains(DiagnosticNote.LATENCY_NOT_MEASURED))
        assertTrue(report.limits.contains(DiagnosticLimit.NO_ICMP_PACKET_LOSS))
    }

    @Test
    fun `unvalidated network is reported as captive portal or filtered, never as definitive`() {
        val report = DiagnosticEngine.evaluate(
            input(network = network(validated = false, internetCapable = true)),
        )

        val cause = report.primaryCause
        assertEquals(BottleneckCause.CAPTIVE_PORTAL_OR_FILTERED, cause?.cause)
        assertEquals(Confidence.MEDIUM, cause?.confidence)
    }

    @Test
    fun `unvalidated network caps a high-confidence symptom at medium`() {
        val unvalidated = DiagnosticEngine.evaluate(
            input(
                network = network(validated = false, internetCapable = true),
                latency = latency(attempts = 10, failures = 3),
            ),
        )
        val capped = unvalidated.causes.first { it.cause == BottleneckCause.PROBE_LOSS }
        assertEquals(Confidence.MEDIUM, capped.confidence)

        val validated = DiagnosticEngine.evaluate(input(latency = latency(attempts = 10, failures = 3)))
        val high = validated.causes.first { it.cause == BottleneckCause.PROBE_LOSS }
        assertEquals(Confidence.HIGH, high.confidence)
    }

    @Test
    fun `unvalidated network without internet capability is low confidence`() {
        val report = DiagnosticEngine.evaluate(
            input(network = network(validated = false, internetCapable = false)),
        )

        assertEquals(Confidence.LOW, report.primaryCause?.confidence)
    }

    @Test
    fun `probe loss needs enough attempts before it is called`() {
        val tooFew = DiagnosticEngine.evaluate(input(latency = latency(attempts = 3, failures = 1)))
        assertFalse(tooFew.causes.any { it.cause == BottleneckCause.PROBE_LOSS })
        assertFalse(tooFew.loss.adequate)

        val enough = DiagnosticEngine.evaluate(input(latency = latency(attempts = 8, failures = 1)))
        val cause = enough.causes.first { it.cause == BottleneckCause.PROBE_LOSS }
        assertEquals(Confidence.MEDIUM, cause.confidence)
        assertTrue(cause.evidence.any { it.kind == EvidenceKind.PROBE_FAILURE_RATE })
    }

    @Test
    fun `high probe loss escalates confidence but stays a probe metric`() {
        val report = DiagnosticEngine.evaluate(input(latency = latency(attempts = 10, failures = 3)))

        val cause = report.causes.first { it.cause == BottleneckCause.PROBE_LOSS }
        assertEquals(Confidence.HIGH, cause.confidence)
        assertEquals(ProbeLossMethod.TCP_OR_HTTPS_PROBE, report.loss.method)
        assertEquals(0.3, report.loss.fraction!!, 0.001)
        assertTrue(report.limits.contains(DiagnosticLimit.PROBE_LOSS_NOT_DEFINITIVE))
    }

    @Test
    fun `slow DNS is a DNS cause with its measured median`() {
        val report = DiagnosticEngine.evaluate(input(dns = dns(median = 160.0)))

        val cause = report.causes.first { it.cause == BottleneckCause.DNS }
        assertEquals(Confidence.MEDIUM, cause.confidence)
        assertTrue(cause.evidence.any { it.kind == EvidenceKind.DNS_MEDIAN && it.measured == 160.0 })
    }

    @Test
    fun `DNS failures outrank latency and carry failure evidence`() {
        val report = DiagnosticEngine.evaluate(input(dns = dns(queries = 4, failures = 2, median = 60.0)))

        val cause = report.causes.first { it.cause == BottleneckCause.DNS }
        assertEquals(Confidence.HIGH, cause.confidence)
        assertTrue(cause.evidence.any { it.kind == EvidenceKind.DNS_FAILURE_RATE })
    }

    @Test
    fun `jitter is classified separately from median latency`() {
        val report = DiagnosticEngine.evaluate(input(latency = latency(median = 70.0, jitter = 120.0)))

        assertEquals(BottleneckCause.JITTER, report.primaryCause?.cause)
        assertEquals(Confidence.HIGH, report.primaryCause?.confidence)
        assertFalse(report.causes.any { it.cause == BottleneckCause.LATENCY })
    }

    @Test
    fun `high median latency is classified with the crossing threshold`() {
        val report = DiagnosticEngine.evaluate(input(latency = latency(median = 320.0, jitter = 20.0)))

        val cause = report.causes.first { it.cause == BottleneckCause.LATENCY }
        assertEquals(Confidence.HIGH, cause.confidence)
        assertTrue(cause.evidence.any { it.measured == 320.0 && it.threshold == DiagnosticThresholds.LATENCY_CAUTION_MS })
    }

    @Test
    fun `weak cellular signal is the primary cause only when a symptom exists`() {
        val symptomatic = DiagnosticEngine.evaluate(
            input(signal = signal(rsrp = -120), latency = latency(median = 260.0)),
        )
        assertEquals(BottleneckCause.SIGNAL, symptomatic.primaryCause?.cause)

        val symptomFree = DiagnosticEngine.evaluate(
            input(signal = signal(rsrp = -120), latency = latency(median = 60.0)),
        )
        assertFalse(symptomFree.causes.any { it.cause == BottleneckCause.SIGNAL })
    }

    @Test
    fun `low throughput is a cause only when nothing stronger explains the link`() {
        val alone = DiagnosticEngine.evaluate(input(throughput = 2.0))
        assertEquals(BottleneckCause.THROUGHPUT, alone.primaryCause?.cause)

        val explained = DiagnosticEngine.evaluate(
            input(throughput = 2.0, latency = latency(median = 260.0)),
        )
        assertFalse(explained.causes.any { it.cause == BottleneckCause.THROUGHPUT })
    }

    @Test
    fun `connection drops are counted only from the foreground window`() {
        val one = DiagnosticEngine.evaluate(input(drops = 1))
        assertFalse(one.causes.any { it.cause == BottleneckCause.CONNECTION_DROPS })

        val two = DiagnosticEngine.evaluate(input(drops = 2))
        assertEquals(BottleneckCause.CONNECTION_DROPS, two.primaryCause?.cause)
        assertTrue(two.notes.contains(DiagnosticNote.DROPS_OBSERVED))
    }

    @Test
    fun `healthy measurements produce no bottleneck with high confidence`() {
        val report = DiagnosticEngine.evaluate(
            input(
                latency = latency(median = 45.0, jitter = 8.0),
                dns = dns(median = 30.0),
                throughput = 40.0,
            ),
        )

        assertEquals(BottleneckCause.NONE, report.primaryCause?.cause)
        assertEquals(Confidence.HIGH, report.primaryCause?.confidence)
        assertNotNull(report.score.score)
    }

    @Test
    fun `no measurements is low confidence and never a zero score`() {
        val report = DiagnosticEngine.evaluate(
            input(latency = null, dns = null, signal = null, probes = emptyList()),
        )

        assertEquals(BottleneckCause.NONE, report.primaryCause?.cause)
        assertEquals(Confidence.LOW, report.primaryCause?.confidence)
        assertNull(report.score.score)
        assertTrue(report.notes.contains(DiagnosticNote.SIGNAL_UNAVAILABLE))
        assertTrue(report.notes.contains(DiagnosticNote.RESOLVERS_NOT_MEASURED))
    }

    @Test
    fun `VPN is reported in notes and limits and never changes the diagnosis`() {
        val report = DiagnosticEngine.evaluate(input(network = network(vpn = true)))

        assertTrue(report.notes.contains(DiagnosticNote.VPN_ACTIVE))
        assertTrue(report.limits.contains(DiagnosticLimit.VPN_PATH_MEASURED))
        assertEquals(BottleneckCause.NONE, report.primaryCause?.cause)
    }

    @Test
    fun `unreachable resolvers are noted but do not masquerade as a DNS measurement`() {
        val probes = listOf(
            ResolverProbe("1.1.1.1", "cloudflare", reachable = false, errorCode = "blocked", attempts = 3),
        )
        val report = DiagnosticEngine.evaluate(input(dns = null, probes = probes))

        assertTrue(report.notes.contains(DiagnosticNote.DNS_NOT_MEASURED))
        assertTrue(report.notes.contains(DiagnosticNote.RESOLVERS_NOT_VALIDATED))
    }

    @Test
    fun `collecting stability window is reported as not measured`() {
        val report = DiagnosticEngine.evaluate(
            input(
                stability = StabilityAssessment(
                    state = StabilityState.COLLECTING,
                    trend = com.auroranet.app.core.rules.StabilityTrend.UNKNOWN,
                    sampleCount = 1,
                ),
            ),
        )

        assertTrue(report.notes.contains(DiagnosticNote.STABILITY_NOT_MEASURED))
    }

    @Test
    fun `wifi detail limit is explicit instead of requesting a location permission`() {
        val report = DiagnosticEngine.evaluate(
            input(network = network(transport = Transport.WIFI, metered = false)),
        )

        assertTrue(report.notes.contains(DiagnosticNote.WIFI_LINK))
        assertTrue(report.limits.contains(DiagnosticLimit.NO_WIFI_DETAIL))
    }
}
