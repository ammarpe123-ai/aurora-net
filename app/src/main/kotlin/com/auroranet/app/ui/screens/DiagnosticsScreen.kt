package com.auroranet.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import com.auroranet.app.R
import com.auroranet.app.core.model.AuroraSettings
import com.auroranet.app.core.model.LatencyReport
import com.auroranet.app.core.model.DnsReport
import com.auroranet.app.data.diagnostics.ProbePresets
import com.auroranet.app.ui.AuroraUiState
import com.auroranet.app.ui.Busy
import com.auroranet.app.ui.components.AuroraScreenHeader
import com.auroranet.app.ui.components.GlassCard
import com.auroranet.app.ui.components.GradientButton
import com.auroranet.app.ui.components.InfoNote
import com.auroranet.app.ui.components.KeyValueRow
import com.auroranet.app.ui.components.MetricTile
import com.auroranet.app.ui.components.ProgressStrip
import com.auroranet.app.ui.components.SampleBars
import com.auroranet.app.ui.components.SectionHeader
import com.auroranet.app.ui.formatDecimal
import com.auroranet.app.ui.formatPercent
import com.auroranet.app.ui.probeEndpointLabel
import com.auroranet.app.ui.probePresetLabel
import com.auroranet.app.ui.theme.AuroraTeal
import com.auroranet.app.ui.theme.StatusCaution
import com.auroranet.app.ui.theme.StatusWarning
import com.auroranet.app.ui.transportLabel

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DiagnosticsScreen(
    state: AuroraUiState,
    onRunLatency: (endpointId: String, customHost: String, samples: Int) -> Unit,
    onRunDns: (hostsRaw: String, samplesPerHost: Int) -> Unit,
    onCancel: () -> Unit,
    onOpenSpeed: () -> Unit,
    onPersistSettings: ((AuroraSettings) -> AuroraSettings) -> Unit,
) {
    var presetId by rememberSaveable { mutableStateOf(state.settings.probePresetId) }
    var customHost by rememberSaveable { mutableStateOf(state.settings.customProbeHost) }
    var samples by rememberSaveable { mutableIntStateOf(state.settings.sampleCount) }
    var dnsHosts by rememberSaveable { mutableStateOf(state.settings.dnsHostsRaw) }
    var initialized by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(state.settings) {
        if (!initialized) {
            presetId = state.settings.probePresetId
            customHost = state.settings.customProbeHost
            samples = state.settings.sampleCount
            dnsHosts = state.settings.dnsHostsRaw
            initialized = true
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            AuroraScreenHeader(
                eyebrow = stringResource(R.string.app_name).uppercase(),
                title = stringResource(R.string.tests_title),
                subtitle = stringResource(R.string.tests_subtitle),
            )
        }

        item {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                SectionHeader(
                    title = stringResource(R.string.latency_title),
                    subtitle = stringResource(R.string.latency_subtitle),
                )
                Spacer(Modifier.height(12.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    ProbePresets.presets.forEach { preset ->
                        FilterChip(
                            selected = presetId == preset.presetId,
                            onClick = {
                                presetId = preset.presetId ?: ProbePresets.DEFAULT_ID
                                onPersistSettings { it.copy(probePresetId = presetId) }
                            },
                            label = {
                                Text(
                                    text = probePresetLabel(preset.presetId ?: "", preset.label),
                                    style = MaterialTheme.typography.labelMedium,
                                )
                            },
                        )
                    }
                    FilterChip(
                        selected = presetId == ProbePresets.CUSTOM_ID,
                        onClick = {
                            presetId = ProbePresets.CUSTOM_ID
                            onPersistSettings { it.copy(probePresetId = ProbePresets.CUSTOM_ID) }
                        },
                        label = {
                            Text(
                                text = stringResource(R.string.latency_custom),
                                style = MaterialTheme.typography.labelMedium,
                            )
                        },
                    )
                }
                if (presetId == ProbePresets.CUSTOM_ID) {
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = customHost,
                        onValueChange = {
                            customHost = it
                            onPersistSettings { settings -> settings.copy(customProbeHost = it) }
                        },
                        label = { Text(stringResource(R.string.latency_custom_host)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Uri,
                            imeAction = ImeAction.Done,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = stringResource(R.string.latency_samples),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(
                        onClick = {
                            samples = (samples - 1).coerceAtLeast(AuroraSettings.MIN_SAMPLES)
                            onPersistSettings { it.copy(sampleCount = samples) }
                        },
                    ) {
                        Icon(Icons.Rounded.Remove, contentDescription = stringResource(R.string.action_decrease))
                    }
                    Text(
                        text = samples.toString(),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    IconButton(
                        onClick = {
                            samples = (samples + 1).coerceAtMost(AuroraSettings.MAX_SAMPLES)
                            onPersistSettings { it.copy(sampleCount = samples) }
                        },
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = stringResource(R.string.action_increase))
                    }
                }
                Spacer(Modifier.height(8.dp))
                if (state.busy == Busy.LATENCY) {
                    ProgressStrip(progress = state.progressPercent)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = stringResource(R.string.latency_running, state.progressDone, state.progressTotal),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                    GradientButton(text = stringResource(R.string.action_cancel), onClick = onCancel)
                } else {
                    GradientButton(
                        text = stringResource(R.string.latency_run),
                        enabled = state.busy == Busy.IDLE,
                        onClick = { onRunLatency(presetId, customHost, samples) },
                    )
                }

                val report = state.latency
                if (report != null) {
                    Spacer(Modifier.height(16.dp))
                    LatencyResults(report)
                }
            }
        }

        item {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                SectionHeader(
                    title = stringResource(R.string.dns_title),
                    subtitle = stringResource(R.string.dns_subtitle),
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = dnsHosts,
                    onValueChange = {
                        dnsHosts = it
                        onPersistSettings { settings -> settings.copy(dnsHostsRaw = it) }
                    },
                    label = { Text(stringResource(R.string.dns_hosts)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Uri,
                        imeAction = ImeAction.Done,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(12.dp))
                if (state.busy == Busy.DNS) {
                    ProgressStrip(progress = state.progressPercent)
                    Spacer(Modifier.height(8.dp))
                    GradientButton(text = stringResource(R.string.action_cancel), onClick = onCancel)
                } else {
                    GradientButton(
                        text = stringResource(R.string.dns_run),
                        enabled = state.busy == Busy.IDLE,
                        onClick = { onRunDns(dnsHosts, samples.coerceAtMost(3)) },
                    )
                }
                val report = state.dns
                if (report != null) {
                    Spacer(Modifier.height(16.dp))
                    DnsResults(report)
                }
                Spacer(Modifier.height(12.dp))
                InfoNote(text = stringResource(R.string.dns_note))
            }
        }

        item {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                SectionHeader(
                    title = stringResource(R.string.speed_title),
                    subtitle = stringResource(R.string.speed_card_subtitle),
                    trailing = {
                        Icon(Icons.Rounded.Speed, contentDescription = null, tint = AuroraTeal)
                    },
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text = stringResource(R.string.speed_promo_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                GradientButton(text = stringResource(R.string.speed_open), onClick = onOpenSpeed)
            }
        }

        item { InfoNote(text = stringResource(R.string.latency_note), tone = StatusCaution) }
    }
}

@Composable
private fun LatencyResults(report: LatencyReport) {
    val summary = report.summary
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        MetricTile(
            label = stringResource(R.string.metric_median),
            value = formatDecimal(summary.medianMillis, 0),
            unit = stringResource(R.string.unit_ms),
            modifier = Modifier.weight(1f),
        )
        MetricTile(
            label = stringResource(R.string.metric_p95),
            value = formatDecimal(summary.p95Millis, 0),
            unit = stringResource(R.string.unit_ms),
            modifier = Modifier.weight(1f),
        )
        MetricTile(
            label = stringResource(R.string.metric_jitter),
            value = formatDecimal(summary.jitterMillis, 0),
            unit = stringResource(R.string.unit_ms),
            modifier = Modifier.weight(1f),
        )
    }
    Spacer(Modifier.height(12.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        MetricTile(
            label = stringResource(R.string.metric_failure_rate),
            value = formatPercent(summary.failureRate, 0),
            caption = stringResource(R.string.latency_failures_caption, summary.failures, summary.attempts),
            modifier = Modifier.weight(1f),
        )
        MetricTile(
            label = stringResource(R.string.metric_range),
            value = formatDecimal(summary.minMillis, 0) + "–" + formatDecimal(summary.maxMillis, 0),
            unit = stringResource(R.string.unit_ms),
            modifier = Modifier.weight(1f),
        )
    }
    Spacer(Modifier.height(14.dp))
    SampleBars(
        values = report.samples.map { it.rttMillis },
        modifier = Modifier.fillMaxWidth(),
    )
    Spacer(Modifier.height(10.dp))
    KeyValueRow(
        label = stringResource(R.string.latency_endpoint),
        value = probeEndpointLabel(report.endpoint.host, report.endpoint.presetId),
    )
    KeyValueRow(
        label = stringResource(R.string.latency_method),
        value = report.endpoint.method.name,
    )
    KeyValueRow(
        label = stringResource(R.string.label_context),
        value = transportLabel(report.transport) + " · " +
            if (report.vpnActive) stringResource(R.string.badge_vpn) else stringResource(R.string.value_direct),
    )
    val failures = report.samples.filterNot { it.success }
    if (failures.isNotEmpty()) {
        Spacer(Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.latency_error_hint, failures.first().error ?: "—"),
            style = MaterialTheme.typography.bodySmall,
            color = StatusWarning,
        )
    }
}

@Composable
private fun DnsResults(report: DnsReport) {
    val summary = report.summary
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        MetricTile(
            label = stringResource(R.string.metric_median),
            value = formatDecimal(summary.medianMillis, 0),
            unit = stringResource(R.string.unit_ms),
            modifier = Modifier.weight(1f),
        )
        MetricTile(
            label = stringResource(R.string.metric_p95),
            value = formatDecimal(summary.p95Millis, 0),
            unit = stringResource(R.string.unit_ms),
            modifier = Modifier.weight(1f),
        )
        MetricTile(
            label = stringResource(R.string.metric_failures),
            value = summary.failures.toString(),
            caption = stringResource(R.string.dns_queries_caption, summary.queries),
            modifier = Modifier.weight(1f),
        )
    }
    Spacer(Modifier.height(10.dp))
    KeyValueRow(label = stringResource(R.string.dns_resolver), value = report.resolverLabel)
    KeyValueRow(
        label = stringResource(R.string.label_context),
        value = transportLabel(report.transport) + " · " +
            if (report.vpnActive) stringResource(R.string.badge_vpn) else stringResource(R.string.value_direct),
    )
}
