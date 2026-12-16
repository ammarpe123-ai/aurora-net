package com.auroranet.app.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.auroranet.app.R
import com.auroranet.app.core.model.SignalAvailability
import com.auroranet.app.core.model.SignalQuality
import com.auroranet.app.core.model.SignalSnapshot
import com.auroranet.app.ui.AuroraUiState
import com.auroranet.app.ui.components.AuroraScreenHeader
import com.auroranet.app.ui.components.GlassCard
import com.auroranet.app.ui.components.GradientButton
import com.auroranet.app.ui.components.InfoNote
import com.auroranet.app.ui.components.KeyValueRow
import com.auroranet.app.ui.components.SignalGauge
import com.auroranet.app.ui.components.StatusPill
import com.auroranet.app.ui.components.MetricTile
import com.auroranet.app.ui.qualityLabel
import com.auroranet.app.ui.simStateLabel
import com.auroranet.app.ui.theme.AuroraTeal
import com.auroranet.app.ui.theme.StatusCaution
import com.auroranet.app.ui.theme.StatusNeutral
import com.auroranet.app.ui.theme.StatusPositive
import com.auroranet.app.ui.theme.StatusWarning

@Composable
fun SignalScreen(
    state: AuroraUiState,
    onRequestPermission: () -> Unit,
) {
    val signal = state.signal
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            AuroraScreenHeader(
                eyebrow = stringResource(R.string.app_name).uppercase(),
                title = stringResource(R.string.signal_title),
                subtitle = stringResource(R.string.signal_subtitle),
            )
        }

        if (signal == null) {
            item { InfoNote(text = stringResource(R.string.status_collecting)) }
        } else {
            if (signal.availability == SignalAvailability.PERMISSION_REQUIRED) {
                item {
                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = stringResource(R.string.permission_title),
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = stringResource(R.string.permission_body),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(14.dp))
                        GradientButton(
                            text = stringResource(R.string.permission_grant),
                            onClick = onRequestPermission,
                        )
                    }
                }
            }

            if (signal.availability != SignalAvailability.AVAILABLE &&
                signal.availability != SignalAvailability.PERMISSION_REQUIRED
            ) {
                item {
                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                        StatusPill(
                            text = availabilityLabel(signal.availability),
                            color = StatusCaution,
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = availabilityBody(signal.availability),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            if (signal.availability == SignalAvailability.AVAILABLE) {
                item { GaugeCard(signal) }
                item { SignalMetricsCard(signal) }
            }

            item { DeviceCard(signal) }
            item { InfoNote(text = stringResource(R.string.signal_location_note)) }
        }
    }
}

@Composable
private fun availabilityLabel(availability: SignalAvailability): String = stringResource(
    when (availability) {
        SignalAvailability.NO_SIM -> R.string.signal_state_no_sim
        SignalAvailability.AIRPLANE_MODE -> R.string.signal_state_airplane
        SignalAvailability.UNSUPPORTED -> R.string.signal_state_unsupported
        SignalAvailability.PERMISSION_REQUIRED -> R.string.signal_state_restricted
        SignalAvailability.UNKNOWN -> R.string.signal_state_unknown
        SignalAvailability.AVAILABLE -> R.string.signal_state_available
    },
)

@Composable
private fun availabilityBody(availability: SignalAvailability): String = stringResource(
    when (availability) {
        SignalAvailability.NO_SIM -> R.string.signal_body_no_sim
        SignalAvailability.AIRPLANE_MODE -> R.string.signal_body_airplane
        SignalAvailability.UNSUPPORTED -> R.string.signal_body_unsupported
        SignalAvailability.PERMISSION_REQUIRED -> R.string.signal_body_restricted
        SignalAvailability.UNKNOWN -> R.string.signal_body_unknown
        SignalAvailability.AVAILABLE -> R.string.signal_body_available
    },
)

@Composable
private fun qualityColor(quality: SignalQuality): Color = when (quality) {
    SignalQuality.EXCELLENT, SignalQuality.GOOD -> StatusPositive
    SignalQuality.FAIR -> StatusCaution
    SignalQuality.WEAK, SignalQuality.VERY_WEAK -> StatusWarning
    SignalQuality.UNKNOWN -> StatusNeutral
}

@Composable
private fun GaugeCard(signal: SignalSnapshot) {
    val quality = signal.quality
    val color = qualityColor(quality)
    val progress = when {
        signal.rsrp != null -> ((signal.rsrp + 120).toFloat() / 60f).coerceIn(0.05f, 1f)
        signal.dbm != null -> ((signal.dbm + 120).toFloat() / 60f).coerceIn(0.05f, 1f)
        signal.level != null -> signal.level.toFloat() / signal.levelMax.coerceAtLeast(1)
        else -> 0.05f
    }
    val valueText = signal.rsrp?.toString() ?: signal.dbm?.toString() ?: "—"
    GlassCard(modifier = Modifier.fillMaxWidth(), contentPadding = 20) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            SignalGauge(
                valueText = valueText,
                caption = stringResource(R.string.signal_gauge_caption, qualityLabel(quality)),
                progress = progress,
                color = color,
                contentDescription = stringResource(
                    R.string.signal_gauge_caption,
                    qualityLabel(quality),
                ) + " " + valueText,
            )
            Spacer(Modifier.height(10.dp))
            LevelBars(level = signal.level, max = signal.levelMax, color = color)
            Spacer(Modifier.height(8.dp))
            Text(
                text = stringResource(
                    R.string.signal_level_value,
                    signal.level?.toString() ?: "—",
                    signal.levelMax.toString(),
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun LevelBars(level: Int?, max: Int, color: Color) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        repeat(max.coerceIn(1, 5)) { index ->
            val active = level != null && index < level
            Box(
                Modifier
                    .width(26.dp)
                    .height(8.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(if (active) color else MaterialTheme.colorScheme.surfaceVariant),
            )
        }
    }
}

@Composable
private fun SignalMetricsCard(signal: SignalSnapshot) {
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = stringResource(R.string.signal_metrics_title),
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MetricTile(
                label = stringResource(R.string.signal_rsrp),
                value = signal.rsrp?.toString() ?: "—",
                unit = stringResource(R.string.unit_dbm),
                modifier = Modifier.weight(1f),
            )
            MetricTile(
                label = stringResource(R.string.signal_rsrq),
                value = signal.rsrq?.toString() ?: "—",
                unit = stringResource(R.string.unit_db),
                modifier = Modifier.weight(1f),
            )
            MetricTile(
                label = stringResource(R.string.signal_sinr),
                value = signal.sinr?.toString() ?: "—",
                unit = stringResource(R.string.unit_db),
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(Modifier.height(10.dp))
        Text(
            text = stringResource(R.string.signal_restricted_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun DeviceCard(signal: SignalSnapshot) {
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = stringResource(R.string.signal_device_title),
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(6.dp))
        KeyValueRow(
            label = stringResource(R.string.signal_operator),
            value = signal.operatorName ?: stringResource(R.string.value_unavailable),
        )
        KeyValueRow(
            label = stringResource(R.string.signal_network_type),
            value = signal.networkTypeLabel ?: stringResource(R.string.value_unavailable),
        )
        KeyValueRow(
            label = stringResource(R.string.signal_sim),
            value = simStateLabel(signal.simState),
        )
        KeyValueRow(
            label = stringResource(R.string.signal_data_enabled),
            value = when (signal.dataEnabled) {
                true -> stringResource(R.string.value_yes)
                false -> stringResource(R.string.value_no)
                null -> stringResource(R.string.value_unavailable)
            },
        )
        KeyValueRow(
            label = stringResource(R.string.signal_roaming),
            value = when (signal.roaming) {
                true -> stringResource(R.string.value_yes)
                false -> stringResource(R.string.value_no)
                null -> stringResource(R.string.value_unavailable)
            },
        )
        KeyValueRow(
            label = stringResource(R.string.signal_modems),
            value = signal.modemCount.toString(),
        )
    }
}

