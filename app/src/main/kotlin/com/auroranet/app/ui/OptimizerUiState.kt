package com.auroranet.app.ui

import com.auroranet.app.core.optimizer.ActionId
import com.auroranet.app.core.optimizer.AssessStep
import com.auroranet.app.core.optimizer.BaselineMeasurement
import com.auroranet.app.core.optimizer.MetricComparison
import com.auroranet.app.core.optimizer.NetworkFingerprint
import com.auroranet.app.core.optimizer.OutcomeNarrative
import com.auroranet.app.core.optimizer.OptimizerContext
import com.auroranet.app.core.optimizer.OptimizerPlan
import com.auroranet.app.core.optimizer.OutcomeVerdict
import com.auroranet.app.core.optimizer.RollbackPlan
import com.auroranet.app.core.optimizer.SettingTarget

enum class OptimizePhase { IDLE, ASSESSING, READY, VERIFYING, VERIFIED, FAILED }

enum class ActionStatus {
    /** Suggested, nothing done yet. */
    SUGGESTED,

    /** The Android settings screen was opened; the change itself is still the user's to make. */
    SETTINGS_OPENED,

    /** The app read back the system state and the expected value is in place. */
    DETECTED,

    /** The expected value is not in place yet. */
    NOT_DETECTED,

    /** The action cannot be read back (e.g. a radio re-registration), so only measurement can confirm it. */
    CONFIRM_BY_MEASUREMENT,

    /** Opening the screen failed on this build. */
    FAILED,
}

data class ActionRecord(
    val id: ActionId,
    val status: ActionStatus,
    val resolverHost: String? = null,
    val atMillis: Long = 0L,
)

data class PendingSetting(
    val target: SettingTarget,
    val actionId: ActionId,
    val expectedHostname: String? = null,
)

data class OptimizerVerification(
    val before: BaselineMeasurement,
    val after: BaselineMeasurement,
    val comparisons: List<MetricComparison>,
    val verdict: OutcomeVerdict,
    val narrative: OutcomeNarrative,
)

data class OptimizeUiState(
    val phase: OptimizePhase = OptimizePhase.IDLE,
    val step: AssessStep? = null,
    val context: OptimizerContext? = null,
    val plan: OptimizerPlan? = null,
    val records: List<ActionRecord> = emptyList(),
    val pending: PendingSetting? = null,
    val verification: OptimizerVerification? = null,
    val rollback: RollbackPlan = RollbackPlan(),
    val message: UiMessage? = null,
    /** When the resolver probes behind [context] were measured, so a re-run can reuse them. */
    val probedAtMillis: Long = 0L,
    val probeFingerprint: NetworkFingerprint? = null,
    /** True when this run reused earlier probe results instead of probing again. */
    val probesReused: Boolean = false,
) {
    fun recordFor(id: ActionId): ActionRecord? = records.lastOrNull { it.id == id }

    val running: Boolean
        get() = phase == OptimizePhase.ASSESSING || phase == OptimizePhase.VERIFYING

    /**
     * True only when Android confirmed a Private DNS change and the value from before that change was
     * actually readable, so the undo button always has a real target.
     */
    val canRollback: Boolean get() = rollback.canRestore
}
