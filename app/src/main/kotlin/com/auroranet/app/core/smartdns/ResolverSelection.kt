package com.auroranet.app.core.smartdns

import com.auroranet.app.core.optimizer.ResolverProbe
import com.auroranet.app.core.optimizer.ResolverRanker
import kotlin.math.max

enum class ResolverSelectionMode { AUTOMATIC, MANUAL }

/** Why a resolver was chosen. Every reason maps to a concrete, measured situation. */
enum class SelectionReason {
    /** No previous pick; the best measured candidate is used. */
    INITIAL_AUTO,

    /** The previous pick is still the best measured candidate. */
    KEEP_CURRENT,

    /** A different candidate is faster by more than the hysteresis margin. */
    SWITCH_FASTER,

    /** The previous pick is no longer reliable on this network. */
    SWITCH_CURRENT_UNHEALTHY,

    /** A faster candidate exists, but not by enough to justify switching. */
    HOLD_HYSTERESIS,

    /** A faster candidate exists, but an automatic switch happened too recently. */
    HOLD_COOLDOWN,

    /** The measurement is old, so the previous pick is kept instead of flapping on stale data. */
    STALE_EVIDENCE,

    /** The user chose this resolver explicitly. */
    MANUAL,

    /** Nothing answered well enough to be selected. */
    NO_EVIDENCE,
}

data class ResolverSelection(
    val host: String?,
    val providerId: String?,
    val mode: ResolverSelectionMode,
    val reason: SelectionReason,
    /** When the automatic pick was last changed; 0 means it has never been set. */
    val autoSelectedAtMillis: Long,
)

object ResolverSelectionPolicy {
    /** Below this many attempts, one lucky answer is not evidence. */
    const val MIN_ATTEMPTS = 2

    /** At least two of three attempts (or equivalent) must have answered. */
    const val MIN_SUCCESS_RATE = 0.66

    /** A switch needs to beat the current resolver by this much... */
    const val HYSTERESIS_MS = 20.0

    /** ...or by this fraction of the current latency, whichever is larger. */
    const val HYSTERESIS_RATIO = 0.15

    /** Minimum time between automatic switches, so a noisy link cannot flap the selection. */
    const val COOLDOWN_MS = 120_000L

    /** Older evidence is not trusted to change an automatic pick. */
    const val STALE_MS = 180_000L
}

/**
 * Stable resolver selection with evidence thresholds, hysteresis, cooldown and a safe fallback.
 *
 * Automatic mode only ever switches to a candidate that answered enough attempts on this network and
 * is meaningfully faster than the current pick. Manual mode keeps the user's choice whenever that
 * resolver still answers; if it stops answering, the selector falls back to the best measured
 * candidate instead of leaving Smart DNS pointing at a dead endpoint. If nothing passes the evidence
 * floor, the result has a null host and Connect stays blocked.
 */
object AdaptiveResolverSelector {

    fun selectable(probes: List<ResolverProbe>): List<ResolverProbe> =
        ResolverRanker.rank(probes).filter { probe ->
            ResolverRanker.isReliable(probe) &&
                probe.attempts >= ResolverSelectionPolicy.MIN_ATTEMPTS &&
                probe.successRate >= ResolverSelectionPolicy.MIN_SUCCESS_RATE
        }

    fun decide(
        probes: List<ResolverProbe>,
        measuredAtMillis: Long,
        nowMillis: Long,
        previousAutoHost: String?,
        previousAutoSelectedAtMillis: Long,
        mode: ResolverSelectionMode = ResolverSelectionMode.AUTOMATIC,
        manualHost: String? = null,
    ): ResolverSelection {
        val ranked = selectable(probes)
        val best = ranked.firstOrNull()
        val byHost = ranked.associateBy { it.host }
        val previousNormalized = previousAutoHost?.trim()?.trimEnd('.')?.lowercase()?.takeIf { it.isNotEmpty() }

        if (mode == ResolverSelectionMode.MANUAL) {
            val manualProbe = manualHost?.trim()?.trimEnd('.')?.lowercase()?.let { byHost[it] }
            if (manualProbe != null) {
                return ResolverSelection(
                    host = manualProbe.host,
                    providerId = manualProbe.providerId,
                    mode = ResolverSelectionMode.MANUAL,
                    reason = SelectionReason.MANUAL,
                    autoSelectedAtMillis = previousAutoSelectedAtMillis,
                )
            }
            // The user's pick is not answering now; fall back rather than break DNS.
            return if (best != null) {
                ResolverSelection(
                    host = best.host,
                    providerId = best.providerId,
                    mode = ResolverSelectionMode.MANUAL,
                    reason = SelectionReason.SWITCH_CURRENT_UNHEALTHY,
                    autoSelectedAtMillis = previousAutoSelectedAtMillis,
                )
            } else {
                ResolverSelection(null, null, ResolverSelectionMode.MANUAL, SelectionReason.NO_EVIDENCE, previousAutoSelectedAtMillis)
            }
        }

        if (best == null) {
            return ResolverSelection(null, null, ResolverSelectionMode.AUTOMATIC, SelectionReason.NO_EVIDENCE, previousAutoSelectedAtMillis)
        }

        val age = nowMillis - measuredAtMillis
        if (measuredAtMillis > 0 && age > ResolverSelectionPolicy.STALE_MS) {
            val keep = previousNormalized?.let { byHost[it] } ?: best
            return ResolverSelection(
                host = keep.host,
                providerId = keep.providerId,
                mode = ResolverSelectionMode.AUTOMATIC,
                reason = SelectionReason.STALE_EVIDENCE,
                autoSelectedAtMillis = previousAutoSelectedAtMillis,
            )
        }

        if (previousNormalized == null) {
            return ResolverSelection(best.host, best.providerId, ResolverSelectionMode.AUTOMATIC, SelectionReason.INITIAL_AUTO, nowMillis)
        }

        val previousProbe = byHost[previousNormalized]
        if (previousProbe == null) {
            return ResolverSelection(best.host, best.providerId, ResolverSelectionMode.AUTOMATIC, SelectionReason.SWITCH_CURRENT_UNHEALTHY, nowMillis)
        }

        if (previousNormalized == best.host) {
            return ResolverSelection(previousNormalized, previousProbe.providerId, ResolverSelectionMode.AUTOMATIC, SelectionReason.KEEP_CURRENT, previousAutoSelectedAtMillis)
        }

        val previousRtt = previousProbe.rttMillis ?: Double.MAX_VALUE
        val bestRtt = best.rttMillis ?: Double.MAX_VALUE
        val margin = max(ResolverSelectionPolicy.HYSTERESIS_MS, previousRtt * ResolverSelectionPolicy.HYSTERESIS_RATIO)
        if (bestRtt > previousRtt - margin) {
            return ResolverSelection(previousNormalized, previousProbe.providerId, ResolverSelectionMode.AUTOMATIC, SelectionReason.HOLD_HYSTERESIS, previousAutoSelectedAtMillis)
        }

        val coolingDown = previousAutoSelectedAtMillis > 0 &&
            nowMillis - previousAutoSelectedAtMillis in 0 until ResolverSelectionPolicy.COOLDOWN_MS
        if (coolingDown) {
            return ResolverSelection(previousNormalized, previousProbe.providerId, ResolverSelectionMode.AUTOMATIC, SelectionReason.HOLD_COOLDOWN, previousAutoSelectedAtMillis)
        }

        return ResolverSelection(best.host, best.providerId, ResolverSelectionMode.AUTOMATIC, SelectionReason.SWITCH_FASTER, nowMillis)
    }
}
