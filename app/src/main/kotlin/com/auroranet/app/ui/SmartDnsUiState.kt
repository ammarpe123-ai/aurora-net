package com.auroranet.app.ui

import com.auroranet.app.core.smartdns.ResolverSelectionMode
import com.auroranet.app.core.smartdns.SelectionReason
import com.auroranet.app.core.smartdns.SmartDnsBlocker
import com.auroranet.app.core.smartdns.SmartDnsConnection
import com.auroranet.app.core.smartdns.SmartDnsError
import com.auroranet.app.core.smartdns.SmartDnsResolverOption

data class SmartDnsUiState(
    val options: List<SmartDnsResolverOption> = emptyList(),
    val selectedHost: String? = null,
    val mode: ResolverSelectionMode = ResolverSelectionMode.AUTOMATIC,
    val reason: SelectionReason = SelectionReason.NO_EVIDENCE,
    /** The last automatic pick, shown so the user can see what automatic mode chose. */
    val autoHost: String? = null,
    val autoSelectedAtMillis: Long = 0,
    val connection: SmartDnsConnection = SmartDnsConnection.IDLE,
    val error: SmartDnsError? = null,
    val connectedSinceMillis: Long? = null,
    val queries: Long = 0,
    val failures: Long = 0,
    val upstreamHealthy: Boolean = false,
    val networkAvailable: Boolean = true,
    val blocker: SmartDnsBlocker? = null,
    val starting: Boolean = false,
    val message: UiMessage? = null,
) {
    val selected: SmartDnsResolverOption?
        get() = options.firstOrNull { it.host == selectedHost } ?: options.firstOrNull()

    val automatic: Boolean
        get() = mode == ResolverSelectionMode.AUTOMATIC

    val active: Boolean
        get() = connection == SmartDnsConnection.CONNECTED ||
            connection == SmartDnsConnection.CONNECTING ||
            connection == SmartDnsConnection.RECONNECTING ||
            connection == SmartDnsConnection.PREPARING

    val connected: Boolean
        get() = connection == SmartDnsConnection.CONNECTED ||
            connection == SmartDnsConnection.RECONNECTING
}
