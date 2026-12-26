package com.auroranet.app.core.diagnostics

import com.auroranet.app.core.model.DnsSummary
import com.auroranet.app.core.model.LatencySummary
import com.auroranet.app.core.model.SignalAvailability
import com.auroranet.app.core.model.SignalQuality
import com.auroranet.app.core.model.SignalSnapshot
import kotlin.math.roundToInt

/**
 * Builds the composite stability score from measurements only.
 *
 * Weights are fixed and published in the UI: latency 30 %, jitter 20 %, probe loss 25 %, DNS 15 %,
 * signal 10 %. An input with no measurement is removed and the remaining weights are renormalised, so
 * a missing metric can never be scored as "perfect" (0 ms would otherwise look like a win). Below the
 * evidence floor the score is null, not zero.
 */
object CompositeScore {

    const val WEIGHT_LATENCY = 0.30
    const val WEIGHT_JITTER = 0.20
    const val WEIGHT_LOSS = 0.25
    const val WEIGHT_DNS = 0.15
    const val WEIGHT_SIGNAL = 0.10

    fun evaluate(
        latency: LatencySummary?,
        dns: DnsSummary?,
        signal: SignalSnapshot?,
    ): NetworkStabilityScore {
        val values = mutableListOf<Pair<ScoreInput, Double>>()
        val latencyEvidence = latency != null &&
            latency.attempts >= DiagnosticThresholds.MIN_LATENCY_SAMPLES &&
            latency.successes > 0

        if (latencyEvidence) {
            latency?.medianMillis?.let { values += ScoreInput.LATENCY to decreasing(it, DiagnosticThresholds.SCORE_LATENCY_BEST_MS, DiagnosticThresholds.SCORE_LATENCY_WORST_MS) }
            latency?.jitterMillis?.let { values += ScoreInput.JITTER to decreasing(it, DiagnosticThresholds.SCORE_JITTER_BEST_MS, DiagnosticThresholds.SCORE_JITTER_WORST_MS) }
            latency?.failureRate?.let { values += ScoreInput.PROBE_LOSS to decreasing(it, 0.0, DiagnosticThresholds.SCORE_LOSS_WORST) }
        }

        if (dns != null && dns.queries > 0 && dns.successes > 0 && dns.medianMillis != null) {
            val speed = decreasing(dns.medianMillis, DiagnosticThresholds.SCORE_DNS_BEST_MS, DiagnosticThresholds.SCORE_DNS_WORST_MS)
            val reliability = (1.0 - dns.failureRate.coerceIn(0.0, 1.0)) * 100.0
            values += ScoreInput.DNS to (speed * 0.7 + reliability * 0.3)
        }

        if (signal != null && signal.availability == SignalAvailability.AVAILABLE) {
            signalScore(signal.quality)?.let { values += ScoreInput.SIGNAL to it }
        }

        val sampleCount = (latency?.attempts ?: 0) + (dns?.queries ?: 0)
        val confidence = confidence(
            sampleCount = sampleCount,
            inputs = values.size,
            hasDns = dns != null && dns.queries > 0,
            hasSignal = values.any { it.first == ScoreInput.SIGNAL },
        )
        val baseWeights = mapOf(
            ScoreInput.LATENCY to WEIGHT_LATENCY,
            ScoreInput.JITTER to WEIGHT_JITTER,
            ScoreInput.PROBE_LOSS to WEIGHT_LOSS,
            ScoreInput.DNS to WEIGHT_DNS,
            ScoreInput.SIGNAL to WEIGHT_SIGNAL,
        )
        val totalWeight = values.sumOf { baseWeights.getValue(it.first) }
        val components = values.map { (input, subScore) ->
            ScoreComponent(
                input = input,
                weight = if (totalWeight > 0.0) baseWeights.getValue(input) / totalWeight else 0.0,
                subScore = subScore.coerceIn(0.0, 100.0),
            )
        }

        val enough = values.size >= DiagnosticThresholds.SCORE_MIN_COMPONENTS &&
            sampleCount >= DiagnosticThresholds.SCORE_MIN_SAMPLES &&
            totalWeight > 0.0
        if (!enough) {
            return NetworkStabilityScore(
                score = null,
                grade = null,
                confidence = Confidence.LOW,
                sampleCount = sampleCount,
                components = components,
                availableInputs = values.size,
            )
        }

        val weighted = components.sumOf { it.subScore * it.weight }
        val score = weighted.roundToInt().coerceIn(0, 100)
        return NetworkStabilityScore(
            score = score,
            grade = grade(score),
            confidence = confidence,
            sampleCount = sampleCount,
            components = components,
            availableInputs = values.size,
        )
    }

    /** 100 at [best], 0 at [worst], linear in between; a value below [best] is never above 100. */
    fun decreasing(value: Double, best: Double, worst: Double): Double {
        if (value.isNaN() || value.isInfinite()) return 0.0
        if (worst <= best) return if (value <= best) 100.0 else 0.0
        val fraction = (value - best) / (worst - best)
        return (100.0 * (1.0 - fraction)).coerceIn(0.0, 100.0)
    }

    fun grade(score: Int): StabilityGrade = when {
        score >= 85 -> StabilityGrade.EXCELLENT
        score >= 70 -> StabilityGrade.GOOD
        score >= 50 -> StabilityGrade.FAIR
        else -> StabilityGrade.POOR
    }

    private fun signalScore(quality: SignalQuality): Double? = when (quality) {
        SignalQuality.EXCELLENT -> 100.0
        SignalQuality.GOOD -> 85.0
        SignalQuality.FAIR -> 60.0
        SignalQuality.WEAK -> 35.0
        SignalQuality.VERY_WEAK -> 15.0
        SignalQuality.UNKNOWN -> null
    }

    private fun confidence(
        sampleCount: Int,
        inputs: Int,
        hasDns: Boolean,
        hasSignal: Boolean,
    ): Confidence = when {
        sampleCount >= DiagnosticThresholds.SCORE_HIGH_SAMPLES &&
            inputs >= 3 && (hasDns || hasSignal) -> Confidence.HIGH
        sampleCount >= DiagnosticThresholds.SCORE_MEDIUM_SAMPLES && inputs >= 2 -> Confidence.MEDIUM
        else -> Confidence.LOW
    }
}
