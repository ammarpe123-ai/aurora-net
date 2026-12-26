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
import com.auroranet.app.core.optimizer.ActionId
import com.auroranet.app.core.optimizer.ActionReason
import com.auroranet.app.core.optimizer.AssessStep
import com.auroranet.app.core.optimizer.Capability
import com.auroranet.app.core.optimizer.LimitNote
import com.auroranet.app.core.optimizer.MetricKind
import com.auroranet.app.core.optimizer.OutcomeNarrative
import com.auroranet.app.core.optimizer.ResolverVerdict
import com.auroranet.app.core.optimizer.OutcomeVerdict
import com.auroranet.app.core.optimizer.PrivateDnsMode
import com.auroranet.app.core.optimizer.RecommendedAction
import com.auroranet.app.core.optimizer.ResolverCatalog
import com.auroranet.app.core.optimizer.SettingTarget
import com.auroranet.app.core.rules.AdvisorNote
import com.auroranet.app.core.rules.AdvisorRecommendation
import com.auroranet.app.core.rules.StabilityAdvice
import com.auroranet.app.core.rules.StabilitySignal
import com.auroranet.app.core.rules.StabilityState
import com.auroranet.app.core.rules.StabilityTrend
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
        UiMessage.SETTINGS_UNAVAILABLE -> R.string.msg_settings_unavailable
        UiMessage.BUDGET_EXCEEDED -> R.string.msg_budget_exceeded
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

// ---------- Optimizer ----------

@Composable
fun capabilityLabel(capability: Capability): String = stringResource(
    when (capability) {
        Capability.AUTOMATIC -> R.string.cap_automatic
        Capability.USER_CONFIRMED -> R.string.cap_user_confirmed
        Capability.DIAGNOSTIC_ONLY -> R.string.cap_diagnostic
        Capability.UNAVAILABLE -> R.string.cap_unavailable
    },
)

@Composable
fun actionTitle(action: RecommendedAction): String = stringResource(
    when (action.id) {
        ActionId.VALIDATE_RESOLVERS -> R.string.action_validate_resolvers_title
        ActionId.SET_PRIVATE_DNS -> R.string.action_private_dns_title
        ActionId.RESTORE_PRIVATE_DNS -> R.string.action_private_dns_auto_title
        ActionId.REFRESH_RADIO -> R.string.action_refresh_radio_title
        ActionId.RESTRICT_BACKGROUND_DATA -> R.string.action_data_saver_title
        ActionId.CHECK_NETWORK_MODE -> R.string.action_network_mode_title
        ActionId.GRANT_SIGNAL_PERMISSION -> R.string.action_permission_title
        ActionId.NO_CHANGE_NEEDED -> R.string.action_no_change_title
    },
)

@Composable
fun actionBody(action: RecommendedAction): String {
    val host = action.resolverHost.orEmpty()
    val provider = resolverProviderLabel(action.resolverProviderId)
    return when (action.reason) {
        ActionReason.CURRENT_RESOLVER_BROKEN -> stringResource(
            R.string.action_body_resolver_broken,
            host,
            provider,
            formatDecimal(action.measuredValue, 0),
        )
        ActionReason.DNS_SLOW -> stringResource(
            R.string.action_body_dns_slow,
            formatDecimal(action.measuredValue, 0),
            formatDecimal(action.threshold, 0),
            provider,
            host,
        )
        ActionReason.DNS_FAILURES -> stringResource(
            R.string.action_body_dns_failures,
            formatDecimal(action.measuredValue, 0),
            provider,
            host,
        )
        ActionReason.FASTER_RESOLVER_AVAILABLE -> stringResource(
            R.string.action_body_faster_resolver,
            formatDecimal(action.measuredValue, 0),
            formatDecimal(action.threshold, 0),
            provider,
            host,
        )
        ActionReason.NO_RESOLVER_VALIDATED -> stringResource(R.string.action_body_no_resolver)
        ActionReason.RESOLVER_VALIDATED -> stringResource(
            R.string.action_body_resolvers_validated,
            provider,
            formatDecimal(action.measuredValue, 0),
            host,
        )
        ActionReason.ALREADY_BEST_RESOLVER -> stringResource(
            R.string.action_body_already_best,
            formatDecimal(action.measuredValue, 0),
        )
        ActionReason.NETWORK_NOT_VALIDATED -> stringResource(R.string.action_body_not_validated)
        ActionReason.HIGH_PROBE_FAILURE -> stringResource(
            R.string.action_body_probe_failures,
            formatDecimal(action.measuredValue, 0),
        )
        ActionReason.OFFLINE -> stringResource(R.string.action_body_offline)
        ActionReason.AIRPLANE_MODE_ON -> stringResource(R.string.action_body_airplane_on)
        ActionReason.METERED_CONTENTION -> stringResource(
            R.string.action_body_data_saver,
            formatDecimal(action.measuredValue, 0),
        )
        ActionReason.WEAK_SIGNAL_MODE_CHECK -> stringResource(
            R.string.action_body_network_mode,
            formatDecimal(action.measuredValue, 0),
        )
        ActionReason.SIGNAL_PERMISSION_MISSING -> stringResource(R.string.action_body_permission)
        ActionReason.NOTHING_TO_CHANGE -> stringResource(
            R.string.action_body_nothing,
            formatDecimal(action.measuredValue, 0),
        )
    }
}

/** Step-by-step instructions for a change the user must make. Null when the app handles it itself. */
@Composable
fun actionSteps(action: RecommendedAction): String? = when (action.target) {
    SettingTarget.PRIVATE_DNS -> if (action.resolverHost != null) {
        stringResource(R.string.steps_private_dns_host, action.resolverHost)
    } else {
        stringResource(R.string.steps_private_dns_auto)
    }
    SettingTarget.AIRPLANE_MODE -> stringResource(R.string.steps_airplane)
    SettingTarget.DATA_SAVER -> stringResource(R.string.steps_data_saver)
    SettingTarget.NETWORK_OPERATOR -> stringResource(R.string.steps_network_mode)
    SettingTarget.PHONE_PERMISSION, SettingTarget.NONE -> null
}

@Composable
fun actionStatusLabel(status: ActionStatus): String = stringResource(
    when (status) {
        ActionStatus.SUGGESTED -> R.string.status_suggested
        ActionStatus.SETTINGS_OPENED -> R.string.status_settings_opened
        ActionStatus.DETECTED -> R.string.status_detected
        ActionStatus.NOT_DETECTED -> R.string.status_not_detected
        ActionStatus.CONFIRM_BY_MEASUREMENT -> R.string.status_confirm_by_measurement
        ActionStatus.FAILED -> R.string.status_failed
    },
)

@Composable
fun limitNoteText(note: LimitNote): String = stringResource(
    when (note) {
        LimitNote.NO_SYSTEM_NETWORK_WRITES -> R.string.limit_no_system_network_writes
        LimitNote.VPN_OWNS_ROUTING -> R.string.limit_vpn_owns_routing
        LimitNote.NO_RADIO_TUNING -> R.string.limit_no_radio_tuning
        LimitNote.NO_OTHER_APP_ROUTING -> R.string.limit_no_other_app_routing
        LimitNote.NO_GUARANTEE -> R.string.limit_no_guarantee
        LimitNote.NO_BUNDLED_SPEED_SERVER -> R.string.limit_no_bundled_speed_server
        LimitNote.PORT_853_BLOCKED -> R.string.limit_port_853_blocked
        LimitNote.RESOLVER_UNSTABLE -> R.string.limit_resolver_unstable
        LimitNote.PRIVATE_DNS_UNSUPPORTED -> R.string.limit_private_dns_unsupported
    },
)

@Composable
fun assessStepLabel(step: AssessStep): String = stringResource(
    when (step) {
        AssessStep.READING_SETTINGS -> R.string.step_reading_settings
        AssessStep.DNS_BASELINE -> R.string.step_dns_baseline
        AssessStep.LATENCY_BASELINE -> R.string.step_latency_baseline
        AssessStep.RESOLVER_PROBES -> R.string.step_resolver_probes
        AssessStep.VERIFYING -> R.string.step_verifying
        AssessStep.DONE -> R.string.step_done
    },
)

@Composable
fun verdictLabel(verdict: OutcomeVerdict): String = stringResource(
    when (verdict) {
        OutcomeVerdict.IMPROVED -> R.string.verdict_improved
        OutcomeVerdict.NO_CHANGE -> R.string.verdict_no_change
        OutcomeVerdict.WORSE -> R.string.verdict_worse
        OutcomeVerdict.MIXED -> R.string.verdict_mixed
        OutcomeVerdict.INCONCLUSIVE -> R.string.verdict_inconclusive
    },
)

@Composable
fun metricKindLabel(kind: MetricKind): String = stringResource(
    when (kind) {
        MetricKind.DNS_MEDIAN_MS -> R.string.metric_dns_median
        MetricKind.LATENCY_MEDIAN_MS -> R.string.metric_latency_median
        MetricKind.PROBE_FAILURE_RATE -> R.string.metric_probe_failures
    },
)

@Composable
fun outcomeNarrativeLabel(narrative: OutcomeNarrative): String = stringResource(
    when (narrative) {
        OutcomeNarrative.MEASURED_IMPROVEMENT -> R.string.optimize_narrative_improved
        OutcomeNarrative.NO_MEASURABLE_IMPROVEMENT -> R.string.optimize_narrative_none
        OutcomeNarrative.MEASURED_REGRESSION -> R.string.optimize_narrative_regression
        OutcomeNarrative.MIXED_RESULT -> R.string.optimize_narrative_mixed
        OutcomeNarrative.INCONCLUSIVE -> R.string.optimize_narrative_inconclusive
    },
)

@Composable
fun resolverVerdictLabel(verdict: ResolverVerdict): String = stringResource(
    when (verdict) {
        ResolverVerdict.VALIDATED -> R.string.resolver_verdict_validated
        ResolverVerdict.SLOW -> R.string.resolver_verdict_slow
        ResolverVerdict.UNSTABLE -> R.string.resolver_verdict_unstable
        ResolverVerdict.HOSTNAME_MISMATCH -> R.string.resolver_verdict_hostname
        ResolverVerdict.UNREACHABLE -> R.string.resolver_verdict_unreachable
        ResolverVerdict.NOT_MEASURED -> R.string.resolver_verdict_not_measured
    },
)

// ---------- Stability monitor ----------

@Composable
fun stabilityStateLabel(state: StabilityState): String = stringResource(
    when (state) {
        StabilityState.COLLECTING -> R.string.stability_state_collecting
        StabilityState.STABLE -> R.string.stability_state_stable
        StabilityState.DEGRADED -> R.string.stability_state_degraded
        StabilityState.UNSTABLE -> R.string.stability_state_unstable
    },
)

@Composable
fun stabilityTrendLabel(trend: StabilityTrend): String = stringResource(
    when (trend) {
        StabilityTrend.IMPROVING -> R.string.stability_trend_improving
        StabilityTrend.STEADY -> R.string.stability_trend_steady
        StabilityTrend.WORSENING -> R.string.stability_trend_worsening
        StabilityTrend.UNKNOWN -> R.string.stability_trend_unknown
    },
)

@Composable
fun stabilitySignalLabel(signal: StabilitySignal): String = stringResource(
    when (signal) {
        StabilitySignal.FEW_SAMPLES -> R.string.stability_signal_few_samples
        StabilitySignal.HIGH_MEDIAN -> R.string.stability_signal_high_median
        StabilitySignal.HIGH_JITTER -> R.string.stability_signal_high_jitter
        StabilitySignal.PROBE_FAILURES -> R.string.stability_signal_failures
        StabilitySignal.NETWORK_CHANGED -> R.string.stability_signal_changes
    },
)

@Composable
fun stabilityAdviceTitle(advice: StabilityAdvice): String = stringResource(
    when (advice) {
        StabilityAdvice.REFRESH_CONNECTION -> R.string.stability_advice_refresh_title
        StabilityAdvice.ENABLE_VALIDATED_PRIVATE_DNS -> R.string.stability_advice_dns_title
        StabilityAdvice.ENABLE_DATA_SAVER -> R.string.stability_advice_data_saver_title
        StabilityAdvice.CHECK_SIGNAL -> R.string.stability_advice_signal_title
    },
)

@Composable
fun stabilityAdviceBody(advice: StabilityAdvice, measured: Double?): String = when (advice) {
    StabilityAdvice.REFRESH_CONNECTION -> stringResource(
        R.string.stability_advice_refresh_body,
        formatDecimal(measured, 0),
    )
    StabilityAdvice.ENABLE_VALIDATED_PRIVATE_DNS -> stringResource(
        R.string.stability_advice_dns_body,
        formatDecimal(measured, 0),
    )
    StabilityAdvice.ENABLE_DATA_SAVER -> stringResource(R.string.stability_advice_data_saver_body)
    StabilityAdvice.CHECK_SIGNAL -> stringResource(
        R.string.stability_advice_signal_body,
        formatDecimal(measured, 0),
    )
}

// ---------- Connection advisor ----------

@Composable
fun advisorNoteLabel(note: AdvisorNote): String = stringResource(
    when (note) {
        AdvisorNote.OFFLINE -> R.string.advisor_note_offline
        AdvisorNote.CELLULAR_ACTIVE -> R.string.advisor_note_cellular
        AdvisorNote.WIFI_ACTIVE -> R.string.advisor_note_wifi
        AdvisorNote.VPN_TUNNEL_ACTIVE -> R.string.advisor_note_vpn
        AdvisorNote.METERED_LINK -> R.string.advisor_note_metered
        AdvisorNote.UNMETERED_LINK -> R.string.advisor_note_unmetered
        AdvisorNote.VALIDATED -> R.string.advisor_note_validated
        AdvisorNote.NOT_VALIDATED -> R.string.advisor_note_not_validated
        AdvisorNote.LINK_ESTIMATE -> R.string.advisor_note_link_estimate
        AdvisorNote.LINK_ESTIMATE_UNAVAILABLE -> R.string.advisor_note_link_estimate_unavailable
        AdvisorNote.SIGNAL_MEASURED -> R.string.advisor_note_signal_measured
        AdvisorNote.SIGNAL_UNAVAILABLE -> R.string.advisor_note_signal_unavailable
        AdvisorNote.SIGNAL_WEAK -> R.string.advisor_note_signal_weak
        AdvisorNote.COMPARISON_AVAILABLE -> R.string.advisor_note_comparison_available
        AdvisorNote.COMPARISON_UNAVAILABLE -> R.string.advisor_note_comparison_unavailable
        AdvisorNote.ENCRYPTED_DNS_VALIDATED -> R.string.advisor_note_dns_validated
        AdvisorNote.ENCRYPTED_DNS_NOT_VALIDATED -> R.string.advisor_note_dns_not_validated
        AdvisorNote.ENCRYPTED_DNS_NOT_MEASURED -> R.string.advisor_note_dns_not_measured
    },
)

@Composable
fun advisorRecommendationLabel(recommendation: AdvisorRecommendation): String = stringResource(
    when (recommendation) {
        AdvisorRecommendation.FIX_CONNECTION_FIRST -> R.string.advisor_rec_fix_connection
        AdvisorRecommendation.VALIDATE_DNS_FIRST -> R.string.advisor_rec_validate_dns
        AdvisorRecommendation.COMPARE_LINKS_MANUALLY -> R.string.advisor_rec_compare
        AdvisorRecommendation.STAY_ON_CURRENT_LINK -> R.string.advisor_rec_stay
    },
)

@Composable
fun resolverProviderLabel(providerId: String?): String = when (providerId) {
    "cloudflare" -> stringResource(R.string.provider_cloudflare)
    "google" -> stringResource(R.string.provider_google)
    "quad9" -> stringResource(R.string.provider_quad9)
    null -> "—"
    else -> stringResource(R.string.provider_custom)
}

@Composable
fun resolverHostLabel(host: String?): String = host ?: "—"

@Composable
fun privateDnsModeLabel(mode: PrivateDnsMode, specifier: String?): String = when (mode) {
    PrivateDnsMode.OFF -> stringResource(R.string.private_dns_off)
    PrivateDnsMode.OPPORTUNISTIC -> stringResource(R.string.private_dns_automatic)
    PrivateDnsMode.HOSTNAME -> specifier ?: stringResource(R.string.private_dns_hostname)
    PrivateDnsMode.UNKNOWN -> stringResource(R.string.value_unavailable)
}

fun isCatalogProvider(host: String?): Boolean = ResolverCatalog.byHost(host) != null
