package com.auroranet.app.core.optimizer

import com.auroranet.app.core.model.NetworkSnapshot
import com.auroranet.app.core.model.Transport

/**
 * The network conditions a measurement belongs to. Two passes are only comparable when these match,
 * and a stored result may only be reused for the same fingerprint.
 */
data class NetworkFingerprint(
    val transport: Transport,
    val vpnActive: Boolean,
    val validated: Boolean,
    val metered: Boolean,
    val cellularGeneration: String?,
    val underlying: Set<Transport>,
) {
    companion object {
        fun of(network: NetworkSnapshot): NetworkFingerprint = NetworkFingerprint(
            transport = network.transport,
            vpnActive = network.vpnActive,
            validated = network.validated,
            metered = network.metered,
            cellularGeneration = network.cellularGeneration,
            underlying = network.underlyingTransports,
        )
    }
}

/**
 * Decides whether the resolver probes from a previous run may be reused instead of probing again.
 *
 * Re-probing every candidate on every tap costs three TLS handshakes per provider and tells the user
 * nothing new while the network has not changed. Results are reused only when the network fingerprint
 * is identical, the run is recent, and the user did not ask for a fresh check.
 */
object ProbeReusePolicy {

    const val REUSE_TTL_MS = 3 * 60 * 1000L

    fun canReuse(
        previousAtMillis: Long?,
        previousFingerprint: NetworkFingerprint?,
        current: NetworkFingerprint,
        nowMillis: Long,
        forceFresh: Boolean,
        hasPreviousResults: Boolean,
    ): Boolean {
        if (forceFresh || !hasPreviousResults) return false
        if (previousAtMillis == null || previousFingerprint == null) return false
        if (previousFingerprint != current) return false
        val age = nowMillis - previousAtMillis
        return age in 0..REUSE_TTL_MS
    }
}

/**
 * Adaptive probe timeout: four times the median round trip the app just measured, clamped so a fast
 * link does not fail on a single scheduling hiccup and a slow link does not block the UI for long.
 * The multiplier is deliberately generous; a timeout is reported as a failure, never retried forever.
 */
object ProbeTimeoutPolicy {

    const val MIN_TIMEOUT_MS = 1_500
    const val MAX_TIMEOUT_MS = 6_000
    const val MULTIPLIER = 4.0

    fun timeoutMillis(observedMedianMillis: Double?, multiplier: Double = MULTIPLIER): Int {
        if (observedMedianMillis == null || observedMedianMillis <= 0.0 || observedMedianMillis.isNaN()) {
            return MAX_TIMEOUT_MS / 2
        }
        return (observedMedianMillis * multiplier).toInt().coerceIn(MIN_TIMEOUT_MS, MAX_TIMEOUT_MS)
    }
}
