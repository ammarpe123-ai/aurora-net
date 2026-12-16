package com.auroranet.app.core.metrics

import com.auroranet.app.core.model.DnsSample
import com.auroranet.app.core.model.ProbeSample
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StatisticsTest {

    @Test
    fun `median of odd count returns middle value`() {
        assertEquals(3.0, Statistics.median(listOf(5.0, 1.0, 3.0))!!, 1e-9)
    }

    @Test
    fun `median of even count averages the middle pair`() {
        assertEquals(2.5, Statistics.median(listOf(4.0, 1.0, 3.0, 2.0))!!, 1e-9)
    }

    @Test
    fun `median of empty list is null`() {
        assertNull(Statistics.median(emptyList()))
    }

    @Test
    fun `p95 interpolates between the last two samples`() {
        assertEquals(19.5, Statistics.percentile(listOf(10.0, 20.0), 95.0)!!, 1e-9)
    }

    @Test
    fun `p95 of a single sample is that sample`() {
        assertEquals(42.0, Statistics.percentile(listOf(42.0), 95.0)!!, 1e-9)
    }

    @Test
    fun `percentile clamps out-of-range input`() {
        val values = listOf(1.0, 2.0, 3.0)
        assertEquals(1.0, Statistics.percentile(values, -20.0)!!, 1e-9)
        assertEquals(3.0, Statistics.percentile(values, 500.0)!!, 1e-9)
    }

    @Test
    fun `jitter is the mean absolute successive difference`() {
        assertEquals(10.0, Statistics.jitter(listOf(10.0, 20.0, 10.0))!!, 1e-9)
    }

    @Test
    fun `jitter needs at least two samples`() {
        assertNull(Statistics.jitter(listOf(10.0)))
    }

    @Test
    fun `failure rate handles zero attempts`() {
        assertEquals(0.0, Statistics.failureRate(0, 0), 1e-9)
        assertEquals(0.25, Statistics.failureRate(1, 4), 1e-9)
    }

    @Test
    fun `bits per second converts bytes and duration`() {
        assertEquals(8_000_000.0, Statistics.bitsPerSecond(1_000_000, 1_000)!!, 1e-6)
        assertEquals(8.0, Statistics.megabitsPerSecond(1_000_000, 1_000)!!, 1e-9)
    }

    @Test
    fun `throughput rejects non-positive inputs`() {
        assertNull(Statistics.bitsPerSecond(0, 1_000))
        assertNull(Statistics.bitsPerSecond(1_000, 0))
    }

    @Test
    fun `latency summary ignores failed samples in percentiles`() {
        val samples = listOf(
            ProbeSample(1, success = true, rttMillis = 10.0),
            ProbeSample(2, success = true, rttMillis = 20.0),
            ProbeSample(3, success = false, rttMillis = null, error = "timeout"),
        )
        val summary = LatencyCalculator.summarize(samples)
        assertEquals(3, summary.attempts)
        assertEquals(2, summary.successes)
        assertEquals(1, summary.failures)
        assertEquals(1.0 / 3.0, summary.failureRate, 1e-9)
        assertEquals(15.0, summary.medianMillis!!, 1e-9)
        assertEquals(19.5, summary.p95Millis!!, 1e-9)
        assertEquals(10.0, summary.minMillis!!, 1e-9)
        assertEquals(20.0, summary.maxMillis!!, 1e-9)
        assertEquals(10.0, summary.jitterMillis!!, 1e-9)
    }

    @Test
    fun `latency summary with all failures has null percentiles and full failure rate`() {
        val samples = listOf(ProbeSample(1, false, null, "dns"), ProbeSample(2, false, null, "dns"))
        val summary = LatencyCalculator.summarize(samples)
        assertNull(summary.medianMillis)
        assertEquals(1.0, summary.failureRate, 1e-9)
        assertEquals(0, summary.successes)
    }

    @Test
    fun `dns summary counts queries and failures`() {
        val samples = listOf(
            DnsSample("a.example", 1, true, 12.0, 2),
            DnsSample("b.example", 1, false, null, 0, "timeout"),
        )
        val summary = DnsCalculator.summarize(samples)
        assertEquals(2, summary.queries)
        assertEquals(1, summary.successes)
        assertEquals(1, summary.failures)
        assertEquals(0.5, summary.failureRate, 1e-9)
        assertEquals(12.0, summary.medianMillis!!, 1e-9)
    }
}
