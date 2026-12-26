package com.auroranet.app.core.rules

import com.auroranet.app.core.model.NetworkSnapshot
import com.auroranet.app.core.model.SignalAvailability
import com.auroranet.app.core.model.SignalQuality
import com.auroranet.app.core.model.SignalSnapshot
import com.auroranet.app.core.model.Transport
import com.auroranet.app.core.optimizer.PrivateDnsMode
import com.auroranet.app.core.optimizer.PrivateDnsState
import com.auroranet.app.core.optimizer.ResolverProbe
import com.auroranet.app.core.optimizer.ResolverRanker

/** One fact the advisor can state about the current link, always with its measured value. */
enum class AdvisorNote {
    OFFLINE,
    CELLULAR_ACTIVE,
    WIFI_ACTIVE,
    VPN_TUNNEL_ACTIVE,
    METERED_LINK,
    UNMETERED_LINK,
    VALIDATED,
    NOT_VALIDATED,
    LINK_ESTIMATE,
    LINK_ESTIMATE_UNAVAILABLE,
    SIGNAL_MEASURED,
    SIGNAL_UNAVAILABLE,
    SIGNAL_WEAK,
    COMPARISON_AVAILABLE,
    COMPARISON_UNAVAILABLE,
    ENCRYPTED_DNS_VALIDATED,
    ENCRYPTED_DNS_NOT_VALIDATED,
    ENCRYPTED_DNS_NOT_MEASURED,
}

data class AdvisorNoteItem(
    val note: AdvisorNote,
    val measured: Double? = null,
    /** Second value for notes that carry two numbers (e.g. down/up link estimate). */
    val secondary: Double? = null,
)

/** What the advisor recommends. It never switches networks; that is the user's decision. */
enum class AdvisorRecommendation {
    FIX_CONNECTION_FIRST,
    VALIDATE_DNS_FIRST,
    COMPARE_LINKS_MANUALLY,
    STAY_ON_CURRENT_LINK,
}

data class ConnectionAdvice(
    val notes: List<AdvisorNoteItem>,
    val comparisonAvailable: Boolean,
    /** True when offering a comparison could spend mobile data, so the app must ask first. */
    val dataCostDisclosureRequired: Boolean,
    val recommendation: AdvisorRecommendation,
)

data class ConnectionAdvisorInput(
    val network: NetworkSnapshot?,
    val signal: SignalSnapshot?,
    val privateDns: PrivateDnsState? = null,
    val resolverProbes: List<ResolverProbe> = emptyList(),
    val latencyMedianMillis: Double? = null,
)

/**
 * Describes the current link honestly and points at what can be improved.
 *
 * Hard rules encoded here:
 * - a VPN is reported, never disabled, and the app never claims to know which route traffic takes;
 * - a Wi-Fi/mobile comparison is only offered when Android actually reports both transports, and it is
 *   always the user who switches (the app has no API to do it, by design);
 * - no number is invented: a missing link estimate or signal reading produces an explicit
 *   "unavailable" note instead of a guess.
 */
object ConnectionAdvisor {

    fun assess(input: ConnectionAdvisorInput): ConnectionAdvice {
        val network = input.network
        val notes = mutableListOf<AdvisorNoteItem>()

        if (network == null || !network.connected) {
            notes += AdvisorNoteItem(AdvisorNote.OFFLINE)
            return ConnectionAdvice(
                notes = notes,
                comparisonAvailable = false,
                dataCostDisclosureRequired = false,
                recommendation = AdvisorRecommendation.FIX_CONNECTION_FIRST,
            )
        }

        when (network.transport) {
            Transport.CELLULAR -> notes += AdvisorNoteItem(AdvisorNote.CELLULAR_ACTIVE)
            Transport.WIFI -> notes += AdvisorNoteItem(AdvisorNote.WIFI_ACTIVE)
            Transport.VPN -> notes += AdvisorNoteItem(AdvisorNote.VPN_TUNNEL_ACTIVE)
            else -> Unit
        }
        if (network.vpnActive && network.transport != Transport.VPN) {
            notes += AdvisorNoteItem(AdvisorNote.VPN_TUNNEL_ACTIVE)
        }

        notes += if (network.metered) {
            AdvisorNoteItem(AdvisorNote.METERED_LINK)
        } else {
            AdvisorNoteItem(AdvisorNote.UNMETERED_LINK)
        }

        notes += if (network.validated) {
            AdvisorNoteItem(AdvisorNote.VALIDATED)
        } else {
            AdvisorNoteItem(AdvisorNote.NOT_VALIDATED)
        }

        val downstream = network.downstreamKbps
        val upstream = network.upstreamKbps
        notes += if (downstream != null || upstream != null) {
            AdvisorNoteItem(
                note = AdvisorNote.LINK_ESTIMATE,
                measured = downstream?.toDouble(),
                secondary = upstream?.toDouble(),
            )
        } else {
            AdvisorNoteItem(AdvisorNote.LINK_ESTIMATE_UNAVAILABLE)
        }

        val signal = input.signal
        val signalMeasured = signal != null &&
            signal.availability == SignalAvailability.AVAILABLE &&
            (signal.rsrp != null || signal.dbm != null)
        when {
            !signalMeasured -> notes += AdvisorNoteItem(AdvisorNote.SIGNAL_UNAVAILABLE)
            signal!!.quality in setOf(SignalQuality.WEAK, SignalQuality.VERY_WEAK) ->
                notes += AdvisorNoteItem(
                    AdvisorNote.SIGNAL_WEAK,
                    measured = (signal.rsrp ?: signal.dbm)?.toDouble(),
                )
            else -> notes += AdvisorNoteItem(
                AdvisorNote.SIGNAL_MEASURED,
                measured = (signal.rsrp ?: signal.dbm)?.toDouble(),
            )
        }

        val validatedResolver = ResolverRanker.recommended(input.resolverProbes)
        val currentProbe = input.resolverProbes.firstOrNull { it.isCurrentSetting }
        val privateDns = input.privateDns
        val dnsNote = when {
            input.resolverProbes.isEmpty() -> AdvisorNote.ENCRYPTED_DNS_NOT_MEASURED
            privateDns?.mode == PrivateDnsMode.HOSTNAME && currentProbe != null && !currentProbe.reachable ->
                AdvisorNote.ENCRYPTED_DNS_NOT_VALIDATED
            validatedResolver != null && privateDns?.hostname == validatedResolver.host ->
                AdvisorNote.ENCRYPTED_DNS_VALIDATED
            validatedResolver != null -> AdvisorNote.ENCRYPTED_DNS_NOT_VALIDATED
            else -> AdvisorNote.ENCRYPTED_DNS_NOT_MEASURED
        }
        notes += AdvisorNoteItem(
            note = dnsNote,
            measured = validatedResolver?.rttMillis ?: currentProbe?.rttMillis,
            secondary = input.latencyMedianMillis,
        )

        val available = network.availableTransports
        val comparisonAvailable = Transport.CELLULAR in available && Transport.WIFI in available

        notes += if (comparisonAvailable) {
            AdvisorNoteItem(AdvisorNote.COMPARISON_AVAILABLE)
        } else {
            AdvisorNoteItem(AdvisorNote.COMPARISON_UNAVAILABLE)
        }

        val recommendation = when {
            !network.validated -> AdvisorRecommendation.FIX_CONNECTION_FIRST
            dnsNote == AdvisorNote.ENCRYPTED_DNS_NOT_VALIDATED -> AdvisorRecommendation.VALIDATE_DNS_FIRST
            comparisonAvailable -> AdvisorRecommendation.COMPARE_LINKS_MANUALLY
            else -> AdvisorRecommendation.STAY_ON_CURRENT_LINK
        }

        return ConnectionAdvice(
            notes = notes,
            comparisonAvailable = comparisonAvailable,
            dataCostDisclosureRequired = comparisonAvailable && network.metered,
            recommendation = recommendation,
        )
    }
}
