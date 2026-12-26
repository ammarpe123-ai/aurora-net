package com.auroranet.app.core.optimizer

import com.auroranet.app.core.metrics.Statistics

/** One bounded DNS-over-TLS attempt against a single provider host. */
data class ResolverAttempt(
    /** Query round trip measured after the TLS session was already established; null on failure. */
    val queryMillis: Double? = null,
    val errorCode: String? = null,
    /** TCP + TLS handshake time, reported separately so it is never confused with lookup latency. */
    val handshakeMillis: Double? = null,
    val bytes: Int = 0,
) {
    val answered: Boolean get() = queryMillis != null
}

enum class ResolverVerdict {
    /** Answered every attempt (or enough of them) quickly enough to be worth suggesting. */
    VALIDATED,

    /** Answered reliably but slowly; usable, never the first choice. */
    SLOW,

    /** Answered sometimes and failed sometimes: too unreliable to recommend on this network. */
    UNSTABLE,

    /** The TLS certificate or hostname did not verify, so Android would refuse it too. */
    HOSTNAME_MISMATCH,

    /** Nothing answered: port 853 is blocked or the host is wrong. */
    UNREACHABLE,

    /** No attempt was made (e.g. reused results or an aborted run). */
    NOT_MEASURED,
}

object ResolverThresholds {
    /** Attempts per candidate. Three is enough to see a flaky resolver without wasting traffic. */
    const val ATTEMPTS = 3

    /** At least two of three attempts must answer before a resolver is recommendable. */
    const val MIN_SUCCESS_RATE = 0.66

    /** Above this query round trip a resolver is classified as slow and never the first choice. */
    const val SLOW_QUERY_MS = 300.0

    /** Hard cap on concurrent candidate probes, so a bad network cannot be flooded. */
    const val MAX_CONCURRENT_PROBES = 3
}

/**
 * Turns raw attempts into a comparable measurement and ranks candidates.
 *
 * Ranking rules, in order: a resolver must have validated TLS (a hostname mismatch disqualifies it
 * outright), must have answered at least [ResolverThresholds.MIN_SUCCESS_RATE] of its attempts, and is
 * then ordered by median query round trip. Reliability beats a single lucky fast sample: a provider
 * that answered once in three tries is never ranked above one that answered every time.
 */
object ResolverRanker {

    fun measure(
        host: String,
        providerId: String,
        isCurrentSetting: Boolean,
        attempts: List<ResolverAttempt>,
    ): ResolverProbe {
        val answered = attempts.filter { it.answered }
        val rtts = answered.mapNotNull { it.queryMillis }
        val handshakes = attempts.mapNotNull { it.handshakeMillis }
        val hostnameMismatch = attempts.any { it.errorCode == ResolverProbe.ERROR_HOSTNAME_MISMATCH }
        val timeouts = attempts.count { it.errorCode == ResolverProbe.ERROR_TIMEOUT }
        val firstError = attempts.firstOrNull { !it.answered }?.errorCode

        return ResolverProbe(
            host = host,
            providerId = providerId,
            reachable = answered.isNotEmpty(),
            rttMillis = Statistics.median(rtts),
            errorCode = if (answered.isEmpty()) firstError else null,
            isCurrentSetting = isCurrentSetting,
            attempts = attempts.size,
            successes = answered.size,
            timeouts = timeouts,
            tlsValidated = answered.isNotEmpty() && !hostnameMismatch,
            hostnameMismatch = hostnameMismatch,
            p95Millis = Statistics.percentile(rtts, 95.0),
            jitterMillis = Statistics.jitter(rtts),
            handshakeMillis = Statistics.median(handshakes),
            bytesTransferred = attempts.sumOf { it.bytes },
        )
    }

    fun verdict(probe: ResolverProbe): ResolverVerdict = when {
        probe.attempts <= 0 -> ResolverVerdict.NOT_MEASURED
        probe.hostnameMismatch -> ResolverVerdict.HOSTNAME_MISMATCH
        probe.successes <= 0 -> ResolverVerdict.UNREACHABLE
        !probe.tlsValidated -> ResolverVerdict.UNREACHABLE
        probe.successRate < ResolverThresholds.MIN_SUCCESS_RATE -> ResolverVerdict.UNSTABLE
        (probe.rttMillis ?: Double.MAX_VALUE) > ResolverThresholds.SLOW_QUERY_MS -> ResolverVerdict.SLOW
        else -> ResolverVerdict.VALIDATED
    }

    /** True when the provider actually answered on this network, reliably enough to be suggested. */
    fun isReliable(probe: ResolverProbe): Boolean =
        verdict(probe) == ResolverVerdict.VALIDATED || verdict(probe) == ResolverVerdict.SLOW

    /** Candidates ordered by trustworthiness, then by median query round trip. */
    fun rank(probes: List<ResolverProbe>): List<ResolverProbe> = probes.sortedWith(
        compareBy<ResolverProbe> { verdictRank(verdict(it)) }
            .thenBy { it.rttMillis ?: Double.MAX_VALUE }
            .thenBy { it.host },
    )

    /** The provider worth suggesting, or null when nothing on this network passed validation. */
    fun recommended(probes: List<ResolverProbe>): ResolverProbe? =
        rank(probes).firstOrNull { isReliable(it) }

    private fun verdictRank(verdict: ResolverVerdict): Int = when (verdict) {
        ResolverVerdict.VALIDATED -> 0
        ResolverVerdict.SLOW -> 1
        ResolverVerdict.UNSTABLE -> 2
        ResolverVerdict.HOSTNAME_MISMATCH -> 3
        ResolverVerdict.UNREACHABLE -> 4
        ResolverVerdict.NOT_MEASURED -> 5
    }
}
