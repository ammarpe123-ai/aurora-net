package com.auroranet.app.core.smartdns

import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DnsRequestCoordinatorTest {
    private var now = 1_000L
    private val coordinator = DnsRequestCoordinator(clockMillis = { now })

    private fun query(id: Int): ByteArray = byteArrayOf(
        (id shr 8).toByte(), id.toByte(), 0x01, 0x00, 0x00, 0x01,
        0x00, 0x00, 0x00, 0x00, 0x00, 0x00,
        0x03, 0x77, 0x77, 0x77, 0x07, 0x65, 0x78, 0x61, 0x6d, 0x70, 0x6c, 0x65,
        0x03, 0x63, 0x6f, 0x6d, 0x00, 0x00, 0x01, 0x00, 0x01,
    )

    private fun response(id: Int, ttl: Int): ByteArray = query(id).copyOf().let { q ->
        val out = q + byteArrayOf(
            0xC0.toByte(), 0x0C, 0x00, 0x01, 0x00, 0x01,
            0x00, 0x00, (ttl shr 8).toByte(), ttl.toByte(),
            0x00, 0x04, 0x5D, 0xB8.toByte(), 0xD8.toByte(), 0x22,
        )
        out[2] = 0x81.toByte()
        out[3] = 0x80.toByte()
        out[6] = 0
        out[7] = 1
        out
    }

    @Test fun `positive answer is cached and transaction id is restored`() = runBlocking {
        var calls = 0
        val first = coordinator.resolve(query(0x1234)) { calls++; response(0x1234, 60) }
        val second = coordinator.resolve(query(0x5678)) { calls++; response(0x5678, 60) }
        assertEquals(1, calls)
        assertEquals(0x5678, ((second!![0].toInt() and 0xFF) shl 8) or (second[1].toInt() and 0xFF))
        assertEquals(1, coordinator.cacheSize())
        assertTrue(first!!.isNotEmpty())
    }

    @Test fun `cached ttl decreases with elapsed time`() = runBlocking {
        coordinator.resolve(query(1)) { response(1, 60) }
        now += 5_000L
        val hit = coordinator.resolve(query(2)) { error("must be cached") }!!
        val ttl = ((hit[39].toLong() and 0xFF) shl 24) or
            ((hit[40].toLong() and 0xFF) shl 16) or
            ((hit[41].toLong() and 0xFF) shl 8) or
            (hit[42].toLong() and 0xFF)
        assertEquals(55L, ttl)
    }

    @Test fun `zero ttl and truncated responses are not cached`() = runBlocking {
        coordinator.resolve(query(1)) { response(1, 0) }
        assertEquals(0, coordinator.cacheSize())
        val truncated = response(2, 60).also { it[2] = (it[2].toInt() or 0x02).toByte() }
        coordinator.resolve(query(2)) { truncated }
        assertEquals(0, coordinator.cacheSize())
    }

    @Test fun `concurrent identical requests share one upstream lookup`() = runBlocking {
        var calls = 0
        val a = async {
            coordinator.resolve(query(10)) { calls++; delay(50); response(10, 30) }
        }
        val b = async {
            coordinator.resolve(query(11)) { calls++; delay(50); response(11, 30) }
        }
        a.await()
        b.await()
        assertEquals(1, calls)
        assertEquals(1L, coordinator.coalescedRequests)
    }

    @Test fun `failed lookups are not cached`() = runBlocking {
        assertNull(coordinator.resolve(query(1)) { null })
        assertEquals(0, coordinator.cacheSize())
    }
}
