package com.auroranet.app.core.optimizer

import com.auroranet.app.core.model.SignalAvailability
import com.auroranet.app.core.model.SignalQuality
import com.auroranet.app.core.model.Transport

/**
 * Builds the optimizer plan from measurements and the device's current settings. Every branch is
 * deterministic and explainable: an action exists only when a measured value crosses a documented
 * threshold or a readable system setting is in a known state.
 */
object OptimizerEngine {

    private const val PRIVATE_DNS_MIN_API = 28

    fun plan(context: OptimizerContext): OptimizerPlan {
        val actions = mutableListOf<RecommendedAction>()
        val network = context.network
        val bestResolver = PrivateDnsPlanner.bestValidated(context.resolverProbes)

        if (network == null || !network.connected) {
            actions += RecommendedAction(
                id = ActionId.REFRESH_RADIO,
                capability = Capability.USER_CONFIRMED,
                reason = if (context.airplaneMode == true) ActionReason.AIRPLANE_MODE_ON else ActionReason.OFFLINE,
                target = SettingTarget.AIRPLANE_MODE,
            )
            return OptimizerPlan(sort(actions), limits(context, bestResolver))
        }

        if (context.telephonySupported && !context.signalPermissionGranted) {
            actions += RecommendedAction(
                id = ActionId.GRANT_SIGNAL_PERMISSION,
                capability = Capability.USER_CONFIRMED,
                reason = ActionReason.SIGNAL_PERMISSION_MISSING,
                target = SettingTarget.PHONE_PERMISSION,
            )
        }

        if (bestResolver != null) {
            actions += RecommendedAction(
                id = ActionId.VALIDATE_RESOLVERS,
                capability = Capability.AUTOMATIC,
                reason = ActionReason.RESOLVER_VALIDATED,
                resolverHost = bestResolver.host,
                resolverProviderId = bestResolver.providerId,
                measuredValue = bestResolver.rttMillis,
            )
        }

        // Private DNS (DNS over TLS) exists from API 28; suggesting it below that would be dead advice.
        val privateDnsSupported = context.apiLevel >= PRIVATE_DNS_MIN_API
        val dnsDecision = if (privateDnsSupported) {
            PrivateDnsPlanner.decide(
                state = context.privateDns,
                probes = context.resolverProbes,
                dnsMedianMillis = context.baseline.dnsMedianMillis,
                dnsFailureRate = context.baseline.dnsFailureRate,
            )
        } else {
            PrivateDnsDecision.Keep(ActionReason.NOTHING_TO_CHANGE)
        }
        when (dnsDecision) {
            is PrivateDnsDecision.SwitchTo -> actions += RecommendedAction(
                id = ActionId.SET_PRIVATE_DNS,
                capability = Capability.USER_CONFIRMED,
                reason = dnsDecision.reason,
                target = SettingTarget.PRIVATE_DNS,
                resolverHost = dnsDecision.host,
                resolverProviderId = dnsDecision.providerId,
                measuredValue = dnsDecision.measuredValue,
                threshold = dnsDecision.threshold,
            )

            is PrivateDnsDecision.TurnOff -> actions += RecommendedAction(
                id = ActionId.RESTORE_PRIVATE_DNS,
                capability = Capability.USER_CONFIRMED,
                reason = dnsDecision.reason,
                target = SettingTarget.PRIVATE_DNS,
            )

            is PrivateDnsDecision.Keep -> Unit
        }

        val dnsAllFailed = context.baseline.dnsQueries > 0 && context.baseline.dnsFailureRate >= 1.0
        val latency = context.baseline.latencyMedianMillis
        val failures = context.baseline.latencyFailureRate
        // A total DNS failure is reported as a probe failure: the advice is a re-registration, not a
        // resolver switch, and the card text must match that.
        val failureRate = maxOf(failures, if (dnsAllFailed) 1.0 else 0.0)
        if (!network.validated || failureRate >= OptimizerThresholds.PROBE_FAILURE_REFRESH) {
            actions += RecommendedAction(
                id = ActionId.REFRESH_RADIO,
                capability = Capability.USER_CONFIRMED,
                reason = if (!network.validated) {
                    ActionReason.NETWORK_NOT_VALIDATED
                } else {
                    ActionReason.HIGH_PROBE_FAILURE
                },
                target = SettingTarget.AIRPLANE_MODE,
                measuredValue = if (!network.validated) null else failureRate * 100.0,
                threshold = if (!network.validated) null else OptimizerThresholds.PROBE_FAILURE_REFRESH * 100.0,
            )
        }

        val congested = (latency != null && latency >= OptimizerThresholds.DATA_SAVER_LATENCY_MS) ||
            failures >= OptimizerThresholds.DNS_FAILURE_CAUTION
        if (network.metered && context.dataSaver == DataSaverState.DISABLED && congested) {
            actions += RecommendedAction(
                id = ActionId.RESTRICT_BACKGROUND_DATA,
                capability = Capability.USER_CONFIRMED,
                reason = ActionReason.METERED_CONTENTION,
                target = SettingTarget.DATA_SAVER,
                measuredValue = latency,
                threshold = OptimizerThresholds.DATA_SAVER_LATENCY_MS,
            )
        }

        val signal = context.signal
        val signalWeak = signal != null &&
            signal.availability == SignalAvailability.AVAILABLE &&
            signal.quality in setOf(SignalQuality.WEAK, SignalQuality.VERY_WEAK, SignalQuality.FAIR)
        val notOn5g = network.cellularGeneration?.startsWith("5G") != true
        if (network.transport == Transport.CELLULAR && signalWeak && notOn5g) {
            actions += RecommendedAction(
                id = ActionId.CHECK_NETWORK_MODE,
                capability = Capability.USER_CONFIRMED,
                reason = ActionReason.WEAK_SIGNAL_MODE_CHECK,
                target = SettingTarget.NETWORK_OPERATOR,
                measuredValue = (signal?.rsrp ?: signal?.dbm)?.toDouble(),
            )
        }

        if (actions.none { it.capability == Capability.USER_CONFIRMED }) {
            actions += RecommendedAction(
                id = ActionId.NO_CHANGE_NEEDED,
                capability = Capability.DIAGNOSTIC_ONLY,
                reason = when (dnsDecision) {
                    is PrivateDnsDecision.Keep -> dnsDecision.reason
                    else -> ActionReason.NOTHING_TO_CHANGE
                },
                measuredValue = (dnsDecision as? PrivateDnsDecision.Keep)?.measuredValue ?: latency,
            )
        }

        return OptimizerPlan(sort(actions), limits(context, bestResolver))
    }

    private fun limits(context: OptimizerContext, bestResolver: ResolverProbe?): List<LimitNote> = buildList {
        add(LimitNote.NO_SYSTEM_NETWORK_WRITES)
        if (context.network?.vpnActive == true) add(LimitNote.VPN_OWNS_ROUTING)
        add(LimitNote.NO_RADIO_TUNING)
        add(LimitNote.NO_OTHER_APP_ROUTING)
        add(LimitNote.NO_BUNDLED_SPEED_SERVER)
        if (context.resolverProbes.isNotEmpty() && bestResolver == null) {
            // Distinguish "port 853 is blocked" from "a provider answered, but too unreliably to trust".
            if (context.resolverProbes.any { it.reachable }) {
                add(LimitNote.RESOLVER_UNSTABLE)
            } else {
                add(LimitNote.PORT_853_BLOCKED)
            }
        }
        if (context.apiLevel < PRIVATE_DNS_MIN_API) add(LimitNote.PRIVATE_DNS_UNSUPPORTED)
        add(LimitNote.NO_GUARANTEE)
    }

    private fun sort(actions: List<RecommendedAction>): List<RecommendedAction> =
        actions.sortedBy { weight(it) }

    private fun weight(action: RecommendedAction): Int = when (action.reason) {
        ActionReason.AIRPLANE_MODE_ON, ActionReason.OFFLINE -> 0
        ActionReason.NETWORK_NOT_VALIDATED -> 1
        ActionReason.RESOLVER_VALIDATED -> 2
        ActionReason.CURRENT_RESOLVER_BROKEN, ActionReason.DNS_FAILURES -> 3
        ActionReason.HIGH_PROBE_FAILURE -> 4
        ActionReason.DNS_SLOW, ActionReason.FASTER_RESOLVER_AVAILABLE -> 5
        ActionReason.METERED_CONTENTION -> 6
        ActionReason.WEAK_SIGNAL_MODE_CHECK -> 7
        ActionReason.NO_RESOLVER_VALIDATED -> 8
        ActionReason.SIGNAL_PERMISSION_MISSING -> 9
        ActionReason.ALREADY_BEST_RESOLVER, ActionReason.NOTHING_TO_CHANGE -> 10
    }
}
