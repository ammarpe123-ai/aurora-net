package com.auroranet.app.data.telephony

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import android.telephony.CellSignalStrengthLte
import android.telephony.CellSignalStrengthNr
import android.telephony.PhoneStateListener
import android.telephony.SignalStrength
import android.telephony.TelephonyCallback
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat
import com.auroranet.app.core.model.SignalAvailability
import com.auroranet.app.core.model.SignalSnapshot
import com.auroranet.app.core.model.SimState
import com.auroranet.app.data.connectivity.ConnectivityRepository
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Reports only the telephony values Android exposes to a normal app. Cell identity (CID/PCI/TAC)
 * needs location permission and is intentionally never requested or shown.
 */
class SignalRepository(private val context: Context) {

    private val telephonyManager: TelephonyManager? =
        context.getSystemService(TelephonyManager::class.java)

    private val hasTelephony: Boolean =
        context.packageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY)

    fun hasPhonePermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_PHONE_STATE) ==
            PackageManager.PERMISSION_GRANTED

    fun snapshot(): SignalSnapshot = readSnapshot()

    fun observe(): Flow<SignalSnapshot> = callbackFlow {
        trySend(readSnapshot())
        val ticker = launch {
            while (isActive) {
                delay(REFRESH_INTERVAL_MS)
                trySend(readSnapshot())
            }
        }
        val unregister = registerCallback { trySend(readSnapshot()) }
        awaitClose {
            ticker.cancel()
            unregister()
        }
    }.distinctUntilChanged()

    private fun registerCallback(onChange: () -> Unit): () -> Unit {
        val tm = telephonyManager ?: return {}
        if (!hasPhonePermission()) return {}
        return try {
            if (Build.VERSION.SDK_INT >= 31) {
                val callback = object : TelephonyCallback(), TelephonyCallback.SignalStrengthsListener {
                    override fun onSignalStrengthsChanged(signalStrength: SignalStrength) = onChange()
                }
                tm.registerTelephonyCallback(ContextCompat.getMainExecutor(context), callback)
                return { runCatching { tm.unregisterTelephonyCallback(callback) } }
            } else {
                @Suppress("DEPRECATION")
                val listener = object : PhoneStateListener() {
                    override fun onSignalStrengthsChanged(signalStrength: SignalStrength?) = onChange()
                }
                @Suppress("DEPRECATION")
                tm.listen(listener, PhoneStateListener.LISTEN_SIGNAL_STRENGTHS)
                @Suppress("DEPRECATION")
                return { runCatching { tm.listen(listener, PhoneStateListener.LISTEN_NONE) } }
            }
        } catch (e: SecurityException) {
            {}
        } catch (e: RuntimeException) {
            {}
        }
    }

    @SuppressLint("MissingPermission") // gated fields check permission; ungated calls degrade to null
    private fun readSnapshot(): SignalSnapshot {
        val now = System.currentTimeMillis()
        val tm = telephonyManager
        if (!hasTelephony || tm == null) {
            return SignalSnapshot(now, SignalAvailability.UNSUPPORTED, simState = SimState.UNKNOWN)
        }

        val simState = mapSimState(runCatching { tm.simState }.getOrDefault(TelephonyManager.SIM_STATE_UNKNOWN))
        val operatorName = runCatching { tm.networkOperatorName?.takeIf { it.isNotBlank() } }.getOrNull()
        val modemCount = runCatching {
            if (Build.VERSION.SDK_INT >= 30) {
                tm.activeModemCount
            } else {
                @Suppress("DEPRECATION")
                tm.phoneCount
            }
        }.getOrDefault(1).coerceAtLeast(1)

        val base = SignalSnapshot(
            timestampMillis = now,
            availability = SignalAvailability.UNKNOWN,
            networkTypeLabel = runCatching {
                if (hasPhonePermission()) {
                    @Suppress("DEPRECATION")
                    ConnectivityRepository.networkTypeLabel(tm.dataNetworkType)
                } else {
                    null
                }
            }.getOrNull(),
            operatorName = operatorName,
            simState = simState,
            roaming = runCatching { tm.isNetworkRoaming }.getOrNull(),
            dataEnabled = runCatching { tm.isDataEnabled }.getOrNull(),
            modemCount = modemCount,
        )

        if (isAirplaneMode()) {
            return base.copy(availability = SignalAvailability.AIRPLANE_MODE)
        }
        if (simState == SimState.ABSENT) {
            return base.copy(availability = SignalAvailability.NO_SIM)
        }
        if (!hasPhonePermission()) {
            return base.copy(availability = SignalAvailability.PERMISSION_REQUIRED)
        }

        val values = readStrength()
            ?: return base.copy(availability = SignalAvailability.UNKNOWN)

        return base.copy(
            availability = SignalAvailability.AVAILABLE,
            level = values.level,
            dbm = values.dbm,
            rsrp = values.rsrp,
            rsrq = values.rsrq,
            sinr = values.sinr,
        )
    }

    private data class StrengthValues(
        val level: Int?,
        val dbm: Int?,
        val rsrp: Int?,
        val rsrq: Int?,
        val sinr: Int?,
    )

    private fun readStrength(): StrengthValues? {
        // SignalStrength.getLevel() exists from API 28; per-cell detail from API 29.
        if (Build.VERSION.SDK_INT < 28) return null
        val tm = telephonyManager ?: return null
        val strength = try {
            tm.signalStrength
        } catch (e: SecurityException) {
            null
        } catch (e: RuntimeException) {
            null
        } ?: return null

        var level = runCatching { strength.level }.getOrNull()?.takeIf { it != SignalStrength.INVALID }
        var dbm: Int? = null
        var rsrp: Int? = null
        var rsrq: Int? = null
        var sinr: Int? = null

        if (Build.VERSION.SDK_INT >= 29) {
            val cells = runCatching { strength.cellSignalStrengths }.getOrNull().orEmpty()
            val nr = cells.filterIsInstance<CellSignalStrengthNr>().maxByOrNull { it.level }
            val lte = cells.filterIsInstance<CellSignalStrengthLte>().maxByOrNull { it.level }
            when {
                nr != null -> {
                    rsrp = valid(nr.ssRsrp, -160, -40)
                    rsrq = valid(nr.ssRsrq, -45, 20)
                    sinr = valid(nr.ssSinr, -25, 40)
                    dbm = rsrp
                    level = level ?: nr.level
                }
                lte != null -> {
                    rsrp = valid(lte.rsrp, -160, -40)
                    rsrq = valid(lte.rsrq, -45, 20)
                    sinr = valid(lte.rssnr, -25, 40)
                    dbm = rsrp
                    level = level ?: lte.level
                }
                else -> {
                    val cell = cells.maxByOrNull { it.level }
                    if (cell != null) {
                        dbm = valid(cell.dbm, -140, -25)
                        level = level ?: cell.level
                    }
                }
            }
        }

        if (level == null && dbm == null && rsrp == null) return null
        return StrengthValues(level, dbm, rsrp, rsrq, sinr)
    }

    /** Rejects the platform's "unknown" sentinel (Integer.MAX_VALUE) and out-of-range values. */
    private fun valid(value: Int, min: Int, max: Int): Int? =
        if (value !in min..max) null else value

    private fun isAirplaneMode(): Boolean = try {
        Settings.Global.getInt(context.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) == 1
    } catch (e: RuntimeException) {
        false
    }

    private fun mapSimState(state: Int): SimState = when (state) {
        TelephonyManager.SIM_STATE_READY -> SimState.READY
        TelephonyManager.SIM_STATE_ABSENT -> SimState.ABSENT
        TelephonyManager.SIM_STATE_PIN_REQUIRED -> SimState.PIN_REQUIRED
        TelephonyManager.SIM_STATE_PUK_REQUIRED -> SimState.PUK_REQUIRED
        TelephonyManager.SIM_STATE_NETWORK_LOCKED -> SimState.NETWORK_LOCKED
        TelephonyManager.SIM_STATE_PERM_DISABLED -> SimState.PERM_DISABLED
        TelephonyManager.SIM_STATE_NOT_READY -> SimState.NOT_READY
        else -> SimState.UNKNOWN
    }

    companion object {
        private const val REFRESH_INTERVAL_MS = 5_000L
    }
}
