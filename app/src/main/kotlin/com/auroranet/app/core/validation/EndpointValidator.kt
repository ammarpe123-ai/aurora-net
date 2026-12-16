package com.auroranet.app.core.validation

import java.net.URI
import java.net.URISyntaxException

sealed interface UrlValidation {
    data class Valid(val url: String, val host: String) : UrlValidation
    data class Invalid(val reason: Reason) : UrlValidation

    enum class Reason { EMPTY, NOT_HTTPS, MALFORMED, MISSING_HOST, EMBEDDED_CREDENTIALS }
}

/**
 * Only HTTPS targets are accepted. Credentials embedded in a URL are rejected so the app never
 * stores or sends secrets, and the host is validated before any socket is opened.
 */
object EndpointValidator {

    private val hostPattern = Regex("^[A-Za-z0-9]([A-Za-z0-9-]{0,61}[A-Za-z0-9])?(\\.[A-Za-z0-9]([A-Za-z0-9-]{0,61}[A-Za-z0-9])?)*$")
    private val ipv4Pattern = Regex("^(\\d{1,3}\\.){3}\\d{1,3}$")

    fun validateHttps(raw: String): UrlValidation {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return UrlValidation.Invalid(UrlValidation.Reason.EMPTY)
        // Scheme and authority are checked as text first: java.net.URI rejects some host-less
        // inputs before we can tell "no host" apart from "not a URL at all".
        val schemeEnd = trimmed.indexOf("://")
        if (schemeEnd <= 0) return UrlValidation.Invalid(UrlValidation.Reason.MALFORMED)
        val scheme = trimmed.substring(0, schemeEnd)
        if (!scheme.equals("https", ignoreCase = true)) {
            return UrlValidation.Invalid(UrlValidation.Reason.NOT_HTTPS)
        }
        val authority = trimmed.substring(schemeEnd + 3)
            .substringBefore('/')
            .substringBefore('?')
            .substringBefore('#')
        if (authority.isEmpty()) return UrlValidation.Invalid(UrlValidation.Reason.MISSING_HOST)
        val uri = try {
            URI(trimmed)
        } catch (e: URISyntaxException) {
            return UrlValidation.Invalid(UrlValidation.Reason.MALFORMED)
        }
        if (uri.userInfo != null) {
            return UrlValidation.Invalid(UrlValidation.Reason.EMBEDDED_CREDENTIALS)
        }
        val host = uri.host ?: return UrlValidation.Invalid(UrlValidation.Reason.MISSING_HOST)
        if (!isValidHost(host)) return UrlValidation.Invalid(UrlValidation.Reason.MALFORMED)
        return UrlValidation.Valid(trimmed, host)
    }

    /** A hostname usable for a DNS lookup: a dotted name or an IP literal, never a bare label. */
    fun isValidDnsName(host: String): Boolean =
        isValidHost(host) && (host.contains('.') || host.contains(':'))

    /** Accepts a plain DNS name, IPv4 literal or a bracketed/unbracketed IPv6 literal. */
    fun isValidHost(host: String): Boolean {
        val value = host.trim()
        if (value.isEmpty() || value.length > 253) return false
        if (value.startsWith("[") && value.endsWith("]")) return value.length > 2
        if (value.contains(':')) return true // IPv6 literal
        if (ipv4Pattern.matches(value)) {
            return value.split('.').all { it.toIntOrNull()?.let { octet -> octet in 0..255 } == true }
        }
        return hostPattern.matches(value)
    }

    /** Normalizes a host typed by the user (strips scheme, path and port). */
    fun normalizeHost(raw: String): String? {
        val trimmed = raw.trim().removePrefix("https://").removePrefix("http://")
        val host = trimmed.substringBefore('/').substringBefore('?').substringBefore(':')
        return host.takeIf { isValidHost(it) }
    }
}
