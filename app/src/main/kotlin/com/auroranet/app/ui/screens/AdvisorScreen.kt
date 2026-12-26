package com.auroranet.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.auroranet.app.R
import com.auroranet.app.core.rules.AdvisorNote
import com.auroranet.app.core.rules.AdvisorNoteItem
import com.auroranet.app.core.rules.AdvisorRecommendation
import com.auroranet.app.core.rules.ConnectionAdvice
import com.auroranet.app.ui.AuroraUiState
import com.auroranet.app.ui.advisorNoteLabel
import com.auroranet.app.ui.advisorRecommendationLabel
import com.auroranet.app.ui.components.AuroraScreenHeader
import com.auroranet.app.ui.components.GlassCard
import com.auroranet.app.ui.components.GradientButton
import com.auroranet.app.ui.components.InfoNote
import com.auroranet.app.ui.components.KeyValueRow
import com.auroranet.app.ui.components.SectionHeader
import com.auroranet.app.ui.components.StatusPill
import com.auroranet.app.ui.formatDecimal
import com.auroranet.app.ui.formatKbps
import com.auroranet.app.ui.theme.AuroraTeal
import com.auroranet.app.ui.theme.StatusCaution
import com.auroranet.app.ui.theme.StatusPositive
import com.auroranet.app.ui.theme.StatusWarning

/**
 * Smart connection advisor. It states what the current link is (cellular/Wi-Fi/VPN, metered, validated,
 * link estimate, signal) and what the user could compare. It never switches networks and never touches
 * a VPN: every recommendation ends in something the user does themselves.
 */
@Composable
fun AdvisorScreen(
    state: AuroraUiState,
    onRefresh: () -> Unit,
    onOpenSpeed: () -> Unit,
    onOpenStability: () -> Unit,
) {
    val advice = state.advisor ?: ConnectionAdvice(
        notes = emptyList(),
        comparisonAvailable = false,
        dataCostDisclosureRequired = false,
        recommendation = AdvisorRecommendation.STAY_ON_CURRENT_LINK,
    )
    val recommendationColor = when (advice.recommendation) {
        AdvisorRecommendation.FIX_CONNECTION_FIRST -> StatusWarning
        AdvisorRecommendation.VALIDATE_DNS_FIRST -> StatusCaution
        AdvisorRecommendation.COMPARE_LINKS_MANUALLY -> AuroraTeal
        AdvisorRecommendation.STAY_ON_CURRENT_LINK -> StatusPositive
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            AuroraScreenHeader(
                eyebrow = stringResource(R.string.app_name).uppercase(),
                title = stringResource(R.string.advisor_title),
                subtitle = stringResource(R.string.advisor_subtitle),
            )
        }

        item {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                SectionHeader(title = stringResource(R.string.advisor_recommendation_title))
                Spacer(Modifier.height(8.dp))
                StatusPill(
                    text = advisorRecommendationLabel(advice.recommendation),
                    color = recommendationColor,
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text = stringResource(R.string.advisor_limit_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        item {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                SectionHeader(title = stringResource(R.string.advisor_facts_title))
                Spacer(Modifier.height(6.dp))
                advice.notes.forEach { note ->
                    KeyValueRow(
                        label = advisorNoteLabel(note.note),
                        value = advisorNoteValue(note),
                    )
                }
            }
        }

        if (advice.comparisonAvailable) {
            item {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    SectionHeader(title = stringResource(R.string.advisor_comparison_title))
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = stringResource(R.string.advisor_comparison_body),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (advice.dataCostDisclosureRequired) {
                        Spacer(Modifier.height(8.dp))
                        InfoNote(
                            text = stringResource(R.string.advisor_comparison_data_warning),
                            tone = StatusCaution,
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    GradientButton(
                        text = stringResource(R.string.advisor_open_speed),
                        onClick = onOpenSpeed,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }

        item {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                SectionHeader(title = stringResource(R.string.advisor_dns_title))
                Spacer(Modifier.height(6.dp))
                Text(
                    text = stringResource(R.string.advisor_encrypted_dns_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                GradientButton(
                    text = stringResource(R.string.stability_title),
                    onClick = onOpenStability,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = stringResource(R.string.stability_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                GradientButton(
                    text = stringResource(R.string.action_refresh),
                    onClick = onRefresh,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = stringResource(R.string.advisor_refresh_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun advisorNoteValue(note: AdvisorNoteItem): String = when (note.note) {
    AdvisorNote.LINK_ESTIMATE -> {
        val down = formatKbps(note.measured?.toInt())
        val up = formatKbps(note.secondary?.toInt())
        "$down / $up"
    }
    AdvisorNote.SIGNAL_MEASURED, AdvisorNote.SIGNAL_WEAK -> note.measured?.let {
        "${formatDecimal(it, 0)} ${stringResource(R.string.unit_dbm)}"
    } ?: "—"
    AdvisorNote.ENCRYPTED_DNS_VALIDATED, AdvisorNote.ENCRYPTED_DNS_NOT_VALIDATED ->
        note.measured?.let { "${formatDecimal(it, 0)} ${stringResource(R.string.unit_ms)}" } ?: "—"
    else -> "—"
}
