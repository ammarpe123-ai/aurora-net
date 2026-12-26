package com.auroranet.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Timeline
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.auroranet.app.R
import com.auroranet.app.core.model.ConnectionStatus
import com.auroranet.app.core.model.Insight
import com.auroranet.app.core.model.Transport
import com.auroranet.app.ui.AuroraUiState
import com.auroranet.app.ui.components.AuroraScreenHeader
import com.auroranet.app.ui.components.GlassCard
import com.auroranet.app.ui.components.InfoNote
import com.auroranet.app.ui.components.KeyValueRow
import com.auroranet.app.ui.components.MetricTile
import com.auroranet.app.ui.components.SectionHeader
import com.auroranet.app.ui.components.StatusPill
import com.auroranet.app.ui.components.severityColor
import com.auroranet.app.ui.formatDecimal
import com.auroranet.app.ui.formatKbps
import com.auroranet.app.ui.formatMbps
import com.auroranet.app.ui.insightTitle
import com.auroranet.app.ui.statusLabel
import com.auroranet.app.ui.transportLabel
import com.auroranet.app.ui.theme.AuroraTeal
import com.auroranet.app.ui.theme.AuroraViolet
import com.auroranet.app.ui.theme.StatusCaution
import com.auroranet.app.ui.theme.StatusPositive
import com.auroranet.app.ui.theme.StatusWarning

@Composable
fun DashboardScreen(
    state: AuroraUiState,
    onRefresh: () -> Unit,
    onOpenTests: () -> Unit,
    onOpenSpeed: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenInsights: () -> Unit,
    onOpenStability: () -> Unit,
    onOpenAdvisor: () -> Unit,
    onOpenHealth: () -> Unit,
    onOpenSmartDns: () -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            AuroraScreenHeader(
                eyebrow = stringResource(R.string.app_name).uppercase(),
                title = stringResource(R.string.dashboard_title),
                subtitle = stringResource(R.string.dashboard_subtitle),
                actions = {
                    IconButton(onClick = onOpenHistory) {
                        Icon(
                            imageVector = Icons.Rounded.History,
                            contentDescription = stringResource(R.string.history_title),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(onClick = onRefresh) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = stringResource(R.string.action_refresh),
                            tint = MaterialTheme.colorScheme.onBackground,
                        )
                    }
                },
            )
        }

        item { ConnectionHero(state) }

        item { QuickMetrics(state) }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ActionCard(
                    modifier = Modifier.weight(1f),
                    title = stringResource(R.string.health_title),
                    subtitle = stringResource(R.string.health_card_subtitle),
                    icon = { Icon(Icons.Rounded.Timeline, contentDescription = null, tint = AuroraTeal) },
                    onClick = onOpenHealth,
                )
                ActionCard(
                    modifier = Modifier.weight(1f),
                    title = stringResource(R.string.smart_dns_title),
                    subtitle = stringResource(R.string.smart_dns_card_subtitle),
                    icon = { Icon(Icons.Rounded.Lock, contentDescription = null, tint = AuroraViolet) },
                    onClick = onOpenSmartDns,
                )
            }
        }

        item {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                SectionHeader(
                    title = stringResource(R.string.insights_title),
                    subtitle = stringResource(R.string.insights_preview_subtitle),
                )
                Spacer(Modifier.height(10.dp))
                if (state.insights.isEmpty()) {
                    Text(
                        text = stringResource(R.string.insights_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    state.insights.take(2).forEach { insight ->
                        InsightLine(insight)
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = stringResource(R.string.action_see_all),
                    style = MaterialTheme.typography.labelLarge,
                    color = AuroraTeal,
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable(onClick = onOpenInsights)
                        .padding(horizontal = 4.dp, vertical = 6.dp),
                )
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ActionCard(
                    modifier = Modifier.weight(1f),
                    title = stringResource(R.string.tests_title),
                    subtitle = stringResource(R.string.tests_card_subtitle),
                    icon = { Icon(Icons.Rounded.Science, contentDescription = null, tint = AuroraTeal) },
                    onClick = onOpenTests,
                )
                ActionCard(
                    modifier = Modifier.weight(1f),
                    title = stringResource(R.string.speed_title),
                    subtitle = stringResource(R.string.speed_card_subtitle),
                    icon = { Icon(Icons.Rounded.Speed, contentDescription = null, tint = AuroraViolet) },
                    onClick = onOpenSpeed,
                )
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ActionCard(
                    modifier = Modifier.weight(1f),
                    title = stringResource(R.string.stability_title),
                    subtitle = stringResource(R.string.stability_card_subtitle),
                    icon = { Icon(Icons.Rounded.Timeline, contentDescription = null, tint = AuroraTeal) },
                    onClick = onOpenStability,
                )
                ActionCard(
                    modifier = Modifier.weight(1f),
                    title = stringResource(R.string.advisor_title),
                    subtitle = stringResource(R.string.advisor_card_subtitle),
                    icon = { Icon(Icons.Rounded.Explore, contentDescription = null, tint = AuroraViolet) },
                    onClick = onOpenAdvisor,
                )
            }
        }

        item {
            InfoNote(
                text = stringResource(R.string.dashboard_vpn_note),
            )
        }
    }
}

@Composable
private fun ConnectionHero(state: AuroraUiState) {
    val network = state.network
    val status = network?.status ?: ConnectionStatus.OFFLINE
    val statusColor = when (status) {
        ConnectionStatus.ONLINE -> StatusPositive
        ConnectionStatus.LIMITED, ConnectionStatus.NO_INTERNET -> StatusCaution
        ConnectionStatus.OFFLINE -> StatusWarning
    }
    GlassCard(modifier = Modifier.fillMaxWidth(), contentPadding = 20) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            StatusPill(text = statusLabel(status), color = statusColor)
            if (network?.vpnActive == true) {
                Spacer(Modifier.width(8.dp))
                StatusPill(text = stringResource(R.string.badge_vpn), color = AuroraViolet)
            }
            if (network?.metered == true) {
                Spacer(Modifier.width(8.dp))
                StatusPill(text = stringResource(R.string.badge_metered), color = StatusCaution)
            }
        }
        Spacer(Modifier.height(14.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                text = network?.let { transportLabel(it.transport) } ?: stringResource(R.string.transport_none),
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            val generation = network?.cellularGeneration
            if (generation != null) {
                Spacer(Modifier.width(8.dp))
                Text(
                    text = generation,
                    style = MaterialTheme.typography.labelLarge,
                    color = AuroraTeal,
                    modifier = Modifier.padding(bottom = 3.dp),
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = network?.let { networkStatusHint(it.transport, it.validated) }
                ?: stringResource(R.string.status_collecting),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(14.dp))
        KeyValueRow(
            label = stringResource(R.string.label_validated),
            value = when (network?.validated) {
                true -> stringResource(R.string.value_yes)
                false -> stringResource(R.string.value_no)
                null -> "—"
            },
        )
        KeyValueRow(
            label = stringResource(R.string.label_metered),
            value = when (network?.metered) {
                true -> stringResource(R.string.value_yes)
                false -> stringResource(R.string.value_no)
                null -> "—"
            },
        )
        KeyValueRow(
            label = stringResource(R.string.label_roaming),
            value = when (network?.roaming) {
                true -> stringResource(R.string.value_yes)
                false -> stringResource(R.string.value_no)
                null -> stringResource(R.string.value_unavailable)
            },
        )
        KeyValueRow(
            label = stringResource(R.string.label_link),
            value = "${formatKbps(network?.downstreamKbps)} ↓ · ${formatKbps(network?.upstreamKbps)} ↑",
        )
        if (network != null && network.vpnActive) {
            val underlyingLabels = network.underlyingTransports.map { transportLabel(it) }
            KeyValueRow(
                label = stringResource(R.string.label_underlying),
                value = if (underlyingLabels.isEmpty()) {
                    stringResource(R.string.value_unavailable)
                } else {
                    underlyingLabels.joinToString(" · ")
                },
            )
        }
        if (network != null && !network.connected) {
            Spacer(Modifier.height(8.dp))
            InfoNote(text = stringResource(R.string.dashboard_offline_hint), tone = StatusWarning)
        }
    }
}

@Composable
private fun networkStatusHint(transport: Transport, validated: Boolean): String = when {
    transport == Transport.WIFI -> stringResource(R.string.hint_wifi_active)
    transport == Transport.VPN -> stringResource(R.string.hint_vpn_active)
    !validated -> stringResource(R.string.hint_not_validated)
    else -> stringResource(R.string.hint_cellular_active)
}

@Composable
private fun QuickMetrics(state: AuroraUiState) {
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        SectionHeader(
            title = stringResource(R.string.metrics_title),
            subtitle = stringResource(R.string.metrics_subtitle),
        )
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            MetricTile(
                label = stringResource(R.string.metric_latency),
                value = formatDecimal(state.latency?.summary?.medianMillis, 0),
                unit = stringResource(R.string.unit_ms),
                modifier = Modifier.weight(1f),
            )
            MetricTile(
                label = stringResource(R.string.metric_jitter),
                value = formatDecimal(state.latency?.summary?.jitterMillis, 0),
                unit = stringResource(R.string.unit_ms),
                modifier = Modifier.weight(1f),
            )
            MetricTile(
                label = stringResource(R.string.metric_dns),
                value = formatDecimal(state.dns?.summary?.medianMillis, 0),
                unit = stringResource(R.string.unit_ms),
                modifier = Modifier.weight(1f),
            )
        }
        val downloadBits = state.speed?.download?.bitsPerSecond
        if (downloadBits != null) {
            Spacer(Modifier.height(12.dp))
            Text(
                text = stringResource(
                    R.string.metrics_last_speed,
                    formatMbps(downloadBits),
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun InsightLine(insight: Insight) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(severityColor(insight.severity)),
        )
        Spacer(Modifier.width(10.dp))
        Text(
            text = insightTitle(insight.type),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
private fun ActionCard(
    title: String,
    subtitle: String,
    icon: @Composable () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .clip(MaterialTheme.shapes.large)
            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.82f))
            .clickable(onClick = onClick)
            .padding(16.dp),
    ) {
        Column {
            icon()
            Spacer(Modifier.height(12.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
