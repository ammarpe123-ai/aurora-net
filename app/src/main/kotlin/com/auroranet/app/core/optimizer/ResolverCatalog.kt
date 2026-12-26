package com.auroranet.app.core.optimizer

/**
 * Public encrypted-DNS providers whose hostnames are the ones users type into Android's
 * "Private DNS provider hostname" field. Only the hostname is stored here; reachability is never
 * assumed and is always probed on the current network before the app suggests a change.
 */
object ResolverCatalog {

    const val PROVIDER_CUSTOM = "custom"

    val candidates: List<ResolverCandidate> = listOf(
        ResolverCandidate(providerId = "cloudflare", host = "1dot1dot1dot1.cloudflare-dns.com"),
        ResolverCandidate(providerId = "google", host = "dns.google"),
        ResolverCandidate(providerId = "quad9", host = "dns.quad9.net"),
    )

    fun byHost(host: String?): ResolverCandidate? {
        val normalized = host?.trim()?.lowercase()?.trimEnd('.') ?: return null
        return candidates.firstOrNull { it.host == normalized }
    }

    fun providerIdFor(host: String?): String = byHost(host)?.providerId ?: PROVIDER_CUSTOM

    /**
     * Candidates to probe: the built-in catalog plus the hostname currently configured on the device,
     * so a broken Private DNS setting is detected rather than assumed to work.
     */
    fun probeTargets(currentHostname: String?): List<ResolverCandidate> {
        val current = currentHostname?.trim()?.lowercase()?.trimEnd('.')?.takeIf { it.isNotEmpty() }
            ?: return candidates
        if (candidates.any { it.host == current }) return candidates
        return candidates + ResolverCandidate(providerId = PROVIDER_CUSTOM, host = current)
    }
}
