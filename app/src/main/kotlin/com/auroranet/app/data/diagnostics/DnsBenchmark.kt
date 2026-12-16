package com.auroranet.app.data.diagnostics

import android.content.Context
import android.net.DnsResolver
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import com.auroranet.app.core.metrics.DnsCalculator
import com.auroranet.app.core.model.DnsReport
import com.auroranet.app.core.model.DnsSample
import com.auroranet.app.core.model.Transport
import com.auroranet.app.core.validation.EndpointValidator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.net.InetAddress
import java.util.UUID

/**
 * Benchmarks app-level name resolution only. Android does not allow a normal app to change system
 * DNS, so this never touches system settings; results describe the resolver currently in effect
 * (which may be the carrier resolver, Private DNS, or a VPN-provided resolver).
 */
class DnsBenchmark(private val context: Context) {

    suspend fun run(
        hosts: List<String>,
        samplesPerHost: Int,
        transport: Transport,
        vpnActive: Boolean,
        onSample: (DnsSample) -> Unit = {},
    ): DnsReport {
        val validHosts = hosts.mapNotNull { EndpointValidator.normalizeHost(it) }.distinct().take(MAX_HOSTS)
        val perHost = samplesPerHost.coerceIn(1, MAX_SAMPLES_PER_HOST)
        val startedAt = System.currentTimeMillis()
        val samples = mutableListOf<DnsSample>()

        for (index in 1..perHost) {
            for (host in validHosts) {
                val resolution = withContext(Dispatchers.IO) { resolve(host) }
                val sample = DnsSample(
                    host = host,
                    index = index,
                    success = resolution.rttMillis != null,
                    rttMillis = resolution.rttMillis,
                    addressCount = resolution.addressCount,
                    error = resolution.error,
                )
                samples += sample
                onSample(sample)
            }
            if (index < perHost) delay(INTERVAL_MS)
        }

        return DnsReport(
            id = UUID.randomUUID().toString(),
            startedAtMillis = startedAt,
            finishedAtMillis = System.currentTimeMillis(),
            hosts = validHosts,
            samples = samples,
            summary = DnsCalculator.summarize(samples),
            vpnActive = vpnActive,
            transport = transport,
            resolverLabel = resolverLabel(),
        )
    }

    private data class Resolution(val rttMillis: Double?, val addressCount: Int, val error: String?)

    private suspend fun resolve(host: String): Resolution {
        if (Build.VERSION.SDK_INT >= 29) {
            resolveWithDnsResolver(host)?.let { return it }
        }
        return resolveWithInetAddress(host)
    }

    /** Uses the platform resolver with the OS cache bypassed so repeated queries stay meaningful. */
    @RequiresApi(29)
    private suspend fun resolveWithDnsResolver(host: String): Resolution? {
        val network = runCatching {
            context.getSystemService(android.net.ConnectivityManager::class.java)?.activeNetwork
        }.getOrNull() ?: return null
        val resolver = runCatching { DnsResolver.getInstance() }.getOrNull() ?: return null
        val started = System.nanoTime()
        val result = withTimeoutOrNull(TIMEOUT_MS) {
            try {
                Result.success(
                    suspendCancellableCoroutine<List<InetAddress>> { continuation ->
                        val callback = object : DnsResolver.Callback<List<InetAddress>> {
                            override fun onAnswer(answer: List<InetAddress>, rcode: Int) {
                                if (continuation.isActive) continuation.resumeWith(Result.success(answer))
                            }

                            override fun onError(error: DnsResolver.DnsException) {
                                if (continuation.isActive) continuation.resumeWith(Result.failure(error))
                            }
                        }
                        resolver.query(
                            network,
                            host,
                            DnsResolver.TYPE_A,
                            DnsResolver.FLAG_NO_CACHE_LOOKUP,
                            ContextCompat.getMainExecutor(context),
                            null,
                            callback,
                        )
                    },
                )
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
        val elapsed = (System.nanoTime() - started) / 1_000_000.0
        return when {
            result == null -> Resolution(null, 0, "timeout")
            result.isSuccess -> Resolution(elapsed, result.getOrNull()?.size ?: 0, null)
            else -> Resolution(null, 0, result.exceptionOrNull()?.javaClass?.simpleName ?: "resolve_failed")
        }
    }

    private suspend fun resolveWithInetAddress(host: String): Resolution {
        val started = System.nanoTime()
        return try {
            val addresses = InetAddress.getAllByName(host)
            val elapsed = (System.nanoTime() - started) / 1_000_000.0
            Resolution(elapsed, addresses.size, null)
        } catch (e: Exception) {
            Resolution(null, 0, e.javaClass.simpleName)
        }
    }

    private fun resolverLabel(): String = if (Build.VERSION.SDK_INT >= 29) {
        "Android DnsResolver (cache bypassed)"
    } else {
        "InetAddress (system stub resolver, cache may apply)"
    }

    companion object {
        private const val TIMEOUT_MS = 4_000L
        private const val INTERVAL_MS = 200L
        private const val MAX_HOSTS = 6
        private const val MAX_SAMPLES_PER_HOST = 5
    }
}
