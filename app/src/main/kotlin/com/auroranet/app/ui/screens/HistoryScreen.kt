package com.auroranet.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.auroranet.app.R
import com.auroranet.app.core.model.HistoryKind
import com.auroranet.app.core.model.HistoryMetricKeys
import com.auroranet.app.core.model.HistoryRecord
import com.auroranet.app.core.model.HistoryTagKeys
import com.auroranet.app.core.model.Transport
import com.auroranet.app.ui.AuroraUiState
import com.auroranet.app.ui.components.AuroraScreenHeader
import com.auroranet.app.ui.components.EmptyState
import com.auroranet.app.ui.components.GlassCard
import com.auroranet.app.ui.components.InfoNote
import com.auroranet.app.ui.components.Sparkline
import com.auroranet.app.ui.components.StatusPill
import com.auroranet.app.ui.formatDecimal
import com.auroranet.app.ui.formatKbps
import com.auroranet.app.ui.diagnosticCauseLabel
import com.auroranet.app.ui.formatTimestamp
import com.auroranet.app.ui.theme.AuroraTeal
import com.auroranet.app.ui.transportLabel

@Composable
fun HistoryScreen(
    state: AuroraUiState,
    onClear: () -> Unit,
) {
    var confirm by remember { mutableStateOf(false) }
    val latencySeries = state.history
        .filter { it.kind == HistoryKind.LATENCY }
        .sortedBy { it.timestampMillis }
        .mapNotNull { it.metrics[HistoryMetricKeys.MEDIAN_MS] }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            AuroraScreenHeader(
                eyebrow = stringResource(R.string.app_name).uppercase(),
                title = stringResource(R.string.history_title),
                subtitle = stringResource(R.string.history_subtitle),
                actions = {
                    IconButton(onClick = { confirm = true }) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = stringResource(R.string.history_clear),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
            )
        }

        if (latencySeries.size >= 2) {
            item {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = stringResource(R.string.history_trend_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = stringResource(R.string.history_trend_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(10.dp))
                    Sparkline(values = latencySeries, color = AuroraTeal)
                }
            }
        }

        if (state.history.isEmpty()) {
            item { EmptyState(stringResource(R.string.history_empty)) }
        } else {
            item {
                Text(
                    text = stringResource(R.string.history_count, state.history.size),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            items(state.history, key = { it.id }) { record ->
                HistoryRow(record)
            }
        }

        item { InfoNote(text = stringResource(R.string.history_local_note)) }
    }

    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text(stringResource(R.string.history_clear)) },
            text = { Text(stringResource(R.string.history_clear_confirm)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirm = false
                        onClear()
                    },
                ) { Text(stringResource(R.string.action_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { confirm = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
}

@Composable
private fun HistoryRow(record: HistoryRecord) {
    GlassCard(modifier = Modifier.fillMaxWidth(), contentPadding = 14) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            StatusPill(text = kindLabel(record.kind), color = AuroraTeal)
            Spacer(Modifier.width(8.dp))
            val transportTag = record.tags[HistoryTagKeys.TRANSPORT]
            if (transportTag != null) {
                val transport = runCatching { Transport.valueOf(transportTag) }.getOrNull()
                if (transport != null) {
                    Text(
                        text = transportLabel(transport),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(Modifier.weight(1f))
            Text(
                text = formatTimestamp(record.timestampMillis),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = recordSummary(record),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
        if (record.tags[HistoryTagKeys.VPN] == "true") {
            Spacer(Modifier.height(6.dp))
            StatusPill(text = stringResource(R.string.badge_vpn), color = AuroraTeal)
        }
    }
}

@Composable
private fun kindLabel(kind: HistoryKind): String = stringResource(
    when (kind) {
        HistoryKind.NETWORK -> R.string.history_kind_network
        HistoryKind.LATENCY -> R.string.history_kind_latency
        HistoryKind.DNS -> R.string.history_kind_dns
        HistoryKind.SPEED -> R.string.history_kind_speed
        HistoryKind.DIAGNOSTIC -> R.string.history_kind_diagnostic
    },
)

@Composable
private fun recordSummary(record: HistoryRecord): String {
    val metrics = record.metrics
    return when (record.kind) {
        HistoryKind.LATENCY -> stringResource(
            R.string.history_summary_latency,
            formatDecimal(metrics[HistoryMetricKeys.MEDIAN_MS], 0),
            formatDecimal(metrics[HistoryMetricKeys.P95_MS], 0),
            formatDecimal((metrics[HistoryMetricKeys.FAILURE_RATE] ?: 0.0) * 100, 0),
        )
        HistoryKind.DNS -> stringResource(
            R.string.history_summary_dns,
            formatDecimal(metrics[HistoryMetricKeys.MEDIAN_MS], 0),
            formatDecimal((metrics[HistoryMetricKeys.FAILURE_RATE] ?: 0.0) * 100, 0),
        )
        HistoryKind.SPEED -> stringResource(
            R.string.history_summary_speed,
            formatDecimal(metrics[HistoryMetricKeys.DOWNLOAD_MBPS], 1),
            formatDecimal(metrics[HistoryMetricKeys.UPLOAD_MBPS], 1),
        )
        HistoryKind.NETWORK -> stringResource(
            R.string.history_summary_network,
            formatKbps(metrics[HistoryMetricKeys.DOWNSTREAM_KBPS]?.toInt()),
            formatKbps(metrics[HistoryMetricKeys.UPSTREAM_KBPS]?.toInt()),
        )
        HistoryKind.DIAGNOSTIC -> stringResource(
            R.string.history_summary_diagnostic,
            formatDecimal(metrics[HistoryMetricKeys.STABILITY_SCORE], 0),
            diagnosticCauseLabel(record.tags[HistoryTagKeys.BOTTLENECK]),
        )
    }
}
