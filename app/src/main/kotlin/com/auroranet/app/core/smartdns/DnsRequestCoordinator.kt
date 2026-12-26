package com.auroranet.app.core.smartdns

import kotlinx.coroutines.CompletableDeferred
import java.util.LinkedHashMap

/**
 * Bounded positive-response cache and in-flight request coalescer for the DNS tunnel.
 *
 * Cache keys retain the complete query (including type, class, flags and EDNS data) except the
 * transaction ID. Only successful, non-truncated responses with a positive answer section and
 * non-zero resource-record TTLs are cached. Every RR TTL is reduced by the time spent in cache.
 * OPT pseudo-record TTL bits are deliberately excluded.
 */
class DnsRequestCoordinator(
    private val maxEntries: Int = DEFAULT_MAX_ENTRIES,
    private val maxTtlSeconds: Long = DEFAULT_MAX_TTL_SECONDS,
    private val clockMillis: () -> Long = System::currentTimeMillis,
) {
    private data class Entry(
        val response: ByteArray,
        val ttlOffsets: IntArray,
        val storedAtMillis: Long,
        val expiresAtMillis: Long,
    )

    private val lock = Any()
    private val cache = LinkedHashMap<String, Entry>(16, 0.75f, true)
    private val inFlight = HashMap<String, CompletableDeferred<ByteArray?>>()

    var cacheHits: Long = 0
        private set
    var cacheMisses: Long = 0
        private set
    var coalescedRequests: Long = 0
        private set

    suspend fun resolve(
        query: ByteArray,
        fetch: suspend (ByteArray) -> ByteArray?,
    ): ByteArray? {
        val key = queryKey(query) ?: return fetch(query)
        synchronized(lock) {
            cachedResponse(key, query)?.let {
                cacheHits++
                return it
            }
            cacheMisses++
        }

        var owner = false
        val deferred = synchronized(lock) {
            inFlight[key] ?: CompletableDeferred<ByteArray?>().also {
                inFlight[key] = it
                owner = true
            }
        }
        if (!owner) {
            synchronized(lock) { coalescedRequests++ }
            return deferred.await()?.let { withQueryId(it, query) }
        }

        try {
            val answer = fetch(query)
            if (answer != null) synchronized(lock) { store(key, query, answer) }
            deferred.complete(answer)
            return answer
        } catch (error: Throwable) {
            deferred.completeExceptionally(error)
            throw error
        } finally {
            synchronized(lock) {
                if (inFlight[key] === deferred) inFlight.remove(key)
            }
        }
    }

    fun clear() = synchronized(lock) { cache.clear() }

    fun cacheSize(): Int = synchronized(lock) { cache.size }

    private fun cachedResponse(key: String, query: ByteArray): ByteArray? {
        val entry = cache[key] ?: return null
        val now = clockMillis()
        if (now >= entry.expiresAtMillis) {
            cache.remove(key)
            return null
        }
        val elapsedSeconds = ((now - entry.storedAtMillis).coerceAtLeast(0L)) / 1_000L
        val result = entry.response.copyOf()
        for (offset in entry.ttlOffsets) {
            val remaining = readU32(result, offset) - elapsedSeconds
            writeU32(result, offset, remaining.coerceAtLeast(0L))
        }
        return withQueryId(result, query)
    }

    private fun store(key: String, query: ByteArray, response: ByteArray) {
        if (response.size < DnsMessage.HEADER_BYTES ||
            !DnsMessage.isResponse(response) ||
            DnsMessage.isTruncated(response) ||
            (readU16(response, 2) and 0x000F) != 0 ||
            readU16(response, 6) == 0
        ) return

        val queryEnd = DnsMessage.questionEnd(query) ?: return
        val responseQuestionEnd = DnsMessage.questionEnd(response) ?: return
        if (queryEnd != responseQuestionEnd ||
            !query.copyOfRange(12, queryEnd).contentEquals(response.copyOfRange(12, responseQuestionEnd))
        ) return

        val parsed = parseTtls(response) ?: return
        if (parsed.offsets.isEmpty() || parsed.minimumTtlSeconds <= 0L) return
        val ttl = parsed.minimumTtlSeconds.coerceAtMost(maxTtlSeconds)
        if (ttl <= 0L) return

        val now = clockMillis()
        cache[key] = Entry(
            response = response.copyOf(),
            ttlOffsets = parsed.offsets,
            storedAtMillis = now,
            expiresAtMillis = now + ttl * 1_000L,
        )
        while (cache.size > maxEntries.coerceAtLeast(1)) {
            val oldest = cache.entries.iterator()
            if (oldest.hasNext()) {
                oldest.next()
                oldest.remove()
            } else break
        }
    }

    private data class TtlParse(val offsets: IntArray, val minimumTtlSeconds: Long)

    private fun parseTtls(message: ByteArray): TtlParse? {
        var offset = DnsMessage.questionEnd(message) ?: return null
        val counts = intArrayOf(readU16(message, 6), readU16(message, 8), readU16(message, 10))
        val ttlOffsets = ArrayList<Int>()
        var minimum = Long.MAX_VALUE
        for (count in counts) {
            repeat(count) {
                offset = skipName(message, offset) ?: return null
                if (offset + 10 > message.size) return null
                val type = readU16(message, offset)
                val ttlOffset = offset + 4
                val ttl = readU32(message, ttlOffset)
                val dataLength = readU16(message, offset + 8)
                val dataStart = offset + 10
                if (dataStart + dataLength > message.size) return null
                // OPT (type 41) stores extended RCODE/version/flags in its 32-bit field, not a TTL.
                if (type != 41) {
                    ttlOffsets += ttlOffset
                    minimum = minOf(minimum, ttl)
                }
                offset = dataStart + dataLength
            }
        }
        if (offset != message.size) return null
        return TtlParse(ttlOffsets.toIntArray(), minimum)
    }

    private fun skipName(message: ByteArray, start: Int): Int? {
        var offset = start
        var end: Int? = null
        val visited = HashSet<Int>()
        while (true) {
            if (offset >= message.size) return null
            val length = message[offset].toInt() and 0xFF
            when {
                length == 0 -> return end ?: offset + 1
                length and 0xC0 == 0xC0 -> {
                    if (offset + 1 >= message.size) return null
                    if (end == null) end = offset + 2
                    val pointer = ((length and 0x3F) shl 8) or (message[offset + 1].toInt() and 0xFF)
                    if (pointer >= message.size || !visited.add(pointer) || visited.size > MAX_POINTER_HOPS) return null
                    offset = pointer
                }
                length > 63 || offset + 1 + length > message.size -> return null
                else -> offset += 1 + length
            }
        }
    }

    private fun queryKey(query: ByteArray): String? {
        if (query.size < DnsMessage.HEADER_BYTES || DnsMessage.isResponse(query)) return null
        val normalized = query.copyOf()
        normalized[0] = 0
        normalized[1] = 0
        return buildString(normalized.size * 2) {
            for (byte in normalized) append(HEX[(byte.toInt() ushr 4) and 0x0F]).append(HEX[byte.toInt() and 0x0F])
        }
    }

    private fun withQueryId(response: ByteArray, query: ByteArray): ByteArray {
        val copy = response.copyOf()
        copy[0] = query[0]
        copy[1] = query[1]
        return copy
    }

    private fun readU16(bytes: ByteArray, offset: Int): Int =
        ((bytes[offset].toInt() and 0xFF) shl 8) or (bytes[offset + 1].toInt() and 0xFF)

    private fun readU32(bytes: ByteArray, offset: Int): Long =
        ((bytes[offset].toLong() and 0xFF) shl 24) or
            ((bytes[offset + 1].toLong() and 0xFF) shl 16) or
            ((bytes[offset + 2].toLong() and 0xFF) shl 8) or
            (bytes[offset + 3].toLong() and 0xFF)

    private fun writeU32(bytes: ByteArray, offset: Int, value: Long) {
        bytes[offset] = (value ushr 24).toByte()
        bytes[offset + 1] = (value ushr 16).toByte()
        bytes[offset + 2] = (value ushr 8).toByte()
        bytes[offset + 3] = value.toByte()
    }

    companion object {
        const val DEFAULT_MAX_ENTRIES = 256
        const val DEFAULT_MAX_TTL_SECONDS = 300L
        private const val MAX_POINTER_HOPS = 16
        private const val HEX = "0123456789abcdef"
    }
}
