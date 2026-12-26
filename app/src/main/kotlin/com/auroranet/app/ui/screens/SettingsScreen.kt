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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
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
import com.auroranet.app.BuildConfig
import com.auroranet.app.R
import com.auroranet.app.core.model.AuroraSettings
import com.auroranet.app.core.model.ThemeMode
import com.auroranet.app.ui.AuroraUiState
import com.auroranet.app.ui.components.AuroraScreenHeader
import com.auroranet.app.ui.components.GlassCard
import com.auroranet.app.ui.components.GradientButton
import com.auroranet.app.ui.components.InfoNote
import com.auroranet.app.ui.components.KeyValueRow
import com.auroranet.app.ui.components.SectionHeader
import com.auroranet.app.ui.components.StatusPill
import com.auroranet.app.ui.formatBytes
import com.auroranet.app.ui.theme.StatusPositive
import com.auroranet.app.ui.theme.StatusWarning

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    state: AuroraUiState,
    onRequestPermission: () -> Unit,
    onOpenHistory: () -> Unit,
    onPersistSettings: ((AuroraSettings) -> AuroraSettings) -> Unit,
    onClearHistory: () -> Unit,
) {
    var confirmClear by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            AuroraScreenHeader(
                eyebrow = stringResource(R.string.app_name).uppercase(),
                title = stringResource(R.string.settings_title),
                subtitle = stringResource(R.string.settings_subtitle),
            )
        }

        item {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                SectionHeader(title = stringResource(R.string.settings_appearance))
                Spacer(Modifier.height(10.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ThemeMode.entries.forEach { mode ->
                        FilterChip(
                            selected = state.settings.themeMode == mode,
                            onClick = { onPersistSettings { it.copy(themeMode = mode) } },
                            label = { Text(themeLabel(mode), style = MaterialTheme.typography.labelMedium) },
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.settings_language_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        item {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                SectionHeader(
                    title = stringResource(R.string.settings_permission),
                    subtitle = stringResource(R.string.settings_permission_subtitle),
                )
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    StatusPill(
                        text = if (state.phonePermissionGranted) {
                            stringResource(R.string.permission_granted)
                        } else {
                            stringResource(R.string.permission_not_granted)
                        },
                        color = if (state.phonePermissionGranted) StatusPositive else StatusWarning,
                    )
                    Spacer(Modifier.weight(1f))
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.permission_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (!state.phonePermissionGranted) {
                    Spacer(Modifier.height(12.dp))
                    GradientButton(
                        text = stringResource(R.string.permission_grant),
                        onClick = onRequestPermission,
                    )
                }
            }
        }

        item {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                SectionHeader(title = stringResource(R.string.settings_data))
                Spacer(Modifier.height(6.dp))
                SettingRow(
                    title = stringResource(R.string.settings_keep_history),
                    description = stringResource(R.string.settings_keep_history_desc),
                ) {
                    Switch(
                        checked = state.settings.keepHistory,
                        onCheckedChange = { value ->
                            onPersistSettings { it.copy(keepHistory = value) }
                        },
                    )
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                SettingRow(
                    title = stringResource(R.string.settings_probe_budget),
                    description = stringResource(R.string.settings_probe_budget_desc),
                ) {
                    BudgetStepper(
                        value = state.settings.dailyProbeBudgetMb,
                        onChange = { value ->
                            onPersistSettings { it.copy(dailyProbeBudgetMb = value) }
                        },
                    )
                }
                KeyValueRow(
                    label = stringResource(R.string.budget_used_today),
                    value = formatBytes(state.probeUsage.bytes),
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                SettingRow(
                    title = stringResource(R.string.history_title),
                    description = stringResource(R.string.history_count, state.history.size),
                ) {
                    TextButton(onClick = onOpenHistory) {
                        Icon(
                            imageVector = Icons.Rounded.History,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.width(18.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.action_open))
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                SettingRow(
                    title = stringResource(R.string.history_clear),
                    description = stringResource(R.string.history_clear_desc),
                ) {
                    TextButton(onClick = { confirmClear = true }) {
                        Text(stringResource(R.string.action_clear), color = StatusWarning)
                    }
                }
            }
        }

        item {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                SectionHeader(title = stringResource(R.string.settings_privacy))
                Spacer(Modifier.height(8.dp))
                Bullet(stringResource(R.string.privacy_local_only))
                Bullet(stringResource(R.string.privacy_no_vpn))
                Bullet(stringResource(R.string.privacy_no_dns_change))
                Bullet(stringResource(R.string.privacy_no_analytics))
                Bullet(stringResource(R.string.privacy_no_location))
            }
        }

        item {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                SectionHeader(title = stringResource(R.string.settings_about))
                Spacer(Modifier.height(8.dp))
                KeyValueRow(
                    label = stringResource(R.string.about_version),
                    value = BuildConfig.VERSION_NAME,
                )
                KeyValueRow(
                    label = stringResource(R.string.about_package),
                    value = BuildConfig.APPLICATION_ID,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = stringResource(R.string.about_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        item {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                SectionHeader(title = stringResource(R.string.about_limitations_title))
                Spacer(Modifier.height(8.dp))
                Bullet(stringResource(R.string.about_limit_vpn_slot))
                Bullet(stringResource(R.string.about_limit_dns))
                Bullet(stringResource(R.string.about_limit_radio))
                Bullet(stringResource(R.string.about_limit_icmp))
                Bullet(stringResource(R.string.about_limit_speed))
                Bullet(stringResource(R.string.about_limit_signal))
            }
        }

        item { InfoNote(text = stringResource(R.string.about_license_note)) }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text(stringResource(R.string.history_clear)) },
            text = { Text(stringResource(R.string.history_clear_confirm)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmClear = false
                        onClearHistory()
                    },
                ) { Text(stringResource(R.string.action_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmClear = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
}

@Composable
private fun BudgetStepper(value: Int, onChange: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(
            onClick = { onChange((value - 5).coerceAtLeast(AuroraSettings.MIN_DAILY_PROBE_BUDGET_MB)) },
        ) {
            Icon(Icons.Rounded.Remove, contentDescription = stringResource(R.string.action_decrease))
        }
        Text(
            text = if (value <= 0) {
                stringResource(R.string.budget_unlimited)
            } else {
                stringResource(R.string.settings_probe_budget_value, value)
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        IconButton(
            onClick = { onChange((value + 5).coerceAtMost(AuroraSettings.MAX_DAILY_PROBE_BUDGET_MB)) },
        ) {
            Icon(Icons.Rounded.Add, contentDescription = stringResource(R.string.action_increase))
        }
    }
}

@Composable
private fun SettingRow(
    title: String,
    description: String,
    trailing: @Composable () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.width(12.dp))
        trailing()
    }
}

@Composable
private fun Bullet(text: String) {
    Row(modifier = Modifier.padding(vertical = 3.dp)) {
        Text(
            text = "•",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.primary,
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun themeLabel(mode: ThemeMode): String = stringResource(
    when (mode) {
        ThemeMode.SYSTEM -> R.string.theme_system
        ThemeMode.LIGHT -> R.string.theme_light
        ThemeMode.DARK -> R.string.theme_dark
    },
)
