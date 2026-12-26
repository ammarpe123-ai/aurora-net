package com.auroranet.app.data.diagnostics

import com.auroranet.app.core.diagnostics.DiagnosticEngine
import com.auroranet.app.core.diagnostics.DiagnosticInput
import com.auroranet.app.core.diagnostics.NetworkDiagnosticReport
import com.auroranet.app.core.model.NetworkSnapshot
import com.auroranet.app.core.model.SignalSnapshot
import com.auroranet.app.core.optimizer.ResolverProbe
import com.auroranet.app.core.rules.StabilityAssessment
import kotlinx.coroutines.CancellationException

/**
 * Bounded measurement pass behind the health report.
 *
 * It reuses the existing TCP/TLS latency probe and the platform DNS benchmark (same code the rest of
 * the app uses), then hands their summaries to the pure [DiagnosticEngine]. It never adds a new probe
 * type: eight access-network round trips and two name lookups, cancellable by the caller's job.
 */
class DiagnosticRunner(
    private val latency: LatencyProbe,
    private val dns: DnsBenchmark,
) {

    suspend fun run(
        network: NetworkSnapshot?,
        signal: SignalSnapshot?,
        resolverProbes: List<ResolverProbe>,
        stability: StabilityAssessment?,
        drops: Int,
        throughputMbps: Double?,
        onStage: (Stage) -> Unit,
    ): NetworkDiagnosticReport {
        if (network == null || !network.connected) {
            return DiagnosticEngine.evaluate(
                DiagnosticInput(
                    network = network,
                    signal = signal,
                    resolverProbes = resolverProbes,
                    stability = stability,
                    drops = drops,
                    throughputMbps = throughputMbps,
                ),
            )
        }
        val endpoint = ProbePresets.byId(ProbePresets.DEFAULT_ID) ?: ProbePresets.presets.first()
        onStage(Stage.LATENCY)
        val latencyReport = try {
            latency.run(
                endpoint = endpoint,
                sampleCount = LATENCY_SAMPLES,
                timeoutMillis = LATENCY_TIMEOUT_MS,
                intervalMillis = LATENCY_INTERVAL_MS,
                transport = network.transport,
                vpnActive = network.vpnActive,
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
        onStage(Stage.DNS)
        val dnsReport = try {
            dns.run(
                hosts = DnsTargets.defaults.take(DNS_HOSTS),
                samplesPerHost = DNS_SAMPLES_PER_HOST,
                transport = network.transport,
                vpnActive = network.vpnActive,
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
        onStage(Stage.ANALYZING)
        return DiagnosticEngine.evaluate(
            DiagnosticInput(
                network = network,
                signal = signal,
                latency = latencyReport?.summary,
                dns = dnsReport?.summary,
                throughputMbps = throughputMbps,
                resolverProbes = resolverProbes,
                stability = stability,
                drops = drops,
            ),
        )
    }

    enum class Stage { LATENCY, DNS, ANALYZING }

    private companion object {
        const val LATENCY_SAMPLES = 8
        const val LATENCY_TIMEOUT_MS = 2_500
        const val LATENCY_INTERVAL_MS = 250L
        const val DNS_HOSTS = 2
        const val DNS_SAMPLES_PER_HOST = 1
    }
}
