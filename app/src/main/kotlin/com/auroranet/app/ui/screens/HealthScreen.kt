package com.auroranet.app.ui.screens

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.auroranet.app.R
import com.auroranet.app.core.diagnostics.BottleneckCause
import com.auroranet.app.core.diagnostics.BufferRisk
import com.auroranet.app.core.diagnostics.Confidence
import com.auroranet.app.core.diagnostics.DiagnosticLimit
import com.auroranet.app.core.diagnostics.DiagnosticThresholds
import com.auroranet.app.core.diagnostics.EvidenceKind
import com.auroranet.app.core.diagnostics.NetworkDiagnosticReport
import com.auroranet.app.core.diagnostics.RealtimeSuitability
import com.auroranet.app.core.diagnostics.ReportLabels
import com.auroranet.app.core.diagnostics.ReportText
import com.auroranet.app.core.diagnostics.SafeAction
import com.auroranet.app.core.diagnostics.StabilityGrade
import com.auroranet.app.core.diagnostics.StreamingQuality
import com.auroranet.app.core.model.Transport
import com.auroranet.app.ui.AuroraUiState
import com.auroranet.app.ui.bottleneckCauseBody
import com.auroranet.app.ui.bottleneckCauseLabel
import com.auroranet.app.ui.bufferRiskLabel
import com.auroranet.app.ui.components.AuroraScreenHeader
import com.auroranet.app.ui.components.EmptyState
import com.auroranet.app.ui.components.GlassCard
import com.auroranet.app.ui.components.GradientButton
import com.auroranet.app.ui.components.InfoNote
import com.auroranet.app.ui.components.KeyValueRow
import com.auroranet.app.ui.components.SectionHeader
import com.auroranet.app.ui.components.StatusPill
import com.auroranet.app.ui.confidenceLabel
import com.auroranet.app.ui.diagnosticLimitText
import com.auroranet.app.ui.diagnosticNoteText
import com.auroranet.app.ui.diagnosticStageLabel
import com.auroranet.app.ui.evidenceKindLabel
import com.auroranet.app.ui.evidenceValueText
import com.auroranet.app.ui.formatDecimal
import com.auroranet.app.ui.formatMbps
import com.auroranet.app.ui.formatTimestamp
import com.auroranet.app.ui.realtimeSuitabilityLabel
import com.auroranet.app.ui.safeActionLabel
import com.auroranet.app.ui.scoreInputLabel
import com.auroranet.app.ui.stabilityGradeLabel
import com.auroranet.app.ui.streamingQualityLabel
import com.auroranet.app.ui.theme.AuroraTeal
import com.auroranet.app.ui.theme.AuroraViolet
import com.auroranet.app.ui.theme.StatusCaution
import com.auroranet.app.ui.theme.StatusPositive
import com.auroranet.app.ui.theme.StatusWarning
import com.auroranet.app.ui.transportLabel

@Composable
fun HealthScreen(
    state: AuroraUiState,
    onRun: () -> Unit,
    onCancel: () -> Unit,
    onOpenOptimizer: () -> Unit,
    onOpenStability: () -> Unit,
    onOpenSpeed: () -> Unit,
    onRequestPermission: () -> Unit,
) {
    val diagnostics = state.diagnostics
    val report = diagnostics.report
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            AuroraScreenHeader(
                eyebrow = stringResource(R.string.app_name).uppercase(),
                title = stringResource(R.string.health_title),
                subtitle = stringResource(R.string.health_subtitle),
            )
        }

        item {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                when {
                    diagnostics.running -> {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            StatusPill(
                                text = stringResource(R.string.health_running),
                                color = AuroraTeal,
                                dot = true,
                            )
                            Spacer(Modifier.width(8.dp))
                            diagnostics.stage?.let {
                                Text(
                                    text = diagnosticStageLabel(it),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        Spacer(Modifier.height(12.dp))
                        OutlinedButton(onClick = onCancel, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.health_cancel))
                        }
                    }
                    report == null -> {
                        EmptyState(
                            text = stringResource(R.string.health_no_report),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(Modifier.height(12.dp))
                        GradientButton(
                            text = stringResource(R.string.health_run),
                            onClick = onRun,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    else -> {
                        ScoreBlock(report)
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = "${stringResource(R.string.health_last_run)}: ${formatTimestamp(report.generatedAtMillis)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(12.dp))
                        GradientButton(
                            text = stringResource(R.string.health_refresh),
                            onClick = onRun,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(Modifier.height(8.dp))
                        OutlinedButton(onClick = onExport(report), modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.health_export))
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = stringResource(R.string.health_export_note),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        if (report != null) {
            item { BottleneckBlock(report) }
            item { ProbeLossBlock(report) }
            item { ScoreDetails(report) }
            item { GamingBlock(report) }
            item { StreamingBlock(report) }
            if (report.notes.isNotEmpty()) {
                item { NotesBlock(report) }
            }
            item { LimitsBlock(report) }
            report.primaryCause?.action?.takeIf { it != SafeAction.NONE }?.let { action ->
                item {
                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                        SectionHeader(
                            title = stringResource(R.string.health_actions_title),
                            subtitle = stringResource(R.string.health_suggested_action),
                        )
                        Spacer(Modifier.height(10.dp))
                        GradientButton(
                            text = safeActionLabel(action),
                            onClick = when (action) {
                                SafeAction.RE_MEASURE -> onRun
                                SafeAction.OPEN_OPTIMIZER -> onOpenOptimizer
                                SafeAction.OPEN_STABILITY -> onOpenStability
                                SafeAction.OPEN_SPEED_TEST -> onOpenSpeed
                                SafeAction.ALLOW_SIGNAL_PERMISSION -> onRequestPermission
                                SafeAction.NONE -> onRun
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ScoreBlock(report: NetworkDiagnosticReport) {
    val score = report.score
    val color = when (score.grade) {
        com.auroranet.app.core.diagnostics.StabilityGrade.EXCELLENT,
        com.auroranet.app.core.diagnostics.StabilityGrade.GOOD,
        -> StatusPositive
        com.auroranet.app.core.diagnostics.StabilityGrade.FAIR -> StatusCaution
        com.auroranet.app.core.diagnostics.StabilityGrade.POOR -> StatusWarning
        null -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Row(verticalAlignment = Alignment.Bottom) {
        Text(
            text = score.score?.let { formatDecimal(it.toDouble(), 0) } ?: "—",
            style = MaterialTheme.typography.displaySmall,
            fontWeight = FontWeight.SemiBold,
            color = color,
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = "/ 100",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 7.dp),
        )
        Spacer(Modifier.width(10.dp))
        StatusPill(
            text = stabilityGradeLabel(score.grade),
            color = color,
            modifier = Modifier.padding(bottom = 6.dp),
        )
    }
    Spacer(Modifier.height(6.dp))
    Row {
        StatusPill(text = confidenceLabel(score.confidence), color = AuroraViolet)
        Spacer(Modifier.width(8.dp))
        StatusPill(
            text = "${stringResource(R.string.health_score_samples)}: ${score.sampleCount}",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    Spacer(Modifier.height(8.dp))
    if (score.score == null) {
        Text(
            text = stringResource(R.string.health_score_unavailable, DiagnosticThresholds.SCORE_MIN_SAMPLES),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    Text(
        text = stringResource(R.string.health_score_subtitle),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun BottleneckBlock(report: NetworkDiagnosticReport) {
    val primary = report.primaryCause
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        SectionHeader(
            title = stringResource(R.string.health_bottleneck_title),
            subtitle = primary?.let { bottleneckCauseLabel(it.cause) }
                ?: stringResource(R.string.diag_cause_none),
        )
        primary?.let { cause ->
            Spacer(Modifier.height(10.dp))
            Row {
                StatusPill(
                    text = "${stringResource(R.string.health_bottleneck_primary)} · ${confidenceLabel(cause.confidence)}",
                    color = confidenceColor(cause.confidence),
                )
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = bottleneckCauseBody(cause.cause),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(10.dp))
            EvidenceRows(cause.evidence)
        }
        if (report.secondaryCauses.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            Text(
                text = stringResource(R.string.health_bottleneck_secondary),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(6.dp))
            report.secondaryCauses.forEach { cause ->
                Text(
                    text = "· ${bottleneckCauseLabel(cause.cause)} (${confidenceLabel(cause.confidence)})",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun EvidenceRows(evidence: List<com.auroranet.app.core.diagnostics.DiagnosticEvidence>) {
    if (evidence.isEmpty()) return
    evidence.forEach { item ->
        KeyValueRow(
            label = evidenceKindLabel(item.kind),
            value = evidenceValueText(item),
        )
    }
}

@Composable
private fun ProbeLossBlock(report: NetworkDiagnosticReport) {
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        SectionHeader(
            title = stringResource(R.string.health_loss_title),
            subtitle = stringResource(R.string.health_loss_body),
        )
        Spacer(Modifier.height(10.dp))
        if (report.loss.fraction == null) {
            Text(
                text = stringResource(R.string.health_loss_unmeasured),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            Text(
                text = stringResource(
                    R.string.health_loss_value,
                    formatDecimal(report.loss.fraction * 100, 0) + "%",
                    report.loss.attempts,
                ),
                style = MaterialTheme.typography.headlineSmall,
                color = if (report.loss.adequate) MaterialTheme.colorScheme.onSurface else StatusCaution,
            )
            if (!report.loss.adequate) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.health_score_samples) + ": ${report.loss.attempts}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun ScoreDetails(report: NetworkDiagnosticReport) {
    val score = report.score
    if (score.components.isEmpty()) return
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        SectionHeader(title = stringResource(R.string.health_score_components_title))
        Spacer(Modifier.height(10.dp))
        score.components.forEach { component ->
            KeyValueRow(
                label = scoreInputLabel(component.input),
                value = stringResource(
                    R.string.health_score_component,
                    scoreInputLabel(component.input),
                    formatDecimal(component.weight * 100, 0),
                    formatDecimal(component.subScore, 0),
                ),
            )
        }
    }
}

@Composable
private fun GamingBlock(report: NetworkDiagnosticReport) {
    val gaming = report.gaming
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        SectionHeader(
            title = stringResource(R.string.health_gaming_title),
            subtitle = stringResource(R.string.health_gaming_body),
        )
        Spacer(Modifier.height(10.dp))
        StatusPill(
            text = realtimeSuitabilityLabel(gaming.suitability),
            color = when (gaming.suitability) {
                RealtimeSuitability.GOOD -> StatusPositive
                RealtimeSuitability.PLAYABLE -> StatusCaution
                RealtimeSuitability.POOR -> StatusWarning
                RealtimeSuitability.UNKNOWN -> MaterialTheme.colorScheme.onSurfaceVariant
            },
        )
        Spacer(Modifier.height(8.dp))
        KeyValueRow(
            label = stringResource(R.string.health_gaming_latency),
            value = millis(gaming.latencyMillis),
        )
        KeyValueRow(
            label = stringResource(R.string.health_gaming_jitter),
            value = millis(gaming.jitterMillis),
        )
        KeyValueRow(
            label = stringResource(R.string.health_gaming_loss),
            value = gaming.probeLossFraction?.let { formatDecimal(it * 100, 0) + "%" } ?: "—",
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = "${stringResource(R.string.health_score_confidence)}: ${confidenceLabel(gaming.confidence)}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun StreamingBlock(report: NetworkDiagnosticReport) {
    val streaming = report.streaming
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        SectionHeader(
            title = stringResource(R.string.health_streaming_title),
            subtitle = stringResource(R.string.health_streaming_body),
        )
        Spacer(Modifier.height(10.dp))
        StatusPill(
            text = streamingQualityLabel(streaming.estimatedQuality),
            color = when (streaming.estimatedQuality) {
                StreamingQuality.BELOW_SD -> StatusWarning
                StreamingQuality.SD -> StatusCaution
                StreamingQuality.HD, StreamingQuality.FHD -> StatusPositive
                StreamingQuality.UHD -> AuroraTeal
                StreamingQuality.UNKNOWN -> MaterialTheme.colorScheme.onSurfaceVariant
            },
        )
        Spacer(Modifier.height(8.dp))
        KeyValueRow(
            label = stringResource(R.string.health_streaming_buffer),
            value = bufferRiskLabel(streaming.bufferRisk),
        )
        KeyValueRow(
            label = stringResource(R.string.health_streaming_throughput),
            value = streaming.throughputMbps?.let { "${formatMbps(it * 1_000_000)} Mbps" } ?: "—",
        )
        if (streaming.throughputMbps == null) {
            Spacer(Modifier.height(6.dp))
            InfoNote(text = stringResource(R.string.health_streaming_no_throughput))
        }
    }
}

@Composable
private fun NotesBlock(report: NetworkDiagnosticReport) {
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        SectionHeader(title = stringResource(R.string.health_notes_title))
        Spacer(Modifier.height(8.dp))
        report.notes.distinct().forEach { note ->
            Text(
                text = "· ${diagnosticNoteText(note)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(4.dp))
        }
    }
}

@Composable
private fun LimitsBlock(report: NetworkDiagnosticReport) {
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        SectionHeader(title = stringResource(R.string.health_limits_title))
        Spacer(Modifier.height(8.dp))
        report.limits.distinct().forEach { limit ->
            Text(
                text = "· ${diagnosticLimitText(limit)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(4.dp))
        }
    }
}

@Composable
private fun confidenceColor(confidence: Confidence) = when (confidence) {
    Confidence.HIGH -> StatusPositive
    Confidence.MEDIUM -> StatusCaution
    Confidence.LOW -> MaterialTheme.colorScheme.onSurfaceVariant
}

private fun millis(value: Double?): String =
    value?.let { "${formatDecimal(it, 0)} ms" } ?: "—"

@Composable
private fun reportLabelsFor(report: NetworkDiagnosticReport): ReportLabels {
    val unavailable = stringResource(R.string.value_unavailable)
    val transportLabels = mutableMapOf<Transport, String>()
    for (transport in Transport.entries) transportLabels[transport] = transportLabel(transport)
    val causeLabels = mutableMapOf<BottleneckCause, String>()
    for (cause in BottleneckCause.entries) causeLabels[cause] = bottleneckCauseLabel(cause)
    val confidenceLabels = mutableMapOf<Confidence, String>()
    for (confidence in Confidence.entries) confidenceLabels[confidence] = confidenceLabel(confidence)
    val gradeLabels = mutableMapOf<StabilityGrade, String>()
    for (grade in StabilityGrade.entries) gradeLabels[grade] = stabilityGradeLabel(grade)
    val limitLabels = mutableMapOf<DiagnosticLimit, String>()
    for (limit in DiagnosticLimit.entries) limitLabels[limit] = diagnosticLimitText(limit)
    val evidenceLabels = mutableMapOf<EvidenceKind, String>()
    for (kind in EvidenceKind.entries) evidenceLabels[kind] = evidenceKindLabel(kind)
    val suitabilityLabels = mutableMapOf<RealtimeSuitability, String>()
    for (value in RealtimeSuitability.entries) suitabilityLabels[value] = realtimeSuitabilityLabel(value)
    val qualityLabels = mutableMapOf<StreamingQuality, String>()
    for (value in StreamingQuality.entries) qualityLabels[value] = streamingQualityLabel(value)
    val bufferLabels = mutableMapOf<BufferRisk, String>()
    for (value in BufferRisk.entries) bufferLabels[value] = bufferRiskLabel(value)
    return ReportLabels(
        title = stringResource(R.string.health_title),
        generated = stringResource(R.string.health_last_run),
        generatedAt = formatTimestamp(report.generatedAtMillis),
        network = stringResource(R.string.health_title),
        transport = stringResource(R.string.label_link),
        vpn = stringResource(R.string.badge_vpn),
        metered = stringResource(R.string.badge_metered),
        score = stringResource(R.string.health_score_title),
        confidence = stringResource(R.string.health_score_confidence),
        samples = stringResource(R.string.health_score_samples),
        bottleneck = stringResource(R.string.health_bottleneck_title),
        evidence = stringResource(R.string.health_evidence_title),
        probeLoss = stringResource(R.string.health_loss_title),
        gaming = stringResource(R.string.health_gaming_title),
        streaming = stringResource(R.string.health_streaming_title),
        limits = stringResource(R.string.health_limits_title),
        yes = stringResource(R.string.value_yes),
        no = stringResource(R.string.value_no),
        unavailable = unavailable,
        transportLabels = transportLabels,
        causeLabels = causeLabels,
        confidenceLabels = confidenceLabels,
        gradeLabels = gradeLabels,
        limitLabels = limitLabels,
        evidenceLabels = evidenceLabels,
        suitabilityLabels = suitabilityLabels,
        qualityLabels = qualityLabels,
        bufferLabels = bufferLabels,
    )
}

@Composable
private fun onExport(report: NetworkDiagnosticReport): () -> Unit {
    val context = LocalContext.current
    val labels = reportLabelsFor(report)
    val chooser = stringResource(R.string.health_export_chooser)
    val subject = stringResource(R.string.health_export_subject)
    return {
        val text = ReportText.build(report, labels)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, subject)
            putExtra(Intent.EXTRA_TEXT, text)
        }
        context.startActivity(Intent.createChooser(send, chooser))
    }
}
