package com.auroranet.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.auroranet.app.R
import com.auroranet.app.core.model.ConnectionStatus
import com.auroranet.app.core.model.InsightSeverity
import com.auroranet.app.core.model.InsightType
import com.auroranet.app.core.model.SignalQuality
import com.auroranet.app.core.model.SimState
import com.auroranet.app.core.model.StopReason
import com.auroranet.app.core.model.TransferDirection
import com.auroranet.app.core.model.Transport
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

// ---------- Pure formatters (unit-testable, locale-aware) ----------

fun formatDecimal(value: Double?, decimals: Int = 0): String {
    if (value == null || value.isNaN() || value.isInfinite()) return "—"
    return String.format(Locale.getDefault(), "%.${decimals}f", value)
}

fun formatPercent(fraction: Double?, decimals: Int = 0): String {
    if (fraction == null || fraction.isNaN()) return "—"
    return String.format(Locale.getDefault(), "%.${decimals}f%%", fraction * 100)
}

fun formatMbps(bitsPerSecond: Double?): String =
    formatDecimal(bitsPerSecond?.div(1_000_000.0), 1)

fun formatKbps(kbps: Int?): String {
    if (kbps == null || kbps <= 0) return "—"
    return if (kbps >= 1000) {
        formatDecimal(kbps / 1000.0, 1) + " Mbps"
    } else {
        "$kbps kbps"
    }
}

fun formatBytes(bytes: Long): String {
    if (bytes <= 0) return "0 B"
    val kb = bytes / 1024.0
    val mb = kb / 1024.0
    return when {
        mb >= 1.0 -> formatDecimal(mb, 2) + " MB"
        kb >= 1.0 -> formatDecimal(kb, 1) + " KB"
        else -> "$bytes B"
    }
}

fun formatTimestamp(millis: Long): String {
    val formatter = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM)
        .withLocale(Locale.getDefault())
    return formatter.format(Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()))
}

fun formatSignalValue(value: Int?, unit: String): String =
    if (value == null) "—" else "$value $unit"

// ---------- Localized labels ----------

@Composable
fun transportLabel(transport: Transport): String = stringResource(
    when (transport) {
        Transport.CELLULAR -> R.string.transport_cellular
        Transport.WIFI -> R.string.transport_wifi
        Transport.ETHERNET -> R.string.transport_ethernet
        Transport.BLUETOOTH -> R.string.transport_bluetooth
        Transport.VPN -> R.string.transport_vpn
        Transport.OTHER -> R.string.transport_other
        Transport.NONE -> R.string.transport_none
    },
)

@Composable
fun statusLabel(status: ConnectionStatus): String = stringResource(
    when (status) {
        ConnectionStatus.ONLINE -> R.string.status_online
        ConnectionStatus.LIMITED -> R.string.status_limited
        ConnectionStatus.NO_INTERNET -> R.string.status_no_internet
        ConnectionStatus.OFFLINE -> R.string.status_offline
    },
)

@Composable
fun qualityLabel(quality: SignalQuality): String = stringResource(
    when (quality) {
        SignalQuality.EXCELLENT -> R.string.quality_excellent
        SignalQuality.GOOD -> R.string.quality_good
        SignalQuality.FAIR -> R.string.quality_fair
        SignalQuality.WEAK -> R.string.quality_weak
        SignalQuality.VERY_WEAK -> R.string.quality_very_weak
        SignalQuality.UNKNOWN -> R.string.value_unavailable
    },
)

@Composable
fun simStateLabel(state: SimState): String = stringResource(
    when (state) {
        SimState.READY -> R.string.sim_ready
        SimState.ABSENT -> R.string.sim_absent
        SimState.PIN_REQUIRED -> R.string.sim_pin_required
        SimState.PUK_REQUIRED -> R.string.sim_puk_required
        SimState.NETWORK_LOCKED -> R.string.sim_network_locked
        SimState.PERM_DISABLED -> R.string.sim_perm_disabled
        SimState.NOT_READY -> R.string.sim_not_ready
        SimState.UNKNOWN -> R.string.value_unknown
    },
)

@Composable
fun stopReasonLabel(reason: StopReason): String = stringResource(
    when (reason) {
        StopReason.COMPLETED -> R.string.stop_completed
        StopReason.BYTE_LIMIT -> R.string.stop_byte_limit
        StopReason.TIME_LIMIT -> R.string.stop_time_limit
        StopReason.ERROR -> R.string.stop_error
        StopReason.NOT_CONFIGURED -> R.string.stop_not_configured
    },
)

@Composable
fun directionLabel(direction: TransferDirection): String = stringResource(
    when (direction) {
        TransferDirection.DOWNLOAD -> R.string.speed_download
        TransferDirection.UPLOAD -> R.string.speed_upload
    },
)

@Composable
fun severityLabel(severity: InsightSeverity): String = stringResource(
    when (severity) {
        InsightSeverity.WARNING -> R.string.severity_warning
        InsightSeverity.CAUTION -> R.string.severity_caution
        InsightSeverity.INFO -> R.string.severity_info
        InsightSeverity.POSITIVE -> R.string.severity_positive
    },
)

@Composable
fun insightTitle(type: InsightType): String = stringResource(
    when (type) {
        InsightType.COLLECTING -> R.string.insight_collecting_title
        InsightType.OFFLINE -> R.string.insight_offline_title
        InsightType.NO_VALIDATED_INTERNET -> R.string.insight_no_validated_internet_title
        InsightType.WIFI_TRANSPORT_NOTICE -> R.string.insight_wifi_notice_title
        InsightType.VPN_ACTIVE -> R.string.insight_vpn_active_title
        InsightType.METERED_CONNECTION -> R.string.insight_metered_title
        InsightType.ROAMING_ACTIVE -> R.string.insight_roaming_title
        InsightType.NO_SIM -> R.string.insight_no_sim_title
        InsightType.AIRPLANE_MODE -> R.string.insight_airplane_title
        InsightType.SIGNAL_PERMISSION_MISSING -> R.string.insight_permission_title
        InsightType.WEAK_SIGNAL -> R.string.insight_weak_signal_title
        InsightType.FAIR_SIGNAL -> R.string.insight_fair_signal_title
        InsightType.HIGH_LATENCY -> R.string.insight_high_latency_title
        InsightType.ELEVATED_JITTER -> R.string.insight_jitter_title
        InsightType.HIGH_FAILURE_RATE -> R.string.insight_failures_title
        InsightType.DNS_SLOW -> R.string.insight_dns_slow_title
        InsightType.DNS_FAILURES -> R.string.insight_dns_failures_title
        InsightType.SPEED_ENDPOINT_NOT_CONFIGURED -> R.string.insight_speed_endpoint_title
        InsightType.LOW_THROUGHPUT -> R.string.insight_low_throughput_title
        InsightType.GOOD_THROUGHPUT -> R.string.insight_good_throughput_title
        InsightType.STABLE_CONNECTION -> R.string.insight_stable_title
    },
)

@Composable
fun insightBody(type: InsightType): String = stringResource(
    when (type) {
        InsightType.COLLECTING -> R.string.insight_collecting_body
        InsightType.OFFLINE -> R.string.insight_offline_body
        InsightType.NO_VALIDATED_INTERNET -> R.string.insight_no_validated_internet_body
        InsightType.WIFI_TRANSPORT_NOTICE -> R.string.insight_wifi_notice_body
        InsightType.VPN_ACTIVE -> R.string.insight_vpn_active_body
        InsightType.METERED_CONNECTION -> R.string.insight_metered_body
        InsightType.ROAMING_ACTIVE -> R.string.insight_roaming_body
        InsightType.NO_SIM -> R.string.insight_no_sim_body
        InsightType.AIRPLANE_MODE -> R.string.insight_airplane_body
        InsightType.SIGNAL_PERMISSION_MISSING -> R.string.insight_permission_body
        InsightType.WEAK_SIGNAL -> R.string.insight_weak_signal_body
        InsightType.FAIR_SIGNAL -> R.string.insight_fair_signal_body
        InsightType.HIGH_LATENCY -> R.string.insight_high_latency_body
        InsightType.ELEVATED_JITTER -> R.string.insight_jitter_body
        InsightType.HIGH_FAILURE_RATE -> R.string.insight_failures_body
        InsightType.DNS_SLOW -> R.string.insight_dns_slow_body
        InsightType.DNS_FAILURES -> R.string.insight_dns_failures_body
        InsightType.SPEED_ENDPOINT_NOT_CONFIGURED -> R.string.insight_speed_endpoint_body
        InsightType.LOW_THROUGHPUT -> R.string.insight_low_throughput_body
        InsightType.GOOD_THROUGHPUT -> R.string.insight_good_throughput_body
        InsightType.STABLE_CONNECTION -> R.string.insight_stable_body
    },
)

@Composable
fun messageText(message: UiMessage): String = stringResource(
    when (message) {
        UiMessage.LATENCY_SAVED -> R.string.msg_latency_saved
        UiMessage.DNS_SAVED -> R.string.msg_dns_saved
        UiMessage.SPEED_SAVED -> R.string.msg_speed_saved
        UiMessage.NEEDS_CONSENT -> R.string.msg_needs_consent
        UiMessage.NEEDS_ENDPOINT -> R.string.msg_needs_endpoint
        UiMessage.INVALID_ENDPOINT -> R.string.msg_invalid_endpoint
        UiMessage.HISTORY_CLEARED -> R.string.msg_history_cleared
        UiMessage.ERROR_GENERIC -> R.string.msg_error_generic
        UiMessage.SPEED_ABORTED -> R.string.msg_speed_aborted
    },
)

@Composable
fun probePresetLabel(presetId: String, fallback: String): String = when (presetId) {
    "gstatic_204" -> stringResource(R.string.probe_gstatic)
    "cloudflare_trace" -> stringResource(R.string.probe_cloudflare)
    "cloudflare_tcp" -> stringResource(R.string.probe_cloudflare_tcp)
    else -> fallback
}

@Composable
fun probeEndpointLabel(host: String, presetId: String?): String =
    if (presetId != null) probePresetLabel(presetId, host) else host
