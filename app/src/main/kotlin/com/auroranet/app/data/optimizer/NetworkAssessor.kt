package com.auroranet.app.data.optimizer

import com.auroranet.app.core.model.NetworkSnapshot
import com.auroranet.app.core.model.ProbeEndpoint
import com.auroranet.app.core.model.SignalSnapshot
import com.auroranet.app.core.optimizer.AssessStep
import com.auroranet.app.core.optimizer.BaselineMeasurement
import com.auroranet.app.core.optimizer.OptimizerContext
import com.auroranet.app.core.optimizer.PrivateDnsState
import com.auroranet.app.core.optimizer.ProbeTimeoutPolicy
import com.auroranet.app.core.optimizer.ResolverCatalog
import com.auroranet.app.core.optimizer.ResolverProbe
import com.auroranet.app.data.diagnostics.DnsBenchmark
import com.auroranet.app.data.diagnostics.LatencyProbe
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

/**
 * Runs the bounded measurement pass behind "Optimize now": current resolver latency, current round-trip
 * latency, and whether each encrypted DNS provider is reachable on this network. The same pass is used
 * before and after a change so the comparison is like for like.
 */
class NetworkAssessor(
    private val dns: DnsBenchmark,
    private val latency: LatencyProbe,
    private val resolvers: ResolverProbeClient,
    private val system: SystemNetworkSettings,
) {

    suspend fun assess(
        network: NetworkSnapshot,
        signal: SignalSnapshot?,
        signalPermissionGranted: Boolean,
        apiLevel: Int,
        dnsHosts: List<String>,
        endpoint: ProbeEndpoint,
        reuseProbes: List<ResolverProbe>? = null,
        onStep: (AssessStep) -> Unit = {},
    ): OptimizerContext {
        onStep(AssessStep.READING_SETTINGS)
        val privateDns = system.privateDns()
        val baseline = measure(network, dnsHosts, endpoint, onStep)
        val probes = reuseProbes ?: run {
            // The timeout follows the round trip the app just measured: no fixed guess on a slow link.
            val probeTimeout = ProbeTimeoutPolicy.timeoutMillis(baseline.latencyMedianMillis)
            probeResolvers(privateDns.hostname, probeTimeout, onStep)
        }
        onStep(AssessStep.DONE)
        return OptimizerContext(
            apiLevel = apiLevel,
            telephonySupported = system.telephonySupported(),
            network = network,
            signal = signal,
            signalPermissionGranted = signalPermissionGranted,
            privateDns = privateDns,
            dataSaver = system.dataSaver(),
            airplaneMode = system.airplaneModeOn(),
            baseline = baseline,
            resolverProbes = probes,
        )
    }

    suspend fun remeasure(
        network: NetworkSnapshot,
        dnsHosts: List<String>,
        endpoint: ProbeEndpoint,
        onStep: (AssessStep) -> Unit = {},
    ): BaselineMeasurement = measure(network, dnsHosts, endpoint, onStep)

    fun currentPrivateDns(): PrivateDnsState = system.privateDns()

    private suspend fun measure(
        network: NetworkSnapshot,
        dnsHosts: List<String>,
        endpoint: ProbeEndpoint,
        onStep: (AssessStep) -> Unit,
    ): BaselineMeasurement {
        onStep(AssessStep.DNS_BASELINE)
        val dnsReport = runCatching {
            dns.run(
                hosts = dnsHosts,
                samplesPerHost = DNS_SAMPLES,
                transport = network.transport,
                vpnActive = network.vpnActive,
            )
        }.getOrNull()

        onStep(AssessStep.LATENCY_BASELINE)
        val latencyReport = runCatching {
            latency.run(
                endpoint = endpoint,
                sampleCount = LATENCY_SAMPLES,
                intervalMillis = LATENCY_INTERVAL_MS,
                transport = network.transport,
                vpnActive = network.vpnActive,
            )
        }.getOrNull()

        return BaselineMeasurement(
            dnsMedianMillis = dnsReport?.summary?.medianMillis,
            dnsFailureRate = dnsReport?.summary?.failureRate ?: 0.0,
            dnsQueries = dnsReport?.summary?.queries ?: 0,
            latencyMedianMillis = latencyReport?.summary?.medianMillis,
            latencyFailureRate = latencyReport?.summary?.failureRate ?: 0.0,
            latencyAttempts = latencyReport?.summary?.attempts ?: 0,
        )
    }

    private suspend fun probeResolvers(
        currentHostname: String?,
        timeoutMillis: Int,
        onStep: (AssessStep) -> Unit,
    ): List<ResolverProbe> {
        onStep(AssessStep.RESOLVER_PROBES)
        val targets = ResolverCatalog.probeTargets(currentHostname)
        val current = currentHostname?.trim()?.lowercase()?.trimEnd('.')
        return coroutineScope {
            targets
                .map { candidate ->
                    async {
                        resolvers.probe(
                            candidate = candidate,
                            isCurrentSetting = current != null && candidate.host == current,
                            timeoutMillis = timeoutMillis,
                        )
                    }
                }
                .awaitAll()
        }
    }

    private companion object {
        const val DNS_SAMPLES = 1
        const val LATENCY_SAMPLES = 3
        const val LATENCY_INTERVAL_MS = 150L
    }
}
