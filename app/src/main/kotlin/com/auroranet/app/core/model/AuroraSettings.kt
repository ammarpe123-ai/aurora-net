package com.auroranet.app.core.model

enum class ThemeMode { SYSTEM, LIGHT, DARK }

data class AuroraSettings(
    val probePresetId: String = "gstatic_204",
    val customProbeHost: String = "",
    val sampleCount: Int = 6,
    val dnsHostsRaw: String = "cloudflare.com, google.com, wikipedia.org",
    val speedDownloadUrl: String = "",
    val speedUploadUrl: String = "",
    val speedMaxMegabytes: Int = 8,
    val speedMaxSeconds: Int = 15,
    val speedConsent: Boolean = false,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val keepHistory: Boolean = true,
    val onboardingSeen: Boolean = false,
) {
    companion object {
        const val MIN_SAMPLES = 3
        const val MAX_SAMPLES = 20
        const val MIN_SPEED_MB = 1
        const val MAX_SPEED_MB = 50
        const val MIN_SPEED_SECONDS = 5
        const val MAX_SPEED_SECONDS = 60
    }

    fun sanitized(): AuroraSettings = copy(
        sampleCount = sampleCount.coerceIn(MIN_SAMPLES, MAX_SAMPLES),
        speedMaxMegabytes = speedMaxMegabytes.coerceIn(MIN_SPEED_MB, MAX_SPEED_MB),
        speedMaxSeconds = speedMaxSeconds.coerceIn(MIN_SPEED_SECONDS, MAX_SPEED_SECONDS),
    )
}
