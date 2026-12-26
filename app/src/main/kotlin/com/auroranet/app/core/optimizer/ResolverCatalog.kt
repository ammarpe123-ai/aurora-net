package com.auroranet.app.core.optimizer

/**
 * Public encrypted-DNS providers. Every entry is DNS-over-TLS only, because the app's tunnel speaks
 * DoT to a named endpoint and never sends plaintext UDP to a provider address.
 *
 * Each provider carries its published IPv4 primary/secondary endpoints and the DoT hostname whose
 * certificate is validated with SNI + the platform hostname verifier. The IPs are used only as
 * *bootstrap* addresses for the TLS connection (so the app never needs a DNS lookup to reach its own
 * upstream); they are never used for cleartext DNS. Reachability is never assumed: it is probed on the
 * current network before any suggestion or connection, and a provider whose endpoint does not answer
 * is reported as unavailable instead of being hidden.
 *
 * Metadata sources (checked when this catalog was written):
 * - Google Public DNS: https://developers.google.com/speed/public-dns/docs/using (dns.google)
 * - Cloudflare 1.1.1.1: https://developers.cloudflare.com/1.1.1.1/encryption/dns-over-tls/
 * - Quad9: https://www.quad9.net/service/service-addresses-and-features/ (dns.quad9.net)
 * - AdGuard DNS: https://adguard-dns.io/kb/general/dns-providers/ (dns.adguard-dns.com)
 * - Cisco OpenDNS: https://adguard-dns.io/kb/general/dns-providers/ (tls://dns.opendns.com)
 */
object ResolverCatalog {

    const val PROVIDER_CUSTOM = "custom"

    enum class PrivacyProfile {
        /** No content filtering; a general-purpose public resolver. */
        STANDARD,

        /** Blocks ads and trackers. */
        AD_TRACKER_FILTERING,

        /** Blocks domains associated with malware, phishing and botnet command-and-control. */
        MALWARE_BLOCKING,

        /** Content filtering is optional and configured on the provider's own dashboard. */
        CONTENT_FILTERING,
    }

    data class DnsProvider(
        val providerId: String,
        val primaryIpv4: String,
        val secondaryIpv4: String,
        /** The DoT hostname validated with SNI and hostname verification; null when DoT is absent. */
        val dotHost: String?,
        val dotAliases: List<String> = emptyList(),
        val profile: PrivacyProfile,
        /** Short, factual note about what the provider does. Never a claim about speed. */
        val note: String,
    ) {
        val supportsDot: Boolean get() = dotHost != null

        /** Bootstrap endpoints, primary first. Only used to open the TLS connection. */
        val endpoints: List<String> get() = listOf(primaryIpv4, secondaryIpv4)

        val hostnames: List<String>
            get() = listOfNotNull(dotHost) + dotAliases
    }

    val providers: List<DnsProvider> = listOf(
        DnsProvider(
            providerId = "cloudflare",
            primaryIpv4 = "1.1.1.1",
            secondaryIpv4 = "1.0.0.1",
            dotHost = "1dot1dot1dot1.cloudflare-dns.com",
            dotAliases = listOf("one.one.one.one"),
            profile = PrivacyProfile.STANDARD,
            note = "No content filtering. Cloudflare publishes both hostnames for DoT on port 853.",
        ),
        DnsProvider(
            providerId = "google",
            primaryIpv4 = "8.8.8.8",
            secondaryIpv4 = "8.8.4.4",
            dotHost = "dns.google",
            profile = PrivacyProfile.STANDARD,
            note = "No content filtering. Google documents dns.google as the Private DNS hostname.",
        ),
        DnsProvider(
            providerId = "quad9",
            primaryIpv4 = "9.9.9.9",
            secondaryIpv4 = "149.112.112.112",
            dotHost = "dns.quad9.net",
            profile = PrivacyProfile.MALWARE_BLOCKING,
            note = "Blocks malware and phishing domains. No personal-data logging per Quad9.",
        ),
        DnsProvider(
            providerId = "adguard",
            primaryIpv4 = "94.140.14.14",
            secondaryIpv4 = "94.140.15.15",
            dotHost = "dns.adguard-dns.com",
            profile = PrivacyProfile.AD_TRACKER_FILTERING,
            note = "Default AdGuard DNS: blocks ads and trackers. Family/unfiltered use other endpoints.",
        ),
        DnsProvider(
            providerId = "opendns",
            primaryIpv4 = "208.67.222.222",
            secondaryIpv4 = "208.67.220.220",
            dotHost = "dns.opendns.com",
            profile = PrivacyProfile.CONTENT_FILTERING,
            note = "Cisco OpenDNS. Content filtering is optional and configured on the OpenDNS dashboard.",
        ),
    )

    /** Providers the DoT probe and the DNS-only tunnel can actually use. */
    val candidates: List<ResolverCandidate> = providers
        .filter { it.supportsDot }
        .map { provider ->
            ResolverCandidate(
                providerId = provider.providerId,
                host = provider.dotHost!!,
                bootstrapAddresses = provider.endpoints,
            )
        }

    fun providerFor(providerId: String?): DnsProvider? =
        providerId?.let { id -> providers.firstOrNull { it.providerId == id } }

    fun normalizeHost(host: String?): String? =
        host?.trim()?.lowercase()?.trimEnd('.')?.takeIf { it.isNotEmpty() }

    fun byHost(host: String?): ResolverCandidate? {
        val normalized = normalizeHost(host) ?: return null
        return candidates.firstOrNull { candidate ->
            candidate.host == normalized ||
                providerFor(candidate.providerId)?.dotAliases?.contains(normalized) == true
        }
    }

    fun providerIdFor(host: String?): String = byHost(host)?.providerId ?: PROVIDER_CUSTOM

    /**
     * Candidates to probe: the built-in catalog plus the hostname currently configured on the device,
     * so a broken Private DNS setting is detected rather than assumed to work.
     */
    fun probeTargets(currentHostname: String?): List<ResolverCandidate> {
        val current = normalizeHost(currentHostname) ?: return candidates
        if (byHost(current) != null) return candidates
        return candidates + ResolverCandidate(providerId = PROVIDER_CUSTOM, host = current)
    }
}
