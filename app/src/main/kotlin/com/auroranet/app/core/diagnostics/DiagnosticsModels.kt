package com.auroranet.app.core.diagnostics

import com.auroranet.app.core.model.DnsSummary
import com.auroranet.app.core.model.LatencySummary
import com.auroranet.app.core.model.NetworkSnapshot
import com.auroranet.app.core.model.SignalSnapshot
import com.auroranet.app.core.optimizer.ResolverProbe
import com.auroranet.app.core.rules.StabilityAssessment

/** How much evidence stands behind a statement. Fewer samples can only lower this. */
enum class Confidence { HIGH, MEDIUM, LOW }

/**
 * The one link property the report blames first. It is a ranking of *measured* symptoms, never a
 * diagnosis of the radio or of the carrier: a phone app cannot see those.
 */
enum class BottleneckCause {
    OFFLINE,
    CAPTIVE_PORTAL_OR_FILTERED,
    CONNECTION_DROPS,
    PROBE_LOSS,
    DNS,
    SIGNAL,
    JITTER,
    LATENCY,
    THROUGHPUT,
    NONE,
}

/** A measured fact behind a diagnosis, always carrying the threshold it crossed. */
enum class EvidenceKind {
    NO_CONNECTION,
    NOT_VALIDATED,
    DNS_MEDIAN,
    DNS_FAILURE_RATE,
    LATENCY_MEDIAN,
    JITTER,
    PROBE_FAILURE_RATE,
    SIGNAL_STRENGTH,
    THROUGHPUT,
    NETWORK_DROPS,
    SAMPLE_COUNT,
    RESOLVER_NOT_VALIDATED,
}

enum class EvidenceUnit { MS, PERCENT, DBM, MBPS, COUNT }

data class DiagnosticEvidence(
    val kind: EvidenceKind,
    val measured: Double? = null,
    val threshold: Double? = null,
    val unit: EvidenceUnit = EvidenceUnit.COUNT,
)

/**
 * The only actions the report is allowed to offer. Each one is either a measurement the app can run
 * itself or an Android screen the user must confirm; none of them changes a setting silently.
 */
enum class SafeAction {
    NONE,
    RE_MEASURE,
    OPEN_OPTIMIZER,
    OPEN_STABILITY,
    OPEN_SPEED_TEST,
    ALLOW_SIGNAL_PERMISSION,
}

data class BottleneckDiagnosis(
    val cause: BottleneckCause,
    val confidence: Confidence,
    val evidence: List<DiagnosticEvidence> = emptyList(),
    val action: SafeAction = SafeAction.NONE,
)

/** The inputs that feed the composite score. Kept explicit so the score is explainable. */
enum class ScoreInput { LATENCY, JITTER, PROBE_LOSS, DNS, SIGNAL }

data class ScoreComponent(
    val input: ScoreInput,
    /** Normalised weight across the inputs that were actually available. */
    val weight: Double,
    val subScore: Double,
)

enum class StabilityGrade { EXCELLENT, GOOD, FAIR, POOR }

/**
 * Transparent composite of the measured inputs. [score] is null when there is not enough evidence:
 * an unavailable metric is excluded from the weighted sum instead of being scored as zero.
 */
data class NetworkStabilityScore(
    val score: Int?,
    val grade: StabilityGrade?,
    val confidence: Confidence,
    val sampleCount: Int,
    val components: List<ScoreComponent> = emptyList(),
    val availableInputs: Int = 0,
)

/** How probe loss was observed. There is deliberately no ICMP option. */
enum class ProbeLossMethod { TCP_OR_HTTPS_PROBE }

/**
 * Share of probes that got no answer. It is reported as *probe loss*, not as definitive packet loss:
 * a failed TCP/HTTPS probe can also be a filtered port, a captive portal or a server problem.
 */
data class ProbeLossEstimate(
    val attempts: Int,
    val failures: Int,
    val fraction: Double?,
    val adequate: Boolean,
    val method: ProbeLossMethod = ProbeLossMethod.TCP_OR_HTTPS_PROBE,
)

enum class RealtimeSuitability { GOOD, PLAYABLE, POOR, UNKNOWN }

data class GamingProfile(
    val suitability: RealtimeSuitability,
    val latencyMillis: Double?,
    val jitterMillis: Double?,
    val probeLossFraction: Double?,
    val confidence: Confidence,
    val evidence: List<DiagnosticEvidence> = emptyList(),
)

enum class StreamingQuality { BELOW_SD, SD, HD, FHD, UHD, UNKNOWN }

enum class BufferRisk { LOW, MEDIUM, HIGH, UNKNOWN }

data class StreamingProfile(
    val estimatedQuality: StreamingQuality,
    val bufferRisk: BufferRisk,
    val throughputMbps: Double?,
    val jitterMillis: Double?,
    val probeLossFraction: Double?,
    val confidence: Confidence,
    val evidence: List<DiagnosticEvidence> = emptyList(),
)

/** Hard platform/product limits that belong next to a diagnostic report, not in small print. */
enum class DiagnosticLimit {
    NO_ICMP_PACKET_LOSS,
    PROBE_LOSS_NOT_DEFINITIVE,
    NO_PING_CONTROL,
    NO_STREAMING_INTERCEPTION,
    NO_RADIO_CONTROL,
    NO_LATENCY_CONTROL,
    NO_WIFI_DETAIL,
    VPN_PATH_MEASURED,
    NO_INVENTED_VALUES,
    SPEED_ENDPOINT_REQUIRED,
}

/** What the report could not measure this time. Rendered so an absence never looks like a zero. */
enum class DiagnosticNote {
    LATENCY_NOT_MEASURED,
    DNS_NOT_MEASURED,
    SIGNAL_UNAVAILABLE,
    STABILITY_NOT_MEASURED,
    THROUGHPUT_NOT_MEASURED,
    RESOLVERS_NOT_MEASURED,
    RESOLVERS_NOT_VALIDATED,
    VPN_ACTIVE,
    METERED_LINK,
    WIFI_LINK,
    CELLULAR_LINK,
    DROPS_OBSERVED,
}

data class DiagnosticInput(
    val network: NetworkSnapshot?,
    val signal: SignalSnapshot?,
    val latency: LatencySummary? = null,
    val dns: DnsSummary? = null,
    val throughputMbps: Double? = null,
    val resolverProbes: List<ResolverProbe> = emptyList(),
    val stability: StabilityAssessment? = null,
    val drops: Int = 0,
)

data class NetworkDiagnosticReport(
    val generatedAtMillis: Long,
    val network: NetworkSnapshot?,
    val causes: List<BottleneckDiagnosis>,
    val score: NetworkStabilityScore,
    val loss: ProbeLossEstimate,
    val gaming: GamingProfile,
    val streaming: StreamingProfile,
    val limits: List<DiagnosticLimit>,
    val notes: List<DiagnosticNote>,
) {
    val primaryCause: BottleneckDiagnosis? get() = causes.firstOrNull()
    val secondaryCauses: List<BottleneckDiagnosis> get() = causes.drop(1)
}

object DiagnosticThresholds {
    const val MIN_LATENCY_SAMPLES = 4
    const val MIN_LOSS_ATTEMPTS = 6

    const val LOSS_CAUTION = 0.10
    const val LOSS_WARNING = 0.20

    const val LATENCY_CAUTION_MS = 150.0
    const val LATENCY_WARNING_MS = 300.0

    const val JITTER_CAUTION_MS = 50.0
    const val JITTER_WARNING_MS = 100.0

    const val DNS_CAUTION_MS = 120.0
    const val DNS_WARNING_MS = 250.0
    const val DNS_FAILURE_CAUTION = 0.10
    const val DNS_FAILURE_WARNING = 0.30

    const val THROUGHPUT_CAUTION_MBPS = 5.0

    const val DROPS_CAUTION = 2

    const val SCORE_MIN_COMPONENTS = 2
    const val SCORE_MIN_SAMPLES = 4
    const val SCORE_HIGH_SAMPLES = 10
    const val SCORE_MEDIUM_SAMPLES = 6

    const val SCORE_LATENCY_BEST_MS = 60.0
    const val SCORE_LATENCY_WORST_MS = 400.0
    const val SCORE_JITTER_BEST_MS = 15.0
    const val SCORE_JITTER_WORST_MS = 150.0
    const val SCORE_LOSS_WORST = 0.35
    const val SCORE_DNS_BEST_MS = 40.0
    const val SCORE_DNS_WORST_MS = 300.0

    const val GAME_LATENCY_GOOD_MS = 80.0
    const val GAME_LATENCY_PLAYABLE_MS = 150.0
    const val GAME_JITTER_GOOD_MS = 30.0
    const val GAME_JITTER_PLAYABLE_MS = 60.0
    const val GAME_LOSS_GOOD = 0.02
    const val GAME_LOSS_PLAYABLE = 0.08

    const val STREAM_SD_MBPS = 2.5
    const val STREAM_HD_MBPS = 5.0
    const val STREAM_FHD_MBPS = 10.0
    const val STREAM_UHD_MBPS = 25.0
}
