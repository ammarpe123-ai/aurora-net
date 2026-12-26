package com.auroranet.app.ui

import com.auroranet.app.core.model.ProbeSample
import com.auroranet.app.core.rules.StabilityAssessment
import com.auroranet.app.core.rules.StabilitySuggestion

/**
 * State of the live stability monitor. It only ever holds samples the app actually measured while the
 * screen was in the foreground; there is no background collection and therefore no invented history.
 */
data class StabilityUiState(
    val running: Boolean = false,
    val samples: List<ProbeSample> = emptyList(),
    val assessment: StabilityAssessment? = null,
    val suggestions: List<StabilitySuggestion> = emptyList(),
    val networkChanges: Int = 0,
    val drops: Int = 0,
    val startedAtMillis: Long = 0L,
    val targetHost: String? = null,
) {
    val rttMillis: List<Double?>
        get() = samples.map { if (it.success) it.rttMillis else null }

    val completed: Boolean
        get() = !running && samples.isNotEmpty()
}
