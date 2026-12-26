package com.auroranet.app.core.optimizer

import org.junit.Assert.assertEquals
import org.junit.Test

class OutcomeNarrativeTest {

    @Test
    fun `no change beyond the noise floor is reported as no measurable improvement`() {
        val comparisons = listOf(
            OutcomeEvaluator.compare(MetricKind.DNS_MEDIAN_MS, 100.0, 102.0),
            OutcomeEvaluator.compare(MetricKind.LATENCY_MEDIAN_MS, 80.0, 79.0),
        )

        assertEquals(OutcomeVerdict.NO_CHANGE, OutcomeEvaluator.verdict(comparisons))
        assertEquals(OutcomeNarrative.NO_MEASURABLE_IMPROVEMENT, OutcomeEvaluator.narrative(comparisons))
    }

    @Test
    fun `a real improvement is reported as measured`() {
        val comparisons = listOf(
            OutcomeEvaluator.compare(MetricKind.DNS_MEDIAN_MS, 180.0, 60.0),
            OutcomeEvaluator.compare(MetricKind.LATENCY_MEDIAN_MS, 120.0, 118.0),
        )

        assertEquals(OutcomeNarrative.MEASURED_IMPROVEMENT, OutcomeEvaluator.narrative(comparisons))
    }

    @Test
    fun `a regression is never hidden`() {
        val comparisons = listOf(OutcomeEvaluator.compare(MetricKind.DNS_MEDIAN_MS, 60.0, 200.0))

        assertEquals(OutcomeNarrative.MEASURED_REGRESSION, OutcomeEvaluator.narrative(comparisons))
    }

    @Test
    fun `a mixed result stays mixed`() {
        val comparisons = listOf(
            OutcomeEvaluator.compare(MetricKind.DNS_MEDIAN_MS, 200.0, 60.0),
            OutcomeEvaluator.compare(MetricKind.LATENCY_MEDIAN_MS, 60.0, 200.0),
        )

        assertEquals(OutcomeNarrative.MIXED_RESULT, OutcomeEvaluator.narrative(comparisons))
    }

    @Test
    fun `missing data is inconclusive, not a win`() {
        val comparisons = listOf(
            OutcomeEvaluator.compare(MetricKind.DNS_MEDIAN_MS, null, 60.0),
            OutcomeEvaluator.compare(MetricKind.LATENCY_MEDIAN_MS, 60.0, null),
        )

        assertEquals(OutcomeNarrative.INCONCLUSIVE, OutcomeEvaluator.narrative(comparisons))
    }
}
