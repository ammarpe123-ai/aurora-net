package com.auroranet.app.core.diagnostics

import com.auroranet.app.core.model.DnsSummary
import com.auroranet.app.core.model.LatencySummary
import com.auroranet.app.core.model.NetworkSnapshot
import com.auroranet.app.core.model.Transport
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReportTextTest {

    private val labels = ReportLabels(
        title = "Aurora Net report",
        generated = "Generated",
        generatedAt = "2026-01-01 10:00",
        network = "Network",
        transport = "Transport",
        vpn = "VPN",
        metered = "Metered",
        score = "Score",
        confidence = "Confidence",
        samples = "Samples",
        bottleneck = "Bottleneck",
        evidence = "Evidence",
        probeLoss = "Probe loss",
        gaming = "Gaming",
        streaming = "Streaming",
        limits = "Limits",
        yes = "yes",
        no = "no",
        unavailable = "n/a",
        transportLabels = mapOf(Transport.CELLULAR to "Cellular"),
        causeLabels = BottleneckCause.entries.associateWith { "cause-${it.name}" },
        confidenceLabels = Confidence.entries.associateWith { "confidence-${it.name}" },
        gradeLabels = StabilityGrade.entries.associateWith { "grade-${it.name}" },
        limitLabels = DiagnosticLimit.entries.associateWith { "limit-${it.name}" },
        evidenceLabels = EvidenceKind.entries.associateWith { "evidence-${it.name}" },
        suitabilityLabels = RealtimeSuitability.entries.associateWith { "game-${it.name}" },
        qualityLabels = StreamingQuality.entries.associateWith { "quality-${it.name}" },
        bufferLabels = BufferRisk.entries.associateWith { "buffer-${it.name}" },
    )

    private fun network() = NetworkSnapshot(
        timestampMillis = 1L,
        connected = true,
        transport = Transport.CELLULAR,
        vpnActive = false,
        validated = true,
        internetCapable = true,
        metered = true,
    )

    private fun latency() = LatencySummary(
        attempts = 8,
        successes = 8,
        failures = 0,
        failureRate = 0.0,
        minMillis = 40.0,
        medianMillis = 50.0,
        p95Millis = 60.0,
        maxMillis = 70.0,
        jitterMillis = 10.0,
    )

    private fun dns() = DnsSummary(
        queries = 4,
        successes = 4,
        failures = 0,
        failureRate = 0.0,
        minMillis = 20.0,
        medianMillis = 30.0,
        p95Millis = 40.0,
        maxMillis = 50.0,
    )

    @Test
    fun `report contains measured values, causes and every platform limit`() {
        val report = DiagnosticEngine.evaluate(
            DiagnosticInput(network(), null, latency(), dns(), throughputMbps = 30.0),
        )
        val text = ReportText.build(report, labels)

        assertTrue(text.contains("Aurora Net report"))
        assertTrue(text.contains("2026-01-01 10:00"))
        assertTrue(text.contains("Cellular"))
        assertTrue(text.contains("cause-${report.primaryCause?.cause?.name}"))
        report.score.grade?.let { assertTrue(text.contains("grade-${it.name}")) }
        DiagnosticLimit.entries
            .filterNot { it == DiagnosticLimit.NO_WIFI_DETAIL || it == DiagnosticLimit.VPN_PATH_MEASURED || it == DiagnosticLimit.SPEED_ENDPOINT_REQUIRED }
            .forEach { limit ->
                assertTrue("missing limit $limit", text.contains("limit-${limit.name}"))
            }
        assertFalse(text.contains("null"))
    }

    @Test
    fun `missing measurements render as unavailable instead of zero`() {
        val report = DiagnosticEngine.evaluate(
            DiagnosticInput(network = network(), signal = null, latency = null, dns = null),
        )
        val text = ReportText.build(report, labels)

        assertTrue(text.contains("n/a"))
        assertTrue(text.contains("evidence-${EvidenceKind.SAMPLE_COUNT}"))
        assertFalse(text.contains("0 ms"))
    }

    @Test
    fun `gaming and streaming estimates are labelled as estimates`() {
        val report = DiagnosticEngine.evaluate(
            DiagnosticInput(network(), null, latency(), dns(), throughputMbps = 30.0),
        )
        val text = ReportText.build(report, labels)

        assertTrue(text.contains("game-${report.gaming.suitability.name}"))
        assertTrue(text.contains("quality-${report.streaming.estimatedQuality.name}"))
        assertTrue(text.contains("buffer-${report.streaming.bufferRisk.name}"))
    }
}
