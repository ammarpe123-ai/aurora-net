package com.auroranet.app.data.connectivity

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Build
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat
import com.auroranet.app.core.model.NetworkSnapshot
import com.auroranet.app.core.model.Transport
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Reads Android's own view of the active network. It never inspects, redirects or intercepts
 * traffic: everything here is metadata reported by ConnectivityManager/TelephonyManager.
 */
class ConnectivityRepository(private val context: Context) {

    private val connectivityManager: ConnectivityManager? =
        context.getSystemService(ConnectivityManager::class.java)

    private val telephonyManager: TelephonyManager? =
        context.getSystemService(TelephonyManager::class.java)

    fun snapshot(): NetworkSnapshot = readSnapshot()

    fun observe(): Flow<NetworkSnapshot> = callbackFlow {
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                trySend(readSnapshot())
            }

            override fun onLost(network: Network) {
                trySend(readSnapshot())
            }

            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                trySend(readSnapshot())
            }
        }
        try {
            connectivityManager?.registerDefaultNetworkCallback(callback)
        } catch (e: RuntimeException) {
            // Registration can fail while the system is shutting down; the snapshot below still works.
        }
        trySend(readSnapshot())
        val ticker = launch {
            while (isActive) {
                delay(REFRESH_INTERVAL_MS)
                trySend(readSnapshot())
            }
        }
        awaitClose {
            ticker.cancel()
            runCatching { connectivityManager?.unregisterNetworkCallback(callback) }
        }
    }.distinctUntilChanged()

    @Suppress("DEPRECATION")
    private fun readSnapshot(): NetworkSnapshot {
        val now = System.currentTimeMillis()
        val cm = connectivityManager
        if (cm == null) {
            return NetworkSnapshot(now, connected = false, transport = Transport.NONE, vpnActive = false)
        }
        val active = cm.activeNetwork
        val caps = active?.let { cm.getNetworkCapabilities(it) }
        if (active == null || caps == null) {
            return NetworkSnapshot(
                now,
                connected = false,
                transport = Transport.NONE,
                vpnActive = isVpnPresent(cm),
                roaming = roamingOrNull(),
            )
        }

        val vpn = caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) || isVpnPresent(cm)
        val transport = primaryTransport(caps)
        val available = availableTransports(cm)
        val underlying = if (vpn) available - Transport.VPN else emptySet()

        return NetworkSnapshot(
            timestampMillis = now,
            connected = true,
            transport = transport,
            vpnActive = vpn,
            underlyingTransports = underlying,
            validated = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED),
            internetCapable = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET),
            metered = !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED),
            roaming = roamingOrNull(),
            cellularGeneration = cellularGenerationOrNull(),
            downstreamKbps = caps.linkDownstreamBandwidthKbps.takeIf { it > 0 },
            upstreamKbps = caps.linkUpstreamBandwidthKbps.takeIf { it > 0 },
            availableTransports = available,
        )
    }

    private fun primaryTransport(caps: NetworkCapabilities): Transport = when {
        caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> Transport.VPN
        caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> Transport.CELLULAR
        caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> Transport.WIFI
        caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> Transport.ETHERNET
        caps.hasTransport(NetworkCapabilities.TRANSPORT_BLUETOOTH) -> Transport.BLUETOOTH
        else -> Transport.OTHER
    }

    /**
     * A VPN app can hold its tunnel even when it is not the default network. Only the presence of
     * the VPN transport is reported; the app never joins or inspects that tunnel.
     */
    @Suppress("DEPRECATION")
    private fun isVpnPresent(cm: ConnectivityManager): Boolean = try {
        cm.allNetworks.any { network ->
            cm.getNetworkCapabilities(network)?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
        }
    } catch (e: RuntimeException) {
        false
    }

    /**
     * Every transport Android reports as available right now. Used only to describe the device's
     * options ("Wi-Fi is also available"); the app never switches between them.
     */
    @Suppress("DEPRECATION")
    private fun availableTransports(cm: ConnectivityManager): Set<Transport> = try {
        cm.allNetworks.mapNotNull { network ->
            val caps = cm.getNetworkCapabilities(network) ?: return@mapNotNull null
            when {
                caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> Transport.VPN
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> Transport.CELLULAR
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> Transport.WIFI
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> Transport.ETHERNET
                caps.hasTransport(NetworkCapabilities.TRANSPORT_BLUETOOTH) -> Transport.BLUETOOTH
                else -> null
            }
        }.toSet()
    } catch (e: RuntimeException) {
        emptySet()
    }

    private fun roamingOrNull(): Boolean? {
        val tm = telephonyManager ?: return null
        return try {
            tm.isNetworkRoaming
        } catch (e: SecurityException) {
            null
        } catch (e: RuntimeException) {
            null
        }
    }

    private fun cellularGenerationOrNull(): String? {
        val tm = telephonyManager ?: return null
        if (!hasPhoneStatePermission()) return null
        return try {
            @Suppress("DEPRECATION")
            networkTypeLabel(tm.dataNetworkType)
        } catch (e: SecurityException) {
            null
        } catch (e: RuntimeException) {
            null
        }
    }

    private fun hasPhoneStatePermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_PHONE_STATE) ==
            PackageManager.PERMISSION_GRANTED

    companion object {
        private const val REFRESH_INTERVAL_MS = 10_000L

        fun networkTypeLabel(type: Int): String? = when (type) {
            TelephonyManager.NETWORK_TYPE_NR -> "5G NR"
            TelephonyManager.NETWORK_TYPE_LTE -> "LTE"
            TelephonyManager.NETWORK_TYPE_HSPAP -> "HSPA+"
            TelephonyManager.NETWORK_TYPE_HSDPA, TelephonyManager.NETWORK_TYPE_HSUPA,
            TelephonyManager.NETWORK_TYPE_UMTS -> "3G"
            TelephonyManager.NETWORK_TYPE_EDGE, TelephonyManager.NETWORK_TYPE_GPRS,
            TelephonyManager.NETWORK_TYPE_CDMA, TelephonyManager.NETWORK_TYPE_1xRTT,
            TelephonyManager.NETWORK_TYPE_IDEN -> "2G"
            TelephonyManager.NETWORK_TYPE_EVDO_0, TelephonyManager.NETWORK_TYPE_EVDO_A,
            TelephonyManager.NETWORK_TYPE_EVDO_B, TelephonyManager.NETWORK_TYPE_EHRPD -> "3G (EVDO)"
            TelephonyManager.NETWORK_TYPE_UNKNOWN -> null
            else -> if (Build.VERSION.SDK_INT >= 29 && type == 20) "5G NSA" else null
        }
    }
}
