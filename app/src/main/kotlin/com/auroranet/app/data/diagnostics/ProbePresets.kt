package com.auroranet.app.data.diagnostics

import com.auroranet.app.core.model.ProbeEndpoint
import com.auroranet.app.core.model.ProbeMethod

/**
 * Small, well-known endpoints used as neutral reachability targets. They return an empty body, so
 * a probe transfers essentially no data. Users can add their own target instead.
 */
object ProbePresets {

    const val CUSTOM_ID = "custom"
    const val DEFAULT_ID = "gstatic_204"

    /** Cheapest preset: one TCP handshake, no HTTP request. Used by the stability monitor. */
    const val STABILITY_TARGET_ID = "cloudflare_tcp"

    val presets: List<ProbeEndpoint> = listOf(
        ProbeEndpoint(
            presetId = DEFAULT_ID,
            label = "www.gstatic.com",
            host = "www.gstatic.com",
            path = "/generate_204",
            method = ProbeMethod.HTTPS_HEAD,
        ),
        ProbeEndpoint(
            presetId = "cloudflare_trace",
            label = "1.1.1.1",
            host = "1.1.1.1",
            path = "/cdn-cgi/trace",
            method = ProbeMethod.HTTPS_HEAD,
        ),
        ProbeEndpoint(
            presetId = "cloudflare_tcp",
            label = "1.1.1.1 (TCP)",
            host = "1.1.1.1",
            port = 443,
            method = ProbeMethod.TCP_CONNECT,
        ),
    )

    fun byId(id: String): ProbeEndpoint? = presets.firstOrNull { it.presetId == id }

    fun resolve(id: String, customHost: String): ProbeEndpoint? {
        if (id == CUSTOM_ID) {
            val host = com.auroranet.app.core.validation.EndpointValidator.normalizeHost(customHost)
                ?: return null
            return ProbeEndpoint(
                presetId = CUSTOM_ID,
                label = host,
                host = host,
                path = "/",
                method = ProbeMethod.HTTPS_HEAD,
            )
        }
        return byId(id) ?: presets.first()
    }
}

object DnsTargets {
    val defaults: List<String> = listOf("cloudflare.com", "google.com", "wikipedia.org")
    const val DEFAULT_RAW = "cloudflare.com, google.com, wikipedia.org"

    fun parse(raw: String): List<String> = raw
        .split(',', '\n', ' ')
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .mapNotNull { com.auroranet.app.core.validation.EndpointValidator.normalizeHost(it) }
        .filter { com.auroranet.app.core.validation.EndpointValidator.isValidDnsName(it) }
        .distinct()
        .take(MAX_HOSTS)

    private const val MAX_HOSTS = 6
}
