package com.auroranet.app.core.rules

import com.auroranet.app.core.metrics.LatencyCalculator
import com.auroranet.app.core.metrics.Statistics
import com.auroranet.app.core.model.ProbeSample
import kotlin.math.abs

enum class StabilityState { COLLECTING, STABLE, DEGRADED, UNSTABLE }

enum class StabilityTrend { IMPROVING, STEADY, WORSENING, UNKNOWN }

/** The measured reason behind a classification. Every state change is explainable. */
enum class StabilitySignal { FEW_SAMPLES, HIGH_MEDIAN, HIGH_JITTER, PROBE_FAILURES, NETWORK_CHANGED }

data class StabilityEvidence(
    val signal: StabilitySignal,
    val measured: Double? = null,
    val threshold: Double? = null,
)

data class StabilityAssessment(
    val state: StabilityState,
    val trend: StabilityTrend,
    val sampleCount: Int,
    val medianMillis: Double? = null,
    val jitterMillis: Double? = null,
    val failureRate: Double = 0.0,
    val networkChanges: Int = 0,
    val evidence: List<StabilityEvidence> = emptyList(),
)

object StabilityThresholds {
    /** Below this many samples the app reports "collecting" instead of guessing. */
    const val MIN_SAMPLES = 4

    const val DEGRADED_MEDIAN_MS = 200.0
    const val UNSTABLE_MEDIAN_MS = 400.0

    const val DEGRADED_JITTER_MS = 60.0
    const val UNSTABLE_JITTER_MS = 150.0

    const val DEGRADED_FAILURE_RATE = 0.15
    const val UNSTABLE_FAILURE_RATE = 0.35

    /** Two transport changes inside one short window is already a visible interruption. */
    const val NETWORK_CHANGES_DEGRADED = 2

    const val TREND_NOISE_MIN_MS = 10.0
    const val TREND_NOISE_FRACTION = 0.15
}

/**
 * Classifies a short rolling window of latency samples. It only uses numbers the app measured itself:
 * median round trip, jitter (mean absolute difference between consecutive samples), probe failure rate
 * and how often the active network changed while the window was open.
 *
 * A window is never classified from fewer than [StabilityThresholds.MIN_SAMPLES] samples, because
 * "stable" and "unstable" both need evidence.
 */
object StabilityClassifier {

    fun assess(samples: List<ProbeSample>, networkChanges: Int = 0): StabilityAssessment {
        val summary = LatencyCalculator.summarize(samples)
        val evidence = mutableListOf<StabilityEvidence>()

        if (samples.size < StabilityThresholds.MIN_SAMPLES) {
            evidence += StabilityEvidence(
                signal = StabilitySignal.FEW_SAMPLES,
                measured = samples.size.toDouble(),
                threshold = StabilityThresholds.MIN_SAMPLES.toDouble(),
            )
            return StabilityAssessment(
                state = StabilityState.COLLECTING,
                trend = StabilityTrend.UNKNOWN,
                sampleCount = samples.size,
                medianMillis = summary.medianMillis,
                jitterMillis = summary.jitterMillis,
                failureRate = summary.failureRate,
                networkChanges = networkChanges,
                evidence = evidence,
            )
        }

        val median = summary.medianMillis
        val jitter = summary.jitterMillis
        var unstable = false
        var degraded = false

        if (summary.failureRate >= StabilityThresholds.UNSTABLE_FAILURE_RATE) {
            unstable = true
            evidence += StabilityEvidence(
                StabilitySignal.PROBE_FAILURES,
                summary.failureRate * 100.0,
                StabilityThresholds.UNSTABLE_FAILURE_RATE * 100.0,
            )
        } else if (summary.failureRate >= StabilityThresholds.DEGRADED_FAILURE_RATE) {
            degraded = true
            evidence += StabilityEvidence(
                StabilitySignal.PROBE_FAILURES,
                summary.failureRate * 100.0,
                StabilityThresholds.DEGRADED_FAILURE_RATE * 100.0,
            )
        }

        if (median != null) {
            when {
                median >= StabilityThresholds.UNSTABLE_MEDIAN_MS -> {
                    unstable = true
                    evidence += StabilityEvidence(
                        StabilitySignal.HIGH_MEDIAN,
                        median,
                        StabilityThresholds.UNSTABLE_MEDIAN_MS,
                    )
                }
                median >= StabilityThresholds.DEGRADED_MEDIAN_MS -> {
                    degraded = true
                    evidence += StabilityEvidence(
                        StabilitySignal.HIGH_MEDIAN,
                        median,
                        StabilityThresholds.DEGRADED_MEDIAN_MS,
                    )
                }
            }
        }

        if (jitter != null) {
            when {
                jitter >= StabilityThresholds.UNSTABLE_JITTER_MS -> {
                    unstable = true
                    evidence += StabilityEvidence(
                        StabilitySignal.HIGH_JITTER,
                        jitter,
                        StabilityThresholds.UNSTABLE_JITTER_MS,
                    )
                }
                jitter >= StabilityThresholds.DEGRADED_JITTER_MS -> {
                    degraded = true
                    evidence += StabilityEvidence(
                        StabilitySignal.HIGH_JITTER,
                        jitter,
                        StabilityThresholds.DEGRADED_JITTER_MS,
                    )
                }
            }
        }

        if (networkChanges >= StabilityThresholds.NETWORK_CHANGES_DEGRADED) {
            degraded = true
            evidence += StabilityEvidence(
                StabilitySignal.NETWORK_CHANGED,
                networkChanges.toDouble(),
                StabilityThresholds.NETWORK_CHANGES_DEGRADED.toDouble(),
            )
        }

        val state = when {
            unstable -> StabilityState.UNSTABLE
            degraded -> StabilityState.DEGRADED
            else -> StabilityState.STABLE
        }

        return StabilityAssessment(
            state = state,
            trend = trend(samples),
            sampleCount = samples.size,
            medianMillis = median,
            jitterMillis = jitter,
            failureRate = summary.failureRate,
            networkChanges = networkChanges,
            evidence = evidence,
        )
    }

    /**
     * Compares the first and second half of the window. A difference inside the noise floor is
     * reported as steady rather than as a trend.
     */
    fun trend(samples: List<ProbeSample>): StabilityTrend {
        val rtts = samples.mapNotNull { if (it.success) it.rttMillis else null }
        if (rtts.size < 4) return StabilityTrend.UNKNOWN
        val half = rtts.size / 2
        val first = Statistics.median(rtts.take(half)) ?: return StabilityTrend.UNKNOWN
        val second = Statistics.median(rtts.drop(half)) ?: return StabilityTrend.UNKNOWN
        val delta = second - first
        val noise = maxOf(StabilityThresholds.TREND_NOISE_MIN_MS, first * StabilityThresholds.TREND_NOISE_FRACTION)
        return when {
            abs(delta) < noise -> StabilityTrend.STEADY
            delta < 0.0 -> StabilityTrend.IMPROVING
            else -> StabilityTrend.WORSENING
        }
    }
}
