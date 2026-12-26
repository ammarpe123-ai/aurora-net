package com.auroranet.app

import android.app.Application
import android.content.Context
import com.auroranet.app.data.connectivity.ConnectivityRepository
import com.auroranet.app.data.diagnostics.DiagnosticRunner
import com.auroranet.app.data.diagnostics.DnsBenchmark
import com.auroranet.app.data.diagnostics.LatencyProbe
import com.auroranet.app.data.diagnostics.SpeedTestRunner
import com.auroranet.app.data.diagnostics.StabilityMonitorRunner
import com.auroranet.app.data.local.HistoryRepository
import com.auroranet.app.data.local.ProbeUsageRepository
import com.auroranet.app.data.local.SettingsRepository
import com.auroranet.app.data.optimizer.NetworkAssessor
import com.auroranet.app.data.optimizer.ResolverProbeClient
import com.auroranet.app.data.optimizer.SystemNetworkSettings
import com.auroranet.app.data.smartdns.SmartDnsController
import com.auroranet.app.data.telephony.SignalRepository

/** Manual dependency container: one instance per process, no DI framework needed at this size. */
class ServiceLocator(context: Context) {
    val connectivity: ConnectivityRepository = ConnectivityRepository(context)
    val signal: SignalRepository = SignalRepository(context)
    val latency: LatencyProbe = LatencyProbe()
    val dns: DnsBenchmark = DnsBenchmark(context)
    val speed: SpeedTestRunner = SpeedTestRunner()
    val settings: SettingsRepository = SettingsRepository(context)
    val history: HistoryRepository = HistoryRepository(context)
    val probeUsage: ProbeUsageRepository = ProbeUsageRepository(context)
    val systemNetwork: SystemNetworkSettings = SystemNetworkSettings(context)
    val resolverProbes: ResolverProbeClient = ResolverProbeClient()
    val stability: StabilityMonitorRunner = StabilityMonitorRunner(latency)
    val diagnostics: DiagnosticRunner = DiagnosticRunner(latency, dns)
    val smartDns: SmartDnsController = SmartDnsController(context)
    val assessor: NetworkAssessor = NetworkAssessor(
        dns = dns,
        latency = latency,
        resolvers = resolverProbes,
        system = systemNetwork,
    )
}

class AuroraApp : Application() {
    lateinit var locator: ServiceLocator
        private set

    override fun onCreate() {
        super.onCreate()
        locator = ServiceLocator(this)
    }
}
