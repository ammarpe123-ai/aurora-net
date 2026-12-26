package com.auroranet.app.core.optimizer

/**
 * Small, bounded, in-memory cache for the addresses Aurora Net itself needs.
 *
 * The app resolves the same few probe hosts on every pass (resolver hostnames, probe endpoints). Those
 * lookups cost one round trip each and add nothing to a measurement that is about the *path*, not
 * about the name. Caching them removes that repeated work without touching any other app's DNS and
 * without hiding a lookup the user asked to measure: [com.auroranet.app.data.diagnostics.DnsBenchmark]
 * deliberately bypasses this cache.
 *
 * Honest by construction: entries expire, failures are never cached (a failed lookup must be visible
 * again next time), and the hit/miss counters are shown to the user.
 */
class DnsCache(
    private val maxEntries: Int = DEFAULT_MAX_ENTRIES,
    private val ttlMillis: Long = DEFAULT_TTL_MS,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private class Entry(
        val addresses: List<String>,
        val expiresAtMillis: Long,
        var lastUsedAtMillis: Long,
    )

    private val entries = LinkedHashMap<String, Entry>()

    var hits: Int = 0
        private set
    var misses: Int = 0
        private set
    var evictions: Int = 0
        private set

    fun get(host: String): List<String>? {
        val key = normalize(host) ?: return null
        val entry = entries[key]
        if (entry == null) {
            misses++
            return null
        }
        val now = clock()
        if (now >= entry.expiresAtMillis) {
            entries.remove(key)
            misses++
            return null
        }
        entry.lastUsedAtMillis = now
        hits++
        return entry.addresses
    }

    /** Caches a successful lookup. Empty address lists are ignored: a failure is never cached. */
    fun put(host: String, addresses: List<String>, ttlMillis: Long = this.ttlMillis) {
        val key = normalize(host) ?: return
        if (addresses.isEmpty() || ttlMillis <= 0) return
        entries.remove(key)
        while (entries.size >= maxEntries.coerceAtLeast(1)) {
            evictLeastRecentlyUsed()
        }
        val now = clock()
        entries[key] = Entry(addresses.toList(), now + ttlMillis, now)
    }

    fun clear() {
        entries.clear()
    }

    fun size(): Int = entries.size

    fun stats(): DnsCacheStats = DnsCacheStats(
        hits = hits,
        misses = misses,
        evictions = evictions,
        entries = entries.size,
    )

    private fun evictLeastRecentlyUsed() {
        val victim = entries.entries.minByOrNull { it.value.lastUsedAtMillis } ?: return
        entries.remove(victim.key)
        evictions++
    }

    private fun normalize(host: String): String? =
        host.trim().lowercase().trimEnd('.').takeIf { it.isNotEmpty() }

    companion object {
        const val DEFAULT_MAX_ENTRIES = 32
        const val DEFAULT_TTL_MS = 5 * 60 * 1000L
    }
}

data class DnsCacheStats(
    val hits: Int,
    val misses: Int,
    val evictions: Int,
    val entries: Int,
) {
    val lookups: Int get() = hits + misses
    val hitRate: Double get() = if (lookups == 0) 0.0 else hits.toDouble() / lookups
}
