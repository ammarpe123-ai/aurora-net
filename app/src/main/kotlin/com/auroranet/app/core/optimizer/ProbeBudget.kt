package com.auroranet.app.core.optimizer

import java.time.LocalDate

/** Probe traffic already spent today, tagged with the day it belongs to so a rollover is explicit. */
data class ProbeUsage(
    val dayKey: String = "",
    val bytes: Long = 0L,
) {
    companion object {
        val EMPTY = ProbeUsage()
    }
}

enum class BudgetVerdict {
    /** The transfer fits in what is left today. */
    ALLOWED,

    /** The link is unmetered, so a local budget would be theatre. */
    UNMETERED,

    /** The budget for today is already spent or would be exceeded by this transfer. */
    WOULD_EXCEED,

    /** The user set no budget (0 MB); the app still discloses the cap it will use. */
    NO_BUDGET_SET,
}

data class BudgetDecision(
    val verdict: BudgetVerdict,
    val remainingBytes: Long,
    val budgetBytes: Long,
) {
    val allowed: Boolean get() = verdict == BudgetVerdict.ALLOWED ||
        verdict == BudgetVerdict.UNMETERED ||
        verdict == BudgetVerdict.NO_BUDGET_SET
}

/**
 * Guards the app's own probe traffic on a metered link.
 *
 * Android gives no API to ask "how much data did this app use today", so the app counts what it can
 * prove: the bytes it actually read or wrote through its own probes. The counter rolls over at the
 * local date change, a missing or zero budget means "no budget", and an unmetered link is never
 * blocked. This protects the user's data plan; it does not and cannot throttle other apps.
 */
object ProbeBudget {

    fun todayKey(today: LocalDate = LocalDate.now()): String = today.toString()

    /** Usage with a stale day key already rolled over to zero. */
    fun normalized(usage: ProbeUsage, today: String): ProbeUsage =
        if (usage.dayKey == today) usage else ProbeUsage(dayKey = today, bytes = 0L)

    fun remainingBytes(usage: ProbeUsage, budgetMegabytes: Int, today: String): Long {
        val normalized = normalized(usage, today)
        val budget = budgetMegabytes.coerceAtLeast(0).toLong() * 1024 * 1024
        return (budget - normalized.bytes).coerceAtLeast(0L)
    }

    fun check(
        usage: ProbeUsage,
        budgetMegabytes: Int,
        requestedBytes: Long,
        metered: Boolean,
        today: String,
    ): BudgetDecision {
        val normalized = normalized(usage, today)
        val budget = budgetMegabytes.coerceAtLeast(0).toLong() * 1024 * 1024
        val remaining = (budget - normalized.bytes).coerceAtLeast(0L)
        if (!metered) return BudgetDecision(BudgetVerdict.UNMETERED, remaining, budget)
        if (budgetMegabytes <= 0) return BudgetDecision(BudgetVerdict.NO_BUDGET_SET, remaining, budget)
        return if (requestedBytes <= remaining) {
            BudgetDecision(BudgetVerdict.ALLOWED, remaining, budget)
        } else {
            BudgetDecision(BudgetVerdict.WOULD_EXCEED, remaining, budget)
        }
    }

    /** Usage after a transfer of [bytes] completed on [today]. */
    fun record(usage: ProbeUsage, bytes: Long, today: String): ProbeUsage {
        val normalized = normalized(usage, today)
        return normalized.copy(bytes = normalized.bytes + bytes.coerceAtLeast(0L))
    }
}
