package com.auroranet.app.data.smartdns

import com.auroranet.app.core.smartdns.DnsMessage
import com.auroranet.app.core.smartdns.SmartDnsTunnelPlan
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
import java.util.concurrent.atomic.AtomicInteger
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SNIHostName
import javax.net.ssl.SSLHandshakeException
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

class SmartDnsUpstreamException(message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * Persistent DNS-over-TLS client used by the DNS-only service.
 *
 * The resolver is reached by a bootstrapped IP address so the service never needs a DNS lookup that
 * would loop through its own tunnel. The TLS session is validated with the platform trust manager,
 * SNI and the default hostname verifier; there is no trust-all path. Every raw socket is protected
 * through [protector] before connecting, so upstream traffic cannot re-enter the tunnel.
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
            var raw: SSLSocket? = null
            try {
                val literal = InetAddress.getByName(address)
                raw = SSLSocketFactory.getDefault().createSocket() as SSLSocket
                if (!protector(raw)) {
                    throw SmartDnsUpstreamException("protect_failed")
                }
                raw.connect(InetSocketAddress(literal, SmartDnsTunnelPlan.DOT_PORT), connectTimeoutMillis)
                raw.soTimeout = readTimeoutMillis
                raw.sslParameters = raw.sslParameters.apply {
                    serverNames = listOf(SNIHostName(host))
                }
                raw.startHandshake()
                if (!HttpsURLConnection.getDefaultHostnameVerifier().verify(host, raw.session)) {
                    throw SmartDnsUpstreamException("hostname_mismatch")
                }
                socket = raw
                return raw
            } catch (e: Exception) {
                last = e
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
