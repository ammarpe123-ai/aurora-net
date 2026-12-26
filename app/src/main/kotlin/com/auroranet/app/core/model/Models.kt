package com.auroranet.app.core.model

/**
 * Coarse transport classification. Kept separate from Android's NetworkCapabilities so that
 * mapping and presentation logic stays unit-testable without an emulator.
 */
enum class Transport { CELLULAR, WIFI, ETHERNET, BLUETOOTH, VPN, OTHER, NONE }

enum class ConnectionStatus { ONLINE, LIMITED, NO_INTERNET, OFFLINE }

data class NetworkSnapshot(
    val timestampMillis: Long,
    val connected: Boolean,
    val transport: Transport,
    val vpnActive: Boolean,
    val underlyingTransports: Set<Transport> = emptySet(),
    val validated: Boolean = false,
    val internetCapable: Boolean = false,
    val metered: Boolean = false,
    val roaming: Boolean? = null,
    val cellularGeneration: String? = null,
    val downstreamKbps: Int? = null,
    val upstreamKbps: Int? = null,
    /** Transports Android currently reports as available, not only the default one. */
    val availableTransports: Set<Transport> = emptySet(),
) {
    val status: ConnectionStatus
        get() = NetworkStatusMapper.map(this)
}

/**
 * Status mapping is deliberately conservative: "online" requires a validated internet capability.
 * A connected-but-unvalidated network is reported as limited rather than as working internet.
 */
object NetworkStatusMapper {
    fun map(snapshot: NetworkSnapshot): ConnectionStatus = when {
        !snapshot.connected -> ConnectionStatus.OFFLINE
        snapshot.validated && snapshot.internetCapable -> ConnectionStatus.ONLINE
        snapshot.internetCapable -> ConnectionStatus.LIMITED
        else -> ConnectionStatus.NO_INTERNET
    }
}

enum class SimState { READY, ABSENT, PIN_REQUIRED, PUK_REQUIRED, NETWORK_LOCKED, PERM_DISABLED, NOT_READY, UNKNOWN }

enum class SignalAvailability {
    AVAILABLE,
    PERMISSION_REQUIRED,
    NO_SIM,
    AIRPLANE_MODE,
    UNSUPPORTED,
    UNKNOWN,
}

enum class SignalQuality { EXCELLENT, GOOD, FAIR, WEAK, VERY_WEAK, UNKNOWN }

data class SignalSnapshot(
    val timestampMillis: Long,
    val availability: SignalAvailability,
    val level: Int? = null,
    val levelMax: Int = 4,
    val dbm: Int? = null,
    val rsrp: Int? = null,
    val rsrq: Int? = null,
    val sinr: Int? = null,
    val networkTypeLabel: String? = null,
    val operatorName: String? = null,
    val simState: SimState = SimState.UNKNOWN,
    val roaming: Boolean? = null,
    val dataEnabled: Boolean? = null,
    val modemCount: Int = 1,
    val detailNote: String? = null,
) {
    val quality: SignalQuality
        get() = SignalQualityMapper.classify(rsrp, dbm, level)
}

/**
 * Thresholds follow widely used public 3GPP reference bands (RSRP for LTE/NR, dBm for legacy).
 * They are descriptive categories, not a guarantee of user-perceived performance.
 */
object SignalQualityMapper {
    const val RSRP_EXCELLENT = -80
    const val RSRP_GOOD = -95
    const val RSRP_FAIR = -105
    const val RSRP_WEAK = -115

    const val DBM_EXCELLENT = -75
    const val DBM_GOOD = -85
    const val DBM_FAIR = -100
    const val DBM_WEAK = -110

    fun fromRsrp(rsrp: Int?): SignalQuality {
        if (rsrp == null || rsrp >= 0) return SignalQuality.UNKNOWN
        return when {
            rsrp >= RSRP_EXCELLENT -> SignalQuality.EXCELLENT
            rsrp >= RSRP_GOOD -> SignalQuality.GOOD
            rsrp >= RSRP_FAIR -> SignalQuality.FAIR
            rsrp >= RSRP_WEAK -> SignalQuality.WEAK
            else -> SignalQuality.VERY_WEAK
        }
    }

    fun fromDbm(dbm: Int?): SignalQuality {
        if (dbm == null || dbm >= 0) return SignalQuality.UNKNOWN
        return when {
            dbm >= DBM_EXCELLENT -> SignalQuality.EXCELLENT
            dbm >= DBM_GOOD -> SignalQuality.GOOD
            dbm >= DBM_FAIR -> SignalQuality.FAIR
            dbm >= DBM_WEAK -> SignalQuality.WEAK
            else -> SignalQuality.VERY_WEAK
        }
    }

    fun fromLevel(level: Int?, levelMax: Int = 4): SignalQuality {
        if (level == null || level < 0) return SignalQuality.UNKNOWN
        val max = levelMax.coerceAtLeast(1)
        return when {
            level >= max -> SignalQuality.EXCELLENT
            level >= max - 1 -> SignalQuality.GOOD
            level >= 2 -> SignalQuality.FAIR
            level == 1 -> SignalQuality.WEAK
            else -> SignalQuality.VERY_WEAK
        }
    }

    fun classify(rsrp: Int?, dbm: Int?, level: Int?): SignalQuality {
        if (rsrp != null && rsrp < 0) return fromRsrp(rsrp)
        if (dbm != null && dbm < 0) return fromDbm(dbm)
        return fromLevel(level)
    }
}

enum class ProbeMethod { TCP_CONNECT, HTTPS_HEAD }

data class ProbeEndpoint(
    val label: String,
    val host: String,
    val port: Int = 443,
    val path: String = "/",
    val method: ProbeMethod = ProbeMethod.HTTPS_HEAD,
    val presetId: String? = null,
) {
    val display: String
        get() = if (method == ProbeMethod.TCP_CONNECT) "$host:$port (TCP)" else "https://$host$path"
}

data class ProbeSample(
    val index: Int,
    val success: Boolean,
    val rttMillis: Double? = null,
    val error: String? = null,
)

data class LatencySummary(
    val attempts: Int,
    val successes: Int,
    val failures: Int,
    val failureRate: Double,
    val minMillis: Double?,
    val medianMillis: Double?,
    val p95Millis: Double?,
    val maxMillis: Double?,
    val jitterMillis: Double?,
)

data class LatencyReport(
    val id: String,
    val endpoint: ProbeEndpoint,
    val startedAtMillis: Long,
    val finishedAtMillis: Long,
    val samples: List<ProbeSample>,
    val summary: LatencySummary,
    val vpnActive: Boolean,
    val transport: Transport,
)

data class DnsSample(
    val host: String,
    val index: Int,
    val success: Boolean,
    val rttMillis: Double? = null,
    val addressCount: Int = 0,
    val error: String? = null,
)

data class DnsSummary(
    val queries: Int,
    val successes: Int,
    val failures: Int,
    val failureRate: Double,
    val minMillis: Double?,
    val medianMillis: Double?,
    val p95Millis: Double?,
    val maxMillis: Double?,
)

data class DnsReport(
    val id: String,
    val startedAtMillis: Long,
    val finishedAtMillis: Long,
    val hosts: List<String>,
    val samples: List<DnsSample>,
    val summary: DnsSummary,
    val vpnActive: Boolean,
    val transport: Transport,
    val resolverLabel: String,
)

enum class TransferDirection { DOWNLOAD, UPLOAD }

enum class StopReason { COMPLETED, BYTE_LIMIT, TIME_LIMIT, ERROR, NOT_CONFIGURED }

data class SpeedTestConfig(
    val downloadUrl: String? = null,
    val uploadUrl: String? = null,
    val maxBytes: Long = 8L * 1024 * 1024,
    val maxDurationMillis: Long = 15_000L,
)

data class TransferResult(
    val direction: TransferDirection,
    val host: String?,
    val bytes: Long,
    val durationMillis: Long,
    val bitsPerSecond: Double?,
    val stopReason: StopReason,
    val httpStatus: Int? = null,
    val error: String? = null,
)

data class SpeedTestReport(
    val id: String,
    val timestampMillis: Long,
    val download: TransferResult?,
    val upload: TransferResult?,
    val vpnActive: Boolean,
    val transport: Transport,
    val metered: Boolean,
)

enum class InsightSeverity { WARNING, CAUTION, INFO, POSITIVE }

enum class InsightType {
    COLLECTING,
    OFFLINE,
    NO_VALIDATED_INTERNET,
    WIFI_TRANSPORT_NOTICE,
    VPN_ACTIVE,
    METERED_CONNECTION,
    ROAMING_ACTIVE,
    NO_SIM,
    AIRPLANE_MODE,
    SIGNAL_PERMISSION_MISSING,
    WEAK_SIGNAL,
    FAIR_SIGNAL,
    HIGH_LATENCY,
    ELEVATED_JITTER,
    HIGH_FAILURE_RATE,
    DNS_SLOW,
    DNS_FAILURES,
    SPEED_ENDPOINT_NOT_CONFIGURED,
    LOW_THROUGHPUT,
    GOOD_THROUGHPUT,
    STABLE_CONNECTION,
}

data class Insight(
    val type: InsightType,
    val severity: InsightSeverity,
    val value: Double? = null,
    val threshold: Double? = null,
)

data class InsightInput(
    val network: NetworkSnapshot?,
    val signal: SignalSnapshot?,
    val latency: LatencyReport?,
    val dns: DnsReport?,
    val speed: SpeedTestReport?,
    val speedEndpointConfigured: Boolean,
    val phonePermissionGranted: Boolean,
)

enum class HistoryKind { NETWORK, LATENCY, DNS, SPEED, DIAGNOSTIC }

/**
 * History records store numbers and machine-readable tags only, never free text, so the UI can
 * re-render them in the current language and nothing personal is persisted.
 */
@kotlinx.serialization.Serializable
data class HistoryRecord(
    val id: String,
    val timestampMillis: Long,
    val kind: HistoryKind,
    val metrics: Map<String, Double> = emptyMap(),
    val tags: Map<String, String> = emptyMap(),
)

object HistoryMetricKeys {
    const val MEDIAN_MS = "median_ms"
    const val P95_MS = "p95_ms"
    const val JITTER_MS = "jitter_ms"
    const val FAILURE_RATE = "failure_rate"
    const val ATTEMPTS = "attempts"
    const val QUERIES = "queries"
    const val DOWNLOAD_MBPS = "download_mbps"
    const val UPLOAD_MBPS = "upload_mbps"
    const val DOWNSTREAM_KBPS = "downstream_kbps"
    const val UPSTREAM_KBPS = "upstream_kbps"
    const val SIGNAL_DBM = "signal_dbm"
    const val STABILITY_SCORE = "stability_score"
    const val PROBE_LOSS = "probe_loss"
}

object HistoryTagKeys {
    const val TRANSPORT = "transport"
    const val ENDPOINT = "endpoint"
    const val VPN = "vpn"
    const val STATUS = "status"
    const val BOTTLENECK = "bottleneck"
    const val CONFIDENCE = "confidence"
}
