package com.auroranet.app.core.optimizer

import kotlin.math.abs

enum class MetricKind { DNS_MEDIAN_MS, LATENCY_MEDIAN_MS, PROBE_FAILURE_RATE }

enum class DeltaVerdict { IMPROVED, NO_CHANGE, WORSE, UNKNOWN }

enum class OutcomeVerdict { IMPROVED, NO_CHANGE, WORSE, MIXED, INCONCLUSIVE }

/** What the app may claim, in words, after comparing two measurement passes. */
enum class OutcomeNarrative { MEASURED_IMPROVEMENT, NO_MEASURABLE_IMPROVEMENT, MEASURED_REGRESSION, MIXED_RESULT, INCONCLUSIVE }

data class MetricComparison(
    val kind: MetricKind,
    val before: Double?,
    val after: Double?,
    val deltaPercent: Double?,
    val verdict: DeltaVerdict,
)

/**
 * Compares two measurements of the same thing. Mobile radio conditions move on their own, so a
 * difference smaller than the noise floor is reported as "no measurable change" instead of a win.
 */
object OutcomeEvaluator {

    const val NOISE_FRACTION = 0.10
    const val NOISE_MIN_MS = 5.0
    const val NOISE_FAILURE_RATE = 0.02

    fun compare(kind: MetricKind, before: Double?, after: Double?): MetricComparison {
        if (before == null || after == null) {
            return MetricComparison(kind, before, after, null, DeltaVerdict.UNKNOWN)
        }
        val delta = after - before
        val deltaPercent = if (before > 0.0) delta / before * 100.0 else null
        val noise = when (kind) {
            MetricKind.PROBE_FAILURE_RATE -> NOISE_FAILURE_RATE
            MetricKind.DNS_MEDIAN_MS, MetricKind.LATENCY_MEDIAN_MS ->
                maxOf(NOISE_MIN_MS, before * NOISE_FRACTION)
        }
        val verdict = when {
            abs(delta) < noise -> DeltaVerdict.NO_CHANGE
            delta < 0.0 -> DeltaVerdict.IMPROVED
            else -> DeltaVerdict.WORSE
        }
        return MetricComparison(kind, before, after, deltaPercent, verdict)
    }

    fun compare(before: BaselineMeasurement, after: BaselineMeasurement): List<MetricComparison> = listOf(
        compare(MetricKind.DNS_MEDIAN_MS, before.dnsMedianMillis, after.dnsMedianMillis),
        compare(MetricKind.LATENCY_MEDIAN_MS, before.latencyMedianMillis, after.latencyMedianMillis),
        compare(MetricKind.PROBE_FAILURE_RATE, before.latencyFailureRate, after.latencyFailureRate),
    )

    fun verdict(comparisons: List<MetricComparison>): OutcomeVerdict {
        val known = comparisons.filter { it.verdict != DeltaVerdict.UNKNOWN }
        if (known.isEmpty()) return OutcomeVerdict.INCONCLUSIVE
        val improved = known.count { it.verdict == DeltaVerdict.IMPROVED }
        val worse = known.count { it.verdict == DeltaVerdict.WORSE }
        return when {
            improved > 0 && worse > 0 -> OutcomeVerdict.MIXED
            improved > 0 -> OutcomeVerdict.IMPROVED
            worse > 0 -> OutcomeVerdict.WORSE
            else -> OutcomeVerdict.NO_CHANGE
        }
    }

    /**
     * The sentence the app may print after a comparison. [NO_MEASURABLE_IMPROVEMENT] is a first-class
     * result: on a mobile network "nothing changed beyond the noise floor" is the honest answer and
     * must never be dressed up as a win.
     */
    fun narrative(comparisons: List<MetricComparison>): OutcomeNarrative = when (verdict(comparisons)) {
        OutcomeVerdict.IMPROVED -> OutcomeNarrative.MEASURED_IMPROVEMENT
        OutcomeVerdict.WORSE -> OutcomeNarrative.MEASURED_REGRESSION
        OutcomeVerdict.MIXED -> OutcomeNarrative.MIXED_RESULT
        OutcomeVerdict.NO_CHANGE -> OutcomeNarrative.NO_MEASURABLE_IMPROVEMENT
        OutcomeVerdict.INCONCLUSIVE -> OutcomeNarrative.INCONCLUSIVE
    }
}
