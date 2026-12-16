package com.auroranet.app.core.rules

import com.auroranet.app.core.model.Insight
import com.auroranet.app.core.model.InsightInput
import com.auroranet.app.core.model.InsightSeverity
import com.auroranet.app.core.model.InsightType
import com.auroranet.app.core.model.SignalAvailability
import com.auroranet.app.core.model.SignalQuality
import com.auroranet.app.core.model.TransferDirection
import com.auroranet.app.core.model.Transport

object InsightThresholds {
    const val LATENCY_CAUTION_MS = 150.0
    const val LATENCY_WARNING_MS = 300.0
    const val JITTER_CAUTION_MS = 50.0
    const val FAILURE_CAUTION = 0.10
    const val FAILURE_WARNING = 0.30
    const val DNS_CAUTION_MS = 120.0
    const val DNS_FAILURE_CAUTION = 0.10
    const val THROUGHPUT_CAUTION_MBPS = 5.0
    const val THROUGHPUT_GOOD_MBPS = 25.0
}

/**
 * Transparent, deterministic recommendations. Every insight carries the measured value and the
 * threshold that triggered it, so the UI can explain itself without any black-box scoring.
 */
object InsightEngine {

    fun evaluate(input: InsightInput): List<Insight> {
        val insights = mutableListOf<Insight>()
        val network = input.network
        val signal = input.signal

        if (network == null) {
            insights += Insight(InsightType.COLLECTING, InsightSeverity.INFO)
            return sort(insights)
        }

        when {
            !network.connected -> insights += Insight(InsightType.OFFLINE, InsightSeverity.WARNING)
            !network.validated -> insights += Insight(
                InsightType.NO_VALIDATED_INTERNET,
                InsightSeverity.CAUTION,
            )
        }

        if (network.connected && network.transport == Transport.WIFI) {
            insights += Insight(InsightType.WIFI_TRANSPORT_NOTICE, InsightSeverity.INFO)
        }

        if (network.vpnActive) {
            insights += Insight(InsightType.VPN_ACTIVE, InsightSeverity.INFO)
        }

        if (network.metered) {
            insights += Insight(InsightType.METERED_CONNECTION, InsightSeverity.INFO)
        }

        if (network.roaming == true) {
            insights += Insight(InsightType.ROAMING_ACTIVE, InsightSeverity.WARNING)
        }

        when (signal?.availability) {
            SignalAvailability.NO_SIM -> insights += Insight(InsightType.NO_SIM, InsightSeverity.WARNING)
            SignalAvailability.AIRPLANE_MODE ->
                insights += Insight(InsightType.AIRPLANE_MODE, InsightSeverity.WARNING)
            SignalAvailability.PERMISSION_REQUIRED ->
                insights += Insight(InsightType.SIGNAL_PERMISSION_MISSING, InsightSeverity.INFO)
            else -> Unit
        }

        if (signal != null && signal.availability == SignalAvailability.AVAILABLE) {
            when (signal.quality) {
                SignalQuality.WEAK, SignalQuality.VERY_WEAK -> insights += Insight(
                    type = InsightType.WEAK_SIGNAL,
                    severity = InsightSeverity.CAUTION,
                    value = (signal.rsrp ?: signal.dbm)?.toDouble(),
                )
                SignalQuality.FAIR -> insights += Insight(
                    type = InsightType.FAIR_SIGNAL,
                    severity = InsightSeverity.INFO,
                    value = (signal.rsrp ?: signal.dbm)?.toDouble(),
                )
                else -> Unit
            }
        }

        input.latency?.summary?.let { summary ->
            val median = summary.medianMillis
            if (median != null && summary.successes > 0) {
                if (median >= InsightThresholds.LATENCY_WARNING_MS) {
                    insights += Insight(InsightType.HIGH_LATENCY, InsightSeverity.WARNING, median, InsightThresholds.LATENCY_WARNING_MS)
                } else if (median >= InsightThresholds.LATENCY_CAUTION_MS) {
                    insights += Insight(InsightType.HIGH_LATENCY, InsightSeverity.CAUTION, median, InsightThresholds.LATENCY_CAUTION_MS)
                }
            }
            val jitter = summary.jitterMillis
            if (jitter != null && jitter >= InsightThresholds.JITTER_CAUTION_MS) {
                insights += Insight(InsightType.ELEVATED_JITTER, InsightSeverity.CAUTION, jitter, InsightThresholds.JITTER_CAUTION_MS)
            }
            if (summary.attempts > 0 && summary.failureRate >= InsightThresholds.FAILURE_WARNING) {
                insights += Insight(InsightType.HIGH_FAILURE_RATE, InsightSeverity.WARNING, summary.failureRate * 100, InsightThresholds.FAILURE_WARNING * 100)
            } else if (summary.attempts > 0 && summary.failureRate >= InsightThresholds.FAILURE_CAUTION) {
                insights += Insight(InsightType.HIGH_FAILURE_RATE, InsightSeverity.CAUTION, summary.failureRate * 100, InsightThresholds.FAILURE_CAUTION * 100)
            }
        }

        input.dns?.summary?.let { summary ->
            val median = summary.medianMillis
            if (median != null && summary.successes > 0 && median >= InsightThresholds.DNS_CAUTION_MS) {
                insights += Insight(InsightType.DNS_SLOW, InsightSeverity.CAUTION, median, InsightThresholds.DNS_CAUTION_MS)
            }
            if (summary.queries > 0 && summary.failureRate >= InsightThresholds.DNS_FAILURE_CAUTION) {
                insights += Insight(InsightType.DNS_FAILURES, InsightSeverity.CAUTION, summary.failureRate * 100, InsightThresholds.DNS_FAILURE_CAUTION * 100)
            }
        }

        val download = input.speed?.download
        if (download == null || download.direction != TransferDirection.DOWNLOAD) {
            if (!input.speedEndpointConfigured) {
                insights += Insight(InsightType.SPEED_ENDPOINT_NOT_CONFIGURED, InsightSeverity.INFO)
            }
        } else {
            val mbps = download.bitsPerSecond?.div(1_000_000.0)
            if (mbps != null && download.stopReason != com.auroranet.app.core.model.StopReason.ERROR) {
                if (mbps < InsightThresholds.THROUGHPUT_CAUTION_MBPS) {
                    insights += Insight(InsightType.LOW_THROUGHPUT, InsightSeverity.CAUTION, mbps, InsightThresholds.THROUGHPUT_CAUTION_MBPS)
                } else if (mbps >= InsightThresholds.THROUGHPUT_GOOD_MBPS) {
                    insights += Insight(InsightType.GOOD_THROUGHPUT, InsightSeverity.POSITIVE, mbps, InsightThresholds.THROUGHPUT_GOOD_MBPS)
                }
            }
        }

        val latencyHealthy = input.latency?.summary?.let { it.successes >= 3 && (it.medianMillis ?: Double.MAX_VALUE) < InsightThresholds.LATENCY_CAUTION_MS && it.failureRate < InsightThresholds.FAILURE_CAUTION } ?: false
        val noNegatives = insights.none { it.severity == InsightSeverity.WARNING || it.severity == InsightSeverity.CAUTION }
        if (latencyHealthy && noNegatives) {
            insights += Insight(InsightType.STABLE_CONNECTION, InsightSeverity.POSITIVE, input.latency?.summary?.medianMillis)
        }

        return sort(insights)
    }

    private fun sort(insights: List<Insight>): List<Insight> =
        insights.sortedByDescending { severityRank(it.severity) }

    private fun severityRank(severity: InsightSeverity): Int = when (severity) {
        InsightSeverity.WARNING -> 4
        InsightSeverity.CAUTION -> 3
        InsightSeverity.INFO -> 2
        InsightSeverity.POSITIVE -> 1
    }
}
