package com.auroranet.app.core.optimizer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OutcomeEvaluatorTest {

    private fun baseline(
        dns: Double? = 100.0,
        latency: Double? = 100.0,
        failureRate: Double = 0.0,
    ) = BaselineMeasurement(
        dnsMedianMillis = dns,
        dnsFailureRate = failureRate,
        dnsQueries = 2,
        latencyMedianMillis = latency,
        latencyFailureRate = failureRate,
        latencyAttempts = 3,
    )

    @Test
    fun `a large drop is an improvement`() {
        val comparison = OutcomeEvaluator.compare(MetricKind.DNS_MEDIAN_MS, 200.0, 120.0)

        assertEquals(DeltaVerdict.IMPROVED, comparison.verdict)
        assertEquals(-40.0, comparison.deltaPercent!!, 0.001)
    }

    @Test
    fun `a large rise is a regression`() {
        val comparison = OutcomeEvaluator.compare(MetricKind.LATENCY_MEDIAN_MS, 80.0, 140.0)

        assertEquals(DeltaVerdict.WORSE, comparison.verdict)
    }

    @Test
    fun `small changes stay inside the noise floor`() {
        assertEquals(DeltaVerdict.NO_CHANGE, OutcomeEvaluator.compare(MetricKind.DNS_MEDIAN_MS, 200.0, 195.0).verdict)
        assertEquals(DeltaVerdict.NO_CHANGE, OutcomeEvaluator.compare(MetricKind.LATENCY_MEDIAN_MS, 20.0, 24.0).verdict)
    }

    @Test
    fun `failure rate uses its own noise floor`() {
        assertEquals(DeltaVerdict.NO_CHANGE, OutcomeEvaluator.compare(MetricKind.PROBE_FAILURE_RATE, 0.10, 0.11).verdict)
        assertEquals(DeltaVerdict.WORSE, OutcomeEvaluator.compare(MetricKind.PROBE_FAILURE_RATE, 0.10, 0.20).verdict)
        assertEquals(DeltaVerdict.IMPROVED, OutcomeEvaluator.compare(MetricKind.PROBE_FAILURE_RATE, 0.30, 0.10).verdict)
    }

    @Test
    fun `missing measurements are unknown, not zero`() {
        val comparison = OutcomeEvaluator.compare(MetricKind.DNS_MEDIAN_MS, null, 50.0)

        assertEquals(DeltaVerdict.UNKNOWN, comparison.verdict)
        assertNull(comparison.deltaPercent)
    }

    @Test
    fun `comparison of two baselines covers all three metrics`() {
        val comparisons = OutcomeEvaluator.compare(
            before = baseline(dns = 200.0, latency = 120.0, failureRate = 0.2),
            after = baseline(dns = 80.0, latency = 118.0, failureRate = 0.0),
        )

        assertEquals(3, comparisons.size)
        assertEquals(DeltaVerdict.IMPROVED, comparisons[0].verdict)
        assertEquals(DeltaVerdict.NO_CHANGE, comparisons[1].verdict)
        assertEquals(DeltaVerdict.IMPROVED, comparisons[2].verdict)
        assertEquals(OutcomeVerdict.IMPROVED, OutcomeEvaluator.verdict(comparisons))
    }

    @Test
    fun `mixed results are reported as mixed`() {
        val verdict = OutcomeEvaluator.verdict(
            listOf(
                OutcomeEvaluator.compare(MetricKind.DNS_MEDIAN_MS, 200.0, 100.0),
                OutcomeEvaluator.compare(MetricKind.LATENCY_MEDIAN_MS, 100.0, 300.0),
            ),
        )

        assertEquals(OutcomeVerdict.MIXED, verdict)
    }

    @Test
    fun `no known values is inconclusive`() {
        val verdict = OutcomeEvaluator.verdict(
            listOf(
                OutcomeEvaluator.compare(MetricKind.DNS_MEDIAN_MS, null, null),
                OutcomeEvaluator.compare(MetricKind.LATENCY_MEDIAN_MS, null, null),
            ),
        )

        assertEquals(OutcomeVerdict.INCONCLUSIVE, verdict)
    }

    @Test
    fun `all quiet is no change rather than success`() {
        val verdict = OutcomeEvaluator.verdict(
            listOf(
                OutcomeEvaluator.compare(MetricKind.DNS_MEDIAN_MS, 100.0, 101.0),
                OutcomeEvaluator.compare(MetricKind.LATENCY_MEDIAN_MS, 100.0, 99.0),
            ),
        )

        assertEquals(OutcomeVerdict.NO_CHANGE, verdict)
    }
}
