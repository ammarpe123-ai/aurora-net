package com.auroranet.app.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.auroranet.app.ServiceLocator
import com.auroranet.app.core.model.AuroraSettings
import com.auroranet.app.core.model.DnsReport
import com.auroranet.app.core.model.HistoryKind
import com.auroranet.app.core.model.HistoryMetricKeys
import com.auroranet.app.core.model.HistoryRecord
import com.auroranet.app.core.model.HistoryTagKeys
import com.auroranet.app.core.model.Insight
import com.auroranet.app.core.model.InsightInput
import com.auroranet.app.core.model.LatencyReport
import com.auroranet.app.core.model.NetworkSnapshot
import com.auroranet.app.core.model.SignalSnapshot
import com.auroranet.app.core.model.SpeedTestReport
import com.auroranet.app.core.model.StopReason
import com.auroranet.app.core.model.TransferDirection
import com.auroranet.app.core.model.TransferResult
import com.auroranet.app.core.model.Transport
import com.auroranet.app.core.rules.InsightEngine
import com.auroranet.app.core.validation.EndpointValidator
import com.auroranet.app.core.validation.UrlValidation
import com.auroranet.app.data.diagnostics.DnsTargets
import com.auroranet.app.data.diagnostics.ProbePresets
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

enum class Busy { IDLE, LATENCY, DNS, SPEED_DOWNLOAD, SPEED_UPLOAD }

enum class UiMessage {
    LATENCY_SAVED,
    DNS_SAVED,
    SPEED_SAVED,
    NEEDS_CONSENT,
    NEEDS_ENDPOINT,
    INVALID_ENDPOINT,
    HISTORY_CLEARED,
    ERROR_GENERIC,
    SPEED_ABORTED,
}

data class AuroraUiState(
    val network: NetworkSnapshot? = null,
    val signal: SignalSnapshot? = null,
    val latency: LatencyReport? = null,
    val dns: DnsReport? = null,
    val speed: SpeedTestReport? = null,
    val insights: List<Insight> = emptyList(),
    val history: List<HistoryRecord> = emptyList(),
    val settings: AuroraSettings = AuroraSettings(),
    val busy: Busy = Busy.IDLE,
    val progressPercent: Int = 0,
    val progressDone: Int = 0,
    val progressTotal: Int = 0,
    val phonePermissionGranted: Boolean = false,
    val message: UiMessage? = null,
) {
    val speedEndpointConfigured: Boolean
        get() = settings.speedDownloadUrl.isNotBlank() &&
            EndpointValidator.validateHttps(settings.speedDownloadUrl) is UrlValidation.Valid
}

class AuroraViewModel(private val locator: ServiceLocator) : ViewModel() {

    private val _state = MutableStateFlow(AuroraUiState(phonePermissionGranted = locator.signal.hasPhonePermission()))
    val state: StateFlow<AuroraUiState> = _state.asStateFlow()

    private var activeJob: Job? = null
    private var lastNetworkRecordAt = 0L

    init {
        viewModelScope.launch {
            locator.connectivity.observe().collect { snapshot ->
                _state.update { it.copy(network = snapshot) }
                recomputeInsights()
            }
        }
        viewModelScope.launch {
            locator.signal.observe().collect { snapshot ->
                _state.update { it.copy(signal = snapshot) }
                recomputeInsights()
            }
        }
        viewModelScope.launch {
            locator.settings.settings.collect { settings ->
                _state.update { it.copy(settings = settings) }
                recomputeInsights()
            }
        }
        viewModelScope.launch {
            locator.history.records.collect { records ->
                _state.update { it.copy(history = records) }
            }
        }
    }

    fun refreshNetwork() {
        val network = locator.connectivity.snapshot()
        val signal = locator.signal.snapshot()
        _state.update {
            it.copy(network = network, signal = signal, phonePermissionGranted = locator.signal.hasPhonePermission())
        }
        recomputeInsights()
        val now = System.currentTimeMillis()
        if (_state.value.settings.keepHistory && now - lastNetworkRecordAt >= NETWORK_RECORD_INTERVAL_MS) {
            lastNetworkRecordAt = now
            persist(HistoryRecord(
                id = UUID.randomUUID().toString(),
                timestampMillis = network.timestampMillis,
                kind = HistoryKind.NETWORK,
                metrics = buildMap {
                    network.downstreamKbps?.let { put(HistoryMetricKeys.DOWNSTREAM_KBPS, it.toDouble()) }
                    network.upstreamKbps?.let { put(HistoryMetricKeys.UPSTREAM_KBPS, it.toDouble()) }
                    signal.dbm?.let { put(HistoryMetricKeys.SIGNAL_DBM, it.toDouble()) }
                },
                tags = buildMap {
                    put(HistoryTagKeys.TRANSPORT, network.transport.name)
                    put(HistoryTagKeys.STATUS, network.status.name)
                    put(HistoryTagKeys.VPN, network.vpnActive.toString())
                },
            ))
        }
    }

    fun onPhonePermissionResult(granted: Boolean) {
        _state.update { it.copy(phonePermissionGranted = granted) }
        refreshNetwork()
    }

    fun runLatencyTest(
        endpointId: String = _state.value.settings.probePresetId,
        customHost: String = _state.value.settings.customProbeHost,
        sampleCount: Int = _state.value.settings.sampleCount,
    ) {
        if (_state.value.busy != Busy.IDLE) return
        val settings = _state.value.settings
        val endpoint = ProbePresets.resolve(endpointId, customHost)
        if (endpoint == null) {
            _state.update { it.copy(message = UiMessage.INVALID_ENDPOINT) }
            return
        }
        val snapshot = locator.connectivity.snapshot()
        _state.update {
            it.copy(busy = Busy.LATENCY, progressPercent = 0, progressDone = 0, progressTotal = sampleCount, latency = null)
        }
        activeJob = viewModelScope.launch {
            try {
                val report = locator.latency.run(
                    endpoint = endpoint,
                    sampleCount = sampleCount,
                    transport = snapshot.transport,
                    vpnActive = snapshot.vpnActive,
                    onSample = { sample ->
                        _state.update {
                            it.copy(
                                progressDone = sample.index,
                                progressPercent = sample.index * 100 / sampleCount.coerceAtLeast(1),
                            )
                        }
                    },
                )
                _state.update { it.copy(latency = report, busy = Busy.IDLE, progressPercent = 0, progressDone = 0) }
                if (settings.keepHistory) persistLatency(report)
                recomputeInsights()
            } catch (e: kotlinx.coroutines.CancellationException) {
                _state.update { it.copy(busy = Busy.IDLE, progressPercent = 0) }
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(busy = Busy.IDLE, progressPercent = 0, message = UiMessage.ERROR_GENERIC) }
            }
        }
    }

    fun runDnsTest(
        hostsRaw: String = _state.value.settings.dnsHostsRaw,
        samplesPerHost: Int = _state.value.settings.sampleCount.coerceAtMost(3),
    ) {
        if (_state.value.busy != Busy.IDLE) return
        val settings = _state.value.settings
        val hosts = DnsTargets.parse(hostsRaw)
        if (hosts.isEmpty()) {
            _state.update { it.copy(message = UiMessage.INVALID_ENDPOINT) }
            return
        }
        val snapshot = locator.connectivity.snapshot()
        val totalQueries = hosts.size * samplesPerHost
        var completedQueries = 0
        _state.update {
            it.copy(busy = Busy.DNS, progressPercent = 0, progressDone = 0, progressTotal = totalQueries, dns = null)
        }
        activeJob = viewModelScope.launch {
            try {
                val report = locator.dns.run(
                    hosts = hosts,
                    samplesPerHost = samplesPerHost,
                    transport = snapshot.transport,
                    vpnActive = snapshot.vpnActive,
                    onSample = {
                        completedQueries += 1
                        _state.update { state ->
                            state.copy(
                                progressDone = completedQueries,
                                progressPercent = completedQueries * 100 / totalQueries.coerceAtLeast(1),
                            )
                        }
                    },
                )
                _state.update { it.copy(dns = report, busy = Busy.IDLE, progressPercent = 0, progressDone = 0) }
                if (settings.keepHistory) persistDns(report)
                recomputeInsights()
            } catch (e: kotlinx.coroutines.CancellationException) {
                _state.update { it.copy(busy = Busy.IDLE, progressPercent = 0) }
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(busy = Busy.IDLE, progressPercent = 0, message = UiMessage.ERROR_GENERIC) }
            }
        }
    }

    fun runSpeedTest(
        downloadUrl: String = _state.value.settings.speedDownloadUrl,
        uploadUrl: String = _state.value.settings.speedUploadUrl,
        maxMegabytes: Int = _state.value.settings.speedMaxMegabytes,
        maxSeconds: Int = _state.value.settings.speedMaxSeconds,
        consent: Boolean = _state.value.settings.speedConsent,
    ) {
        if (_state.value.busy != Busy.IDLE) return
        val settings = _state.value.settings
        if (!consent) {
            _state.update { it.copy(message = UiMessage.NEEDS_CONSENT) }
            return
        }
        if (EndpointValidator.validateHttps(downloadUrl) !is UrlValidation.Valid) {
            _state.update { it.copy(message = UiMessage.NEEDS_ENDPOINT) }
            return
        }
        val snapshot = locator.connectivity.snapshot()
        val maxBytes = maxMegabytes.toLong() * 1024 * 1024
        val maxDuration = maxSeconds * 1000L
        _state.update {
            it.copy(busy = Busy.SPEED_DOWNLOAD, progressPercent = 0, progressDone = 0, progressTotal = 0, speed = null)
        }
        activeJob = viewModelScope.launch {
            try {
                val download = locator.speed.download(downloadUrl, maxBytes, maxDuration) { bytes, elapsed ->
                    _state.update { it.copy(progressPercent = progressPercent(bytes, maxBytes, elapsed, maxDuration)) }
                }
                _state.update { it.copy(busy = Busy.SPEED_UPLOAD, progressPercent = 0) }
                val upload = if (EndpointValidator.validateHttps(uploadUrl) is UrlValidation.Valid) {
                    locator.speed.upload(uploadUrl, maxBytes, maxDuration) { bytes, elapsed ->
                        _state.update { it.copy(progressPercent = progressPercent(bytes, maxBytes, elapsed, maxDuration)) }
                    }
                } else {
                    null
                }
                val report = SpeedTestReport(
                    id = UUID.randomUUID().toString(),
                    timestampMillis = System.currentTimeMillis(),
                    download = download,
                    upload = upload,
                    vpnActive = snapshot.vpnActive,
                    transport = snapshot.transport,
                    metered = snapshot.metered,
                )
                _state.update { it.copy(speed = report, busy = Busy.IDLE, progressPercent = 0) }
                if (settings.keepHistory) persistSpeed(report)
                recomputeInsights()
                if (download.stopReason == StopReason.ERROR) {
                    _state.update { it.copy(message = UiMessage.SPEED_ABORTED) }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                _state.update { it.copy(busy = Busy.IDLE, progressPercent = 0) }
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(busy = Busy.IDLE, progressPercent = 0, message = UiMessage.ERROR_GENERIC) }
            }
        }
    }

    fun cancelActiveTest() {
        activeJob?.cancel()
        activeJob = null
        _state.update { it.copy(busy = Busy.IDLE, progressPercent = 0, progressDone = 0) }
    }

    fun clearHistory() {
        viewModelScope.launch {
            locator.history.clear()
            _state.update { it.copy(message = UiMessage.HISTORY_CLEARED) }
        }
    }

    fun updateSettings(transform: (AuroraSettings) -> AuroraSettings) {
        viewModelScope.launch {
            locator.settings.update(transform)
        }
    }

    fun consumeMessage() {
        _state.update { it.copy(message = null) }
    }

    private fun persist(record: HistoryRecord) {
        viewModelScope.launch { locator.history.append(record) }
    }

    private fun persistLatency(report: LatencyReport) {
        persist(HistoryRecord(
            id = report.id,
            timestampMillis = report.finishedAtMillis,
            kind = HistoryKind.LATENCY,
            metrics = buildMap {
                report.summary.medianMillis?.let { put(HistoryMetricKeys.MEDIAN_MS, it) }
                report.summary.p95Millis?.let { put(HistoryMetricKeys.P95_MS, it) }
                report.summary.jitterMillis?.let { put(HistoryMetricKeys.JITTER_MS, it) }
                put(HistoryMetricKeys.FAILURE_RATE, report.summary.failureRate)
                put(HistoryMetricKeys.ATTEMPTS, report.summary.attempts.toDouble())
            },
            tags = buildMap {
                put(HistoryTagKeys.ENDPOINT, report.endpoint.host)
                put(HistoryTagKeys.TRANSPORT, report.transport.name)
                put(HistoryTagKeys.VPN, report.vpnActive.toString())
            },
        ))
    }

    private fun persistDns(report: DnsReport) {
        persist(HistoryRecord(
            id = report.id,
            timestampMillis = report.finishedAtMillis,
            kind = HistoryKind.DNS,
            metrics = buildMap {
                report.summary.medianMillis?.let { put(HistoryMetricKeys.MEDIAN_MS, it) }
                report.summary.p95Millis?.let { put(HistoryMetricKeys.P95_MS, it) }
                put(HistoryMetricKeys.FAILURE_RATE, report.summary.failureRate)
                put(HistoryMetricKeys.QUERIES, report.summary.queries.toDouble())
            },
            tags = buildMap {
                put(HistoryTagKeys.TRANSPORT, report.transport.name)
                put(HistoryTagKeys.VPN, report.vpnActive.toString())
            },
        ))
    }

    private fun persistSpeed(report: SpeedTestReport) {
        persist(HistoryRecord(
            id = report.id,
            timestampMillis = report.timestampMillis,
            kind = HistoryKind.SPEED,
            metrics = buildMap {
                report.download?.bitsPerSecond?.let { put(HistoryMetricKeys.DOWNLOAD_MBPS, it / 1_000_000.0) }
                report.upload?.bitsPerSecond?.let { put(HistoryMetricKeys.UPLOAD_MBPS, it / 1_000_000.0) }
            },
            tags = buildMap {
                put(HistoryTagKeys.TRANSPORT, report.transport.name)
                put(HistoryTagKeys.VPN, report.vpnActive.toString())
            },
        ))
    }

    private fun progressPercent(bytes: Long, maxBytes: Long, elapsedMs: Long, maxDurationMs: Long): Int {
        val byBytes = if (maxBytes > 0) (bytes * 100 / maxBytes).toInt() else 0
        val byTime = if (maxDurationMs > 0) (elapsedMs * 100 / maxDurationMs).toInt() else 0
        return maxOf(byBytes, byTime).coerceIn(0, 100)
    }

    private fun recomputeInsights() {
        _state.update { current ->
            current.copy(insights = InsightEngine.evaluate(current.toInsightInput()))
        }
    }

    private companion object {
        const val NETWORK_RECORD_INTERVAL_MS = 60_000L
    }

    private fun AuroraUiState.toInsightInput() = InsightInput(
        network = network,
        signal = signal,
        latency = latency,
        dns = dns,
        speed = speed,
        speedEndpointConfigured = speedEndpointConfigured,
        phonePermissionGranted = phonePermissionGranted,
    )
}

class AuroraViewModelFactory(private val locator: ServiceLocator) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T = AuroraViewModel(locator) as T
}
