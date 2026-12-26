package com.auroranet.app.ui

import android.content.Intent
import android.os.Build
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.auroranet.app.ServiceLocator
import com.auroranet.app.core.diagnostics.ConnectionDropTracker
import com.auroranet.app.core.diagnostics.NetworkDiagnosticReport
import com.auroranet.app.core.smartdns.AdaptiveResolverSelector
import com.auroranet.app.core.smartdns.ResolverSelectionMode
import com.auroranet.app.core.smartdns.SelectionReason
import com.auroranet.app.core.smartdns.SmartDnsBlocker
import com.auroranet.app.core.smartdns.SmartDnsConnection
import com.auroranet.app.core.smartdns.SmartDnsEligibility
import com.auroranet.app.core.smartdns.SmartDnsError
import com.auroranet.app.core.smartdns.SmartDnsUpstream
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
import com.auroranet.app.core.model.ProbeSample
import com.auroranet.app.core.model.SignalAvailability
import com.auroranet.app.core.model.SignalQuality
import com.auroranet.app.core.model.SignalSnapshot
import com.auroranet.app.core.model.SpeedTestReport
import com.auroranet.app.core.model.StopReason
import com.auroranet.app.core.model.TransferDirection
import com.auroranet.app.core.model.TransferResult
import com.auroranet.app.core.model.Transport
import com.auroranet.app.core.optimizer.ActionId
import com.auroranet.app.core.optimizer.AssessStep
import com.auroranet.app.core.optimizer.BaselineMeasurement
import com.auroranet.app.core.optimizer.DataSaverState
import com.auroranet.app.core.optimizer.DnsCacheStats
import com.auroranet.app.core.optimizer.NetworkFingerprint
import com.auroranet.app.core.optimizer.OptimizerEngine
import com.auroranet.app.core.optimizer.OutcomeEvaluator
import com.auroranet.app.core.optimizer.ProbeBudget
import com.auroranet.app.core.optimizer.ProbeReusePolicy
import com.auroranet.app.core.optimizer.ProbeTimeoutPolicy
import com.auroranet.app.core.optimizer.ProbeUsage
import com.auroranet.app.core.optimizer.RecommendedAction
import com.auroranet.app.core.optimizer.ResolverRanker
import com.auroranet.app.core.optimizer.RollbackCapture
import com.auroranet.app.core.optimizer.SettingOutcome
import com.auroranet.app.core.optimizer.SettingTarget
import com.auroranet.app.core.optimizer.SettingVerifier
import com.auroranet.app.core.rules.ConnectionAdvice
import com.auroranet.app.core.rules.ConnectionAdvisor
import com.auroranet.app.core.rules.ConnectionAdvisorInput
import com.auroranet.app.core.rules.InsightEngine
import com.auroranet.app.core.rules.StabilityAdvisor
import com.auroranet.app.core.rules.StabilityClassifier
import com.auroranet.app.core.validation.EndpointValidator
import com.auroranet.app.core.validation.UrlValidation
import com.auroranet.app.data.diagnostics.DiagnosticRunner
import com.auroranet.app.data.diagnostics.DnsTargets
import com.auroranet.app.data.smartdns.SmartDnsBridge
import com.auroranet.app.data.diagnostics.ProbePresets
import kotlinx.coroutines.CancellationException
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
    SETTINGS_UNAVAILABLE,
    BUDGET_EXCEEDED,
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
    val optimize: OptimizeUiState = OptimizeUiState(),
    val stability: StabilityUiState = StabilityUiState(),
    val advisor: ConnectionAdvice? = null,
    val diagnostics: DiagnosticsUiState = DiagnosticsUiState(),
    val smartDns: SmartDnsUiState = SmartDnsUiState(),
    val probeUsage: ProbeUsage = ProbeUsage(),
    val dnsCache: DnsCacheStats? = null,
) {
    val speedEndpointConfigured: Boolean
        get() = settings.speedDownloadUrl.isNotBlank() &&
            EndpointValidator.validateHttps(settings.speedDownloadUrl) is UrlValidation.Valid
}

class AuroraViewModel(private val locator: ServiceLocator) : ViewModel() {

    private val _state = MutableStateFlow(AuroraUiState(phonePermissionGranted = locator.signal.hasPhonePermission()))
    val state: StateFlow<AuroraUiState> = _state.asStateFlow()

    private var activeJob: Job? = null
    private var optimizerJob: Job? = null
    private var stabilityJob: Job? = null
    private var stabilityFingerprint: NetworkFingerprint? = null
    private var stabilityChanges = 0
    private var lastNetworkRecordAt = 0L
    private var diagnosticsJob: Job? = null
    private var smartDnsStartJob: Job? = null
    private var lastPersistedAuto: Pair<String, Long>? = null
    private var dropTracker = ConnectionDropTracker()

    init {
        viewModelScope.launch {
            locator.connectivity.observe().collect { snapshot ->
                if (_state.value.stability.running) {
                    dropTracker = dropTracker.update(snapshot.connected, System.currentTimeMillis())
                }
                _state.update {
                    it.copy(
                        network = snapshot,
                        stability = if (it.stability.running) {
                            it.stability.copy(drops = dropTracker.drops)
                        } else {
                            it.stability
                        },
                    )
                }
                recomputeInsights()
                refreshAdvisor()
                refreshSmartDns()
            }
        }
        viewModelScope.launch {
            locator.signal.observe().collect { snapshot ->
                _state.update { it.copy(signal = snapshot) }
                recomputeInsights()
                refreshAdvisor()
            }
        }
        viewModelScope.launch {
            locator.settings.settings.collect { settings ->
                _state.update { it.copy(settings = settings) }
                recomputeInsights()
                refreshSmartDns()
            }
        }
        viewModelScope.launch {
            locator.history.records.collect { records ->
                _state.update { it.copy(history = records) }
            }
        }
        viewModelScope.launch {
            locator.probeUsage.usage.collect { usage ->
                _state.update { it.copy(probeUsage = usage) }
            }
        }
        viewModelScope.launch {
            SmartDnsBridge.state.collect { runtime ->
                _state.update { current ->
                    current.copy(
                        smartDns = current.smartDns.copy(
                            connection = runtime.connection,
                            selectedHost = runtime.host ?: current.smartDns.selectedHost,
                            error = runtime.error,
                            connectedSinceMillis = runtime.connectedSinceMillis,
                            queries = runtime.queries,
                            failures = runtime.failures,
                            upstreamHealthy = runtime.upstreamHealthy,
                            networkAvailable = runtime.networkAvailable,
                            starting = runtime.connection == SmartDnsConnection.PREPARING ||
                                runtime.connection == SmartDnsConnection.CONNECTING,
                        ),
                    )
                }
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
        val pending = _state.value.optimize.pending
        if (pending != null && pending.actionId == ActionId.GRANT_SIGNAL_PERMISSION) {
            recordAction(pending.actionId, if (granted) ActionStatus.DETECTED else ActionStatus.NOT_DETECTED)
            if (granted) _state.update { it.copy(optimize = it.optimize.copy(pending = null)) }
        }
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
        val hasUpload = EndpointValidator.validateHttps(uploadUrl) is UrlValidation.Valid
        val budget = ProbeBudget.check(
            usage = _state.value.probeUsage,
            budgetMegabytes = settings.dailyProbeBudgetMb,
            requestedBytes = if (hasUpload) maxBytes * 2 else maxBytes,
            metered = snapshot.metered,
            today = ProbeBudget.todayKey(),
        )
        if (!budget.allowed) {
            _state.update { it.copy(message = UiMessage.BUDGET_EXCEEDED) }
            return
        }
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
                locator.probeUsage.record(download.bytes + (upload?.bytes ?: 0L))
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



    // ---------- Health report and Smart DNS ----------

    fun runDiagnostics() {
        val current = _state.value
        if (current.diagnostics.running) return
        val network = locator.connectivity.snapshot()
        val signal = locator.signal.snapshot()
        val probes = current.optimize.context?.resolverProbes.orEmpty()
        val stability = current.stability.assessment
        val speed = current.speed
        val throughputMbps = speed?.download?.bitsPerSecond?.div(1_000_000.0)
            ?.takeIf {
                network?.connected == true &&
                    speed.transport == network.transport &&
                    System.currentTimeMillis() - speed.timestampMillis in 0..SPEED_REUSE_MILLIS
            }
        _state.update {
            it.copy(
                diagnostics = it.diagnostics.copy(
                    running = true,
                    stage = if (network?.connected == true) DiagnosticStage.LATENCY else DiagnosticStage.ANALYZING,
                    message = null,
                ),
            )
        }
        diagnosticsJob = viewModelScope.launch {
            try {
                val report = locator.diagnostics.run(
                    network = network,
                    signal = signal,
                    resolverProbes = probes,
                    stability = stability,
                    drops = dropTracker.drops,
                    throughputMbps = throughputMbps,
                ) { stage ->
                    _state.update { state ->
                        state.copy(
                            diagnostics = state.diagnostics.copy(
                                stage = when (stage) {
                                    DiagnosticRunner.Stage.LATENCY -> DiagnosticStage.LATENCY
                                    DiagnosticRunner.Stage.DNS -> DiagnosticStage.DNS
                                    DiagnosticRunner.Stage.ANALYZING -> DiagnosticStage.ANALYZING
                                },
                            ),
                        )
                    }
                }
                _state.update {
                    it.copy(
                        diagnostics = it.diagnostics.copy(
                            report = report,
                            running = false,
                            stage = null,
                            ranAtMillis = report.generatedAtMillis,
                        ),
                    )
                }
                if (current.settings.keepHistory) locator.history.append(diagnosticRecord(report))
            } catch (e: CancellationException) {
                _state.update { it.copy(diagnostics = it.diagnostics.copy(running = false, stage = null)) }
                throw e
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        diagnostics = it.diagnostics.copy(
                            running = false,
                            stage = null,
                            message = UiMessage.ERROR_GENERIC,
                        ),
                    )
                }
            }
        }
    }

    fun cancelDiagnostics() {
        diagnosticsJob?.cancel()
        diagnosticsJob = null
        _state.update { it.copy(diagnostics = it.diagnostics.copy(running = false, stage = null)) }
    }

    fun consumeDiagnosticsMessage() {
        _state.update { it.copy(diagnostics = it.diagnostics.copy(message = null)) }
    }

    private fun diagnosticRecord(report: NetworkDiagnosticReport): HistoryRecord {
        val metrics = buildMap {
            report.score.score?.let { put(HistoryMetricKeys.STABILITY_SCORE, it.toDouble()) }
            report.loss.fraction?.let { put(HistoryMetricKeys.PROBE_LOSS, it) }
            report.gaming.latencyMillis?.let { put(HistoryMetricKeys.MEDIAN_MS, it) }
            report.gaming.jitterMillis?.let { put(HistoryMetricKeys.JITTER_MS, it) }
        }
        val tags = buildMap {
            report.network?.transport?.let { put(HistoryTagKeys.TRANSPORT, it.name) }
            report.primaryCause?.let {
                put(HistoryTagKeys.BOTTLENECK, it.cause.name)
                put(HistoryTagKeys.CONFIDENCE, it.confidence.name)
            }
        }
        return HistoryRecord(
            id = UUID.randomUUID().toString(),
            timestampMillis = report.generatedAtMillis,
            kind = HistoryKind.DIAGNOSTIC,
            metrics = metrics,
            tags = tags,
        )
    }

    fun refreshSmartDns() {
        val now = System.currentTimeMillis()
        var persistAuto: Pair<String, Long>? = null
        _state.update { state ->
            val probes = state.optimize.context?.resolverProbes.orEmpty()
            val options = SmartDnsEligibility.options(probes)
            val mode = if (state.settings.smartDnsAuto) {
                ResolverSelectionMode.AUTOMATIC
            } else {
                ResolverSelectionMode.MANUAL
            }
            val manualHost = state.settings.smartDnsHost.takeIf { it.isNotBlank() }
            val previousAuto = state.settings.smartDnsAutoHost.takeIf { it.isNotBlank() }
            val selection = AdaptiveResolverSelector.decide(
                probes = probes,
                measuredAtMillis = state.optimize.probedAtMillis,
                nowMillis = now,
                previousAutoHost = previousAuto,
                previousAutoSelectedAtMillis = state.settings.smartDnsAutoSelectedAtMillis,
                mode = mode,
                manualHost = manualHost,
            )
            val selected = selection.host?.takeIf { host -> options.any { it.host == host } }
                ?: if (state.smartDns.active) state.smartDns.selectedHost else null
            val option = options.firstOrNull { it.host == selected }
            val blocker = if (state.smartDns.active) {
                null
            } else {
                SmartDnsEligibility.blocker(state.network, option, ownConnectionActive = false)
            }
            if (mode == ResolverSelectionMode.AUTOMATIC && selection.host != null) {
                val candidate = selection.host to selection.autoSelectedAtMillis
                val changedFromStored = selection.host != previousAuto ||
                    selection.autoSelectedAtMillis != state.settings.smartDnsAutoSelectedAtMillis
                if (changedFromStored && lastPersistedAuto != candidate) persistAuto = candidate
            }
            state.copy(
                smartDns = state.smartDns.copy(
                    options = options,
                    selectedHost = selected,
                    mode = mode,
                    reason = selection.reason,
                    autoHost = selection.host,
                    autoSelectedAtMillis = selection.autoSelectedAtMillis,
                    blocker = blocker,
                ),
            )
        }
        persistAuto?.let { candidate ->
            lastPersistedAuto = candidate
            viewModelScope.launch {
                locator.settings.update {
                    if (it.smartDnsAutoHost == candidate.first &&
                        it.smartDnsAutoSelectedAtMillis == candidate.second
                    ) {
                        it
                    } else {
                        it.copy(
                            smartDnsAutoHost = candidate.first,
                            smartDnsAutoSelectedAtMillis = candidate.second,
                        )
                    }
                }
            }
        }
    }

    fun selectSmartDnsResolver(host: String) {
        val target = _state.value.smartDns.options.firstOrNull { it.host == host } ?: return
        if (_state.value.smartDns.active) return
        _state.update {
            it.copy(
                smartDns = it.smartDns.copy(
                    selectedHost = target.host,
                    mode = ResolverSelectionMode.MANUAL,
                    reason = SelectionReason.MANUAL,
                    blocker = null,
                    error = null,
                ),
            )
        }
        viewModelScope.launch {
            locator.settings.update { it.copy(smartDnsAuto = false, smartDnsHost = target.host) }
        }
    }

    /** Return to automatic selection; the adaptive policy picks the best measured candidate again. */
    fun selectSmartDnsAutomatic() {
        if (_state.value.smartDns.active) return
        _state.update {
            it.copy(
                smartDns = it.smartDns.copy(
                    mode = ResolverSelectionMode.AUTOMATIC,
                    blocker = null,
                    error = null,
                ),
            )
        }
        viewModelScope.launch {
            locator.settings.update { it.copy(smartDnsAuto = true) }
        }
    }

    fun smartDnsConsentIntent(): Intent? = runCatching { locator.smartDns.consentIntent() }.getOrNull()

    fun onSmartDnsConsentResult(granted: Boolean) {
        if (granted) {
            startSmartDns()
        } else {
            _state.update {
                it.copy(
                    smartDns = it.smartDns.copy(
                        starting = false,
                        error = SmartDnsError.PERMISSION_DENIED,
                    ),
                )
            }
        }
    }

    fun startSmartDns() {
        val current = _state.value
        if (current.smartDns.active || current.smartDns.starting) return
        val option = current.smartDns.selected
        if (option == null) {
            _state.update { it.copy(smartDns = it.smartDns.copy(blocker = SmartDnsBlocker.NO_RESOLVER)) }
            return
        }
        val blocker = SmartDnsEligibility.blocker(current.network, option, ownConnectionActive = false)
        if (blocker != null) {
            _state.update {
                it.copy(smartDns = it.smartDns.copy(blocker = blocker, error = null))
            }
            return
        }
        _state.update {
            it.copy(
                smartDns = it.smartDns.copy(
                    starting = true,
                    blocker = null,
                    error = null,
                    message = null,
                ),
            )
        }
        smartDnsStartJob?.cancel()
        smartDnsStartJob = viewModelScope.launch {
            val plan = SmartDnsUpstream.planFor(option.host, option.providerId)
            val addresses = when {
                plan == null -> emptyList()
                plan.bootstrapAddresses.isNotEmpty() -> plan.bootstrapAddresses
                else -> runCatching { locator.smartDns.resolveAddresses(plan.dotHost) }
                    .getOrElse { emptyList() }
            }
            if (!_state.value.smartDns.starting) return@launch
            if (plan == null || addresses.isEmpty()) {
                _state.update {
                    it.copy(
                        smartDns = it.smartDns.copy(
                            starting = false,
                            error = SmartDnsError.RESOLVER_UNRESOLVED,
                        ),
                    )
                }
                return@launch
            }
            try {
                locator.smartDns.start(plan.dotHost, option.providerId, addresses)
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        smartDns = it.smartDns.copy(
                            starting = false,
                            error = SmartDnsError.BUILD_FAILED,
                        ),
                    )
                }
            }
        }
    }

    fun stopSmartDns() {
        smartDnsStartJob?.cancel()
        smartDnsStartJob = null
        runCatching { locator.smartDns.stop() }
        _state.update { it.copy(smartDns = it.smartDns.copy(starting = false)) }
    }

    fun consumeSmartDnsMessage() {
        _state.update { it.copy(smartDns = it.smartDns.copy(message = null)) }
    }

    // ---------- Optimizer ----------

    /**
     * The primary product flow: measure the current mobile path, probe which encrypted DNS providers
     * actually work on this network, and turn that into concrete actions. Everything the app can do by
     * itself is done here; everything Android reserves for the user is only opened, never faked.
     */
    fun runOptimizer(forceFreshProbes: Boolean = false) {
        val current = _state.value
        if (current.optimize.running) return
        if (current.busy != Busy.IDLE) cancelActiveTest()

        val network = locator.connectivity.snapshot()
        val signal = locator.signal.snapshot()
        val granted = locator.signal.hasPhonePermission()
        val hosts = optimizerDnsHosts(current.settings.dnsHostsRaw)
        val endpoint = optimizerEndpoint(current.settings)
        val now = System.currentTimeMillis()
        val fingerprint = NetworkFingerprint.of(network)
        val previous = current.optimize.context
        val reuseProbes = previous?.resolverProbes
            ?.takeIf { it.isNotEmpty() }
            ?.takeIf {
                ProbeReusePolicy.canReuse(
                    previousAtMillis = current.optimize.probedAtMillis,
                    previousFingerprint = current.optimize.probeFingerprint,
                    current = fingerprint,
                    nowMillis = now,
                    forceFresh = forceFreshProbes,
                    hasPreviousResults = true,
                )
            }

        _state.update {
            it.copy(
                network = network,
                signal = signal,
                phonePermissionGranted = granted,
                optimize = it.optimize.copy(
                    phase = OptimizePhase.ASSESSING,
                    step = AssessStep.READING_SETTINGS,
                    context = null,
                    plan = null,
                    records = emptyList(),
                    pending = null,
                    verification = null,
                    probesReused = reuseProbes != null,
                ),
            )
        }

        optimizerJob = viewModelScope.launch {
            try {
                val context = locator.assessor.assess(
                    network = network,
                    signal = signal,
                    signalPermissionGranted = granted,
                    apiLevel = Build.VERSION.SDK_INT,
                    dnsHosts = hosts,
                    endpoint = endpoint,
                    reuseProbes = reuseProbes,
                ) { step -> updateStep(step) }
                val plan = OptimizerEngine.plan(context)
                if (reuseProbes == null) {
                    val probeBytes = context.resolverProbes.sumOf { it.bytesTransferred }.toLong()
                    locator.probeUsage.record(probeBytes)
                }
                _state.update { state ->
                    state.copy(
                        dnsCache = locator.resolverProbes.cacheStats(),
                        optimize = state.optimize.copy(
                            phase = OptimizePhase.READY,
                            step = null,
                            context = context,
                            plan = plan,
                            rollback = RollbackCapture.next(state.optimize.rollback, context.privateDns),
                            probedAtMillis = if (reuseProbes == null) now else state.optimize.probedAtMillis,
                            probeFingerprint = if (reuseProbes == null) fingerprint else state.optimize.probeFingerprint,
                        ),
                    )
                }
                refreshAdvisor()
                refreshSmartDns()
            } catch (e: CancellationException) {
                _state.update { it.copy(optimize = it.optimize.copy(phase = OptimizePhase.IDLE, step = null)) }
                throw e
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        optimize = it.optimize.copy(
                            phase = OptimizePhase.FAILED,
                            step = null,
                            message = UiMessage.ERROR_GENERIC,
                        ),
                    )
                }
            }
        }
    }

    fun onSettingActionOpened(action: RecommendedAction, opened: Boolean) {
        if (!opened) {
            recordAction(action.id, ActionStatus.FAILED, action.resolverHost)
            _state.update { it.copy(optimize = it.optimize.copy(message = UiMessage.SETTINGS_UNAVAILABLE)) }
            return
        }
        recordAction(action.id, ActionStatus.SETTINGS_OPENED, action.resolverHost)
        _state.update {
            it.copy(
                optimize = it.optimize.copy(
                    pending = PendingSetting(
                        target = action.target,
                        actionId = action.id,
                        expectedHostname = action.resolverHost,
                    ),
                ),
            )
        }
    }

    /**
     * Called whenever the screen resumes. If the app had sent the user to a system screen, this reads
     * the setting back: a change is only ever reported when Android reports the new value.
     */
    fun onOptimizerResumed() {
        val pending = _state.value.optimize.pending ?: return
        val privateDns = locator.systemNetwork.privateDns()
        val dataSaver = locator.systemNetwork.dataSaver()
        _state.update { state ->
            state.copy(
                optimize = state.optimize.copy(
                    context = state.optimize.context?.copy(privateDns = privateDns, dataSaver = dataSaver),
                ),
            )
        }

        val outcome = SettingVerifier.evaluate(
            target = pending.target,
            expectedHostname = pending.expectedHostname,
            privateDns = privateDns,
            dataSaver = dataSaver,
            phonePermissionGranted = locator.signal.hasPhonePermission(),
        )

        when (outcome) {
            SettingOutcome.DETECTED -> {
                recordAction(pending.actionId, ActionStatus.DETECTED, pending.expectedHostname)
                _state.update {
                    val rollback = when (pending.actionId) {
                        ActionId.SET_PRIVATE_DNS -> RollbackCapture.onApplied(it.optimize.rollback)
                        ActionId.RESTORE_PRIVATE_DNS -> RollbackCapture.onRestored(it.optimize.rollback)
                        else -> it.optimize.rollback
                    }
                    it.copy(optimize = it.optimize.copy(pending = null, rollback = rollback))
                }
                verifyOptimizer()
            }
            SettingOutcome.CONFIRM_BY_MEASUREMENT -> {
                recordAction(pending.actionId, ActionStatus.CONFIRM_BY_MEASUREMENT)
                _state.update { it.copy(optimize = it.optimize.copy(pending = null)) }
            }
            SettingOutcome.NOT_DETECTED ->
                recordAction(pending.actionId, ActionStatus.NOT_DETECTED, pending.expectedHostname)
        }
    }

    /** Re-runs exactly the same measurement pass so before and after are comparable. */
    fun verifyOptimizer() {
        val current = _state.value
        if (current.optimize.running) return
        val before = current.optimize.context?.baseline ?: BaselineMeasurement.EMPTY
        val network = locator.connectivity.snapshot()
        val hosts = optimizerDnsHosts(current.settings.dnsHostsRaw)
        val endpoint = optimizerEndpoint(current.settings)

        _state.update {
            it.copy(
                network = network,
                optimize = it.optimize.copy(
                    phase = OptimizePhase.VERIFYING,
                    step = AssessStep.VERIFYING,
                    verification = null,
                ),
            )
        }
        optimizerJob = viewModelScope.launch {
            try {
                val after = locator.assessor.remeasure(network, hosts, endpoint) { step -> updateStep(step) }
                val comparisons = OutcomeEvaluator.compare(before, after)
                _state.update {
                    it.copy(
                        optimize = it.optimize.copy(
                            phase = OptimizePhase.VERIFIED,
                            step = null,
                            verification = OptimizerVerification(
                                before = before,
                                after = after,
                                comparisons = comparisons,
                                verdict = OutcomeEvaluator.verdict(comparisons),
                                narrative = OutcomeEvaluator.narrative(comparisons),
                            ),
                        ),
                    )
                }
            } catch (e: CancellationException) {
                _state.update { it.copy(optimize = it.optimize.copy(phase = OptimizePhase.READY, step = null)) }
                throw e
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        optimize = it.optimize.copy(
                            phase = OptimizePhase.READY,
                            step = null,
                            message = UiMessage.ERROR_GENERIC,
                        ),
                    )
                }
            }
        }
    }

    /** Reopens Private DNS with the value that was configured before the optimizer touched anything. */
    fun beginPrivateDnsRollback(opened: Boolean) {
        val plan = _state.value.optimize.rollback
        if (!plan.canRestore) return
        val rollback = plan.previous ?: return
        if (!opened) {
            recordAction(ActionId.RESTORE_PRIVATE_DNS, ActionStatus.FAILED, rollback.hostname)
            _state.update { it.copy(optimize = it.optimize.copy(message = UiMessage.SETTINGS_UNAVAILABLE)) }
            return
        }
        recordAction(ActionId.RESTORE_PRIVATE_DNS, ActionStatus.SETTINGS_OPENED, rollback.hostname)
        _state.update {
            it.copy(
                optimize = it.optimize.copy(
                    pending = PendingSetting(
                        target = SettingTarget.PRIVATE_DNS,
                        actionId = ActionId.RESTORE_PRIVATE_DNS,
                        expectedHostname = rollback.hostname,
                    ),
                ),
            )
        }
    }

    /**
     * Starts the foreground-only stability monitor. One TCP handshake every few seconds, at most
     * [STABILITY_SAMPLES] of them: leaving the screen cancels the job, so nothing runs in the background.
     */
    fun startStabilityMonitor(restart: Boolean = true) {
        if (_state.value.stability.running) return
        // Re-entering the screen (e.g. after rotation) keeps the window it already measured.
        if (!restart && _state.value.stability.samples.isNotEmpty()) return
        val current = _state.value
        val endpoint = ProbePresets.byId(ProbePresets.STABILITY_TARGET_ID)
            ?: ProbePresets.presets.last()
        val timeout = ProbeTimeoutPolicy.timeoutMillis(current.latency?.summary?.medianMillis)
        val dataSaverEnabled = locator.systemNetwork.dataSaver() == DataSaverState.ENABLED
        stabilityFingerprint = NetworkFingerprint.of(locator.connectivity.snapshot())
        dropTracker = ConnectionDropTracker()
        _state.update {
            it.copy(
                stability = StabilityUiState(
                    running = true,
                    startedAtMillis = System.currentTimeMillis(),
                    targetHost = endpoint.host,
                ),
            )
        }
        stabilityJob = viewModelScope.launch {
            try {
                locator.stability.run(
                    endpoint = endpoint,
                    intervalMillis = STABILITY_INTERVAL_MS,
                    maxSamples = STABILITY_SAMPLES,
                    timeoutMillis = timeout,
                    currentNetwork = { locator.connectivity.snapshot() },
                ) { sample, snapshot ->
                    onStabilitySample(sample, snapshot, dataSaverEnabled)
                }
                _state.update { it.copy(stability = it.stability.copy(running = false)) }
            } catch (e: CancellationException) {
                _state.update { it.copy(stability = it.stability.copy(running = false)) }
                throw e
            } catch (e: Exception) {
                _state.update {
                    it.copy(stability = it.stability.copy(running = false), message = UiMessage.ERROR_GENERIC)
                }
            }
        }
    }

    fun stopStabilityMonitor() {
        stabilityJob?.cancel()
        stabilityJob = null
        _state.update { it.copy(stability = it.stability.copy(running = false)) }
    }

    private fun onStabilitySample(sample: ProbeSample, snapshot: NetworkSnapshot, dataSaverEnabled: Boolean) {
        val fingerprint = NetworkFingerprint.of(snapshot)
        if (stabilityFingerprint != null && stabilityFingerprint != fingerprint) {
            stabilityChanges += 1
        }
        stabilityFingerprint = fingerprint
        _state.update { state ->
            val samples = state.stability.samples + sample
            val assessment = StabilityClassifier.assess(samples, stabilityChanges)
            val context = state.optimize.context
            val validatedResolver = context?.let { ResolverRanker.recommended(it.resolverProbes) }
            val privateDnsUsesValidated = validatedResolver != null &&
                context.privateDns.hostname == validatedResolver.host
            val signalWeak = state.signal?.let {
                it.availability == SignalAvailability.AVAILABLE &&
                    it.quality in setOf(SignalQuality.WEAK, SignalQuality.VERY_WEAK)
            } ?: false
            state.copy(
                stability = state.stability.copy(
                    samples = samples,
                    assessment = assessment,
                    suggestions = StabilityAdvisor.suggest(
                        assessment = assessment,
                        metered = snapshot.metered,
                        dataSaverEnabled = dataSaverEnabled,
                        hasValidatedResolver = validatedResolver != null,
                        privateDnsUsesValidatedResolver = privateDnsUsesValidated,
                        signalWeak = signalWeak,
                    ),
                    networkChanges = stabilityChanges,
                ),
            )
        }
    }

    /** Recomputes the connection advisor from the latest snapshot, measurement and resolver probes. */
    fun refreshAdvisor() {
        _state.update { state ->
            val context = state.optimize.context
            state.copy(
                advisor = ConnectionAdvisor.assess(
                    ConnectionAdvisorInput(
                        network = state.network,
                        signal = state.signal,
                        privateDns = context?.privateDns,
                        resolverProbes = context?.resolverProbes ?: emptyList(),
                        latencyMedianMillis = context?.baseline?.latencyMedianMillis
                            ?: state.latency?.summary?.medianMillis,
                    ),
                ),
            )
        }
    }

    fun consumeOptimizerMessage() {
        _state.update { it.copy(optimize = it.optimize.copy(message = null)) }
    }

    private fun updateStep(step: AssessStep) {
        _state.update { it.copy(optimize = it.optimize.copy(step = step)) }
    }

    private fun recordAction(id: ActionId, status: ActionStatus, resolverHost: String? = null) {
        _state.update { state ->
            val kept = state.optimize.records.filterNot { it.id == id }
            state.copy(
                optimize = state.optimize.copy(
                    records = kept + ActionRecord(id, status, resolverHost, System.currentTimeMillis()),
                ),
            )
        }
    }

    private fun optimizerDnsHosts(raw: String): List<String> =
        DnsTargets.parse(raw).take(OPTIMIZER_DNS_HOSTS).ifEmpty { DnsTargets.defaults.take(OPTIMIZER_DNS_HOSTS) }

    private fun optimizerEndpoint(settings: AuroraSettings) =
        ProbePresets.resolve(settings.probePresetId, settings.customProbeHost) ?: ProbePresets.presets.first()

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
        const val OPTIMIZER_DNS_HOSTS = 2
        const val STABILITY_INTERVAL_MS = 3_000L
        const val STABILITY_SAMPLES = 20
        const val SPEED_REUSE_MILLIS = 15 * 60_000L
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
