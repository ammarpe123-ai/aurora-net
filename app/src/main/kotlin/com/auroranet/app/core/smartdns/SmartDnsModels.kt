package com.auroranet.app.core.smartdns

import com.auroranet.app.core.model.NetworkSnapshot
import com.auroranet.app.core.optimizer.ResolverProbe
import com.auroranet.app.core.optimizer.ResolverRanker
import com.auroranet.app.core.optimizer.ResolverVerdict

/**
 * State of the DNS-only VpnService. It is intentionally separate from a general VPN: the service
 * handles DNS to a virtual resolver and routes nothing else.
 */
enum class SmartDnsConnection {
    IDLE,
    PREPARING,
    CONNECTING,
    CONNECTED,
    RECONNECTING,
    ERROR,
    STOPPED,
}

enum class SmartDnsError {
    PERMISSION_DENIED,
    RESOLVER_UNRESOLVED,
    BUILD_FAILED,
    TLS_FAILED,
    NETWORK_LOST,
    UNSUPPORTED,
    OTHER_VPN,
    REVOKED,
    UPSTREAM_UNREACHABLE,
    UNKNOWN,
}

/** Why Connect is not allowed right now. Each maps to a user-facing explanation. */
enum class SmartDnsBlocker { NO_RESOLVER, NO_NETWORK, OTHER_VPN }

data class SmartDnsResolverOption(
    val host: String,
    val providerId: String,
    val rttMillis: Double?,
    val verdict: ResolverVerdict,
    /** Share of probe attempts that answered on this network; measured, not assumed. */
    val successRate: Double = 1.0,
    val attempts: Int = 0,
) {
    val available: Boolean
        get() = verdict == ResolverVerdict.VALIDATED || verdict == ResolverVerdict.SLOW
}

/**
 * Only resolvers that actually answered the encrypted-DNS probe on this network are eligible.
 * The measured best is offered first, but the user may choose any validated resolver.
 */
object SmartDnsEligibility {

    fun options(probes: List<ResolverProbe>): List<SmartDnsResolverOption> =
        ResolverRanker.rank(probes)
            .filter { ResolverRanker.isReliable(it) }
            .map {
                SmartDnsResolverOption(
                    host = it.host,
                    providerId = it.providerId,
                    rttMillis = it.rttMillis,
                    verdict = ResolverRanker.verdict(it),
                    successRate = it.successRate,
                    attempts = it.attempts,
                )
            }

    fun best(probes: List<ResolverProbe>): SmartDnsResolverOption? = options(probes).firstOrNull()

    fun blocker(
        network: NetworkSnapshot?,
        option: SmartDnsResolverOption?,
        ownConnectionActive: Boolean,
    ): SmartDnsBlocker? = when {
        option == null -> SmartDnsBlocker.NO_RESOLVER
        network == null || !network.connected -> SmartDnsBlocker.NO_NETWORK
        network.vpnActive && !ownConnectionActive -> SmartDnsBlocker.OTHER_VPN
        else -> null
    }
}

/** What the service publishes so the UI can reflect the real tunnel state, not an assumption. */
data class SmartDnsRuntimeState(
    val connection: SmartDnsConnection = SmartDnsConnection.IDLE,
    val host: String? = null,
    val providerId: String? = null,
    val error: SmartDnsError? = null,
    val connectedSinceMillis: Long? = null,
    val queries: Long = 0,
    val failures: Long = 0,
    val upstreamHealthy: Boolean = false,
    val networkAvailable: Boolean = true,
) {
    val isActive: Boolean
        get() = connection == SmartDnsConnection.CONNECTED ||
            connection == SmartDnsConnection.RECONNECTING ||
            connection == SmartDnsConnection.CONNECTING
}

/**
 * The virtual DNS addresses routed into the tunnel. Only these exact destinations enter it, so
 * non-DNS traffic keeps the normal network route. There is deliberately no default route.
 */
object SmartDnsTunnelPlan {
    val IPV4_DNS: ByteArray = byteArrayOf(10.toByte(), 111.toByte(), 222.toByte(), 1)
    val IPV4_LOCAL: ByteArray = byteArrayOf(10.toByte(), 111.toByte(), 222.toByte(), 2)
    val IPV6_DNS: ByteArray = byteArrayOf(
        0xFD.toByte(), 0x00.toByte(), 0x11.toByte(), 0x11.toByte(), 0x22.toByte(), 0x22.toByte(), 0x00.toByte(), 0x00.toByte(),
        0x00.toByte(), 0x00.toByte(), 0x00.toByte(), 0x00.toByte(), 0x00.toByte(), 0x00.toByte(), 0x00.toByte(), 0x01.toByte(),
    )
    val IPV6_LOCAL: ByteArray = byteArrayOf(
        0xFD.toByte(), 0x00.toByte(), 0x11.toByte(), 0x11.toByte(), 0x22.toByte(), 0x22.toByte(), 0x00.toByte(), 0x00.toByte(),
        0x00.toByte(), 0x00.toByte(), 0x00.toByte(), 0x00.toByte(), 0x00.toByte(), 0x00.toByte(), 0x00.toByte(), 0x02.toByte(),
    )

    const val IPV4_DNS_TEXT = "10.111.222.1"
    const val IPV4_LOCAL_TEXT = "10.111.222.2"
    const val IPV6_DNS_TEXT = "fd00:1111:2222::1"
    const val IPV6_LOCAL_TEXT = "fd00:1111:2222::2"

    const val MTU = 1500
    const val DNS_PORT = 53
    const val DOT_PORT = 853

    /** The only routes the builder is allowed to add: host routes for the two virtual resolvers. */
    val routes: List<String> = listOf("$IPV4_DNS_TEXT/32", "$IPV6_DNS_TEXT/128")

    fun isVirtualDns(destination: ByteArray): Boolean =
        destination.contentEquals(IPV4_DNS) || destination.contentEquals(IPV6_DNS)
}
