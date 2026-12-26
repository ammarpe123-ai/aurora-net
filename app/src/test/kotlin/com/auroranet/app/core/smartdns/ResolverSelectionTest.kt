package com.auroranet.app.core.smartdns

import com.auroranet.app.core.optimizer.ResolverProbe
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ResolverSelectionTest {

    private val now = 1_000_000L

    private fun probe(
        host: String,
        providerId: String = host,
        rtt: Double,
        attempts: Int = 3,
        successes: Int = 3,
    ) = ResolverProbe(
        host = host,
        providerId = providerId,
        reachable = successes > 0,
        rttMillis = rtt,
        attempts = attempts,
        successes = successes,
        tlsValidated = successes > 0,
    )

    private fun decide(
        probes: List<ResolverProbe>,
        previousAutoHost: String? = null,
        previousAutoSelectedAtMillis: Long = 0,
        mode: ResolverSelectionMode = ResolverSelectionMode.AUTOMATIC,
        manualHost: String? = null,
        measuredAtMillis: Long = now,
        nowMillis: Long = now,
    ) = AdaptiveResolverSelector.decide(
        probes = probes,
        measuredAtMillis = measuredAtMillis,
        nowMillis = nowMillis,
        previousAutoHost = previousAutoHost,
        previousAutoSelectedAtMillis = previousAutoSelectedAtMillis,
        mode = mode,
        manualHost = manualHost,
    )

    @Test
    fun `no previous pick chooses the fastest reliable resolver`() {
        val selection = decide(
            listOf(
                probe("slow.example", rtt = 120.0),
                probe("fast.example", rtt = 40.0),
                probe("mid.example", rtt = 80.0),
            ),
        )

        assertEquals("fast.example", selection.host)
        assertEquals(SelectionReason.INITIAL_AUTO, selection.reason)
        assertEquals(now, selection.autoSelectedAtMillis)
    }

    @Test
    fun `equal latency ties are broken by host name and stay stable`() {
        val probes = listOf(
            probe("b.example", rtt = 50.0),
            probe("a.example", rtt = 50.0),
        )

        assertEquals("a.example", decide(probes).host)
        assertEquals("a.example", decide(probes, previousAutoHost = "a.example").host)
    }

    @Test
    fun `a single lucky attempt is not evidence`() {
        val selection = decide(
            listOf(
                probe("one-attempt.example", rtt = 10.0, attempts = 1, successes = 1),
                probe("measured.example", rtt = 60.0),
            ),
        )

        assertEquals("measured.example", selection.host)
    }

    @Test
    fun `a resolver that mostly fails is excluded`() {
        val selection = decide(
            listOf(
                probe("flaky.example", rtt = 5.0, attempts = 3, successes = 1),
                probe("solid.example", rtt = 90.0),
            ),
        )

        assertEquals("solid.example", selection.host)
    }

    @Test
    fun `nothing reliable yields no host so connect stays blocked`() {
        val selection = decide(
            listOf(
                ResolverProbe("dead.example", "dead", reachable = false, errorCode = ResolverProbe.ERROR_TIMEOUT, attempts = 3),
            ),
        )

        assertNull(selection.host)
        assertEquals(SelectionReason.NO_EVIDENCE, selection.reason)
    }

    @Test
    fun `manual choice is kept even when it is not the fastest`() {
        val selection = decide(
            probes = listOf(probe("fast.example", rtt = 30.0), probe("chosen.example", rtt = 150.0)),
            mode = ResolverSelectionMode.MANUAL,
            manualHost = "chosen.example",
        )

        assertEquals("chosen.example", selection.host)
        assertEquals(SelectionReason.MANUAL, selection.reason)
        assertEquals(ResolverSelectionMode.MANUAL, selection.mode)
    }

    @Test
    fun `manual choice falls back safely when it stops answering`() {
        val selection = decide(
            probes = listOf(probe("fast.example", rtt = 30.0)),
            mode = ResolverSelectionMode.MANUAL,
            manualHost = "gone.example",
        )

        assertEquals("fast.example", selection.host)
        assertEquals(SelectionReason.SWITCH_CURRENT_UNHEALTHY, selection.reason)
    }

    @Test
    fun `a marginally faster resolver does not cause a switch`() {
        val selection = decide(
            probes = listOf(probe("new.example", rtt = 85.0), probe("current.example", rtt = 100.0)),
            previousAutoHost = "current.example",
            previousAutoSelectedAtMillis = now - ResolverSelectionPolicy.COOLDOWN_MS - 1,
        )

        assertEquals("current.example", selection.host)
        assertEquals(SelectionReason.HOLD_HYSTERESIS, selection.reason)
    }

    @Test
    fun `a clearly faster resolver is held during the cooldown`() {
        val selection = decide(
            probes = listOf(probe("new.example", rtt = 40.0), probe("current.example", rtt = 100.0)),
            previousAutoHost = "current.example",
            previousAutoSelectedAtMillis = now - 10_000,
        )

        assertEquals("current.example", selection.host)
        assertEquals(SelectionReason.HOLD_COOLDOWN, selection.reason)
    }

    @Test
    fun `a clearly faster resolver is adopted after the cooldown`() {
        val selection = decide(
            probes = listOf(probe("new.example", rtt = 40.0), probe("current.example", rtt = 100.0)),
            previousAutoHost = "current.example",
            previousAutoSelectedAtMillis = now - ResolverSelectionPolicy.COOLDOWN_MS - 1,
        )

        assertEquals("new.example", selection.host)
        assertEquals(SelectionReason.SWITCH_FASTER, selection.reason)
        assertEquals(now, selection.autoSelectedAtMillis)
    }

    @Test
    fun `stale measurements keep the previous pick instead of flapping`() {
        val selection = decide(
            probes = listOf(probe("new.example", rtt = 20.0), probe("current.example", rtt = 100.0)),
            previousAutoHost = "current.example",
            previousAutoSelectedAtMillis = now - ResolverSelectionPolicy.COOLDOWN_MS - 1,
            measuredAtMillis = now - ResolverSelectionPolicy.STALE_MS - 1,
        )

        assertEquals("current.example", selection.host)
        assertEquals(SelectionReason.STALE_EVIDENCE, selection.reason)
    }

    @Test
    fun `an unhealthy previous pick is replaced immediately`() {
        val selection = decide(
            probes = listOf(probe("new.example", rtt = 200.0)),
            previousAutoHost = "current.example",
            previousAutoSelectedAtMillis = now - 10_000,
        )

        assertEquals("new.example", selection.host)
        assertEquals(SelectionReason.SWITCH_CURRENT_UNHEALTHY, selection.reason)
    }

    @Test
    fun `the current best is kept without moving the switch timestamp`() {
        val selection = decide(
            probes = listOf(probe("current.example", rtt = 50.0), probe("other.example", rtt = 90.0)),
            previousAutoHost = "current.example",
            previousAutoSelectedAtMillis = now - 500_000,
        )

        assertEquals("current.example", selection.host)
        assertEquals(SelectionReason.KEEP_CURRENT, selection.reason)
        assertEquals(now - 500_000, selection.autoSelectedAtMillis)
    }
}
