package com.auroranet.app.core.smartdns

import com.auroranet.app.core.optimizer.ResolverCatalog
import com.auroranet.app.core.validation.EndpointValidator

/**
 * What the DNS-only tunnel connects to upstream: a DoT hostname plus the literal addresses to try.
 *
 * Building this in one pure place prevents a class of bug that is easy to introduce in the UI: pairing
 * a provider's name with another provider's hostname or IPs. A catalog provider only ever maps to its
 * own published DoT hostname and bootstrap endpoints. A custom hostname maps to itself and is resolved
 * by the caller. Anything inconsistent returns null and the caller refuses to start.
 */
data class SmartDnsUpstreamPlan(
    val dotHost: String,
    val bootstrapAddresses: List<String>,
) {
    val needsResolution: Boolean get() = bootstrapAddresses.isEmpty()
}

object SmartDnsUpstream {

    fun planFor(host: String, providerId: String): SmartDnsUpstreamPlan? {
        val normalized = ResolverCatalog.normalizeHost(host) ?: return null
        if (!EndpointValidator.isValidDnsName(normalized) && !EndpointValidator.isValidHost(normalized)) {
            return null
        }
        val provider = ResolverCatalog.providerFor(providerId)
        if (provider == null) {
            // Custom or unknown provider: only a plain hostname is accepted, resolved by the caller.
            return SmartDnsUpstreamPlan(dotHost = normalized, bootstrapAddresses = emptyList())
        }
        val dotHost = provider.dotHost ?: return null
        val matchesProvider = normalized == dotHost || provider.dotAliases.contains(normalized)
        if (!matchesProvider) return null
        return SmartDnsUpstreamPlan(
            dotHost = dotHost,
            bootstrapAddresses = provider.endpoints.filter { EndpointValidator.isValidHost(it) },
        )
    }
}
