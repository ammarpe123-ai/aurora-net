package com.auroranet.app.core.rules

/** An action the user can actually take after an unstable window. The app never applies it itself. */
enum class StabilityAdvice {
    /** Re-register on the network: the probe failure rate is high, not just the latency. */
    REFRESH_CONNECTION,

    /** A DNS provider was validated on this network and Private DNS is not using it. */
    ENABLE_VALIDATED_PRIVATE_DNS,

    /** Metered link with Data Saver off: background traffic competes with the foreground app. */
    ENABLE_DATA_SAVER,

    /** The radio itself is weak; the suggestion is to check the network mode, not to tune it. */
    CHECK_SIGNAL,
}

data class StabilitySuggestion(
    val advice: StabilityAdvice,
    val measured: Double? = null,
    val threshold: Double? = null,
)

/**
 * Turns a classification into a short, ordered list of suggestions that are justified by the evidence
 * in the window. Empty means "nothing to do" — the app never invents an action to look useful.
 */
object StabilityAdvisor {

    fun suggest(
        assessment: StabilityAssessment,
        metered: Boolean,
        dataSaverEnabled: Boolean,
        hasValidatedResolver: Boolean,
        privateDnsUsesValidatedResolver: Boolean,
        signalWeak: Boolean,
    ): List<StabilitySuggestion> {
        if (assessment.state == StabilityState.STABLE || assessment.state == StabilityState.COLLECTING) {
            return emptyList()
        }
        val suggestions = mutableListOf<StabilitySuggestion>()
        val evidence = assessment.evidence.associateBy { it.signal }

        evidence[StabilitySignal.PROBE_FAILURES]?.let {
            suggestions += StabilitySuggestion(StabilityAdvice.REFRESH_CONNECTION, it.measured, it.threshold)
        }

        val latencyEvidence = evidence[StabilitySignal.HIGH_MEDIAN] ?: evidence[StabilitySignal.HIGH_JITTER]
        if (latencyEvidence != null && hasValidatedResolver && !privateDnsUsesValidatedResolver) {
            suggestions += StabilitySuggestion(
                StabilityAdvice.ENABLE_VALIDATED_PRIVATE_DNS,
                latencyEvidence.measured,
                latencyEvidence.threshold,
            )
        }

        if (latencyEvidence != null && metered && !dataSaverEnabled) {
            suggestions += StabilitySuggestion(
                StabilityAdvice.ENABLE_DATA_SAVER,
                latencyEvidence.measured,
                latencyEvidence.threshold,
            )
        }

        if (signalWeak) {
            suggestions += StabilitySuggestion(StabilityAdvice.CHECK_SIGNAL, assessment.medianMillis, null)
        }

        return suggestions
    }
}
