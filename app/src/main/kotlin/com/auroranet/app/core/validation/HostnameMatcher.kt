package com.auroranet.app.core.validation

import java.net.InetAddress
import java.security.cert.X509Certificate

/**
 * Certificate hostname verification against the subjectAltName extension.
 *
 * The platform `HttpsURLConnection` verifier is not usable here: on the JVM it is a stub that rejects
 * every name, and relying on it would make the probe and the tunnel disagree. This matcher implements
 * the RFC 6125 rules the providers actually need:
 * - DNS names are compared case-insensitively and ignore a trailing root dot.
 * - A wildcard `*.example.com` matches exactly one left-most label, never the apex and never a
 *   multi-label prefix.
 * - IP addresses are compared with IP SANs (type 7), not DNS SANs.
 *
 * Certificate chain trust is still validated by the platform `TrustManager` during the handshake;
 * this only answers "does the certificate name this host".
 */
object HostnameMatcher {

    private const val SAN_DNS = 2
    private const val SAN_IP = 7

    fun isIpLiteral(host: String): Boolean {
        val value = host.trim()
        if (value.isEmpty()) return false
        if (value.contains(':')) return true
        val parts = value.split('.')
        return parts.size == 4 && parts.all { part ->
            part.isNotEmpty() && part.length <= 3 && part.all { it.isDigit() } &&
                part.toIntOrNull()?.let { it in 0..255 } == true
        }
    }

    fun matches(host: String, certificate: X509Certificate?): Boolean {
        if (certificate == null) return false
        val target = normalize(host) ?: return false
        val sans = runCatching { certificate.subjectAlternativeNames }.getOrNull() ?: return false
        val targetIsIp = isIpLiteral(target)
        for (entry in sans) {
            if (entry.size < 2) continue
            val type = (entry[0] as? Number)?.toInt() ?: continue
            val value = entry[1] as? String ?: continue
            if (targetIsIp) {
                if (type == SAN_IP && sameAddress(target, value)) return true
            } else if (type == SAN_DNS && dnsMatches(target, value)) {
                return true
            }
        }
        return false
    }

    fun dnsMatches(host: String, pattern: String): Boolean {
        val target = normalize(host) ?: return false
        val name = normalize(pattern) ?: return false
        if (!name.startsWith("*.")) return target == name
        val suffix = name.substring(1)
        if (!target.endsWith(suffix)) return false
        val label = target.dropLast(suffix.length)
        return label.isNotEmpty() && !label.contains('.')
    }

    private fun sameAddress(a: String, b: String): Boolean {
        val left = runCatching { InetAddress.getByName(a).hostAddress }.getOrNull() ?: return false
        val right = runCatching { InetAddress.getByName(b).hostAddress }.getOrNull() ?: return false
        return left == right
    }

    private fun normalize(value: String): String? =
        value.trim().lowercase().trimEnd('.').takeIf { it.isNotEmpty() }
}
