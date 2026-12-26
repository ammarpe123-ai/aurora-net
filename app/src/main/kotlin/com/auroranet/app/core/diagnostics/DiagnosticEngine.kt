package com.auroranet.app.core.diagnostics

import com.auroranet.app.core.model.SignalAvailability
import com.auroranet.app.core.model.SignalQuality
import com.auroranet.app.core.model.Transport
import com.auroranet.app.core.optimizer.ResolverRanker
import com.auroranet.app.core.rules.StabilityState

/**
 * Turns measured link symptoms into an ordered, explainable report.
 *
 * Ordering matters: a connection that is down or not validated outranks everything else, probe loss
 * outranks DNS, and a weak signal outranks raw latency because it is the more likely root cause. Each
 * cause carries the measurement and threshold that produced it plus a confidence that can only fall
 * when samples are missing. Unavailable metrics produce a note, never a zero.
 */
object DiagnosticEngine {

    fun evaluate(
        input: DiagnosticInput,
        nowMillis: Long = System.currentTimeMillis(),
    ): NetworkDiagnosticReport {
        val network = input.network
        val latency = input.latency
        val dns = input.dns
        val loss = lossEstimate(latency)
        val score = CompositeScore.evaluate(latency, dns, input.signal)
        val causes = mutableListOf<BottleneckDiagnosis>()

        if (network == null || !network.connected) {
            causes += BottleneckDiagnosis(
                cause = BottleneckCause.OFFLINE,
                confidence = Confidence.HIGH,
                evidence = listOf(DiagnosticEvidence(EvidenceKind.NO_CONNECTION, unit = EvidenceUnit.COUNT)),
                action = SafeAction.RE_MEASURE,
            )
            return report(
                nowMillis = nowMillis,
                input = input.copy(latency = null, dns = null, throughputMbps = null),
                causes = causes,
                score = CompositeScore.evaluate(null, null, null),
                loss = ProbeLossEstimate(attempts = 0, failures = 0, fraction = null, adequate = false),
            )
        }

        val base = baseConfidence(input)
        val attempts = latency?.attempts ?: 0
        val dnsQueries = dns?.queries ?: 0
        val failureRate = latency?.failureRate ?: 0.0
        val median = latency?.medianMillis
        val jitter = latency?.jitterMillis
        val dnsMedian = dns?.medianMillis
        val dnsFailure = dns?.failureRate ?: 0.0

        if (!network.validated) {
            causes += BottleneckDiagnosis(
                cause = BottleneckCause.CAPTIVE_PORTAL_OR_FILTERED,
                confidence = capConfidence(if (network.internetCapable) Confidence.MEDIUM else Confidence.LOW, network),
                evidence = listOf(
                    DiagnosticEvidence(EvidenceKind.NOT_VALIDATED, unit = EvidenceUnit.COUNT),
                ),
                action = SafeAction.OPEN_OPTIMIZER,
            )
        }

        if (input.drops >= DiagnosticThresholds.DROPS_CAUTION) {
            causes += BottleneckDiagnosis(
                cause = BottleneckCause.CONNECTION_DROPS,
                confidence = capConfidence(
                    if (input.drops >= DiagnosticThresholds.DROPS_CAUTION + 1) Confidence.HIGH else Confidence.MEDIUM,
                    network,
                ),
                evidence = listOf(
                    DiagnosticEvidence(
                        kind = EvidenceKind.NETWORK_DROPS,
                        measured = input.drops.toDouble(),
                        threshold = DiagnosticThresholds.DROPS_CAUTION.toDouble(),
                        unit = EvidenceUnit.COUNT,
                    ),
                ),
                action = SafeAction.OPEN_STABILITY,
            )
        }

        if (loss.adequate && (loss.fraction ?: 0.0) >= DiagnosticThresholds.LOSS_CAUTION) {
            val fraction = loss.fraction ?: 0.0
            causes += BottleneckDiagnosis(
                cause = BottleneckCause.PROBE_LOSS,
                confidence = capConfidence(
                    if (fraction >= DiagnosticThresholds.LOSS_WARNING) Confidence.HIGH else Confidence.MEDIUM,
                    network,
                ),
                evidence = listOf(
                    DiagnosticEvidence(
                        kind = EvidenceKind.PROBE_FAILURE_RATE,
                        measured = fraction * 100.0,
                        threshold = DiagnosticThresholds.LOSS_CAUTION * 100.0,
                        unit = EvidenceUnit.PERCENT,
                    ),
                    DiagnosticEvidence(
                        kind = EvidenceKind.SAMPLE_COUNT,
                        measured = attempts.toDouble(),
                        threshold = DiagnosticThresholds.MIN_LOSS_ATTEMPTS.toDouble(),
                        unit = EvidenceUnit.COUNT,
                    ),
                ),
                action = SafeAction.RE_MEASURE,
            )
        }

        if (dnsQueries > 0 && (dnsFailure >= DiagnosticThresholds.DNS_FAILURE_CAUTION ||
                (dnsMedian ?: 0.0) >= DiagnosticThresholds.DNS_CAUTION_MS)
        ) {
            val evidence = mutableListOf<DiagnosticEvidence>()
            dnsMedian?.let {
                evidence += DiagnosticEvidence(
                    kind = EvidenceKind.DNS_MEDIAN,
                    measured = it,
                    threshold = DiagnosticThresholds.DNS_CAUTION_MS,
                    unit = EvidenceUnit.MS,
                )
            }
            if (dnsFailure > 0.0) {
                evidence += DiagnosticEvidence(
                    kind = EvidenceKind.DNS_FAILURE_RATE,
                    measured = dnsFailure * 100.0,
                    threshold = DiagnosticThresholds.DNS_FAILURE_CAUTION * 100.0,
                    unit = EvidenceUnit.PERCENT,
                )
            }
            if (input.resolverProbes.isNotEmpty() && ResolverRanker.recommended(input.resolverProbes) == null) {
                evidence += DiagnosticEvidence(EvidenceKind.RESOLVER_NOT_VALIDATED, unit = EvidenceUnit.COUNT)
            }
            val strong = dnsQueries >= 2 && (dnsFailure >= DiagnosticThresholds.DNS_FAILURE_WARNING ||
                (dnsMedian ?: 0.0) >= DiagnosticThresholds.DNS_WARNING_MS)
            causes += BottleneckDiagnosis(
                cause = BottleneckCause.DNS,
                confidence = capConfidence(if (strong) Confidence.HIGH else Confidence.MEDIUM, network),
                evidence = evidence,
                action = SafeAction.OPEN_OPTIMIZER,
            )
        }

        val signal = input.signal
        val signalMeasured = signal != null &&
            signal.availability == SignalAvailability.AVAILABLE &&
            (signal.rsrp != null || signal.dbm != null || signal.level != null)
        val signalWeak = signalMeasured &&
            signal!!.quality in setOf(SignalQuality.WEAK, SignalQuality.VERY_WEAK)
        val latencySymptom = (median ?: 0.0) >= DiagnosticThresholds.LATENCY_CAUTION_MS ||
            (loss.fraction ?: 0.0) >= DiagnosticThresholds.LOSS_CAUTION
        if (signalWeak && network.transport == Transport.CELLULAR && latencySymptom) {
            causes += BottleneckDiagnosis(
                cause = BottleneckCause.SIGNAL,
                confidence = capConfidence(Confidence.MEDIUM, network),
                evidence = listOf(
                    DiagnosticEvidence(
                        kind = EvidenceKind.SIGNAL_STRENGTH,
                        measured = (signal?.rsrp ?: signal?.dbm)?.toDouble(),
                        unit = EvidenceUnit.DBM,
                    ),
                ),
                action = SafeAction.OPEN_OPTIMIZER,
            )
        }

        if (attempts >= DiagnosticThresholds.MIN_LATENCY_SAMPLES) {
            if (jitter != null && jitter >= DiagnosticThresholds.JITTER_CAUTION_MS) {
                causes += BottleneckDiagnosis(
                    cause = BottleneckCause.JITTER,
                    confidence = capConfidence(
                        if (jitter >= DiagnosticThresholds.JITTER_WARNING_MS) Confidence.HIGH else Confidence.MEDIUM,
                        network,
                    ),
                    evidence = listOf(
                        DiagnosticEvidence(
                            kind = EvidenceKind.JITTER,
                            measured = jitter,
                            threshold = DiagnosticThresholds.JITTER_CAUTION_MS,
                            unit = EvidenceUnit.MS,
                        ),
                    ),
                    action = SafeAction.OPEN_STABILITY,
                )
            }
            if (median != null && median >= DiagnosticThresholds.LATENCY_CAUTION_MS) {
                causes += BottleneckDiagnosis(
                    cause = BottleneckCause.LATENCY,
                    confidence = capConfidence(
                        if (median >= DiagnosticThresholds.LATENCY_WARNING_MS) Confidence.HIGH else Confidence.MEDIUM,
                        network,
                    ),
                    evidence = listOf(
                        DiagnosticEvidence(
                            kind = EvidenceKind.LATENCY_MEDIAN,
                            measured = median,
                            threshold = DiagnosticThresholds.LATENCY_CAUTION_MS,
                            unit = EvidenceUnit.MS,
                        ),
                    ),
                    action = SafeAction.OPEN_STABILITY,
                )
            }
        }

        val throughput = input.throughputMbps
        if (causes.isEmpty() && throughput != null && throughput < DiagnosticThresholds.THROUGHPUT_CAUTION_MBPS) {
            causes += BottleneckDiagnosis(
                cause = BottleneckCause.THROUGHPUT,
                confidence = capConfidence(base, network),
                evidence = listOf(
                    DiagnosticEvidence(
                        kind = EvidenceKind.THROUGHPUT,
                        measured = throughput,
                        threshold = DiagnosticThresholds.THROUGHPUT_CAUTION_MBPS,
                        unit = EvidenceUnit.MBPS,
                    ),
                ),
                action = SafeAction.OPEN_SPEED_TEST,
            )
        }

        if (causes.isEmpty()) {
            causes += BottleneckDiagnosis(
                cause = BottleneckCause.NONE,
                confidence = base,
                evidence = listOf(
                    DiagnosticEvidence(
                        kind = EvidenceKind.SAMPLE_COUNT,
                        measured = (attempts + dnsQueries).toDouble(),
                        threshold = DiagnosticThresholds.SCORE_MIN_SAMPLES.toDouble(),
                        unit = EvidenceUnit.COUNT,
                    ),
                ),
            )
        }

        return report(nowMillis, input, causes, score, loss)
    }

    fun lossEstimate(latency: com.auroranet.app.core.model.LatencySummary?): ProbeLossEstimate {
        val attempts = latency?.attempts ?: 0
        val failures = latency?.failures ?: 0
        return ProbeLossEstimate(
            attempts = attempts,
            failures = failures,
            fraction = if (attempts > 0) failures.toDouble() / attempts.toDouble() else null,
            adequate = attempts >= DiagnosticThresholds.MIN_LOSS_ATTEMPTS,
        )
    }

    private fun report(
        nowMillis: Long,
        input: DiagnosticInput,
        causes: List<BottleneckDiagnosis>,
        score: NetworkStabilityScore,
        loss: ProbeLossEstimate,
    ): NetworkDiagnosticReport {
        val network = input.network
        val gaming = GamingProfileEvaluator.evaluate(input.latency, loss, score.confidence)
        val streaming = StreamingProfileEvaluator.evaluate(input.throughputMbps, input.latency, loss)

        val notes = buildList {
            if ((input.latency?.attempts ?: 0) == 0) add(DiagnosticNote.LATENCY_NOT_MEASURED)
            if ((input.dns?.queries ?: 0) == 0) add(DiagnosticNote.DNS_NOT_MEASURED)
            if (input.signal?.availability != SignalAvailability.AVAILABLE) add(DiagnosticNote.SIGNAL_UNAVAILABLE)
            if (input.stability == null || input.stability.state == StabilityState.COLLECTING) {
                add(DiagnosticNote.STABILITY_NOT_MEASURED)
            }
            if (input.throughputMbps == null) add(DiagnosticNote.THROUGHPUT_NOT_MEASURED)
            if (input.resolverProbes.isEmpty()) {
                add(DiagnosticNote.RESOLVERS_NOT_MEASURED)
            } else if (ResolverRanker.recommended(input.resolverProbes) == null) {
                add(DiagnosticNote.RESOLVERS_NOT_VALIDATED)
            }
            if (input.drops > 0) add(DiagnosticNote.DROPS_OBSERVED)
            when (network?.transport) {
                Transport.WIFI -> add(DiagnosticNote.WIFI_LINK)
                Transport.CELLULAR -> add(DiagnosticNote.CELLULAR_LINK)
                else -> Unit
            }
            if (network?.vpnActive == true) add(DiagnosticNote.VPN_ACTIVE)
            if (network?.metered == true) add(DiagnosticNote.METERED_LINK)
        }.distinct()

        val limits = buildList {
            add(DiagnosticLimit.NO_ICMP_PACKET_LOSS)
            add(DiagnosticLimit.PROBE_LOSS_NOT_DEFINITIVE)
            add(DiagnosticLimit.NO_PING_CONTROL)
            add(DiagnosticLimit.NO_STREAMING_INTERCEPTION)
            add(DiagnosticLimit.NO_RADIO_CONTROL)
            add(DiagnosticLimit.NO_LATENCY_CONTROL)
            add(DiagnosticLimit.NO_INVENTED_VALUES)
            if (input.throughputMbps == null) add(DiagnosticLimit.SPEED_ENDPOINT_REQUIRED)
            if (network?.transport == Transport.WIFI) add(DiagnosticLimit.NO_WIFI_DETAIL)
            if (network?.vpnActive == true) add(DiagnosticLimit.VPN_PATH_MEASURED)
        }

        return NetworkDiagnosticReport(
            generatedAtMillis = nowMillis,
            network = network,
            causes = causes,
            score = score,
            loss = loss,
            gaming = gaming,
            streaming = streaming,
            limits = limits,
            notes = notes,
        )
    }

    private fun baseConfidence(input: DiagnosticInput): Confidence {
        val attempts = input.latency?.attempts ?: 0
        val queries = input.dns?.queries ?: 0
        val signalKnown = input.signal?.availability == SignalAvailability.AVAILABLE
        val samples = attempts + queries
        return when {
            attempts < DiagnosticThresholds.MIN_LATENCY_SAMPLES && !signalKnown -> Confidence.LOW
            samples >= DiagnosticThresholds.SCORE_HIGH_SAMPLES && queries > 0 -> Confidence.HIGH
            samples >= DiagnosticThresholds.SCORE_MEDIUM_SAMPLES -> Confidence.MEDIUM
            else -> Confidence.LOW
        }
    }

    private fun capConfidence(confidence: Confidence, network: com.auroranet.app.core.model.NetworkSnapshot): Confidence {
        if (network.validated) return confidence
        return if (confidence == Confidence.HIGH) Confidence.MEDIUM else confidence
    }
}
