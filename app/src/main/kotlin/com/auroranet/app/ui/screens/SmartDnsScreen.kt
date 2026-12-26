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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.auroranet.app.R
import com.auroranet.app.core.smartdns.SmartDnsBlocker
import com.auroranet.app.core.smartdns.SmartDnsConnection
import com.auroranet.app.core.smartdns.SmartDnsResolverOption
import com.auroranet.app.ui.AuroraUiState
import com.auroranet.app.ui.components.AuroraScreenHeader
import com.auroranet.app.ui.components.EmptyState
import com.auroranet.app.ui.components.GlassCard
import com.auroranet.app.ui.components.GradientButton
import com.auroranet.app.ui.components.InfoNote
import com.auroranet.app.ui.components.KeyValueRow
import com.auroranet.app.ui.components.SectionHeader
import com.auroranet.app.ui.components.StatusPill
import com.auroranet.app.ui.formatDecimal
import com.auroranet.app.ui.formatPercent
import com.auroranet.app.ui.formatTimestamp
import com.auroranet.app.ui.resolverProviderLabel
import com.auroranet.app.ui.smartDnsBlockerText
import com.auroranet.app.ui.smartDnsErrorText
import com.auroranet.app.ui.smartDnsStateLabel
import com.auroranet.app.ui.theme.AuroraTeal
import com.auroranet.app.ui.theme.StatusCaution
import com.auroranet.app.ui.theme.StatusPositive
import com.auroranet.app.ui.theme.StatusWarning

@Composable
fun SmartDnsScreen(
    state: AuroraUiState,
    onSelect: (String) -> Unit,
    onSelectAutomatic: () -> Unit,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
    onOpenOptimizer: () -> Unit,
) {
    val smart = state.smartDns
    val baselineMillis = state.optimize.context?.baseline?.dnsMedianMillis
    val statusColor = when {
        smart.error != null -> StatusWarning
        smart.connected -> StatusPositive
        smart.connection == SmartDnsConnection.CONNECTING ||
            smart.connection == SmartDnsConnection.PREPARING -> StatusCaution
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            AuroraScreenHeader(
                eyebrow = stringResource(R.string.app_name).uppercase(),
                title = stringResource(R.string.smart_dns_title),
                subtitle = stringResource(R.string.smart_dns_subtitle),
            )
        }

        item {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    StatusPill(
                        text = smartDnsStateLabel(smart.connection),
                        color = statusColor,
                        dot = true,
                    )
                    if (smart.connected) {
                        Spacer(Modifier.width(8.dp))
                        StatusPill(
                            text = if (smart.upstreamHealthy) {
                                stringResource(R.string.smart_dns_upstream_ok)
                            } else {
                                stringResource(R.string.smart_dns_upstream_failing)
                            },
                            color = if (smart.upstreamHealthy) StatusPositive else StatusWarning,
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                KeyValueRow(
                    label = stringResource(R.string.smart_dns_selected),
                    value = smart.selected?.host ?: "—",
                )
                KeyValueRow(
                    label = stringResource(R.string.smart_dns_mode),
                    value = if (smart.automatic) {
                        stringResource(R.string.smart_dns_mode_auto)
                    } else {
                        stringResource(R.string.smart_dns_mode_manual)
                    },
                )
                KeyValueRow(
                    label = stringResource(R.string.smart_dns_protocol),
                    value = stringResource(R.string.smart_dns_protocol_dot),
                )
                KeyValueRow(
                    label = stringResource(R.string.smart_dns_state),
                    value = smartDnsStateLabel(smart.connection),
                )
                if (smart.connected) {
                    KeyValueRow(
                        label = stringResource(R.string.smart_dns_queries),
                        value = smart.queries.toString(),
                    )
                    KeyValueRow(
                        label = stringResource(R.string.smart_dns_failures),
                        value = smart.failures.toString(),
                    )
                    smart.connectedSinceMillis?.let {
                        KeyValueRow(
                            label = stringResource(R.string.smart_dns_since),
                            value = formatTimestamp(it),
                        )
                    }
                    if (!smart.networkAvailable) {
                        Spacer(Modifier.height(6.dp))
                        InfoNote(text = stringResource(R.string.smart_dns_error_network_lost))
                    }
                }

                smart.error?.let { error ->
                    Spacer(Modifier.height(8.dp))
                    InfoNote(text = smartDnsErrorText(error))
                }
                smart.blocker?.let { blocker ->
                    Spacer(Modifier.height(8.dp))
                    InfoNote(text = smartDnsBlockerText(blocker))
                    if (blocker == SmartDnsBlocker.NO_RESOLVER) {
                        Spacer(Modifier.height(6.dp))
                        OutlinedButton(onClick = onOpenOptimizer, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.smart_dns_open_optimizer))
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))
                if (smart.active) {
                    OutlinedButton(onClick = onDisconnect, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.smart_dns_disconnect))
                    }
                } else {
                    GradientButton(
                        text = stringResource(R.string.smart_dns_connect),
                        onClick = onConnect,
                        enabled = smart.selected != null && smart.blocker == null && !smart.starting,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (smart.starting) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = stringResource(R.string.smart_dns_starting),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        item {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                SectionHeader(
                    title = stringResource(R.string.smart_dns_select_title),
                    subtitle = stringResource(R.string.smart_dns_select_body),
                )
                Spacer(Modifier.height(10.dp))
                KeyValueRow(
                    label = stringResource(R.string.smart_dns_baseline),
                    value = baselineMillis?.let { "${formatDecimal(it, 0)} ms" }
                        ?: stringResource(R.string.value_unavailable),
                )
                Spacer(Modifier.height(6.dp))
                if (smart.options.isEmpty()) {
                    EmptyState(
                        text = stringResource(R.string.smart_dns_no_validated),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(onClick = onOpenOptimizer, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.smart_dns_open_optimizer))
                    }
                } else {
                    AutomaticRow(
                        selected = smart.automatic,
                        enabled = !smart.active,
                        onSelect = onSelectAutomatic,
                    )
                    Spacer(Modifier.height(8.dp))
                    smart.options.forEach { option ->
                        ResolverRow(
                            option = option,
                            selected = !smart.automatic && option.host == smart.selected?.host,
                            highlighted = smart.automatic && option.host == smart.selected?.host,
                            enabled = !smart.active,
                            onSelect = { onSelect(option.host) },
                        )
                        Spacer(Modifier.height(8.dp))
                    }
                }
            }
        }

        item {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                SectionHeader(title = stringResource(R.string.smart_dns_consent_title))
                Spacer(Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.smart_dns_consent_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.smart_dns_requires_consent),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (smart.connected) {
                    Spacer(Modifier.height(8.dp))
                    InfoNote(text = stringResource(R.string.smart_dns_connected_note))
                }
            }
        }

        item {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                SectionHeader(title = stringResource(R.string.health_limits_title))
                Spacer(Modifier.height(8.dp))
                listOf(
                    R.string.smart_dns_not_a_general_vpn,
                    R.string.smart_dns_limit_dns_only,
                    R.string.smart_dns_route_note,
                    R.string.smart_dns_ipv6_note,
                    R.string.smart_dns_limit_tcp,
                    R.string.smart_dns_limit_one_vpn,
                    R.string.smart_dns_limit_no_speed,
                    R.string.smart_dns_private_dns_note,
                ).forEach { text ->
                    Text(
                        text = "· ${stringResource(text)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(5.dp))
                }
            }
        }
    }
}

@Composable
private fun AutomaticRow(
    selected: Boolean,
    enabled: Boolean,
    onSelect: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .selectable(
                selected = selected,
                enabled = enabled,
                role = Role.RadioButton,
                onClick = onSelect,
            )
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null, enabled = enabled)
        Spacer(Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.smart_dns_automatic),
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = stringResource(R.string.smart_dns_automatic_body),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (selected) {
            Text(
                text = "\u2713",
                style = MaterialTheme.typography.titleMedium,
                color = AuroraTeal,
                modifier = Modifier.padding(start = 6.dp),
            )
        }
    }
}

@Composable
private fun ResolverRow(
    option: SmartDnsResolverOption,
    selected: Boolean,
    highlighted: Boolean,
    enabled: Boolean,
    onSelect: () -> Unit,
) {
    val color = if (selected || highlighted) AuroraTeal else MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .selectable(
                selected = selected,
                enabled = enabled,
                role = Role.RadioButton,
                onClick = onSelect,
            )
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null, enabled = enabled)
        Spacer(Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = resolverProviderLabel(option.providerId),
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (selected || highlighted) FontWeight.SemiBold else FontWeight.Normal,
                color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = option.host,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = "${stringResource(R.string.smart_dns_measured)}: " +
                    "${formatDecimal(option.rttMillis, 0)} ms" +
                    " \u00b7 " + stringResource(R.string.smart_dns_success) + ": " +
                    formatPercent(option.successRate, 0),
                style = MaterialTheme.typography.bodySmall,
                color = color,
            )
            Text(
                text = stringResource(
                    if (option.available) R.string.smart_dns_available else R.string.smart_dns_unavailable,
                ),
                style = MaterialTheme.typography.bodySmall,
                color = if (option.available) StatusPositive else StatusWarning,
            )
        }
        if (highlighted) {
            Text(
                text = stringResource(R.string.smart_dns_auto_badge),
                style = MaterialTheme.typography.labelSmall,
                color = AuroraTeal,
                modifier = Modifier.padding(start = 6.dp),
            )
        } else if (selected) {
            Text(
                text = "\u2713",
                style = MaterialTheme.typography.titleMedium,
                color = AuroraTeal,
                modifier = Modifier.padding(start = 6.dp),
            )
        }
    }
}
