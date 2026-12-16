package com.auroranet.app

import android.app.Application
import android.content.Context
import com.auroranet.app.data.connectivity.ConnectivityRepository
import com.auroranet.app.data.diagnostics.DnsBenchmark
import com.auroranet.app.data.diagnostics.LatencyProbe
import com.auroranet.app.data.diagnostics.SpeedTestRunner
import com.auroranet.app.data.local.HistoryRepository
import com.auroranet.app.data.local.SettingsRepository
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
}

class AuroraApp : Application() {
    lateinit var locator: ServiceLocator
        private set

    override fun onCreate() {
        super.onCreate()
        locator = ServiceLocator(this)
    }
}
