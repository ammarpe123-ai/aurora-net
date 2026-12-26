package com.auroranet.app.core.diagnostics

import com.auroranet.app.core.model.DnsSummary
import com.auroranet.app.core.model.LatencySummary
import com.auroranet.app.core.model.SignalAvailability
import com.auroranet.app.core.model.SignalSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CompositeScoreTest {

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

    private fun signal(rsrp: Int) = SignalSnapshot(
        timestampMillis = 1L,
        availability = SignalAvailability.AVAILABLE,
        rsrp = rsrp,
    )

    @Test
    fun `no measurement produces no score`() {
        val score = CompositeScore.evaluate(null, null, null)

        assertNull(score.score)
        assertNull(score.grade)
        assertEquals(Confidence.LOW, score.confidence)
        assertTrue(score.components.isEmpty())
    }

    @Test
    fun `a single sample is below the evidence floor`() {
        val score = CompositeScore.evaluate(latency(attempts = 1), null, null)

        assertNull(score.score)
        assertEquals(1, score.sampleCount)
    }

    @Test
    fun `only latency inputs are renormalised to full weight`() {
        val score = CompositeScore.evaluate(latency(), null, null)

        assertEquals(3, score.components.size)
        assertEquals(1.0, score.components.sumOf { it.weight }, 0.0001)
        assertEquals(ScoreInput.LATENCY, score.components.first().input)
    }

    @Test
    fun `missing DNS and signal are excluded instead of scored as zero`() {
        val withOnlyLatency = CompositeScore.evaluate(latency(median = 60.0, jitter = 10.0), null, null)
        val withEverything = CompositeScore.evaluate(
            latency(median = 60.0, jitter = 10.0),
            dns(median = 40.0),
            signal(-75),
        )

        assertTrue(withOnlyLatency.score!! > 0)
        assertTrue(withEverything.score!! >= withOnlyLatency.score!!)
        assertEquals(5, withEverything.components.size)
        assertEquals(1.0, withEverything.components.sumOf { it.weight }, 0.0001)
    }

    @Test
    fun `healthy inputs score excellent`() {
        val score = CompositeScore.evaluate(latency(median = 30.0, jitter = 5.0), dns(median = 20.0), signal(-75))

        assertTrue(score.score!! >= 90)
        assertEquals(StabilityGrade.EXCELLENT, score.grade)
        assertEquals(Confidence.HIGH, score.confidence)
    }

    @Test
    fun `bad inputs score poor and grade follows the boundaries`() {
        val score = CompositeScore.evaluate(
            latency(attempts = 8, failures = 2, median = 380.0, jitter = 140.0),
            dns(queries = 4, failures = 2, median = 280.0),
            signal(-120),
        )

        assertTrue(score.score!! < 50)
        assertEquals(StabilityGrade.POOR, score.grade)
    }

    @Test
    fun `DNS failures lower the DNS component without hiding the median`() {
        val clean = CompositeScore.evaluate(latency(), dns(median = 50.0), null)
        val flaky = CompositeScore.evaluate(latency(), dns(queries = 4, failures = 2, median = 50.0), null)

        val cleanDns = clean.components.first { it.input == ScoreInput.DNS }.subScore
        val flakyDns = flaky.components.first { it.input == ScoreInput.DNS }.subScore
        assertTrue(flakyDns < cleanDns)
    }

    @Test
    fun `score curves clamp at the published boundaries`() {
        assertEquals(100.0, CompositeScore.decreasing(30.0, 60.0, 400.0), 0.0001)
        assertEquals(0.0, CompositeScore.decreasing(500.0, 60.0, 400.0), 0.0001)
        assertEquals(50.0, CompositeScore.decreasing(230.0, 60.0, 400.0), 0.0001)
        assertEquals(0.0, CompositeScore.decreasing(Double.NaN, 60.0, 400.0), 0.0001)
    }

    @Test
    fun `grade boundaries are explicit`() {
        assertEquals(StabilityGrade.EXCELLENT, CompositeScore.grade(85))
        assertEquals(StabilityGrade.GOOD, CompositeScore.grade(84))
        assertEquals(StabilityGrade.GOOD, CompositeScore.grade(70))
        assertEquals(StabilityGrade.FAIR, CompositeScore.grade(69))
        assertEquals(StabilityGrade.FAIR, CompositeScore.grade(50))
        assertEquals(StabilityGrade.POOR, CompositeScore.grade(49))
    }

    @Test
    fun `signal alone is never enough for a score`() {
        val score = CompositeScore.evaluate(null, null, signal(-75))

        assertNull(score.score)
        assertEquals(1, score.availableInputs)
    }
}
