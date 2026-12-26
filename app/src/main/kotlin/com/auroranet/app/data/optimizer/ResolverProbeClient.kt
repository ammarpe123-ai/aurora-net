package com.auroranet.app.data.optimizer

import com.auroranet.app.core.optimizer.DnsCache
import com.auroranet.app.core.optimizer.DnsWireQuery
import com.auroranet.app.core.optimizer.ResolverAttempt
import com.auroranet.app.core.optimizer.ResolverCandidate
import com.auroranet.app.core.optimizer.ResolverProbe
import com.auroranet.app.core.optimizer.ResolverRanker
import com.auroranet.app.core.optimizer.ResolverThresholds
import com.auroranet.app.core.validation.HostnameMatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.IOException
import java.io.InputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.security.cert.X509Certificate
import javax.net.ssl.SNIHostName
import javax.net.ssl.SSLHandshakeException
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory
import kotlin.random.Random

/**
 * Measures whether one encrypted-DNS provider actually answers on the current network, repeatedly.
 *
 * Android's Private DNS only works when the network lets the device reach the provider over DNS over
 * TLS (TCP 853). Many carriers and captive networks block that port, and pointing Private DNS at a
 * blocked provider breaks name resolution. Probing first is what makes the recommendation safe, and
 * probing *several times* is what separates "it answered once" from "it works here".
 *
 * Bounded by construction: at most [ResolverThresholds.ATTEMPTS] attempts per candidate, a cap on
 * concurrent candidates, one TLS session per attempt, two small A queries on that session (the second
 * one is the measured round trip, because the first pays for the server-side session setup), and no
 * payload retention. The exact byte count is returned so the probe budget can account for it.
 */
class ResolverProbeClient(
    private val connectTimeoutMillis: Int = 2_500,
    private val queryName: String = "example.com",
    private val attempts: Int = ResolverThresholds.ATTEMPTS,
    private val dnsCache: DnsCache = DnsCache(),
) {
    private val permits = Semaphore(ResolverThresholds.MAX_CONCURRENT_PROBES)

    fun cacheStats() = dnsCache.stats()

    suspend fun probe(
        candidate: ResolverCandidate,
        isCurrentSetting: Boolean,
        timeoutMillis: Int = connectTimeoutMillis,
    ): ResolverProbe = permits.withPermit {
        withContext(Dispatchers.IO) { measure(candidate, isCurrentSetting, timeoutMillis) }
    }

    private fun measure(
        candidate: ResolverCandidate,
        isCurrentSetting: Boolean,
        timeoutMillis: Int,
    ): ResolverProbe {
        val collected = mutableListOf<ResolverAttempt>()
        for (index in 1..attempts.coerceAtLeast(1)) {
            val result = attemptOnce(candidate, timeoutMillis)
            collected += result
            if (!shouldRetry(result)) break
        }
        return ResolverRanker.measure(
            host = candidate.host,
            providerId = candidate.providerId,
            isCurrentSetting = isCurrentSetting,
            attempts = collected,
        )
    }

    /**
     * A retry only helps for transient failures. A blocked port, a broken hostname or an unresolvable
     * name will fail the same way three times, so the probe stops instead of spending the user's data.
     */
    private fun shouldRetry(attempt: ResolverAttempt): Boolean = when (attempt.errorCode) {
        null,
        ResolverProbe.ERROR_TLS_FAILED,
        ResolverProbe.ERROR_NO_ANSWER,
        ResolverProbe.ERROR_BAD_LENGTH,
        -> true
        else -> false
    }

    private fun attemptOnce(candidate: ResolverCandidate, timeoutMillis: Int): ResolverAttempt {
        val addresses = try {
            resolveAll(candidate)
        } catch (e: UnknownHostException) {
            emptyList()
        }
        if (addresses.isEmpty()) {
            return ResolverAttempt(errorCode = ResolverProbe.ERROR_RESOLVE_FAILED)
        }
        var bytes = 0
        var last: ResolverAttempt? = null
        for (address in addresses) {
            val attempt = attemptAgainst(address, candidate.host, timeoutMillis)
            bytes += attempt.bytes
            val merged = attempt.copy(bytes = bytes)
            if (merged.answered) return merged
            last = merged
            // A hostname mismatch is a certificate problem, not an address problem.
            if (merged.errorCode == ResolverProbe.ERROR_HOSTNAME_MISMATCH) return merged
        }
        return last ?: ResolverAttempt(errorCode = ResolverProbe.ERROR_BLOCKED, bytes = bytes)
    }

    private fun attemptAgainst(address: InetAddress, host: String, timeoutMillis: Int): ResolverAttempt {
        var socket: SSLSocket? = null
        var bytes = 0
        val handshakeStarted = System.nanoTime()
        return try {
            val raw = SSLSocketFactory.getDefault().createSocket() as SSLSocket
            socket = raw
            raw.connect(InetSocketAddress(address, DOT_PORT), timeoutMillis)
            raw.soTimeout = timeoutMillis
            raw.sslParameters = raw.sslParameters.apply {
                if (!HostnameMatcher.isIpLiteral(host)) {
                    serverNames = listOf(SNIHostName(host))
                }
            }
            raw.startHandshake()
            val handshakeMillis = (System.nanoTime() - handshakeStarted) / 1_000_000.0
            val certificate = runCatching {
                raw.session.peerCertificates.firstOrNull() as? X509Certificate
            }.getOrNull()
            if (!HostnameMatcher.matches(host, certificate)) {
                return ResolverAttempt(
                    errorCode = ResolverProbe.ERROR_HOSTNAME_MISMATCH,
                    handshakeMillis = handshakeMillis,
                    bytes = bytes,
                )
            }

            // Warm the session, then measure the query that follows it on the same connection.
            val warm = exchange(raw, queryName)
            bytes += warm.bytes
            if (warm.errorCode != null) {
                return ResolverAttempt(
                    errorCode = warm.errorCode,
                    handshakeMillis = handshakeMillis,
                    bytes = bytes,
                )
            }
            val measured = exchange(raw, queryName)
            bytes += measured.bytes
            ResolverAttempt(
                queryMillis = measured.millis,
                errorCode = measured.errorCode,
                handshakeMillis = handshakeMillis,
                bytes = bytes,
            )
        } catch (e: UnknownHostException) {
            ResolverAttempt(errorCode = ResolverProbe.ERROR_RESOLVE_FAILED, bytes = bytes)
        } catch (e: SocketTimeoutException) {
            ResolverAttempt(errorCode = ResolverProbe.ERROR_TIMEOUT, bytes = bytes)
        } catch (e: SSLHandshakeException) {
            ResolverAttempt(errorCode = ResolverProbe.ERROR_TLS_FAILED, bytes = bytes)
        } catch (e: IOException) {
            ResolverAttempt(errorCode = ResolverProbe.ERROR_BLOCKED, bytes = bytes)
        } catch (e: RuntimeException) {
            ResolverAttempt(errorCode = ResolverProbe.ERROR_BLOCKED, bytes = bytes)
        } finally {
            runCatching { socket?.close() }
        }
    }

    private class Exchange(val millis: Double?, val errorCode: String?, val bytes: Int)

    private fun exchange(socket: SSLSocket, host: String): Exchange {
        val queryId = Random.nextInt(1, 0xFFFF)
        val query = DnsWireQuery.build(queryId, host)
        val framed = DnsWireQuery.lengthPrefix(query)
        val started = System.nanoTime()
        var bytes = framed.size
        return try {
            socket.outputStream.apply {
                write(framed)
                flush()
            }
            val input = socket.inputStream
            val prefix = readFully(input, 2)
            bytes += prefix.size
            val length = DnsWireQuery.expectedLength(prefix)
                ?: return Exchange(null, ResolverProbe.ERROR_BAD_LENGTH, bytes)
            val response = readFully(input, length)
            bytes += response.size
            val elapsed = (System.nanoTime() - started) / 1_000_000.0
            if (!DnsWireQuery.isSuccessResponse(response, queryId)) {
                Exchange(null, ResolverProbe.ERROR_NO_ANSWER, bytes)
            } else {
                Exchange(elapsed, null, bytes)
            }
        } catch (e: SocketTimeoutException) {
            Exchange(null, ResolverProbe.ERROR_TIMEOUT, bytes)
        } catch (e: IOException) {
            Exchange(null, ResolverProbe.ERROR_BLOCKED, bytes)
        }
    }

    /**
     * Addresses to try for one candidate. A catalog provider supplies its published bootstrap
     * endpoints, so the probe reaches the provider exactly the way Smart DNS does (TLS to the literal
     * IP with SNI + hostname verification) and never depends on the system resolver. A custom
     * hostname is resolved through the app's bounded cache; the cache is in-memory, expires, and never
     * stores failures.
     */
    private fun resolveAll(candidate: ResolverCandidate): List<InetAddress> {
        if (candidate.bootstrapAddresses.isNotEmpty()) {
            return candidate.bootstrapAddresses.mapNotNull { literalOrNull(it) }
        }
        val cached = dnsCache.get(candidate.host)
        if (cached != null) {
            val addresses = cached.mapNotNull { literalOrNull(it) }
            if (addresses.isNotEmpty()) return addresses
        }
        val addresses = InetAddress.getAllByName(candidate.host).toList()
        dnsCache.put(candidate.host, addresses.mapNotNull { it.hostAddress })
        return addresses
    }

    private fun literalOrNull(literal: String): InetAddress? =
        runCatching { InetAddress.getByName(literal) }.getOrNull()

    private fun readFully(input: InputStream, size: Int): ByteArray {
        val buffer = ByteArray(size)
        var read = 0
        while (read < size) {
            val chunk = input.read(buffer, read, size - read)
            if (chunk < 0) throw IOException("unexpected end of stream")
            read += chunk
        }
        return buffer
    }

    private companion object {
        const val DOT_PORT = 853
    }
}
