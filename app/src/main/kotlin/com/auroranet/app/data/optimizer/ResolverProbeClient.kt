package com.auroranet.app.data.optimizer

import com.auroranet.app.core.optimizer.DnsWireQuery
import com.auroranet.app.core.optimizer.ResolverCandidate
import com.auroranet.app.core.optimizer.ResolverProbe
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.io.InputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SNIHostName
import javax.net.ssl.SSLHandshakeException
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory
import kotlin.random.Random

/**
 * Checks whether one encrypted-DNS provider actually answers on the current network.
 *
 * Android's Private DNS only works when the network lets the device reach the provider over DNS over
 * TLS (TCP 853). Many carriers and captive networks block that port, and pointing Private DNS at a
 * blocked provider breaks name resolution. Probing first is what makes the recommendation safe.
 *
 * Bounded by construction: one TLS handshake, one A query for a neutral name, no payload retention.
 */
class ResolverProbeClient(
    private val connectTimeoutMillis: Int = 2500,
    private val overallTimeoutMillis: Long = 4000,
    private val queryName: String = "example.com",
) {

    suspend fun probe(candidate: ResolverCandidate, isCurrentSetting: Boolean): ResolverProbe {
        val result = withTimeoutOrNull(overallTimeoutMillis) {
            withContext(Dispatchers.IO) { attempt(candidate, isCurrentSetting) }
        }
        return result ?: ResolverProbe(
            host = candidate.host,
            providerId = candidate.providerId,
            reachable = false,
            errorCode = "timeout",
            isCurrentSetting = isCurrentSetting,
        )
    }

    private fun attempt(candidate: ResolverCandidate, isCurrentSetting: Boolean): ResolverProbe {
        var socket: SSLSocket? = null
        return try {
            val address = InetAddress.getByName(candidate.host)
            val raw = SSLSocketFactory.getDefault().createSocket()
            socket = raw as SSLSocket
            raw.connect(InetSocketAddress(address, DOT_PORT), connectTimeoutMillis)
            raw.soTimeout = connectTimeoutMillis
            raw.sslParameters = raw.sslParameters.apply {
                serverNames = listOf(SNIHostName(candidate.host))
            }
            val started = System.nanoTime()
            raw.startHandshake()
            if (!HttpsURLConnection.getDefaultHostnameVerifier().verify(candidate.host, raw.session)) {
                return failed(candidate, isCurrentSetting, "hostname_mismatch")
            }

            val queryId = Random.nextInt(1, 0xFFFF)
            val query = DnsWireQuery.build(queryId, queryName)
            raw.outputStream.apply {
                write(DnsWireQuery.lengthPrefix(query))
                flush()
            }
            val input = raw.inputStream
            val length = DnsWireQuery.expectedLength(readFully(input, 2))
                ?: return failed(candidate, isCurrentSetting, "bad_length")
            val response = readFully(input, length)
            val elapsed = (System.nanoTime() - started) / 1_000_000.0
            if (!DnsWireQuery.isSuccessResponse(response, queryId)) {
                return failed(candidate, isCurrentSetting, "no_answer")
            }
            ResolverProbe(
                host = candidate.host,
                providerId = candidate.providerId,
                reachable = true,
                rttMillis = elapsed,
                isCurrentSetting = isCurrentSetting,
            )
        } catch (e: UnknownHostException) {
            failed(candidate, isCurrentSetting, "resolve_failed")
        } catch (e: SocketTimeoutException) {
            failed(candidate, isCurrentSetting, "timeout")
        } catch (e: SSLHandshakeException) {
            failed(candidate, isCurrentSetting, "tls_failed")
        } catch (e: IOException) {
            failed(candidate, isCurrentSetting, "blocked")
        } catch (e: RuntimeException) {
            failed(candidate, isCurrentSetting, "io_error")
        } finally {
            runCatching { socket?.close() }
        }
    }

    private fun failed(candidate: ResolverCandidate, isCurrentSetting: Boolean, code: String) =
        ResolverProbe(
            host = candidate.host,
            providerId = candidate.providerId,
            reachable = false,
            errorCode = code,
            isCurrentSetting = isCurrentSetting,
        )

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
