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
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.auroranet.app.R
import com.auroranet.app.core.model.Insight
import com.auroranet.app.core.model.InsightType
import com.auroranet.app.ui.AuroraUiState
import com.auroranet.app.ui.components.AuroraScreenHeader
import com.auroranet.app.ui.components.EmptyState
import com.auroranet.app.ui.components.GlassCard
import com.auroranet.app.ui.components.InfoNote
import com.auroranet.app.ui.components.StatusPill
import com.auroranet.app.ui.components.severityColor
import com.auroranet.app.ui.formatDecimal
import com.auroranet.app.ui.insightBody
import com.auroranet.app.ui.insightTitle
import com.auroranet.app.ui.severityLabel

@Composable
fun InsightsScreen(state: AuroraUiState) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            AuroraScreenHeader(
                eyebrow = stringResource(R.string.app_name).uppercase(),
                title = stringResource(R.string.insights_title),
                subtitle = stringResource(R.string.insights_subtitle),
            )
        }
        if (state.insights.isEmpty()) {
            item { EmptyState(stringResource(R.string.insights_empty)) }
        } else {
            items(state.insights, key = { it.type.name }) { insight ->
                InsightCard(insight)
            }
        }
        item { InfoNote(text = stringResource(R.string.insights_transparency)) }
    }
}

@Composable
private fun InsightCard(insight: Insight) {
    val color = severityColor(insight.severity)
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            StatusPill(text = severityLabel(insight.severity), color = color)
            Spacer(Modifier.weight(1f))
        }
        Spacer(Modifier.height(10.dp))
        Text(
            text = insightTitle(insight.type),
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = insightBody(insight.type),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        val evidence = evidenceText(insight)
        if (evidence != null) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = evidence,
                style = MaterialTheme.typography.bodySmall,
                color = color,
            )
        }
    }
}

@Composable
private fun evidenceText(insight: Insight): String? {
    val value = insight.value ?: return null
    val threshold = insight.threshold
    return when (insight.type) {
        InsightType.HIGH_FAILURE_RATE, InsightType.DNS_FAILURES -> stringResource(
            R.string.insight_evidence_percent,
            formatDecimal(value, 0),
            formatDecimal(threshold, 0),
        )
        InsightType.LOW_THROUGHPUT, InsightType.GOOD_THROUGHPUT -> stringResource(
            R.string.insight_evidence_mbps,
            formatDecimal(value, 1),
            formatDecimal(threshold, 1),
        )
        InsightType.WEAK_SIGNAL, InsightType.FAIR_SIGNAL -> stringResource(
            R.string.insight_evidence_dbm,
            formatDecimal(value, 0),
        )
        else -> if (threshold != null) {
            stringResource(
                R.string.insight_evidence_ms,
                formatDecimal(value, 0),
                formatDecimal(threshold, 0),
            )
        } else {
            stringResource(R.string.insight_evidence_value, formatDecimal(value, 0))
        }
    }
}
