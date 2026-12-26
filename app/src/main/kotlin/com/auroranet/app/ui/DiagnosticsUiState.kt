package com.auroranet.app.ui

import com.auroranet.app.core.diagnostics.NetworkDiagnosticReport

enum class DiagnosticStage { LATENCY, DNS, ANALYZING }

data class DiagnosticsUiState(
    val report: NetworkDiagnosticReport? = null,
    val running: Boolean = false,
    val stage: DiagnosticStage? = null,
    val message: UiMessage? = null,
    val ranAtMillis: Long = 0L,
)
