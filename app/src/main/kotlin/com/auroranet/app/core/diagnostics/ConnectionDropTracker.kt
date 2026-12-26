package com.auroranet.app.core.diagnostics

/**
 * Counts connectivity transitions inside one foreground monitoring window.
 *
 * It is fed only by snapshots the monitor already polls, so it adds no service, no wake lock and no
 * background work. A "drop" is a transition from connected to disconnected, not a failed probe: a
 * failed probe is already reported separately and can have other causes.
 */
data class ConnectionDropTracker(
    val drops: Int = 0,
    val connected: Boolean? = null,
    val disconnectedSinceMillis: Long? = null,
    val lastUpdateMillis: Long? = null,
) {

    fun update(isConnected: Boolean, atMillis: Long): ConnectionDropTracker {
        val last = lastUpdateMillis
        // Ignore a clock that moves backwards instead of inventing a negative outage.
        if (last != null && atMillis < last) return this
        val wasConnected = connected
        val dropped = wasConnected == true && !isConnected
        return copy(
            drops = drops + if (dropped) 1 else 0,
            connected = isConnected,
            disconnectedSinceMillis = when {
                isConnected -> null
                wasConnected == null -> atMillis
                else -> disconnectedSinceMillis ?: atMillis
            },
            lastUpdateMillis = atMillis,
        )
    }

    /** Milliseconds offline so far, including an outage still in progress at [nowMillis]. */
    fun outageMillis(nowMillis: Long): Long {
        val since = disconnectedSinceMillis ?: return 0L
        return (nowMillis - since).coerceAtLeast(0L)
    }
}
