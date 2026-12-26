package com.auroranet.app.core.optimizer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RollbackCaptureTest {

    private val automatic = PrivateDnsState(PrivateDnsMode.OPPORTUNISTIC)
    private val google = PrivateDnsState(PrivateDnsMode.HOSTNAME, "dns.google")
    private val cloudflare = PrivateDnsState(PrivateDnsMode.HOSTNAME, "1dot1dot1dot1.cloudflare-dns.com")
    private val unreadable = PrivateDnsState(PrivateDnsMode.UNKNOWN)

    @Test
    fun `the first run captures the value the user had before the app touched anything`() {
        val plan = RollbackCapture.next(RollbackPlan(), automatic)

        assertEquals(automatic, plan.previous)
        assertFalse(plan.applied)
        assertFalse("nothing was applied yet, so there is nothing to restore", plan.canRestore)
    }

    @Test
    fun `re-running after a change keeps the original target`() {
        val applied = RollbackCapture.onApplied(RollbackCapture.next(RollbackPlan(), automatic))

        val afterRerun = RollbackCapture.next(applied, google)

        assertEquals("undo must still target the pre-change value", automatic, afterRerun.previous)
        assertTrue(afterRerun.applied)
        assertTrue(afterRerun.canRestore)
    }

    @Test
    fun `re-running after the user changed the value again keeps the original target`() {
        val applied = RollbackCapture.onApplied(RollbackCapture.next(RollbackPlan(), automatic))

        val afterRerun = RollbackCapture.next(applied, cloudflare)

        assertEquals(automatic, afterRerun.previous)
        assertTrue(afterRerun.canRestore)
    }

    @Test
    fun `a setting that already matches the capture clears the pending undo`() {
        val applied = RollbackCapture.onApplied(RollbackCapture.next(RollbackPlan(), automatic))

        val afterRerun = RollbackCapture.next(applied, automatic)

        assertEquals(automatic, afterRerun.previous)
        assertFalse("the change is gone, so there is nothing to undo", afterRerun.applied)
        assertFalse(afterRerun.canRestore)
    }

    @Test
    fun `an unreadable setting never discards a valid undo target`() {
        val applied = RollbackCapture.onApplied(RollbackCapture.next(RollbackPlan(), automatic))

        val afterRerun = RollbackCapture.next(applied, unreadable)

        assertEquals(automatic, afterRerun.previous)
        assertTrue(afterRerun.canRestore)
    }

    @Test
    fun `an unreadable value cannot be offered as a restore target`() {
        val plan = RollbackCapture.onApplied(RollbackCapture.next(RollbackPlan(), unreadable))

        assertFalse("the app must not offer to restore a value it never read", plan.canRestore)
    }

    @Test
    fun `a confirmed restore spends the plan`() {
        val applied = RollbackCapture.onApplied(RollbackCapture.next(RollbackPlan(), automatic))

        val restored = RollbackCapture.onRestored(applied)

        assertFalse(restored.applied)
        assertFalse(restored.canRestore)
        assertEquals(automatic, restored.previous)
    }

    @Test
    fun `a hostname change is captured with its hostname, not just the mode`() {
        val plan = RollbackCapture.onApplied(RollbackCapture.next(RollbackPlan(), google))

        assertEquals("dns.google", plan.previous?.hostname)
        assertTrue(plan.canRestore)
    }
}
