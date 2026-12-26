package com.auroranet.app.core.optimizer

sealed interface PrivateDnsDecision {
    /** A validated provider that is worth switching to, with the measurement that justifies it. */
    data class SwitchTo(
        val host: String,
        val providerId: String,
        val reason: ActionReason,
        val measuredValue: Double? = null,
        val threshold: Double? = null,
    ) : PrivateDnsDecision

    /** Every encrypted provider is unreachable and the device is pinned to one of them. */
    data class TurnOff(val reason: ActionReason) : PrivateDnsDecision

    /** No change is justified; the reason explains why, so the UI never shows an empty result. */
    data class Keep(val reason: ActionReason, val measuredValue: Double? = null) : PrivateDnsDecision
}

object OptimizerThresholds {
    const val DNS_SLOW_MS = 120.0
    const val DNS_FAILURE_CAUTION = 0.10
    const val RESOLVER_GAIN_FRACTION = 0.25
    const val RESOLVER_GAIN_MIN_MS = 20.0
    const val PROBE_FAILURE_REFRESH = 0.30
    const val LATENCY_CAUTION_MS = 150.0
    const val DATA_SAVER_LATENCY_MS = 200.0
}

/**
 * Decides whether Android's Private DNS setting is worth changing, using only measurements made on
 * the current network. The rule that matters most: never suggest a hostname when the network blocked
 * every encrypted resolver, because that would break name resolution instead of fixing it. A provider
 * that only answered part of its attempts is treated the same way as one that never answered.
 */
object PrivateDnsPlanner {

    fun bestValidated(probes: List<ResolverProbe>): ResolverProbe? = ResolverRanker.recommended(probes)

    fun decide(
        state: PrivateDnsState,
        probes: List<ResolverProbe>,
        dnsMedianMillis: Double?,
        dnsFailureRate: Double,
    ): PrivateDnsDecision {
        val best = bestValidated(probes)
        val currentProbe = probes.firstOrNull { it.isCurrentSetting }

        if (best == null) {
            // No probe data at all means "not measured", which is not the same as "everything blocked".
            if (probes.isEmpty()) return PrivateDnsDecision.Keep(ActionReason.NOTHING_TO_CHANGE)
            val pinnedToBrokenHost = state.mode == PrivateDnsMode.HOSTNAME &&
                currentProbe != null && !currentProbe.reachable
            return if (pinnedToBrokenHost) {
                PrivateDnsDecision.TurnOff(ActionReason.NO_RESOLVER_VALIDATED)
            } else {
                PrivateDnsDecision.Keep(ActionReason.NO_RESOLVER_VALIDATED)
            }
        }

        val bestHost = best.host.lowercase().trimEnd('.')

        if (state.mode == PrivateDnsMode.HOSTNAME) {
            val configured = state.hostname?.lowercase()?.trimEnd('.')
            if (configured == bestHost) {
                return PrivateDnsDecision.Keep(ActionReason.ALREADY_BEST_RESOLVER, best.rttMillis)
            }
            if (currentProbe != null && !currentProbe.reachable) {
                return PrivateDnsDecision.SwitchTo(
                    host = best.host,
                    providerId = best.providerId,
                    reason = ActionReason.CURRENT_RESOLVER_BROKEN,
                    measuredValue = best.rttMillis,
                )
            }
            val currentRtt = currentProbe?.rttMillis
            if (currentRtt != null && best.rttMillis != null && isMeaningfullyFaster(currentRtt, best.rttMillis)) {
                return PrivateDnsDecision.SwitchTo(
                    host = best.host,
                    providerId = best.providerId,
                    reason = ActionReason.FASTER_RESOLVER_AVAILABLE,
                    measuredValue = currentRtt,
                    threshold = best.rttMillis,
                )
            }
            // Reachable and not meaningfully slower: report what the configured provider actually measured.
            return PrivateDnsDecision.Keep(ActionReason.ALREADY_BEST_RESOLVER, currentRtt ?: best.rttMillis)
        }

        if (dnsFailureRate >= OptimizerThresholds.DNS_FAILURE_CAUTION) {
            return PrivateDnsDecision.SwitchTo(
                host = best.host,
                providerId = best.providerId,
                reason = ActionReason.DNS_FAILURES,
                measuredValue = dnsFailureRate * 100.0,
                threshold = OptimizerThresholds.DNS_FAILURE_CAUTION * 100.0,
            )
        }
        if (dnsMedianMillis != null && dnsMedianMillis >= OptimizerThresholds.DNS_SLOW_MS) {
            // Slow lookups only justify a switch when the validated provider is actually faster here.
            return if (best.rttMillis != null && isMeaningfullyFaster(dnsMedianMillis, best.rttMillis)) {
                PrivateDnsDecision.SwitchTo(
                    host = best.host,
                    providerId = best.providerId,
                    reason = ActionReason.DNS_SLOW,
                    measuredValue = dnsMedianMillis,
                    threshold = OptimizerThresholds.DNS_SLOW_MS,
                )
            } else {
                PrivateDnsDecision.Keep(ActionReason.NOTHING_TO_CHANGE, dnsMedianMillis)
            }
        }
        if (dnsMedianMillis != null && best.rttMillis != null && isMeaningfullyFaster(dnsMedianMillis, best.rttMillis)) {
            return PrivateDnsDecision.SwitchTo(
                host = best.host,
                providerId = best.providerId,
                reason = ActionReason.FASTER_RESOLVER_AVAILABLE,
                measuredValue = dnsMedianMillis,
                threshold = best.rttMillis,
            )
        }
        return PrivateDnsDecision.Keep(ActionReason.NOTHING_TO_CHANGE)
    }

    /** True when `candidate` is at least the configured fraction and absolute margin below `current`. */
    fun isMeaningfullyFaster(current: Double, candidate: Double): Boolean {
        if (current <= 0.0 || candidate < 0.0) return false
        val saved = current - candidate
        return saved >= OptimizerThresholds.RESOLVER_GAIN_MIN_MS &&
            saved >= current * OptimizerThresholds.RESOLVER_GAIN_FRACTION
    }
}
