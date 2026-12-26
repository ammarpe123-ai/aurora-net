package com.auroranet.app.core.optimizer

/**
 * What "restore the previous Private DNS value" would target right now.
 *
 * [applied] is true only after Android reported the new value, so a suggestion the user never accepted
 * can never be presented as something to undo. [previous] is captured once, at the start of the run
 * that precedes the change, and is kept across later runs: re-measuring must not move the undo target
 * onto the value the app just helped apply.
 */
data class RollbackPlan(
    val previous: PrivateDnsState? = null,
    val applied: Boolean = false,
) {
    /** True only when there is a readable value to go back to and a change to undo. */
    val canRestore: Boolean get() = applied && previous?.isKnown == true
}

object RollbackCapture {

    /**
     * Recomputes the plan at the start of a run, given the setting Android reports now.
     *
     * - Nothing applied yet: capture what is there now; a later change can be undone to it.
     * - A change is applied and the setting still differs from the capture: keep the original target.
     * - The setting already matches the capture again (the user reverted it, or never applied it):
     *   there is nothing to undo, so the plan starts over from the current value.
     * - The setting became unreadable: keep what we have rather than lose a valid undo target.
     */
    fun next(plan: RollbackPlan, current: PrivateDnsState): RollbackPlan = when {
        !plan.applied -> RollbackPlan(previous = current, applied = false)
        !current.isKnown -> plan
        current == plan.previous -> RollbackPlan(previous = current, applied = false)
        else -> plan
    }

    /** Called when Android confirms that the requested Private DNS value is in place. */
    fun onApplied(plan: RollbackPlan): RollbackPlan = plan.copy(applied = true)

    /** Called when Android confirms the previous value is back; the plan is spent. */
    fun onRestored(plan: RollbackPlan): RollbackPlan = RollbackPlan(previous = plan.previous, applied = false)
}
