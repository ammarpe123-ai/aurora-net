package com.auroranet.app.core.diagnostics

import com.auroranet.app.core.model.Transport
import java.util.Locale
import kotlin.math.abs

/**
 * Builds the shareable plain-text report from a [NetworkDiagnosticReport] and a label bundle.
 *
 * Labels are supplied by the UI from string resources, so the export follows the app language without
 * putting Compose or Android types into the pure core. The export contains only numbers and
 * machine-readable tags the app already shows; it never adds hostnames from browsing.
 */
data class ReportLabels(
    val title: String,
    val generated: String,
    val generatedAt: String,
    val network: String,
    val transport: String,
    val vpn: String,
    val metered: String,
    val score: String,
    val confidence: String,
    val samples: String,
    val bottleneck: String,
    val evidence: String,
    val probeLoss: String,
    val gaming: String,
    val streaming: String,
    val limits: String,
    val yes: String,
    val no: String,
    val unavailable: String,
    val transportLabels: Map<Transport, String>,
    val causeLabels: Map<BottleneckCause, String>,
    val confidenceLabels: Map<Confidence, String>,
    val gradeLabels: Map<StabilityGrade, String>,
    val limitLabels: Map<DiagnosticLimit, String>,
    val evidenceLabels: Map<EvidenceKind, String>,
    val suitabilityLabels: Map<RealtimeSuitability, String>,
    val qualityLabels: Map<StreamingQuality, String>,
    val bufferLabels: Map<BufferRisk, String>,
)

object ReportText {

    fun build(report: NetworkDiagnosticReport, labels: ReportLabels): String = buildString {
        appendLine(labels.title)
        appendLine("${labels.generated}: ${labels.generatedAt}")
        appendLine(
            "${labels.network} · ${labels.transport}: " +
                "${report.network?.transport?.let { labels.transportLabels[it] } ?: labels.unavailable} · " +
                "${labels.vpn}: ${yesNo(report.network?.vpnActive, labels)} · " +
                "${labels.metered}: ${yesNo(report.network?.metered, labels)}",
        )
        appendLine()
        appendLine("${labels.score}: ${scoreLine(report.score, labels)}")
        appendLine(
            "${labels.confidence}: ${labels.confidenceLabels[report.score.confidence] ?: labels.unavailable} · " +
                "${labels.samples}: ${report.score.sampleCount}",
        )
        appendLine()
        appendLine("${labels.bottleneck}:")
        report.causes.forEach { cause ->
            appendLine("- ${labels.causeLabels[cause.cause] ?: cause.cause.name} " +
                "(${labels.confidenceLabels[cause.confidence] ?: labels.unavailable})")
            cause.evidence.forEach { evidence ->
                appendLine("  · ${evidenceLine(evidence, labels)}")
            }
        }
        appendLine()
        appendLine(
            "${labels.probeLoss}: ${lossLine(report.loss, labels)}",
        )
        appendLine(
            "${labels.gaming}: ${labels.suitabilityLabels[report.gaming.suitability] ?: labels.unavailable} · " +
                "${labels.evidenceLabels[EvidenceKind.LATENCY_MEDIAN] ?: labels.unavailable} " +
                "${number(report.gaming.latencyMillis)} ${unit(EvidenceUnit.MS)} · " +
                "${labels.evidenceLabels[EvidenceKind.JITTER] ?: labels.unavailable} " +
                "${number(report.gaming.jitterMillis)} ${unit(EvidenceUnit.MS)}",
        )
        appendLine(
            "${labels.streaming}: ${labels.qualityLabels[report.streaming.estimatedQuality] ?: labels.unavailable} · " +
                "${labels.bufferLabels[report.streaming.bufferRisk] ?: labels.unavailable} · " +
                "${number(report.streaming.throughputMbps)} ${unit(EvidenceUnit.MBPS)}",
        )
        appendLine()
        appendLine("${labels.limits}:")
        report.limits.forEach { limit ->
            appendLine("- ${labels.limitLabels[limit] ?: limit.name}")
        }
    }

    private fun scoreLine(score: NetworkStabilityScore, labels: ReportLabels): String =
        if (score.score == null) {
            labels.unavailable
        } else {
            "${score.score} / 100 (${score.grade?.let { labels.gradeLabels[it] } ?: labels.unavailable})"
        }

    private fun lossLine(loss: ProbeLossEstimate, labels: ReportLabels): String =
        if (loss.fraction == null) {
            labels.unavailable
        } else {
            "${number(loss.fraction * 100.0, 0)}% (${loss.failures}/${loss.attempts})"
        }

    private fun evidenceLine(evidence: DiagnosticEvidence, labels: ReportLabels): String {
        val label = labels.evidenceLabels[evidence.kind] ?: evidence.kind.name
        val measured = evidence.measured ?: return label
        val threshold = evidence.threshold
        val unit = unit(evidence.unit)
        return if (threshold == null) {
            "$label: ${number(measured)} $unit".trim()
        } else {
            "$label: ${number(measured)} $unit / ${number(threshold)} $unit".trim()
        }
    }

    private fun yesNo(value: Boolean?, labels: ReportLabels): String = when (value) {
        true -> labels.yes
        false -> labels.no
        null -> labels.unavailable
    }

    private fun number(value: Double?, decimals: Int = 1): String {
        if (value == null || value.isNaN() || value.isInfinite()) return "—"
        val rounded = if (abs(value - value.toLong()) < 0.0001) {
            String.format(Locale.ROOT, "%.0f", value)
        } else {
            String.format(Locale.ROOT, "%.${decimals}f", value)
        }
        return rounded
    }

    private fun unit(unit: EvidenceUnit): String = when (unit) {
        EvidenceUnit.MS -> "ms"
        EvidenceUnit.PERCENT -> "%"
        EvidenceUnit.DBM -> "dBm"
        EvidenceUnit.MBPS -> "Mbps"
        EvidenceUnit.COUNT -> ""
    }
}
