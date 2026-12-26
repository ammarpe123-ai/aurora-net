package com.auroranet.app.data.smartdns

import com.auroranet.app.core.optimizer.DnsWireQuery
import com.auroranet.app.core.smartdns.DnsMessage
import com.auroranet.app.core.smartdns.SmartDnsTunnelPlan
import com.auroranet.app.core.validation.HostnameMatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import java.io.InputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.security.cert.X509Certificate
import java.util.concurrent.atomic.AtomicInteger
import javax.net.ssl.SNIHostName
import javax.net.ssl.SSLHandshakeException
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory
import kotlin.random.Random

class SmartDnsUpstreamException(message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * Persistent DNS-over-TLS client used by the DNS-only service.
 *
 * The resolver is reached by a bootstrapped IP address so the service never needs a DNS lookup that
 * would loop through its own tunnel. The TLS session is validated with the platform trust manager,
 * SNI and a subjectAltName hostname check; there is no trust-all path.
 *
 * Protection order matters. [VpnService.protect] reads the socket's file descriptor, and a plain
 * `Socket()` or `SSLSocket` has no valid descriptor until it is bound or connected. Protecting such a
 * socket fails (or throws), which previously aborted every connection before it started. The raw
 * socket is therefore bound first (allocating the descriptor), then protected, then connected, and TLS
 * is layered over the protected socket. This is why the upstream can reach the provider while the
 * tunnel is up without re-entering it.
 *
 * Queries are serialized on one session, bounded by socket timeouts, and each query gets a unique
 * internal ID that is restored to the client's ID before the response is relayed.
 */
class DotResolverClient(
    private val host: String,
    private val addresses: List<String>,
    private val protector: (Socket) -> Boolean,
    private val connectTimeoutMillis: Int = 4_000,
    private val readTimeoutMillis: Int = 5_000,
    private val rawSocketFactory: () -> Socket = { Socket() },
) {
    private val mutex = Mutex()
    private val nextId = AtomicInteger(1)

    // Written by query paths under [mutex] but also cleared from close()/shutdown() on another thread,
    // so it must be volatile for that cross-thread teardown to be seen.
    @Volatile private var socket: SSLSocket? = null

    suspend fun connect() = withContext(Dispatchers.IO) {
        mutex.withLock { ensureConnected() }
    }

    suspend fun query(message: ByteArray): ByteArray? = withContext(Dispatchers.IO) {
        mutex.withLock { queryLocked(message) }
    }

    /**
     * Sends a real DNS query through the same upstream session the service uses and checks the answer.
     * The service calls this after connecting, so "Connected" means name resolution actually works and
     * not merely that a TLS handshake completed.
     */
    suspend fun selfTest(queryName: String = "example.com"): Boolean = withContext(Dispatchers.IO) {
        mutex.withLock {
            try {
                val id = Random.nextInt(1, 0xFFFF)
                val query = DnsWireQuery.build(id, queryName)
                val answer = queryLocked(query) ?: return@withLock false
                DnsWireQuery.isSuccessResponse(answer, id)
            } catch (e: Exception) {
                false
            }
        }
    }

    fun close() {
        runCatching { socket?.close() }
        socket = null
    }

    private fun queryLocked(message: ByteArray): ByteArray? {
        val originalId = DnsMessage.queryId(message) ?: return null
        repeat(2) { attempt ->
            try {
                val active = ensureConnected()
                val internalId = nextId.getAndUpdate { if (it >= 0xFFFF) 1 else it + 1 }
                val rewritten = DnsMessage.withId(message, internalId) ?: return null
                val framed = DnsMessage.frame(rewritten) ?: return null
                active.outputStream.apply {
                    write(framed)
                    flush()
                }
                val response = readResponse(active) ?: return null
                if (DnsMessage.responseId(response) != internalId) {
                    close()
                    return@repeat
                }
                return DnsMessage.withId(response, originalId)
            } catch (e: SocketTimeoutException) {
                close()
                if (attempt == 1) return null
            } catch (e: SSLHandshakeException) {
                close()
                if (attempt == 1) throw SmartDnsUpstreamException("tls", e)
            } catch (e: IOException) {
                close()
                if (attempt == 1) return null
            } catch (e: SmartDnsUpstreamException) {
                close()
                if (attempt == 1) throw e
            }
        }
        return null
    }

    private fun ensureConnected(): SSLSocket {
        socket?.let { if (!it.isClosed) return it }
        var last: Exception? = null
        for (address in addresses) {
            var raw: Socket? = null
            var ssl: SSLSocket? = null
            try {
                val literal = InetAddress.getByName(address)
                val plain = rawSocketFactory()
                raw = plain
                // Bind first so the socket has a file descriptor that protect() can act on.
                plain.bind(InetSocketAddress(0))
                if (!protector(plain)) {
                    throw SmartDnsUpstreamException("protect_failed")
                }
                plain.connect(InetSocketAddress(literal, SmartDnsTunnelPlan.DOT_PORT), connectTimeoutMillis)
                plain.soTimeout = readTimeoutMillis
                val layered = (SSLSocketFactory.getDefault() as SSLSocketFactory)
                    .createSocket(plain, host, SmartDnsTunnelPlan.DOT_PORT, true) as SSLSocket
                ssl = layered
                layered.soTimeout = readTimeoutMillis
                layered.sslParameters = layered.sslParameters.apply {
                    if (!HostnameMatcher.isIpLiteral(host)) {
                        serverNames = listOf(SNIHostName(host))
                    }
                }
                layered.startHandshake()
                val certificate = runCatching {
                    layered.session.peerCertificates.firstOrNull() as? X509Certificate
                }.getOrNull()
                if (!HostnameMatcher.matches(host, certificate)) {
                    throw SmartDnsUpstreamException("hostname_mismatch")
                }
                socket = layered
                return layered
            } catch (e: Exception) {
                last = e
                runCatching { ssl?.close() }
                runCatching { raw?.close() }
            }
        }
        throw when (last) {
            is SSLHandshakeException -> SmartDnsUpstreamException("tls", last)
            is SmartDnsUpstreamException -> last
            else -> SmartDnsUpstreamException("connect", last)
        }
    }

    private fun readResponse(socket: SSLSocket): ByteArray? {
        val input = socket.inputStream
        val prefix = readFully(input, 2) ?: return null
        val length = DnsMessage.framedLength(prefix) ?: return null
        return readFully(input, length)
    }

    private fun readFully(input: InputStream, size: Int): ByteArray? {
        val out = ByteArray(size)
        var read = 0
        while (read < size) {
            val chunk = input.read(out, read, size - read)
            if (chunk < 0) return null
            read += chunk
        }
        return out
    }
}
