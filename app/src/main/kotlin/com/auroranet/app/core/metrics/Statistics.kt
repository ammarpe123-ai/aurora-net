package com.auroranet.app.core.metrics

import com.auroranet.app.core.model.DnsSample
import com.auroranet.app.core.model.DnsSummary
import com.auroranet.app.core.model.LatencySummary
import com.auroranet.app.core.model.ProbeSample

/** Pure descriptive statistics. No Android or IO dependencies. */
object Statistics {

    fun median(values: List<Double>): Double? = percentile(values, 50.0)

    /**
     * Linear-interpolation percentile (same definition as common spreadsheet PERCENTILE.INC).
     * Returns null for an empty input.
     */
    fun percentile(values: List<Double>, percentile: Double): Double? {
        if (values.isEmpty()) return null
        val p = percentile.coerceIn(0.0, 100.0) / 100.0
        val sorted = values.sorted()
        if (sorted.size == 1) return sorted.first()
        val rank = p * (sorted.size - 1)
        val lower = sorted[rank.toInt()]
        val upper = sorted[minOf(rank.toInt() + 1, sorted.lastIndex)]
        val weight = rank - rank.toInt()
        return lower + (upper - lower) * weight
    }

    /** Mean absolute difference between consecutive samples: a simple, explainable jitter proxy. */
    fun jitter(values: List<Double>): Double? {
        if (values.size < 2) return null
        var total = 0.0
        for (i in 1 until values.size) {
            total += kotlin.math.abs(values[i] - values[i - 1])
        }
        return total / (values.size - 1)
    }

    fun failureRate(failures: Int, attempts: Int): Double {
        if (attempts <= 0) return 0.0
        return failures.toDouble() / attempts.toDouble()
    }

    /** Megabits per second from a byte count and a positive duration. */
    fun megabitsPerSecond(bytes: Long, durationMillis: Long): Double? =
        bitsPerSecond(bytes, durationMillis)?.div(1_000_000.0)

    /** Bits per second from a byte count and a positive duration. */
    fun bitsPerSecond(bytes: Long, durationMillis: Long): Double? {
        if (bytes <= 0 || durationMillis <= 0) return null
        val seconds = durationMillis / 1000.0
        return (bytes * 8.0) / seconds
    }

    fun mean(values: List<Double>): Double? =
        if (values.isEmpty()) null else values.sum() / values.size
}

object LatencyCalculator {
    fun summarize(samples: List<ProbeSample>): LatencySummary {
        val successes = samples.filter { it.success && it.rttMillis != null }
        val rtts = successes.mapNotNull { it.rttMillis }
        val failures = samples.size - successes.size
        return LatencySummary(
            attempts = samples.size,
            successes = successes.size,
            failures = failures,
            failureRate = Statistics.failureRate(failures, samples.size),
            minMillis = rtts.minOrNull(),
            medianMillis = Statistics.median(rtts),
            p95Millis = Statistics.percentile(rtts, 95.0),
            maxMillis = rtts.maxOrNull(),
            jitterMillis = Statistics.jitter(rtts),
        )
    }
}

object DnsCalculator {
    fun summarize(samples: List<DnsSample>): DnsSummary {
        val successes = samples.filter { it.success && it.rttMillis != null }
        val rtts = successes.mapNotNull { it.rttMillis }
        val failures = samples.size - successes.size
        return DnsSummary(
            queries = samples.size,
            successes = successes.size,
            failures = failures,
            failureRate = Statistics.failureRate(failures, samples.size),
            minMillis = rtts.minOrNull(),
            medianMillis = Statistics.median(rtts),
            p95Millis = Statistics.percentile(rtts, 95.0),
            maxMillis = rtts.maxOrNull(),
        )
    }
}
