package com.auroranet.app.core.diagnostics

import com.auroranet.app.core.model.LatencySummary

/**
 * Estimates whether the measured link suits real-time games. It only reuses the app's own latency,
 * jitter and probe-loss numbers; it does not observe game traffic and cannot lower ping.
 */
object GamingProfileEvaluator {

    fun evaluate(
        latency: LatencySummary?,
        loss: ProbeLossEstimate,
        confidence: Confidence,
    ): GamingProfile {
        val median = latency?.medianMillis
        val jitter = latency?.jitterMillis
        val fraction = loss.fraction
        if (latency == null ||
            latency.attempts < DiagnosticThresholds.MIN_LATENCY_SAMPLES ||
            median == null ||
            jitter == null
        ) {
            return GamingProfile(
                suitability = RealtimeSuitability.UNKNOWN,
                latencyMillis = median,
                jitterMillis = jitter,
                probeLossFraction = fraction,
                confidence = Confidence.LOW,
            )
        }

        val suitability = when {
            median <= DiagnosticThresholds.GAME_LATENCY_GOOD_MS &&
                jitter <= DiagnosticThresholds.GAME_JITTER_GOOD_MS &&
                (fraction ?: 0.0) <= DiagnosticThresholds.GAME_LOSS_GOOD -> RealtimeSuitability.GOOD
            median <= DiagnosticThresholds.GAME_LATENCY_PLAYABLE_MS &&
                jitter <= DiagnosticThresholds.GAME_JITTER_PLAYABLE_MS &&
                (fraction ?: 0.0) <= DiagnosticThresholds.GAME_LOSS_PLAYABLE -> RealtimeSuitability.PLAYABLE
            else -> RealtimeSuitability.POOR
        }

        val evidence = buildList {
            add(
                DiagnosticEvidence(
                    kind = EvidenceKind.LATENCY_MEDIAN,
                    measured = median,
                    threshold = DiagnosticThresholds.GAME_LATENCY_GOOD_MS,
                    unit = EvidenceUnit.MS,
                ),
            )
            add(
                DiagnosticEvidence(
                    kind = EvidenceKind.JITTER,
                    measured = jitter,
                    threshold = DiagnosticThresholds.GAME_JITTER_GOOD_MS,
                    unit = EvidenceUnit.MS,
                ),
            )
            fraction?.let {
                add(
                    DiagnosticEvidence(
                        kind = EvidenceKind.PROBE_FAILURE_RATE,
                        measured = it * 100.0,
                        threshold = DiagnosticThresholds.GAME_LOSS_GOOD * 100.0,
                        unit = EvidenceUnit.PERCENT,
                    ),
                )
            }
        }

        return GamingProfile(
            suitability = suitability,
            latencyMillis = median,
            jitterMillis = jitter,
            probeLossFraction = fraction,
            confidence = if (loss.adequate) confidence else Confidence.LOW,
            evidence = evidence,
        )
    }
}

/**
 * Estimates the highest streaming quality the measured link is likely to sustain. It never inspects,
 * proxies or throttles a streaming app, and the result is an estimate from one transfer plus jitter
 * and probe loss, not a guarantee.
 */
object StreamingProfileEvaluator {

    fun evaluate(
        throughputMbps: Double?,
        latency: LatencySummary?,
        loss: ProbeLossEstimate,
    ): StreamingProfile {
        val jitter = latency?.jitterMillis
        val fraction = loss.fraction
        val quality = when {
            throughputMbps == null -> StreamingQuality.UNKNOWN
            throughputMbps >= DiagnosticThresholds.STREAM_UHD_MBPS -> StreamingQuality.UHD
            throughputMbps >= DiagnosticThresholds.STREAM_FHD_MBPS -> StreamingQuality.FHD
            throughputMbps >= DiagnosticThresholds.STREAM_HD_MBPS -> StreamingQuality.HD
            throughputMbps >= DiagnosticThresholds.STREAM_SD_MBPS -> StreamingQuality.SD
            else -> StreamingQuality.BELOW_SD
        }
        val bufferRisk = when {
            jitter == null && fraction == null -> BufferRisk.UNKNOWN
            (jitter ?: 0.0) >= DiagnosticThresholds.JITTER_CAUTION_MS ||
                (fraction ?: 0.0) >= DiagnosticThresholds.LOSS_WARNING -> BufferRisk.HIGH
            (jitter ?: 0.0) >= DiagnosticThresholds.GAME_JITTER_GOOD_MS ||
                (fraction ?: 0.0) >= DiagnosticThresholds.GAME_LOSS_GOOD -> BufferRisk.MEDIUM
            else -> BufferRisk.LOW
        }

        val evidence = buildList {
            throughputMbps?.let {
                add(
                    DiagnosticEvidence(
                        kind = EvidenceKind.THROUGHPUT,
                        measured = it,
                        threshold = DiagnosticThresholds.STREAM_HD_MBPS,
                        unit = EvidenceUnit.MBPS,
                    ),
                )
            }
            jitter?.let {
                add(
                    DiagnosticEvidence(
                        kind = EvidenceKind.JITTER,
                        measured = it,
                        threshold = DiagnosticThresholds.JITTER_CAUTION_MS,
                        unit = EvidenceUnit.MS,
                    ),
                )
            }
            fraction?.let {
                add(
                    DiagnosticEvidence(
                        kind = EvidenceKind.PROBE_FAILURE_RATE,
                        measured = it * 100.0,
                        threshold = DiagnosticThresholds.LOSS_WARNING * 100.0,
                        unit = EvidenceUnit.PERCENT,
                    ),
                )
            }
        }

        return StreamingProfile(
            estimatedQuality = quality,
            bufferRisk = bufferRisk,
            throughputMbps = throughputMbps,
            jitterMillis = jitter,
            probeLossFraction = fraction,
            confidence = when {
                throughputMbps == null -> Confidence.LOW
                loss.adequate -> Confidence.MEDIUM
                else -> Confidence.LOW
            },
            evidence = evidence,
        )
    }
}
