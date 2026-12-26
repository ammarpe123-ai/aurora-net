package com.auroranet.app.core.optimizer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProbeBudgetTest {

    private val today = "2026-01-02"
    private val megabyte = 1024L * 1024L

    @Test
    fun `an unmetered link is never blocked`() {
        val decision = ProbeBudget.check(
            usage = ProbeUsage(dayKey = today, bytes = 500 * megabyte),
            budgetMegabytes = 1,
            requestedBytes = 100 * megabyte,
            metered = false,
            today = today,
        )

        assertEquals(BudgetVerdict.UNMETERED, decision.verdict)
        assertTrue(decision.allowed)
    }

    @Test
    fun `a transfer inside the remaining budget is allowed`() {
        val decision = ProbeBudget.check(
            usage = ProbeUsage(dayKey = today, bytes = 5 * megabyte),
            budgetMegabytes = 20,
            requestedBytes = 8 * megabyte,
            metered = true,
            today = today,
        )

        assertEquals(BudgetVerdict.ALLOWED, decision.verdict)
        assertEquals(15 * megabyte, decision.remainingBytes)
        assertTrue(decision.allowed)
    }

    @Test
    fun `a transfer that would exceed the budget is blocked`() {
        val decision = ProbeBudget.check(
            usage = ProbeUsage(dayKey = today, bytes = 15 * megabyte),
            budgetMegabytes = 20,
            requestedBytes = 8 * megabyte,
            metered = true,
            today = today,
        )

        assertEquals(BudgetVerdict.WOULD_EXCEED, decision.verdict)
        assertEquals(5 * megabyte, decision.remainingBytes)
        assertFalse(decision.allowed)
    }

    @Test
    fun `an exhausted budget reports zero remaining instead of a negative value`() {
        val decision = ProbeBudget.check(
            usage = ProbeUsage(dayKey = today, bytes = 30 * megabyte),
            budgetMegabytes = 20,
            requestedBytes = 1,
            metered = true,
            today = today,
        )

        assertEquals(0L, decision.remainingBytes)
        assertEquals(BudgetVerdict.WOULD_EXCEED, decision.verdict)
    }

    @Test
    fun `a new day resets the counter`() {
        val decision = ProbeBudget.check(
            usage = ProbeUsage(dayKey = "2026-01-01", bytes = 19 * megabyte),
            budgetMegabytes = 20,
            requestedBytes = 8 * megabyte,
            metered = true,
            today = today,
        )

        assertEquals(BudgetVerdict.ALLOWED, decision.verdict)
        assertEquals(20 * megabyte, decision.remainingBytes)
    }

    @Test
    fun `no budget set allows the transfer and says so`() {
        val decision = ProbeBudget.check(
            usage = ProbeUsage(dayKey = today, bytes = 500 * megabyte),
            budgetMegabytes = 0,
            requestedBytes = 50 * megabyte,
            metered = true,
            today = today,
        )

        assertEquals(BudgetVerdict.NO_BUDGET_SET, decision.verdict)
        assertTrue(decision.allowed)
    }

    @Test
    fun `recording bytes accumulates and rolls over at the day change`() {
        val start = ProbeUsage(dayKey = today, bytes = 10)
        val sameDay = ProbeBudget.record(start, 5, today)
        assertEquals(15L, sameDay.bytes)

        val nextDay = ProbeBudget.record(sameDay, 7, "2026-01-03")
        assertEquals("2026-01-03", nextDay.dayKey)
        assertEquals(7L, nextDay.bytes)
    }

    @Test
    fun `a negative byte count is ignored`() {
        val usage = ProbeBudget.record(ProbeUsage(dayKey = today, bytes = 10), -5, today)

        assertEquals(10L, usage.bytes)
    }
}
