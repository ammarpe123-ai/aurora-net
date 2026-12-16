package com.auroranet.app.core.optimizer

import org.junit.Assert.assertEquals
import org.junit.Test

class SettingVerifierTest {

    private fun evaluate(
        target: SettingTarget,
        expected: String? = null,
        privateDns: PrivateDnsState = PrivateDnsState(PrivateDnsMode.OPPORTUNISTIC),
        dataSaver: DataSaverState = DataSaverState.DISABLED,
        permission: Boolean = false,
    ) = SettingVerifier.evaluate(target, expected, privateDns, dataSaver, permission)

    @Test
    fun `a matching private dns hostname is a confirmed change`() {
        val outcome = evaluate(
            target = SettingTarget.PRIVATE_DNS,
            expected = "dns.google",
            privateDns = PrivateDnsState(PrivateDnsMode.HOSTNAME, "DNS.Google"),
        )

        assertEquals(SettingOutcome.DETECTED, outcome)
    }

    @Test
    fun `an unchanged private dns hostname is not a confirmed change`() {
        val outcome = evaluate(
            target = SettingTarget.PRIVATE_DNS,
            expected = "dns.google",
            privateDns = PrivateDnsState(PrivateDnsMode.OPPORTUNISTIC),
        )

        assertEquals(SettingOutcome.NOT_DETECTED, outcome)
    }

    @Test
    fun `an unreadable private dns value is never reported as a change`() {
        val outcome = evaluate(
            target = SettingTarget.PRIVATE_DNS,
            expected = "dns.google",
            privateDns = PrivateDnsState(PrivateDnsMode.UNKNOWN),
        )

        assertEquals(SettingOutcome.NOT_DETECTED, outcome)
    }

    @Test
    fun `switching back to automatic is confirmed only when the mode is readable`() {
        assertEquals(
            SettingOutcome.DETECTED,
            evaluate(
                target = SettingTarget.PRIVATE_DNS,
                expected = null,
                privateDns = PrivateDnsState(PrivateDnsMode.OPPORTUNISTIC),
            ),
        )
        assertEquals(
            SettingOutcome.NOT_DETECTED,
            evaluate(
                target = SettingTarget.PRIVATE_DNS,
                expected = null,
                privateDns = PrivateDnsState(PrivateDnsMode.UNKNOWN),
            ),
        )
        assertEquals(
            SettingOutcome.NOT_DETECTED,
            evaluate(
                target = SettingTarget.PRIVATE_DNS,
                expected = null,
                privateDns = PrivateDnsState(PrivateDnsMode.HOSTNAME, "dns.google"),
            ),
        )
    }

    @Test
    fun `data saver is confirmed by its own state`() {
        assertEquals(
            SettingOutcome.DETECTED,
            evaluate(SettingTarget.DATA_SAVER, dataSaver = DataSaverState.ENABLED),
        )
        assertEquals(
            SettingOutcome.NOT_DETECTED,
            evaluate(SettingTarget.DATA_SAVER, dataSaver = DataSaverState.DISABLED),
        )
        assertEquals(
            SettingOutcome.NOT_DETECTED,
            evaluate(SettingTarget.DATA_SAVER, dataSaver = DataSaverState.UNKNOWN),
        )
    }

    @Test
    fun `a denied permission is a normal negative result`() {
        assertEquals(
            SettingOutcome.DETECTED,
            evaluate(SettingTarget.PHONE_PERMISSION, permission = true),
        )
        assertEquals(
            SettingOutcome.NOT_DETECTED,
            evaluate(SettingTarget.PHONE_PERMISSION, permission = false),
        )
    }

    @Test
    fun `radio re-registration can only be confirmed by measuring`() {
        assertEquals(
            SettingOutcome.CONFIRM_BY_MEASUREMENT,
            evaluate(SettingTarget.AIRPLANE_MODE, permission = true),
        )
    }

    @Test
    fun `targets without a readable value are never confirmed`() {
        assertEquals(SettingOutcome.NOT_DETECTED, evaluate(SettingTarget.NETWORK_OPERATOR))
        assertEquals(SettingOutcome.NOT_DETECTED, evaluate(SettingTarget.NONE))
    }
}
