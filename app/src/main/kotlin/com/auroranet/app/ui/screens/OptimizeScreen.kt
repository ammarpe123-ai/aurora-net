package com.auroranet.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.auroranet.app.R
import com.auroranet.app.core.model.ConnectionStatus
import com.auroranet.app.core.optimizer.Capability
import com.auroranet.app.core.optimizer.LimitNote
import com.auroranet.app.core.optimizer.MetricKind
import com.auroranet.app.core.optimizer.OptimizerContext
import com.auroranet.app.core.optimizer.OutcomeVerdict
import com.auroranet.app.core.optimizer.RecommendedAction
import com.auroranet.app.core.optimizer.ResolverProbe
import com.auroranet.app.core.optimizer.ResolverRanker
import com.auroranet.app.core.optimizer.SettingTarget
import com.auroranet.app.ui.ActionStatus
import com.auroranet.app.ui.AuroraUiState
import com.auroranet.app.ui.OptimizePhase
import com.auroranet.app.ui.OptimizerVerification
import com.auroranet.app.ui.actionBody
import com.auroranet.app.ui.actionStatusLabel
import com.auroranet.app.ui.actionSteps
import com.auroranet.app.ui.actionTitle
import com.auroranet.app.ui.assessStepLabel
import com.auroranet.app.ui.capabilityLabel
import com.auroranet.app.ui.components.AuroraScreenHeader
import com.auroranet.app.ui.components.GlassCard
import com.auroranet.app.ui.components.GradientButton
import com.auroranet.app.ui.components.InfoNote
import com.auroranet.app.ui.components.KeyValueRow
import com.auroranet.app.ui.components.SectionHeader
import com.auroranet.app.ui.components.StatusPill
import com.auroranet.app.ui.formatDecimal
import com.auroranet.app.ui.formatPercent
import com.auroranet.app.ui.limitNoteText
import com.auroranet.app.ui.metricKindLabel
import com.auroranet.app.ui.outcomeNarrativeLabel
import com.auroranet.app.ui.resolverVerdictLabel
import com.auroranet.app.ui.privateDnsModeLabel
import com.auroranet.app.ui.resolverProviderLabel
import com.auroranet.app.ui.statusLabel
import com.auroranet.app.ui.theme.AuroraTeal
import com.auroranet.app.ui.theme.AuroraViolet
import com.auroranet.app.ui.theme.StatusCaution
import com.auroranet.app.ui.theme.StatusPositive
import com.auroranet.app.ui.theme.StatusWarning
import com.auroranet.app.ui.verdictLabel

/**
 * The primary screen: one button that measures the mobile path, proves which DNS provider works here,
 * and hands the user the exact Android setting. Everything that was applied, suggested, measured or is
 * impossible is labelled as such.
 */
@Composable
fun OptimizeScreen(
    state: AuroraUiState,
    onOptimize: () -> Unit,
    onApplyAction: (RecommendedAction) -> Unit,
    onVerify: () -> Unit,
    onUndo: () -> Unit,
    onProbeAgain: () -> Unit,
    onDismissOnboarding: () -> Unit,
) {
    val optimize = state.optimize
    val context = optimize.context

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            AuroraScreenHeader(
                eyebrow = stringResource(R.string.app_name).uppercase(),
                title = stringResource(R.string.optimize_title),
                subtitle = stringResource(R.string.optimize_subtitle),
            )
        }

        if (!state.settings.onboardingSeen) {
            item {
                OnboardingCard(onDismiss = onDismissOnboarding)
            }
        }

        item {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                GradientButton(
                    text = if (optimize.phase == OptimizePhase.IDLE) {
                        stringResource(R.string.optimize_now)
                    } else {
                        stringResource(R.string.optimize_again)
                    },
                    enabled = !optimize.running,
                    icon = {
                        Icon(
                            imageVector = if (optimize.phase == OptimizePhase.IDLE) {
                                Icons.Rounded.Bolt
                            } else {
                                Icons.Rounded.Refresh
                            },
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(18.dp),
                        )
                    },
                    onClick = onOptimize,
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text = stringResource(R.string.optimize_cta_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (optimize.running) {
                    Spacer(Modifier.height(14.dp))
                    val step = optimize.step
                    Text(
                        text = step?.let { assessStepLabel(it) } ?: stringResource(R.string.status_collecting),
                        style = MaterialTheme.typography.bodyMedium,
                        color = AuroraTeal,
                    )
                    Spacer(Modifier.height(8.dp))
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
                if (optimize.phase == OptimizePhase.FAILED) {
                    Spacer(Modifier.height(12.dp))
                    InfoNote(text = stringResource(R.string.optimize_phase_failed), tone = StatusWarning)
                }
            }
        }

        if (context != null) {
            item { MeasurementCard(context) }
            if (context.resolverProbes.isNotEmpty()) {
                item {
                    ResolverRankingCard(
                        context = context,
                        probesReused = optimize.probesReused,
                        cacheHits = state.dnsCache?.hits,
                        cacheLookups = state.dnsCache?.lookups,
                        onProbeAgain = onProbeAgain,
                    )
                }
            }
        }

        val plan = optimize.plan
        if (plan != null) {
            item {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    SectionHeader(
                        title = stringResource(R.string.optimize_action_title),
                        subtitle = stringResource(R.string.capability_legend),
                    )
                }
            }
            items(plan.actions) { action ->
                ActionCard(
                    action = action,
                    status = optimize.recordFor(action.id)?.status,
                    onApply = { onApplyAction(action) },
                )
            }
            item {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    SectionHeader(title = stringResource(R.string.optimize_before_after_title))
                    Spacer(Modifier.height(8.dp))
                    if (optimize.verification != null) {
                        VerificationBlock(optimize.verification)
                    } else {
                        Text(
                            text = stringResource(R.string.optimize_settings_note),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    OutlinedButton(
                        onClick = onVerify,
                        enabled = !optimize.running,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(stringResource(R.string.optimize_verify))
                    }
                }
            }
            if (optimize.canRollback) {
                item {
                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                        SectionHeader(title = stringResource(R.string.optimize_undo))
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = stringResource(R.string.optimize_undo_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(6.dp))
                        optimize.rollback.previous?.let { previous ->
                            KeyValueRow(
                                label = stringResource(R.string.optimize_previous_private_dns),
                                value = privateDnsModeLabel(previous.mode, previous.specifier),
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        OutlinedButton(onClick = onUndo, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.optimize_open_settings))
                        }
                    }
                }
            }
            item {
                LimitsCard(plan.limits)
            }
        }
    }
}

@Composable
private fun OnboardingCard(onDismiss: () -> Unit) {
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = stringResource(R.string.optimize_onboarding_title),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = stringResource(R.string.optimize_onboarding_body),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(10.dp))
        OutlinedButton(onClick = onDismiss) {
            Text(stringResource(R.string.optimize_onboarding_dismiss))
        }
    }
}

@Composable
private fun MeasurementCard(context: OptimizerContext) {
    val network = context.network
    val status = network?.status ?: ConnectionStatus.OFFLINE
    val statusColor = when (status) {
        ConnectionStatus.ONLINE -> StatusPositive
        ConnectionStatus.LIMITED, ConnectionStatus.NO_INTERNET -> StatusCaution
        ConnectionStatus.OFFLINE -> StatusWarning
    }
    val best = context.resolverProbes
        .filter { it.reachable && it.rttMillis != null }
        .minByOrNull { it.rttMillis ?: Double.MAX_VALUE }

    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            StatusPill(text = statusLabel(status), color = statusColor)
            if (network?.vpnActive == true) {
                Spacer(Modifier.width(8.dp))
                StatusPill(text = stringResource(R.string.badge_vpn), color = AuroraViolet)
            }
        }
        Spacer(Modifier.height(10.dp))
        SectionHeader(title = stringResource(R.string.optimize_summary_title))
        Spacer(Modifier.height(6.dp))
        KeyValueRow(
            label = stringResource(R.string.optimize_measured_dns),
            value = metricMillis(context.baseline.dnsMedianMillis),
        )
        KeyValueRow(
            label = stringResource(R.string.optimize_measured_latency),
            value = metricMillis(context.baseline.latencyMedianMillis),
        )
        KeyValueRow(
            label = stringResource(R.string.optimize_measured_failures),
            value = formatPercent(context.baseline.latencyFailureRate, 0),
        )
        KeyValueRow(
            label = stringResource(R.string.optimize_current_private_dns),
            value = privateDnsModeLabel(context.privateDns.mode, context.privateDns.specifier),
        )
        KeyValueRow(
            label = stringResource(R.string.optimize_best_resolver),
            value = if (best == null) {
                stringResource(R.string.optimize_best_resolver_none)
            } else {
                "${resolverProviderLabel(best.providerId)} · ${best.host} · ${metricMillis(best.rttMillis)}"
            },
        )
        if (network?.vpnActive == true) {
            Spacer(Modifier.height(10.dp))
            InfoNote(text = stringResource(R.string.optimize_vpn_note), tone = AuroraViolet)
        }
        if (!context.privateDns.isKnown) {
            Spacer(Modifier.height(8.dp))
            InfoNote(text = stringResource(R.string.optimize_dns_unreadable))
        }
        if (!context.signalPermissionGranted && context.telephonySupported) {
            Spacer(Modifier.height(8.dp))
            InfoNote(text = stringResource(R.string.optimize_signal_restricted))
        }
    }
}

@Composable
private fun ActionCard(
    action: RecommendedAction,
    status: ActionStatus?,
    onApply: () -> Unit,
) {
    val capabilityColor = when (action.capability) {
        Capability.USER_CONFIRMED -> AuroraTeal
        Capability.AUTOMATIC -> StatusPositive
        Capability.DIAGNOSTIC_ONLY -> MaterialTheme.colorScheme.onSurfaceVariant
        Capability.UNAVAILABLE -> StatusWarning
    }
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            StatusPill(text = capabilityLabel(action.capability), color = capabilityColor)
            if (status != null) {
                Spacer(Modifier.width(8.dp))
                StatusPill(
                    text = actionStatusLabel(status),
                    color = when (status) {
                        ActionStatus.DETECTED -> StatusPositive
                        ActionStatus.FAILED, ActionStatus.NOT_DETECTED -> StatusWarning
                        else -> StatusCaution
                    },
                    dot = false,
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(
            text = actionTitle(action),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = actionBody(action),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        val steps = actionSteps(action)
        if (steps != null) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = steps,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        if (action.capability == Capability.USER_CONFIRMED) {
            Spacer(Modifier.height(12.dp))
            Button(onClick = onApply, modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = if (action.target == SettingTarget.PHONE_PERMISSION) {
                        stringResource(R.string.action_permission_title)
                    } else {
                        stringResource(R.string.optimize_open_settings)
                    },
                )
                Spacer(Modifier.width(6.dp))
                Icon(
                    imageVector = Icons.Rounded.ArrowForward,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

@Composable
private fun VerificationBlock(verification: OptimizerVerification) {
    val verdictColor = when (verification.verdict) {
        OutcomeVerdict.IMPROVED -> StatusPositive
        OutcomeVerdict.WORSE -> StatusWarning
        OutcomeVerdict.MIXED -> StatusCaution
        OutcomeVerdict.NO_CHANGE -> MaterialTheme.colorScheme.onSurfaceVariant
        OutcomeVerdict.INCONCLUSIVE -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    StatusPill(text = outcomeNarrativeLabel(verification.narrative), color = verdictColor)
    Spacer(Modifier.height(10.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        Spacer(Modifier.weight(1f))
        Text(
            text = stringResource(R.string.optimize_before),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.width(18.dp))
        Text(
            text = stringResource(R.string.optimize_after),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    verification.comparisons.forEach { comparison ->
        val unit = if (comparison.kind == MetricKind.PROBE_FAILURE_RATE) null else stringResource(R.string.unit_ms)
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = metricKindLabel(comparison.kind),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = valueWithUnit(comparison.before, comparison.kind, unit),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.width(14.dp))
            Text(
                text = valueWithUnit(comparison.after, comparison.kind, unit),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
    Spacer(Modifier.height(10.dp))
    InfoNote(text = stringResource(R.string.optimize_verdict_note))
}

@Composable
private fun valueWithUnit(value: Double?, kind: MetricKind, unit: String?): String = when {
    kind == MetricKind.PROBE_FAILURE_RATE -> formatPercent(value, 0)
    unit == null -> formatDecimal(value, 0)
    else -> "${formatDecimal(value, 0)} $unit"
}

@Composable
private fun LimitsCard(limits: List<LimitNote>) {
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        SectionHeader(
            title = stringResource(R.string.optimize_limits_title),
            subtitle = stringResource(R.string.optimize_limits_subtitle),
        )
        Spacer(Modifier.height(8.dp))
        limits.forEach { note ->
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Text(
                    text = "•",
                    style = MaterialTheme.typography.bodyMedium,
                    color = StatusWarning,
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = limitNoteText(note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun metricMillis(value: Double?): String =
    if (value == null) "—" else "${formatDecimal(value, 0)} ${stringResource(R.string.unit_ms)}"

/**
 * Shows every encrypted-DNS candidate with the evidence behind its verdict: how many attempts answered,
 * median and P95 query round trip, and the TLS handshake cost measured separately. The current system
 * lookup median is shown next to it so the comparison is visible instead of implied.
 */
@Composable
private fun ResolverRankingCard(
    context: OptimizerContext,
    probesReused: Boolean,
    cacheHits: Int?,
    cacheLookups: Int?,
    onProbeAgain: () -> Unit,
) {
    val ranked = ResolverRanker.rank(context.resolverProbes)
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        SectionHeader(
            title = stringResource(R.string.dns_ranking_title),
            subtitle = stringResource(R.string.dns_ranking_subtitle),
        )
        Spacer(Modifier.height(8.dp))
        KeyValueRow(
            label = stringResource(R.string.dns_ranking_system_baseline),
            value = metricMillis(context.baseline.dnsMedianMillis),
        )
        Spacer(Modifier.height(4.dp))
        ranked.forEach { probe -> ResolverRow(probe) }
        if (probesReused) {
            Spacer(Modifier.height(8.dp))
            InfoNote(text = stringResource(R.string.dns_ranking_reused), tone = StatusCaution)
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = onProbeAgain, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.optimize_probe_again))
            }
        }
        if (cacheHits != null && cacheLookups != null && cacheLookups > 0) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.optimize_dns_cache_note, cacheHits.toString(), cacheLookups.toString()),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = stringResource(R.string.advisor_encrypted_dns_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ResolverRow(probe: ResolverProbe) {
    val verdict = ResolverRanker.verdict(probe)
    val color = when (verdict) {
        com.auroranet.app.core.optimizer.ResolverVerdict.VALIDATED -> StatusPositive
        com.auroranet.app.core.optimizer.ResolverVerdict.SLOW -> StatusCaution
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "${resolverProviderLabel(probe.providerId)} · ${probe.host}",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(8.dp))
        StatusPill(text = resolverVerdictLabel(verdict), color = color, dot = false)
    }
    KeyValueRow(
        label = stringResource(R.string.dns_ranking_success),
        value = stringResource(R.string.dns_ranking_attempts, probe.successes.toString(), probe.attempts.toString()),
    )
    KeyValueRow(label = stringResource(R.string.metric_median), value = metricMillis(probe.rttMillis))
    KeyValueRow(
        label = stringResource(R.string.dns_ranking_p95),
        value = metricMillis(probe.p95Millis ?: probe.rttMillis),
    )
    probe.handshakeMillis?.let { handshake ->
        KeyValueRow(label = stringResource(R.string.dns_ranking_handshake), value = metricMillis(handshake))
    }
    Spacer(Modifier.height(6.dp))
}
