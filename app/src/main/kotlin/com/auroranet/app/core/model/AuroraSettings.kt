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
    /** Last resolver the user picked for Smart DNS; re-validated against fresh probes before use. */
    val smartDnsHost: String = "",
    /** When true, the resolver is chosen automatically from measured evidence. */
    val smartDnsAuto: Boolean = true,
    /** Last automatic pick, kept so hysteresis/cooldown survive a process restart. */
    val smartDnsAutoHost: String = "",
    /** When the automatic pick last changed; 0 means it has never been set. */
    val smartDnsAutoSelectedAtMillis: Long = 0,
    /** Daily ceiling for the app's own probe traffic on a metered link; 0 means no ceiling. */
    val dailyProbeBudgetMb: Int = DEFAULT_DAILY_PROBE_BUDGET_MB,
) {
    companion object {
        const val MIN_SAMPLES = 3
        const val MAX_SAMPLES = 20
        const val MIN_SPEED_MB = 1
        const val MAX_SPEED_MB = 50
        const val MIN_SPEED_SECONDS = 5
        const val MAX_SPEED_SECONDS = 60
        const val DEFAULT_DAILY_PROBE_BUDGET_MB = 20
        const val MIN_DAILY_PROBE_BUDGET_MB = 0
        const val MAX_DAILY_PROBE_BUDGET_MB = 500
    }

    fun sanitized(): AuroraSettings = copy(
        sampleCount = sampleCount.coerceIn(MIN_SAMPLES, MAX_SAMPLES),
        speedMaxMegabytes = speedMaxMegabytes.coerceIn(MIN_SPEED_MB, MAX_SPEED_MB),
        speedMaxSeconds = speedMaxSeconds.coerceIn(MIN_SPEED_SECONDS, MAX_SPEED_SECONDS),
        dailyProbeBudgetMb = dailyProbeBudgetMb.coerceIn(MIN_DAILY_PROBE_BUDGET_MB, MAX_DAILY_PROBE_BUDGET_MB),
    )
}
