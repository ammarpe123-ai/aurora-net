package com.auroranet.app.data.optimizer

import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.provider.Settings
import com.auroranet.app.core.optimizer.DataSaverState
import com.auroranet.app.core.optimizer.PrivateDnsState
import com.auroranet.app.core.optimizer.PrivateDnsStateParser

/**
 * Reads the few system network settings that a normal app is allowed to *read*. Writing them requires
 * WRITE_SECURE_SETTINGS, which is only granted to system apps, so this class never writes anything.
 *
 * Every read is defensive: vendor builds and future versions may refuse a key, and an unreadable
 * value must degrade to "unknown" rather than to a guess.
 */
class SystemNetworkSettings(private val context: Context) {

    fun privateDns(): PrivateDnsState = try {
        val resolver = context.contentResolver
        PrivateDnsStateParser.parse(
            modeRaw = Settings.Global.getString(resolver, KEY_PRIVATE_DNS_MODE),
            specifierRaw = Settings.Global.getString(resolver, KEY_PRIVATE_DNS_SPECIFIER),
        )
    } catch (e: SecurityException) {
        PrivateDnsState()
    } catch (e: RuntimeException) {
        PrivateDnsState()
    }

    fun airplaneModeOn(): Boolean? = try {
        val value = Settings.Global.getInt(context.contentResolver, Settings.Global.AIRPLANE_MODE_ON, -1)
        if (value < 0) null else value == 1
    } catch (e: SecurityException) {
        null
    } catch (e: RuntimeException) {
        null
    }

    fun dataSaver(): DataSaverState {
        val manager = context.getSystemService(ConnectivityManager::class.java) ?: return DataSaverState.UNKNOWN
        return try {
            when (manager.restrictBackgroundStatus) {
                ConnectivityManager.RESTRICT_BACKGROUND_STATUS_ENABLED -> DataSaverState.ENABLED
                ConnectivityManager.RESTRICT_BACKGROUND_STATUS_WHITELISTED -> DataSaverState.WHITELISTED
                ConnectivityManager.RESTRICT_BACKGROUND_STATUS_DISABLED -> DataSaverState.DISABLED
                else -> DataSaverState.UNKNOWN
            }
        } catch (e: RuntimeException) {
            DataSaverState.UNKNOWN
        }
    }

    fun telephonySupported(): Boolean =
        context.packageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY)

    private companion object {
        // AOSP settings keys; the matching Settings.Global constants are not part of the public SDK.
        const val KEY_PRIVATE_DNS_MODE = "private_dns_mode"
        const val KEY_PRIVATE_DNS_SPECIFIER = "private_dns_specifier"
    }
}
