package com.auroranet.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.auroranet.app.R
import com.auroranet.app.core.rules.StabilityState
import com.auroranet.app.core.rules.StabilityThresholds
import com.auroranet.app.core.rules.StabilityTrend
import com.auroranet.app.ui.AuroraUiState
import com.auroranet.app.ui.components.AuroraScreenHeader
import com.auroranet.app.ui.components.GlassCard
import com.auroranet.app.ui.components.GradientButton
import com.auroranet.app.ui.components.InfoNote
import com.auroranet.app.ui.components.KeyValueRow
import com.auroranet.app.ui.components.SampleBars
import com.auroranet.app.ui.components.SectionHeader
import com.auroranet.app.ui.components.Sparkline
import com.auroranet.app.ui.components.StatusPill
import com.auroranet.app.ui.formatBytes
import com.auroranet.app.ui.formatDecimal
import com.auroranet.app.ui.formatPercent
import com.auroranet.app.ui.stabilityAdviceBody
import com.auroranet.app.ui.stabilityAdviceTitle
import com.auroranet.app.ui.stabilitySignalLabel
import com.auroranet.app.ui.stabilityStateLabel
import com.auroranet.app.ui.stabilityTrendLabel
import com.auroranet.app.ui.theme.AuroraTeal
import com.auroranet.app.ui.theme.StatusCaution
import com.auroranet.app.ui.theme.StatusPositive
import com.auroranet.app.ui.theme.StatusWarning

/**
 * Live stability monitor. It samples only while this screen is visible: the resume effect starts the
 * loop and leaving the screen cancels it, so nothing keeps running in the background.
 */
@Composable
fun StabilityScreen(
    state: AuroraUiState,
    onStart: () -> Unit,
    onResume: () -> Unit,
    onStop: () -> Unit,
    onOpenOptimizer: () -> Unit,
) {
    LifecycleResumeEffect(Unit) {
        onResume()
        onPauseOrDispose { onStop() }
    }

    val stability = state.stability
    val assessment = stability.assessment
    val stateColor = when (assessment?.state) {
        StabilityState.STABLE -> StatusPositive
        StabilityState.DEGRADED -> StatusCaution
        StabilityState.UNSTABLE -> StatusWarning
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
                title = stringResource(R.string.stability_title),
                subtitle = stringResource(R.string.stability_subtitle),
            )
        }

        item {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    StatusPill(
                        text = stabilityStateLabel(assessment?.state ?: StabilityState.COLLECTING),
                        color = stateColor,
                    )
                    Spacer(Modifier.width(8.dp))
                    if (stability.running) {
                        StatusPill(text = stringResource(R.string.stability_running), color = AuroraTeal, dot = true)
                    } else {
                        StatusPill(
                            text = stringResource(R.string.stability_idle),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            dot = false,
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                KeyValueRow(
                    label = stringResource(R.string.stability_metric_samples),
                    value = "${stability.samples.size} / ${StabilityThresholds.MIN_SAMPLES}",
                )
                KeyValueRow(
                    label = stringResource(R.string.stability_metric_median),
                    value = millis(assessment?.medianMillis),
                )
                KeyValueRow(
                    label = stringResource(R.string.stability_metric_jitter),
                    value = millis(assessment?.jitterMillis),
                )
                KeyValueRow(
                    label = stringResource(R.string.stability_metric_failures),
                    value = formatPercent(assessment?.failureRate, 0),
                )
                KeyValueRow(
                    label = stringResource(R.string.stability_metric_changes),
                    value = stability.networkChanges.toString(),
                )
                KeyValueRow(
                    label = stringResource(R.string.stability_metric_drops),
                    value = stability.drops.toString(),
                )
                KeyValueRow(
                    label = stringResource(R.string.stability_trend_title),
                    value = stabilityTrendLabel(assessment?.trend ?: StabilityTrend.UNKNOWN),
                )
                stability.targetHost?.let { host ->
                    KeyValueRow(label = stringResource(R.string.stability_target), value = host)
                }
                if (stability.rttMillis.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    SampleBars(values = stability.rttMillis)
                    Spacer(Modifier.height(8.dp))
                    Sparkline(values = stability.rttMillis.filterNotNull())
                }
                Spacer(Modifier.height(12.dp))
                if (stability.running) {
                    OutlinedButton(onClick = onStop, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.stability_stop))
                    }
                } else {
                    GradientButton(
                        text = stringResource(R.string.stability_start),
                        onClick = onStart,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }

        item { InfoNote(text = stringResource(R.string.stability_cost_note)) }
        item { InfoNote(text = stringResource(R.string.stability_drop_note)) }

        val evidence = assessment?.evidence.orEmpty()
        item {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                SectionHeader(title = stringResource(R.string.stability_evidence_title))
                Spacer(Modifier.height(8.dp))
                if (evidence.isEmpty()) {
                    Text(
                        text = if (assessment == null || assessment.state == StabilityState.COLLECTING) {
                            stringResource(
                                R.string.stability_collecting_note,
                                StabilityThresholds.MIN_SAMPLES.toString(),
                            )
                        } else {
                            stringResource(R.string.stability_stable_note)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    evidence.forEach { item ->
                        KeyValueRow(
                            label = stabilitySignalLabel(item.signal),
                            value = evidenceValue(item.measured, item.threshold),
                        )
                    }
                }
            }
        }

        item {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                SectionHeader(title = stringResource(R.string.stability_advice_title))
                Spacer(Modifier.height(8.dp))
                if (stability.suggestions.isEmpty()) {
                    Text(
                        text = stringResource(R.string.stability_stable_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    stability.suggestions.forEach { suggestion ->
                        Text(
                            text = stabilityAdviceTitle(suggestion.advice),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = stabilityAdviceBody(suggestion.advice, suggestion.measured),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(10.dp))
                    }
                    OutlinedButton(onClick = onOpenOptimizer, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.stability_open_optimizer))
                    }
                }
            }
        }

        item {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                SectionHeader(title = stringResource(R.string.budget_title))
                Spacer(Modifier.height(6.dp))
                KeyValueRow(
                    label = stringResource(R.string.budget_used_today),
                    value = formatBytes(state.probeUsage.bytes),
                )
                KeyValueRow(
                    label = stringResource(R.string.settings_probe_budget),
                    value = if (state.settings.dailyProbeBudgetMb <= 0) {
                        stringResource(R.string.budget_unlimited)
                    } else {
                        stringResource(R.string.settings_probe_budget_value, state.settings.dailyProbeBudgetMb)
                    },
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = stringResource(R.string.budget_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** "measured / threshold" so the classification can be checked instead of trusted. */
@Composable
private fun evidenceValue(measured: Double?, threshold: Double?): String = when {
    measured == null -> "—"
    threshold == null -> formatDecimal(measured, 0)
    else -> "${formatDecimal(measured, 0)} / ${formatDecimal(threshold, 0)}"
}

@Composable
private fun millis(value: Double?): String =
    if (value == null) "—" else "${formatDecimal(value, 0)} ${stringResource(R.string.unit_ms)}"
