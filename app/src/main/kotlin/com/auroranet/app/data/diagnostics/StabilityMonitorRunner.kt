package com.auroranet.app.data.diagnostics

import com.auroranet.app.core.model.NetworkSnapshot
import com.auroranet.app.core.model.ProbeEndpoint
import com.auroranet.app.core.model.ProbeSample
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive

/**
 * Cheap, foreground-only sampling loop for the stability monitor.
 *
 * One TCP handshake per tick: no HTTP request, no payload, no background service. The loop is bounded
 * by [maxSamples] and by the caller's coroutine scope, so leaving the screen stops it immediately and
 * there is nothing left running to drain the battery.
 */
class StabilityMonitorRunner(private val latency: LatencyProbe) {

    suspend fun run(
        endpoint: ProbeEndpoint,
        intervalMillis: Long,
        maxSamples: Int,
        timeoutMillis: Int,
        currentNetwork: () -> NetworkSnapshot,
        onSample: (ProbeSample, NetworkSnapshot) -> Unit,
    ) {
        val samples = maxSamples.coerceIn(1, MAX_SAMPLES)
        val interval = intervalMillis.coerceIn(MIN_INTERVAL_MS, MAX_INTERVAL_MS)
        for (index in 1..samples) {
            currentCoroutineContext().ensureActive()
            val snapshot = currentNetwork()
            val report = latency.run(
                endpoint = endpoint,
                sampleCount = 1,
                timeoutMillis = timeoutMillis,
                intervalMillis = MIN_INTERVAL_MS,
                transport = snapshot.transport,
                vpnActive = snapshot.vpnActive,
            )
            val sample = report.samples.firstOrNull()?.copy(index = index) ?: ProbeSample(
                index = index,
                success = false,
                error = "no_sample",
            )
            onSample(sample, snapshot)
            if (index < samples) delay(interval)
        }
    }

    companion object {
        const val MIN_INTERVAL_MS = 1_000L
        const val MAX_INTERVAL_MS = 15_000L
        const val MAX_SAMPLES = 120
        const val DEFAULT_INTERVAL_MS = 3_000L
        const val DEFAULT_SAMPLES = 20
    }
}
