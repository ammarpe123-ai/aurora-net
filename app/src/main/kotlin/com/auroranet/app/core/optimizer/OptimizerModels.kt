package com.auroranet.app.core.optimizer

import com.auroranet.app.core.model.NetworkSnapshot
import com.auroranet.app.core.model.SignalSnapshot

/**
 * What the app is allowed to do about a finding. This is the product's capability matrix, and it is
 * deliberately explicit: the app never labels a suggestion as an applied change.
 */
enum class Capability {
    /** Executed by the app itself. Only measurement, validation and rollback capture live here. */
    AUTOMATIC,

    /** A real change that only the user can make in Android Settings (or a runtime permission). */
    USER_CONFIRMED,

    /** Information only; the app cannot act on it. */
    DIAGNOSTIC_ONLY,

    /** Blocked by the platform; documented so the user knows the limit is Android's, not the app's. */
    UNAVAILABLE,
}

enum class SettingTarget { PRIVATE_DNS, AIRPLANE_MODE, DATA_SAVER, NETWORK_OPERATOR, PHONE_PERMISSION, NONE }

enum class ActionId {
    VALIDATE_RESOLVERS,
    SET_PRIVATE_DNS,
    RESTORE_PRIVATE_DNS,
    REFRESH_RADIO,
    RESTRICT_BACKGROUND_DATA,
    CHECK_NETWORK_MODE,
    GRANT_SIGNAL_PERMISSION,
    NO_CHANGE_NEEDED,
}

enum class ActionReason {
    CURRENT_RESOLVER_BROKEN,
    DNS_SLOW,
    DNS_FAILURES,
    FASTER_RESOLVER_AVAILABLE,
    NO_RESOLVER_VALIDATED,
    RESOLVER_VALIDATED,
    ALREADY_BEST_RESOLVER,
    NETWORK_NOT_VALIDATED,
    HIGH_PROBE_FAILURE,
    OFFLINE,
    AIRPLANE_MODE_ON,
    METERED_CONTENTION,
    WEAK_SIGNAL_MODE_CHECK,
    SIGNAL_PERMISSION_MISSING,
    NOTHING_TO_CHANGE,
}

/** Honest statements about controls the app cannot reach. Rendered as its own card, not as advice. */
enum class LimitNote {
    NO_SYSTEM_NETWORK_WRITES,
    VPN_OWNS_ROUTING,
    NO_RADIO_TUNING,
    NO_OTHER_APP_ROUTING,
    NO_GUARANTEE,
    NO_BUNDLED_SPEED_SERVER,
    PORT_853_BLOCKED,
    RESOLVER_UNSTABLE,
    PRIVATE_DNS_UNSUPPORTED,
}

enum class DataSaverState { ENABLED, DISABLED, WHITELISTED, UNKNOWN }

enum class PrivateDnsMode { OFF, OPPORTUNISTIC, HOSTNAME, UNKNOWN }

data class PrivateDnsState(
    val mode: PrivateDnsMode = PrivateDnsMode.UNKNOWN,
    val specifier: String? = null,
) {
    val isKnown: Boolean get() = mode != PrivateDnsMode.UNKNOWN

    /** Non-null only when Android reports a concrete hostname; never inferred. */
    val hostname: String?
        get() = specifier?.trim()?.takeIf { mode == PrivateDnsMode.HOSTNAME && it.isNotEmpty() }
}

/**
 * Parses the two `Settings.Global` values Android uses for Private DNS. Pure so the mapping is
 * unit-testable, and so an unreadable or vendor-specific value degrades to UNKNOWN instead of a guess.
 */
object PrivateDnsStateParser {
    fun parse(modeRaw: String?, specifierRaw: String?): PrivateDnsState {
        val specifier = specifierRaw?.trim()?.takeIf { it.isNotEmpty() }
        return when (modeRaw?.trim()?.lowercase()) {
            "off" -> PrivateDnsState(PrivateDnsMode.OFF, specifier)
            "opportunistic" -> PrivateDnsState(PrivateDnsMode.OPPORTUNISTIC, specifier)
            "hostname" -> PrivateDnsState(PrivateDnsMode.HOSTNAME, specifier)
            else -> PrivateDnsState(PrivateDnsMode.UNKNOWN, specifier)
        }
    }
}

data class ResolverCandidate(
    val providerId: String,
    val host: String,
    /**
     * Known bootstrap IPv4 endpoints for the provider, used to open the DoT connection without a
     * system DNS lookup. Empty for a custom hostname, which is resolved normally.
     */
    val bootstrapAddresses: List<String> = emptyList(),
)

/**
 * Result of the bounded encrypted-DNS (DoT, TCP 853) measurement against one candidate.
 *
 * [rttMillis] is the median *query* round trip measured on an already established TLS session, not
 * the handshake time, so it can be compared with the name-lookup latency the app also measures.
 * [handshakeMillis] carries the handshake cost separately instead of hiding it inside the latency.
 */
data class ResolverProbe(
    val host: String,
    val providerId: String,
    val reachable: Boolean,
    val rttMillis: Double? = null,
    val errorCode: String? = null,
    val isCurrentSetting: Boolean = false,
    val attempts: Int = 1,
    val successes: Int = if (reachable && rttMillis != null) 1 else 0,
    val timeouts: Int = if (errorCode == ERROR_TIMEOUT) 1 else 0,
    /** A successful query proves the TLS handshake and hostname verification passed. */
    val tlsValidated: Boolean = reachable,
    val hostnameMismatch: Boolean = errorCode == ERROR_HOSTNAME_MISMATCH,
    val p95Millis: Double? = null,
    val jitterMillis: Double? = null,
    val handshakeMillis: Double? = null,
    val bytesTransferred: Int = 0,
) {
    val successRate: Double
        get() = if (attempts <= 0) 0.0 else successes.toDouble() / attempts.toDouble()

    companion object {
        const val ERROR_TIMEOUT = "timeout"
        const val ERROR_TLS_FAILED = "tls_failed"
        const val ERROR_HOSTNAME_MISMATCH = "hostname_mismatch"
        const val ERROR_BLOCKED = "blocked"
        const val ERROR_NO_ANSWER = "no_answer"
        const val ERROR_RESOLVE_FAILED = "resolve_failed"
        const val ERROR_BAD_LENGTH = "bad_length"
    }
}

data class BaselineMeasurement(
    val dnsMedianMillis: Double?,
    val dnsFailureRate: Double,
    val dnsQueries: Int,
    val latencyMedianMillis: Double?,
    val latencyFailureRate: Double,
    val latencyAttempts: Int,
) {
    companion object {
        val EMPTY = BaselineMeasurement(null, 0.0, 0, null, 0.0, 0)
    }
}

enum class AssessStep { READING_SETTINGS, DNS_BASELINE, LATENCY_BASELINE, RESOLVER_PROBES, VERIFYING, DONE }

data class OptimizerContext(
    val apiLevel: Int,
    val telephonySupported: Boolean,
    val network: NetworkSnapshot?,
    val signal: SignalSnapshot?,
    val signalPermissionGranted: Boolean,
    val privateDns: PrivateDnsState,
    val dataSaver: DataSaverState,
    val airplaneMode: Boolean?,
    val baseline: BaselineMeasurement,
    val resolverProbes: List<ResolverProbe>,
)

data class RecommendedAction(
    val id: ActionId,
    val capability: Capability,
    val reason: ActionReason,
    val target: SettingTarget = SettingTarget.NONE,
    val resolverHost: String? = null,
    val resolverProviderId: String? = null,
    val measuredValue: Double? = null,
    val threshold: Double? = null,
)

data class OptimizerPlan(
    val actions: List<RecommendedAction>,
    val limits: List<LimitNote>,
) {
    val userActions: List<RecommendedAction>
        get() = actions.filter { it.capability == Capability.USER_CONFIRMED }

    val primary: RecommendedAction? get() = userActions.firstOrNull()
}
