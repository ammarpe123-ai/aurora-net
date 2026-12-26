package com.auroranet.app.core.diagnostics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ConnectionDropTrackerTest {

    @Test
    fun `starting offline is not a drop`() {
        val tracker = ConnectionDropTracker().update(isConnected = false, atMillis = 1_000)

        assertEquals(0, tracker.drops)
        assertEquals(1_000L, tracker.disconnectedSinceMillis)
    }

    @Test
    fun `a connected to disconnected transition counts one drop`() {
        val tracker = ConnectionDropTracker()
            .update(true, 1_000)
            .update(false, 2_000)

        assertEquals(1, tracker.drops)
    }

    @Test
    fun `repeated disconnected samples do not double count`() {
        val tracker = ConnectionDropTracker()
            .update(true, 1_000)
            .update(false, 2_000)
            .update(false, 3_000)
            .update(false, 4_000)

        assertEquals(1, tracker.drops)
    }

    @Test
    fun `recovery clears the outage and a second drop counts`() {
        val tracker = ConnectionDropTracker()
            .update(true, 1_000)
            .update(false, 2_000)
            .update(true, 5_000)
            .update(false, 6_000)

        assertEquals(2, tracker.drops)
        assertEquals(6_000L, tracker.disconnectedSinceMillis)
    }

    @Test
    fun `outage duration is measured and stays non-negative`() {
        val tracker = ConnectionDropTracker()
            .update(true, 1_000)
            .update(false, 2_000)

        assertEquals(3_000L, tracker.outageMillis(5_000))
        assertEquals(0L, tracker.outageMillis(1_000))
    }

    @Test
    fun `a backwards clock is ignored instead of inventing an outage`() {
        val tracker = ConnectionDropTracker()
            .update(true, 5_000)
            .update(false, 1_000)

        assertEquals(0, tracker.drops)
        assertEquals(true, tracker.connected)
        assertNull(tracker.disconnectedSinceMillis)
    }
}
