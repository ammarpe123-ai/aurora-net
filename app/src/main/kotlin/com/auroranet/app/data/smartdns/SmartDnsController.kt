package com.auroranet.app.data.smartdns

import android.content.Context
import android.content.Intent
import android.net.VpnService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.InetAddress

/**
 * Thin owner of VpnService consent and lifecycle. The UI asks this for the consent Intent, then
 * starts or stops the service. Nothing here ever disables another VPN or writes a system setting.
 */
class SmartDnsController(private val context: Context) {

    fun consentIntent(): Intent? = runCatching { VpnService.prepare(context) }.getOrNull()

    fun isSupported(): Boolean = true

    fun start(host: String, providerId: String, addresses: List<String>) {
        val intent = Intent(context, SmartDnsVpnService::class.java)
            .setAction(SmartDnsVpnService.ACTION_START)
            .putExtra(SmartDnsVpnService.EXTRA_HOST, host)
            .putExtra(SmartDnsVpnService.EXTRA_PROVIDER, providerId)
            .putExtra(SmartDnsVpnService.EXTRA_ADDRESSES, addresses.toTypedArray())
        context.startForegroundService(intent)
    }

    fun stop() {
        context.stopService(Intent(context, SmartDnsVpnService::class.java))
    }

    /**
     * Resolves the resolver host to literal addresses **before** the tunnel exists, so the service
     * never has to resolve its own upstream through the DNS server it is providing.
     */
    suspend fun resolveAddresses(host: String): List<String> = withContext(Dispatchers.IO) {
        InetAddress.getAllByName(host)
            .mapNotNull { it.hostAddress }
            .filter { it.isNotBlank() }
            .distinct()
            .take(MAX_ADDRESSES)
    }

    private companion object {
        const val MAX_ADDRESSES = 4
    }
}
