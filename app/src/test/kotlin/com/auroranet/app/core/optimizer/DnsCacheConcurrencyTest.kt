package com.auroranet.app.core.optimizer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * The resolver probe resolves several candidate hostnames concurrently on the IO dispatcher and they all
 * share one [DnsCache]. Before the monitor was added, concurrent `LinkedHashMap` access could throw or
 * corrupt the map mid-pass. These tests hammer the cache from many threads to prove it stays consistent.
 */
class DnsCacheConcurrencyTest {

    @Test
    fun `concurrent get and put never throw or exceed the entry cap`() {
        val maxEntries = 4
        val cache = DnsCache(maxEntries = maxEntries, ttlMillis = 1_000L, clock = { 0L })
        val threads = 8
        val iterations = 2_000
        val pool = Executors.newFixedThreadPool(threads)
        val start = CountDownLatch(1)
        val errors = AtomicInteger()
        val hosts = (0 until 16).map { "host$it.example" }

        repeat(threads) { worker ->
            pool.execute {
                start.await()
                try {
                    for (i in 0 until iterations) {
                        val host = hosts[(worker + i) % hosts.size]
                        if (i % 2 == 0) {
                            cache.put(host, listOf("10.0.0.${i % 250}"))
                        } else {
                            // A miss is allowed; we only care that it never throws or corrupts state.
                            cache.get(host)
                        }
                        if (i % 500 == 0) cache.stats()
                    }
                } catch (t: Throwable) {
                    errors.incrementAndGet()
                }
            }
        }
        start.countDown()
        pool.shutdown()
        assertTrue("workers did not finish", pool.awaitTermination(30, TimeUnit.SECONDS))

        assertEquals("no worker may observe an exception", 0, errors.get())
        assertTrue("cache must respect its entry cap, was ${cache.size()}", cache.size() <= maxEntries)
        val stats = cache.stats()
        assertTrue("stats must be a coherent snapshot", stats.entries <= maxEntries)
        assertEquals(stats.entries, cache.size())
        assertTrue("lookups were counted", stats.lookups > 0)
    }

    @Test
    fun `a value written by one thread is readable by another`() {
        val cache = DnsCache(maxEntries = 8, ttlMillis = 60_000L, clock = { 1_000L })
        val pool = Executors.newFixedThreadPool(2)
        val start = CountDownLatch(1)
        val writeCompleted = CountDownLatch(1)
        val seen = AtomicInteger()

        pool.execute {
            start.await()
            try {
                repeat(1_000) { cache.put("dns.google", listOf("8.8.8.8")) }
            } finally {
                writeCompleted.countDown()
            }
        }
        pool.execute {
            start.await()
            writeCompleted.await()
            if (cache.get("dns.google") == listOf("8.8.8.8")) seen.incrementAndGet()
        }
        start.countDown()
        pool.shutdown()
        assertTrue(pool.awaitTermination(30, TimeUnit.SECONDS))

        assertNotNull(cache.get("dns.google"))
        assertEquals("the reader must observe the completed writer's value", 1, seen.get())
    }
}
