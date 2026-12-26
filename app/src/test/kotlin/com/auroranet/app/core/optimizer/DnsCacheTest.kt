package com.auroranet.app.core.optimizer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DnsCacheTest {

    private var now = 1_000L
    private val cache = DnsCache(maxEntries = 2, ttlMillis = 1_000L, clock = { now })

    @Test
    fun `a stored lookup is served from the cache and counted`() {
        cache.put("dns.google", listOf("8.8.8.8"))

        assertEquals(listOf("8.8.8.8"), cache.get("dns.google"))
        assertEquals(1, cache.hits)
        assertEquals(0, cache.misses)
        assertEquals(1, cache.stats().entries)
    }

    @Test
    fun `a miss is counted and returns null`() {
        assertNull(cache.get("unknown.example"))

        assertEquals(0, cache.hits)
        assertEquals(1, cache.misses)
    }

    @Test
    fun `an entry expires after its ttl`() {
        cache.put("dns.google", listOf("8.8.8.8"), ttlMillis = 500L)

        now += 499L
        assertEquals(listOf("8.8.8.8"), cache.get("dns.google"))

        now += 2L
        assertNull(cache.get("dns.google"))
        assertEquals(0, cache.size())
        assertEquals(1, cache.misses)
    }

    @Test
    fun `a failure is never cached`() {
        cache.put("dns.google", emptyList())

        assertEquals(0, cache.size())
        assertNull(cache.get("dns.google"))
    }

    @Test
    fun `hosts are normalised before use as a key`() {
        cache.put("  DNS.Google.  ", listOf("8.8.8.8"))

        assertEquals(listOf("8.8.8.8"), cache.get("dns.google"))
        assertEquals(1, cache.hits)
    }

    @Test
    fun `the least recently used entry is evicted at capacity`() {
        cache.put("a.example", listOf("1.1.1.1"))
        now += 1L
        cache.put("b.example", listOf("2.2.2.2"))
        now += 1L
        assertEquals(listOf("1.1.1.1"), cache.get("a.example"))

        now += 1L
        cache.put("c.example", listOf("3.3.3.3"))

        assertEquals(2, cache.size())
        assertEquals(1, cache.evictions)
        assertNull(cache.get("b.example"))
        assertEquals(listOf("1.1.1.1"), cache.get("a.example"))
    }

    @Test
    fun `stats report a hit rate and zero for no lookups`() {
        assertEquals(0.0, cache.stats().hitRate, 0.001)

        cache.put("a.example", listOf("1.1.1.1"))
        cache.get("a.example")
        cache.get("b.example")

        assertEquals(2, cache.stats().lookups)
        assertEquals(0.5, cache.stats().hitRate, 0.001)
    }

    @Test
    fun `clearing removes every entry`() {
        cache.put("a.example", listOf("1.1.1.1"))
        cache.clear()

        assertEquals(0, cache.size())
    }
}
