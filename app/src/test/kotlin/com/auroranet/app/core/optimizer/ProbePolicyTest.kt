package com.auroranet.app.core.optimizer

import com.auroranet.app.core.model.NetworkSnapshot
import com.auroranet.app.core.model.Transport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProbePolicyTest {

    private val cellular = NetworkFingerprint.of(
        NetworkSnapshot(
            timestampMillis = 1L,
            connected = true,
            transport = Transport.CELLULAR,
            vpnActive = false,
            validated = true,
            internetCapable = true,
            metered = true,
            cellularGeneration = "LTE",
        ),
    )

    @Test
    fun `recent probes on the same network are reused`() {
        assertTrue(
            ProbeReusePolicy.canReuse(
                previousAtMillis = 1_000L,
                previousFingerprint = cellular,
                current = cellular,
                nowMillis = 1_000L + ProbeReusePolicy.REUSE_TTL_MS,
                forceFresh = false,
                hasPreviousResults = true,
            ),
        )
    }

    @Test
    fun `stale probes are measured again`() {
        assertFalse(
            ProbeReusePolicy.canReuse(
                previousAtMillis = 1_000L,
                previousFingerprint = cellular,
                current = cellular,
                nowMillis = 1_000L + ProbeReusePolicy.REUSE_TTL_MS + 1,
                forceFresh = false,
                hasPreviousResults = true,
            ),
        )
    }

    @Test
    fun `a changed network fingerprint invalidates earlier probes`() {
        val wifi = NetworkFingerprint.of(
            NetworkSnapshot(
                timestampMillis = 2L,
                connected = true,
                transport = Transport.WIFI,
                vpnActive = false,
                validated = true,
                internetCapable = true,
                metered = false,
            ),
        )

        assertFalse(
            ProbeReusePolicy.canReuse(
                previousAtMillis = 1_000L,
                previousFingerprint = cellular,
                current = wifi,
                nowMillis = 1_500L,
                forceFresh = false,
                hasPreviousResults = true,
            ),
        )
    }

    @Test
    fun `a vpn appearing in the middle invalidates earlier probes`() {
        val vpn = cellular.copy(vpnActive = true)

        assertFalse(
            ProbeReusePolicy.canReuse(
                previousAtMillis = 1_000L,
                previousFingerprint = cellular,
                current = vpn,
                nowMillis = 1_500L,
                forceFresh = false,
                hasPreviousResults = true,
            ),
        )
    }

    @Test
    fun `an explicit fresh check and a first run never reuse`() {
        assertFalse(
            ProbeReusePolicy.canReuse(
                previousAtMillis = 1_000L,
                previousFingerprint = cellular,
                current = cellular,
                nowMillis = 1_100L,
                forceFresh = true,
                hasPreviousResults = true,
            ),
        )
        assertFalse(
            ProbeReusePolicy.canReuse(
                previousAtMillis = null,
                previousFingerprint = null,
                current = cellular,
                nowMillis = 1_100L,
                forceFresh = false,
                hasPreviousResults = false,
            ),
        )
    }

    @Test
    fun `a clock that moved backwards does not reuse`() {
        assertFalse(
            ProbeReusePolicy.canReuse(
                previousAtMillis = 5_000L,
                previousFingerprint = cellular,
                current = cellular,
                nowMillis = 1_000L,
                forceFresh = false,
                hasPreviousResults = true,
            ),
        )
    }

    @Test
    fun `the adaptive timeout follows the measured median inside its bounds`() {
        assertEquals(3_000, ProbeTimeoutPolicy.timeoutMillis(null))
        assertEquals(ProbeTimeoutPolicy.MIN_TIMEOUT_MS, ProbeTimeoutPolicy.timeoutMillis(50.0))
        assertEquals(4_000, ProbeTimeoutPolicy.timeoutMillis(1_000.0))
        assertEquals(ProbeTimeoutPolicy.MAX_TIMEOUT_MS, ProbeTimeoutPolicy.timeoutMillis(9_000.0))
        assertEquals(3_000, ProbeTimeoutPolicy.timeoutMillis(-1.0))
        assertEquals(3_000, ProbeTimeoutPolicy.timeoutMillis(Double.NaN))
    }
}
