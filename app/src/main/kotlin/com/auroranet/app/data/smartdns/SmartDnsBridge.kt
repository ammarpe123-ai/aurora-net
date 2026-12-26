package com.auroranet.app.data.smartdns

import com.auroranet.app.core.smartdns.SmartDnsRuntimeState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * One-process bridge between the VpnService and the UI. The service is the only writer; the
 * ViewModel only mirrors this state, so Connect/Disconnect always reflect the real service.
 */
object SmartDnsBridge {

    private val _state = MutableStateFlow(SmartDnsRuntimeState())
    val state: StateFlow<SmartDnsRuntimeState> = _state.asStateFlow()

    fun update(state: SmartDnsRuntimeState) {
        _state.value = state
    }

    fun reset() {
        _state.value = SmartDnsRuntimeState()
    }
}
