package com.auroranet.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import com.auroranet.app.R
import com.auroranet.app.core.model.AuroraSettings
import com.auroranet.app.core.model.SpeedTestReport
import com.auroranet.app.core.model.TransferDirection
import com.auroranet.app.core.validation.EndpointValidator
import com.auroranet.app.core.validation.UrlValidation
import com.auroranet.app.ui.AuroraUiState
import com.auroranet.app.ui.Busy
import com.auroranet.app.ui.components.AuroraScreenHeader
import com.auroranet.app.ui.components.GlassCard
import com.auroranet.app.ui.components.GradientButton
import com.auroranet.app.ui.components.InfoNote
import com.auroranet.app.ui.components.KeyValueRow
import com.auroranet.app.ui.components.MetricTile
import com.auroranet.app.ui.components.ProgressStrip
import com.auroranet.app.ui.components.SectionHeader
import com.auroranet.app.ui.components.StatusPill
import com.auroranet.app.ui.formatBytes
import com.auroranet.app.ui.formatDecimal
import com.auroranet.app.ui.formatMbps
import com.auroranet.app.ui.formatTimestamp
import com.auroranet.app.ui.stopReasonLabel
import com.auroranet.app.ui.theme.AuroraTeal
import com.auroranet.app.ui.theme.StatusCaution
import com.auroranet.app.ui.theme.StatusPositive
import com.auroranet.app.ui.transportLabel

@Composable
fun SpeedTestScreen(
    state: AuroraUiState,
    onBack: () -> Unit,
    onRun: (downloadUrl: String, uploadUrl: String, maxMb: Int, maxSeconds: Int, consent: Boolean) -> Unit,
    onCancel: () -> Unit,
    onPersistSettings: ((AuroraSettings) -> AuroraSettings) -> Unit,
) {
    var downloadUrl by rememberSaveable { mutableStateOf(state.settings.speedDownloadUrl) }
    var uploadUrl by rememberSaveable { mutableStateOf(state.settings.speedUploadUrl) }
    var maxMb by rememberSaveable { mutableIntStateOf(state.settings.speedMaxMegabytes) }
    var maxSeconds by rememberSaveable { mutableIntStateOf(state.settings.speedMaxSeconds) }
    var consent by rememberSaveable { mutableStateOf(state.settings.speedConsent) }
    var initialized by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(state.settings) {
        if (!initialized) {
            downloadUrl = state.settings.speedDownloadUrl
            uploadUrl = state.settings.speedUploadUrl
            maxMb = state.settings.speedMaxMegabytes
            maxSeconds = state.settings.speedMaxSeconds
            consent = state.settings.speedConsent
            initialized = true
        }
    }

    val validation = if (downloadUrl.isBlank()) null else EndpointValidator.validateHttps(downloadUrl)
    val canRun = consent && validation is UrlValidation.Valid && state.busy == Busy.IDLE

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            AuroraScreenHeader(
                eyebrow = stringResource(R.string.app_name).uppercase(),
                title = stringResource(R.string.speed_title),
                subtitle = stringResource(R.string.speed_subtitle),
                actions = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.action_back),
                            tint = MaterialTheme.colorScheme.onBackground,
                        )
                    }
                },
            )
        }

        item {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.speed_consent_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = stringResource(R.string.speed_consent_body),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = consent,
                        onCheckedChange = {
                            consent = it
                            onPersistSettings { settings -> settings.copy(speedConsent = it) }
                        },
                    )
                }
            }
        }

        item {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                SectionHeader(title = stringResource(R.string.speed_endpoint_title))
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = downloadUrl,
                    onValueChange = {
                        downloadUrl = it
                        onPersistSettings { settings -> settings.copy(speedDownloadUrl = it) }
                    },
                    label = { Text(stringResource(R.string.speed_download_url)) },
                    singleLine = true,
                    isError = validation is UrlValidation.Invalid,
                    supportingText = {
                        val hint = when (validation) {
                            is UrlValidation.Invalid -> when (validation.reason) {
                                UrlValidation.Reason.NOT_HTTPS -> stringResource(R.string.speed_error_https)
                                UrlValidation.Reason.EMPTY -> stringResource(R.string.speed_error_empty)
                                UrlValidation.Reason.EMBEDDED_CREDENTIALS -> stringResource(R.string.speed_error_credentials)
                                UrlValidation.Reason.MISSING_HOST -> stringResource(R.string.speed_error_malformed)
                                UrlValidation.Reason.MALFORMED -> stringResource(R.string.speed_error_malformed)
                            }
                            else -> stringResource(R.string.speed_url_hint)
                        }
                        Text(hint)
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = uploadUrl,
                    onValueChange = {
                        uploadUrl = it
                        onPersistSettings { settings -> settings.copy(speedUploadUrl = it) }
                    },
                    label = { Text(stringResource(R.string.speed_upload_url)) },
                    singleLine = true,
                    supportingText = { Text(stringResource(R.string.speed_upload_hint)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(14.dp))
                CapStepper(
                    label = stringResource(R.string.speed_max_mb),
                    value = maxMb,
                    unit = stringResource(R.string.unit_mb),
                    onChange = {
                        maxMb = it.coerceIn(AuroraSettings.MIN_SPEED_MB, AuroraSettings.MAX_SPEED_MB)
                        onPersistSettings { settings -> settings.copy(speedMaxMegabytes = maxMb) }
                    },
                )
                Spacer(Modifier.height(6.dp))
                CapStepper(
                    label = stringResource(R.string.speed_max_seconds),
                    value = maxSeconds,
                    unit = stringResource(R.string.unit_seconds),
                    step = 5,
                    onChange = {
                        maxSeconds = it.coerceIn(AuroraSettings.MIN_SPEED_SECONDS, AuroraSettings.MAX_SPEED_SECONDS)
                        onPersistSettings { settings -> settings.copy(speedMaxSeconds = maxSeconds) }
                    },
                )
                Spacer(Modifier.height(14.dp))
                if (state.busy == Busy.SPEED_DOWNLOAD || state.busy == Busy.SPEED_UPLOAD) {
                    ProgressStrip(progress = state.progressPercent)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = if (state.busy == Busy.SPEED_DOWNLOAD) {
                            stringResource(R.string.speed_running_download)
                        } else {
                            stringResource(R.string.speed_running_upload)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                    GradientButton(text = stringResource(R.string.action_cancel), onClick = onCancel)
                } else {
                    GradientButton(
                        text = stringResource(R.string.speed_run),
                        enabled = canRun,
                        onClick = { onRun(downloadUrl, uploadUrl, maxMb, maxSeconds, consent) },
                    )
                    if (!consent) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = stringResource(R.string.speed_need_consent),
                            style = MaterialTheme.typography.bodySmall,
                            color = StatusCaution,
                        )
                    }
                }
                val report = state.speed
                if (report != null) {
                    Spacer(Modifier.height(16.dp))
                    SpeedResults(report)
                }
            }
        }

        if (state.network?.metered == true) {
            item {
                InfoNote(
                    text = stringResource(
                        R.string.speed_budget_note,
                        formatBytes(state.probeUsage.bytes),
                        if (state.settings.dailyProbeBudgetMb <= 0) {
                            stringResource(R.string.budget_unlimited)
                        } else {
                            stringResource(R.string.settings_probe_budget_value, state.settings.dailyProbeBudgetMb)
                        },
                    ),
                    tone = StatusCaution,
                )
            }
        }
        item { InfoNote(text = stringResource(R.string.speed_no_default_note), tone = StatusCaution) }
        item { InfoNote(text = stringResource(R.string.speed_method_note)) }
    }
}

@Composable
private fun CapStepper(
    label: String,
    value: Int,
    unit: String,
    step: Int = 1,
    onChange: (Int) -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        IconButton(onClick = { onChange(value - step) }) {
            Icon(Icons.Rounded.Remove, contentDescription = stringResource(R.string.action_decrease))
        }
        Text(
            text = "$value $unit",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        IconButton(onClick = { onChange(value + step) }) {
            Icon(Icons.Rounded.Add, contentDescription = stringResource(R.string.action_increase))
        }
    }
}

@Composable
private fun SpeedResults(report: SpeedTestReport) {
    val download = report.download
    val upload = report.upload
    if (download != null && download.direction == TransferDirection.DOWNLOAD) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MetricTile(
                label = stringResource(R.string.speed_download),
                value = formatMbps(download.bitsPerSecond),
                unit = stringResource(R.string.unit_mbps),
                modifier = Modifier.weight(1f),
            )
            MetricTile(
                label = stringResource(R.string.speed_upload),
                value = formatMbps(upload?.bitsPerSecond),
                unit = stringResource(R.string.unit_mbps),
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(Modifier.height(10.dp))
        KeyValueRow(
            label = stringResource(R.string.speed_bytes),
            value = formatBytes(download.bytes),
        )
        KeyValueRow(
            label = stringResource(R.string.speed_duration),
            value = formatDecimal(download.durationMillis / 1000.0, 1) + " " + stringResource(R.string.unit_seconds),
        )
        KeyValueRow(
            label = stringResource(R.string.speed_stop_reason),
            value = stopReasonLabel(download.stopReason),
        )
        if (download.error != null) {
            KeyValueRow(label = stringResource(R.string.speed_error), value = download.error)
        }
        KeyValueRow(
            label = stringResource(R.string.speed_timestamp),
            value = formatTimestamp(report.timestampMillis),
        )
        KeyValueRow(
            label = stringResource(R.string.label_context),
            value = transportLabel(report.transport) + " · " +
                if (report.vpnActive) stringResource(R.string.badge_vpn) else stringResource(R.string.value_direct),
        )
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatusPill(
                text = if (report.metered) stringResource(R.string.badge_metered) else stringResource(R.string.value_unmetered),
                color = if (report.metered) StatusCaution else StatusPositive,
            )
            if (report.vpnActive) {
                StatusPill(text = stringResource(R.string.badge_vpn), color = AuroraTeal)
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.speed_result_caveat),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    } else {
        Text(
            text = stringResource(R.string.speed_no_result),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
