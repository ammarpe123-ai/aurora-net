package com.auroranet.app.data.smartdns

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SmartDnsManifestTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `service is a non-exported VpnService with the system-exempted foreground type`() {
        val info = context.packageManager.getServiceInfo(
            ComponentName(context, SmartDnsVpnService::class.java),
            0,
        )
        assertEquals("android.permission.BIND_VPN_SERVICE", info.permission)
        assertFalse(info.exported)
        assertTrue(
            "VpnService must declare a foreground service type",
            info.foregroundServiceType and ServiceInfo.FOREGROUND_SERVICE_TYPE_SYSTEM_EXEMPTED != 0,
        )
    }

    @Test
    fun `only one VpnService is declared`() {
        val packageInfo = context.packageManager.getPackageInfo(
            context.packageName,
            PackageManager.GET_SERVICES,
        )
        val vpnServices = packageInfo.services.orEmpty()
            .filter { it.permission == "android.permission.BIND_VPN_SERVICE" }
        assertEquals(listOf("com.auroranet.app.data.smartdns.SmartDnsVpnService"), vpnServices.map { it.name })
    }
}
