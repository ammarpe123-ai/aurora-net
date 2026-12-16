package com.auroranet.app.data.diagnostics

import com.auroranet.app.core.metrics.LatencyCalculator
import com.auroranet.app.core.model.LatencyReport
import com.auroranet.app.core.model.ProbeEndpoint
import com.auroranet.app.core.model.ProbeMethod
import com.auroranet.app.core.model.ProbeSample
import com.auroranet.app.core.model.Transport
import com.auroranet.app.core.validation.EndpointValidator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL
import java.util.UUID
import javax.net.ssl.HttpsURLConnection

/**
 * Measures reachability with two explicit methods:
 * - HTTPS_HEAD: full TCP + TLS + HTTP round trip against an https:// endpoint.
 * - TCP_CONNECT: TCP handshake only, DNS resolution excluded from the timing window.
 *
 * ICMP is not used: raw ICMP sockets require root, and carriers often block echo requests. The app
 * therefore reports "probe failure rate", never "packet loss".
 */
class LatencyProbe {

    suspend fun run(
        endpoint: ProbeEndpoint,
        sampleCount: Int,
        timeoutMillis: Int = DEFAULT_TIMEOUT_MS,
        intervalMillis: Long = DEFAULT_INTERVAL_MS,
        transport: Transport,
        vpnActive: Boolean,
        onSample: (ProbeSample) -> Unit = {},
    ): LatencyReport {
        require(EndpointValidator.isValidHost(endpoint.host)) { "invalid host" }
        val count = sampleCount.coerceIn(1, MAX_SAMPLES)
        val timeout = timeoutMillis.coerceIn(500, 15_000)
        val startedAt = System.currentTimeMillis()
        val samples = mutableListOf<ProbeSample>()

        for (index in 1..count) {
            val sample = withContext(Dispatchers.IO) { measure(endpoint, index, timeout) }
            samples += sample
            onSample(sample)
            if (index < count) delay(intervalMillis.coerceAtLeast(MIN_INTERVAL_MS))
        }

        return LatencyReport(
            id = UUID.randomUUID().toString(),
            endpoint = endpoint,
            startedAtMillis = startedAt,
            finishedAtMillis = System.currentTimeMillis(),
            samples = samples,
            summary = LatencyCalculator.summarize(samples),
            vpnActive = vpnActive,
            transport = transport,
        )
    }

    private fun measure(endpoint: ProbeEndpoint, index: Int, timeoutMillis: Int): ProbeSample {
        val outcome = when (endpoint.method) {
            ProbeMethod.HTTPS_HEAD -> measureHttpsHead(endpoint, timeoutMillis)
            ProbeMethod.TCP_CONNECT -> measureTcpConnect(endpoint, timeoutMillis)
        }
        return ProbeSample(index = index, success = outcome.first != null, rttMillis = outcome.first, error = outcome.second)
    }

    private fun measureHttpsHead(endpoint: ProbeEndpoint, timeoutMillis: Int): Pair<Double?, String?> {
        var connection: HttpsURLConnection? = null
        return try {
            val url = URL("https://${endpoint.host}${endpoint.path}")
            connection = (url.openConnection() as HttpsURLConnection).apply {
                requestMethod = "HEAD"
                connectTimeout = timeoutMillis
                readTimeout = timeoutMillis
                instanceFollowRedirects = false
                useCaches = false
                setRequestProperty("User-Agent", USER_AGENT)
                setRequestProperty("Cache-Control", "no-cache")
                setRequestProperty("Connection", "close")
            }
            val started = System.nanoTime()
            val status = connection.responseCode
            val elapsed = (System.nanoTime() - started) / 1_000_000.0
            if (status > 0) elapsed to null else null to "no_response"
        } catch (e: IOException) {
            null to describe(e)
        } catch (e: RuntimeException) {
            null to describe(e)
        } finally {
            runCatching { connection?.disconnect() }
        }
    }

    private fun measureTcpConnect(endpoint: ProbeEndpoint, timeoutMillis: Int): Pair<Double?, String?> {
        var socket: Socket? = null
        return try {
            // Resolution happens before the timer so this method measures the TCP handshake only.
            val addresses = InetAddress.getAllByName(endpoint.host)
            val target = addresses.firstOrNull() ?: return null to "resolve_failed"
            socket = Socket()
            val started = System.nanoTime()
            socket.connect(InetSocketAddress(target, endpoint.port), timeoutMillis)
            val elapsed = (System.nanoTime() - started) / 1_000_000.0
            elapsed to null
        } catch (e: IOException) {
            null to describe(e)
        } catch (e: RuntimeException) {
            null to describe(e)
        } finally {
            runCatching { socket?.close() }
        }
    }

    private fun describe(e: Exception): String =
        (e.javaClass.simpleName + (e.message?.let { ": ${it.take(60)}" } ?: "")).take(96)

    companion object {
        const val DEFAULT_TIMEOUT_MS = 4_000
        const val DEFAULT_INTERVAL_MS = 300L
        const val MIN_INTERVAL_MS = 200L
        const val MAX_SAMPLES = 20
        const val USER_AGENT = "AuroraNet/1.0 (personal diagnostics; contact: none)"
    }
}
