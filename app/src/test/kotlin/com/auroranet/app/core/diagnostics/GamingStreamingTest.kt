package com.auroranet.app.core.diagnostics

import com.auroranet.app.core.model.LatencySummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GamingStreamingTest {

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

    private fun loss(attempts: Int, failures: Int) = DiagnosticEngine.lossEstimate(
        latency(attempts = attempts, failures = failures, median = 60.0),
    )

    @Test
    fun `gaming profile is unknown without enough samples`() {
        val profile = GamingProfileEvaluator.evaluate(
            latency = latency(attempts = 2),
            loss = loss(2, 0),
            confidence = Confidence.LOW,
        )

        assertEquals(RealtimeSuitability.UNKNOWN, profile.suitability)
        assertEquals(Confidence.LOW, profile.confidence)
    }

    @Test
    fun `good latency jitter and loss is suitable for real-time play`() {
        val profile = GamingProfileEvaluator.evaluate(latency(), loss(8, 0), Confidence.HIGH)

        assertEquals(RealtimeSuitability.GOOD, profile.suitability)
        assertEquals(Confidence.HIGH, profile.confidence)
        assertTrue(profile.evidence.any { it.kind == EvidenceKind.LATENCY_MEDIAN })
    }

    @Test
    fun `playable and poor boundaries are explicit`() {
        val playable = GamingProfileEvaluator.evaluate(
            latency(median = 120.0, jitter = 45.0),
            loss(8, 0),
            Confidence.MEDIUM,
        )
        assertEquals(RealtimeSuitability.PLAYABLE, playable.suitability)

        val poor = GamingProfileEvaluator.evaluate(
            latency(median = 220.0, jitter = 90.0),
            loss(8, 1),
            Confidence.MEDIUM,
        )
        assertEquals(RealtimeSuitability.POOR, poor.suitability)
    }

    @Test
    fun `streaming quality thresholds are estimated from the measured throughput`() {
        val below = StreamingProfileEvaluator.evaluate(0.5, latency(), loss(8, 0))
        assertEquals(StreamingQuality.BELOW_SD, below.estimatedQuality)

        val sd = StreamingProfileEvaluator.evaluate(3.0, latency(), loss(8, 0))
        assertEquals(StreamingQuality.SD, sd.estimatedQuality)

        val hd = StreamingProfileEvaluator.evaluate(6.0, latency(), loss(8, 0))
        assertEquals(StreamingQuality.HD, hd.estimatedQuality)

        val fhd = StreamingProfileEvaluator.evaluate(12.0, latency(), loss(8, 0))
        assertEquals(StreamingQuality.FHD, fhd.estimatedQuality)

        val uhd = StreamingProfileEvaluator.evaluate(30.0, latency(), loss(8, 0))
        assertEquals(StreamingQuality.UHD, uhd.estimatedQuality)
    }

    @Test
    fun `streaming without a configured endpoint is unknown, not zero`() {
        val profile = StreamingProfileEvaluator.evaluate(null, latency(), loss(8, 0))

        assertEquals(StreamingQuality.UNKNOWN, profile.estimatedQuality)
        assertEquals(Confidence.LOW, profile.confidence)
        assertEquals(null, profile.throughputMbps)
    }

    @Test
    fun `buffer risk follows jitter and probe loss`() {
        val low = StreamingProfileEvaluator.evaluate(30.0, latency(jitter = 10.0), loss(8, 0))
        assertEquals(BufferRisk.LOW, low.bufferRisk)

        val medium = StreamingProfileEvaluator.evaluate(30.0, latency(jitter = 40.0), loss(8, 0))
        assertEquals(BufferRisk.MEDIUM, medium.bufferRisk)

        val high = StreamingProfileEvaluator.evaluate(30.0, latency(jitter = 10.0), loss(8, 2))
        assertEquals(BufferRisk.HIGH, high.bufferRisk)
    }

    @Test
    fun `streaming confidence is never high from one transfer`() {
        val profile = StreamingProfileEvaluator.evaluate(30.0, latency(), loss(8, 0))

        assertEquals(Confidence.MEDIUM, profile.confidence)
    }
}
