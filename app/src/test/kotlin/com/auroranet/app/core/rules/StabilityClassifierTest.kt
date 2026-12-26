package com.auroranet.app.core.rules

import com.auroranet.app.core.model.ProbeSample
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StabilityClassifierTest {

    private fun sample(index: Int, rtt: Double?, success: Boolean = rtt != null) =
        ProbeSample(index = index, success = success, rttMillis = rtt, error = if (success) null else "timeout")

    private fun window(vararg rtts: Double?) =
        rtts.mapIndexed { index, rtt -> sample(index + 1, rtt) }

    @Test
    fun `a window under the minimum sample count stays collecting`() {
        val assessment = StabilityClassifier.assess(window(40.0, 42.0, 41.0))

        assertEquals(StabilityState.COLLECTING, assessment.state)
        assertEquals(StabilityTrend.UNKNOWN, assessment.trend)
        val evidence = assessment.evidence.single()
        assertEquals(StabilitySignal.FEW_SAMPLES, evidence.signal)
        assertEquals(3.0, evidence.measured!!, 0.001)
        assertEquals(StabilityThresholds.MIN_SAMPLES.toDouble(), evidence.threshold!!, 0.001)
    }

    @Test
    fun `a fast steady window is stable with no evidence`() {
        val assessment = StabilityClassifier.assess(window(40.0, 45.0, 42.0, 44.0))

        assertEquals(StabilityState.STABLE, assessment.state)
        assertEquals(StabilityTrend.STEADY, assessment.trend)
        assertTrue(assessment.evidence.isEmpty())
        assertEquals(43.0, assessment.medianMillis!!, 0.001)
        assertEquals(0.0, assessment.failureRate, 0.001)
    }

    @Test
    fun `a high median degrades the window and reports the threshold`() {
        val assessment = StabilityClassifier.assess(window(250.0, 250.0, 250.0, 250.0))

        assertEquals(StabilityState.DEGRADED, assessment.state)
        val evidence = assessment.evidence.first { it.signal == StabilitySignal.HIGH_MEDIAN }
        assertEquals(250.0, evidence.measured!!, 0.001)
        assertEquals(StabilityThresholds.DEGRADED_MEDIAN_MS, evidence.threshold!!, 0.001)
    }

    @Test
    fun `a very high median is unstable`() {
        val assessment = StabilityClassifier.assess(window(450.0, 450.0, 450.0, 450.0))

        assertEquals(StabilityState.UNSTABLE, assessment.state)
        assertEquals(
            StabilityThresholds.UNSTABLE_MEDIAN_MS,
            assessment.evidence.first { it.signal == StabilitySignal.HIGH_MEDIAN }.threshold!!,
            0.001,
        )
    }

    @Test
    fun `half the samples failing is unstable`() {
        val assessment = StabilityClassifier.assess(
            listOf(sample(1, 40.0), sample(2, 41.0), sample(3, null), sample(4, null)),
        )

        assertEquals(StabilityState.UNSTABLE, assessment.state)
        assertEquals(0.5, assessment.failureRate, 0.001)
        assertEquals(40.5, assessment.medianMillis!!, 0.001)
        val evidence = assessment.evidence.first { it.signal == StabilitySignal.PROBE_FAILURES }
        assertEquals(50.0, evidence.measured!!, 0.001)
    }

    @Test
    fun `moderate jitter degrades and extreme jitter destabilises`() {
        val degraded = StabilityClassifier.assess(window(40.0, 140.0, 40.0, 140.0))
        assertEquals(StabilityState.DEGRADED, degraded.state)
        assertTrue(degraded.evidence.any { it.signal == StabilitySignal.HIGH_JITTER })

        val unstable = StabilityClassifier.assess(window(40.0, 320.0, 40.0, 320.0))
        assertEquals(StabilityState.UNSTABLE, unstable.state)
    }

    @Test
    fun `two network changes inside the window degrade it`() {
        val assessment = StabilityClassifier.assess(window(40.0, 41.0, 42.0, 43.0), networkChanges = 2)

        assertEquals(StabilityState.DEGRADED, assessment.state)
        assertEquals(2, assessment.networkChanges)
        val evidence = assessment.evidence.single()
        assertEquals(StabilitySignal.NETWORK_CHANGED, evidence.signal)
        assertEquals(2.0, evidence.measured!!, 0.001)
    }

    @Test
    fun `a single network change is not enough to classify`() {
        val assessment = StabilityClassifier.assess(window(40.0, 41.0, 42.0, 43.0), networkChanges = 1)

        assertEquals(StabilityState.STABLE, assessment.state)
        assertTrue(assessment.evidence.isEmpty())
    }

    @Test
    fun `the trend compares the two halves and ignores noise`() {
        assertEquals(
            StabilityTrend.IMPROVING,
            StabilityClassifier.assess(window(200.0, 200.0, 200.0, 200.0, 100.0, 100.0, 100.0, 100.0)).trend,
        )
        assertEquals(
            StabilityTrend.WORSENING,
            StabilityClassifier.assess(window(100.0, 100.0, 100.0, 100.0, 200.0, 200.0, 200.0, 200.0)).trend,
        )
        assertEquals(
            StabilityTrend.STEADY,
            StabilityClassifier.assess(window(40.0, 42.0, 41.0, 43.0, 42.0, 41.0, 40.0, 42.0)).trend,
        )
    }

    @Test
    fun `a trend needs at least four successful samples`() {
        assertEquals(StabilityTrend.UNKNOWN, StabilityClassifier.trend(window(40.0, 41.0, 42.0)))
        assertEquals(
            StabilityTrend.UNKNOWN,
            StabilityClassifier.trend(listOf(sample(1, 40.0), sample(2, null), sample(3, null), sample(4, null))),
        )
    }

    @Test
    fun `an empty window is collecting, never stable`() {
        val assessment = StabilityClassifier.assess(emptyList())

        assertEquals(StabilityState.COLLECTING, assessment.state)
        assertFalse(assessment.evidence.isEmpty())
        assertEquals(null, assessment.medianMillis)
    }
}
