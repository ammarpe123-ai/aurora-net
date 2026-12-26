package com.auroranet.app.core.optimizer

import com.auroranet.app.core.model.NetworkSnapshot
import com.auroranet.app.core.model.SignalAvailability
import com.auroranet.app.core.model.SignalSnapshot
import com.auroranet.app.core.model.Transport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OptimizerEngineTest {

    private fun network(
        connected: Boolean = true,
        transport: Transport = Transport.CELLULAR,
        vpn: Boolean = false,
        validated: Boolean = true,
        metered: Boolean = true,
        generation: String? = "LTE",
    ) = NetworkSnapshot(
        timestampMillis = 1_000L,
        connected = connected,
        transport = transport,
        vpnActive = vpn,
        validated = validated,
        internetCapable = true,
        metered = metered,
        cellularGeneration = generation,
    )

    private fun signal(rsrp: Int? = -85, available: Boolean = true) = SignalSnapshot(
        timestampMillis = 1_000L,
        availability = if (available) SignalAvailability.AVAILABLE else SignalAvailability.PERMISSION_REQUIRED,
        rsrp = rsrp,
    )

    private fun probe(
        host: String,
        rtt: Double?,
        providerId: String = "cloudflare",
        current: Boolean = false,
    ) = ResolverProbe(
        host = host,
        providerId = providerId,
        reachable = rtt != null,
        rttMillis = rtt,
        errorCode = if (rtt == null) "blocked" else null,
        isCurrentSetting = current,
    )

    private fun context(
        apiLevel: Int = 31,
        network: NetworkSnapshot? = network(),
        signal: SignalSnapshot? = signal(),
        permissionGranted: Boolean = true,
        telephonySupported: Boolean = true,
        privateDns: PrivateDnsState = PrivateDnsState(PrivateDnsMode.OPPORTUNISTIC),
        dataSaver: DataSaverState = DataSaverState.DISABLED,
        airplane: Boolean? = false,
        dnsMedian: Double? = 40.0,
        dnsFailureRate: Double = 0.0,
        latency: Double? = 60.0,
        latencyFailureRate: Double = 0.0,
        probes: List<ResolverProbe> = listOf(
            probe("1dot1dot1dot1.cloudflare-dns.com", 35.0),
            probe("dns.google", 55.0, "google"),
            probe("dns.quad9.net", null, "quad9"),
        ),
    ) = OptimizerContext(
        apiLevel = apiLevel,
        telephonySupported = telephonySupported,
        network = network,
        signal = signal,
        signalPermissionGranted = permissionGranted,
        privateDns = privateDns,
        dataSaver = dataSaver,
        airplaneMode = airplane,
        baseline = BaselineMeasurement(
            dnsMedianMillis = dnsMedian,
            dnsFailureRate = dnsFailureRate,
            dnsQueries = 2,
            latencyMedianMillis = latency,
            latencyFailureRate = latencyFailureRate,
            latencyAttempts = 3,
        ),
        resolverProbes = probes,
    )

    @Test
    fun `offline network only asks for a connection refresh`() {
        val plan = OptimizerEngine.plan(context(network = network(connected = false)))

        assertEquals(1, plan.actions.size)
        val action = plan.actions.single()
        assertEquals(ActionId.REFRESH_RADIO, action.id)
        assertEquals(ActionReason.OFFLINE, action.reason)
        assertEquals(SettingTarget.AIRPLANE_MODE, action.target)
    }

    @Test
    fun `airplane mode is reported as the reason when the radio is off`() {
        val plan = OptimizerEngine.plan(
            context(network = network(connected = false), airplane = true),
        )

        assertEquals(ActionReason.AIRPLANE_MODE_ON, plan.actions.single().reason)
    }

    @Test
    fun `vpn presence is reported as a limit and never changes the plan shape`() {
        val plan = OptimizerEngine.plan(context(network = network(vpn = true), dnsMedian = 200.0))

        assertTrue(plan.limits.contains(LimitNote.VPN_OWNS_ROUTING))
        assertEquals(ActionId.SET_PRIVATE_DNS, plan.primary?.id)
    }

    @Test
    fun `slow dns with a validated provider produces a confirmed action with evidence`() {
        val plan = OptimizerEngine.plan(context(dnsMedian = 180.0))

        val action = plan.primary
        assertNotNull(action)
        assertEquals(ActionId.SET_PRIVATE_DNS, action!!.id)
        assertEquals(ActionReason.DNS_SLOW, action.reason)
        assertEquals("1dot1dot1dot1.cloudflare-dns.com", action.resolverHost)
        assertEquals(180.0, action.measuredValue!!, 0.001)
        assertEquals(OptimizerThresholds.DNS_SLOW_MS, action.threshold!!, 0.001)
        assertEquals(Capability.USER_CONFIRMED, action.capability)
    }

    @Test
    fun `dns failures produce a confirmed action`() {
        val plan = OptimizerEngine.plan(context(dnsFailureRate = 0.5))

        assertEquals(ActionId.SET_PRIVATE_DNS, plan.primary?.id)
        assertEquals(ActionReason.DNS_FAILURES, plan.primary?.reason)
    }

    @Test
    fun `fast dns without a meaningful gain asks for no change`() {
        val plan = OptimizerEngine.plan(
            context(dnsMedian = 38.0, probes = listOf(probe("dns.google", 36.0, "google"))),
        )

        assertNull(plan.primary)
        val diagnostic = plan.actions.last()
        assertEquals(Capability.DIAGNOSTIC_ONLY, diagnostic.capability)
        assertEquals(ActionId.NO_CHANGE_NEEDED, diagnostic.id)
        assertEquals(ActionReason.NOTHING_TO_CHANGE, diagnostic.reason)
    }

    @Test
    fun `blocked encrypted dns never suggests a hostname`() {
        val plan = OptimizerEngine.plan(
            context(
                dnsMedian = 400.0,
                probes = listOf(
                    probe("1dot1dot1dot1.cloudflare-dns.com", null),
                    probe("dns.google", null, "google"),
                ),
            ),
        )

        assertNull(plan.primary)
        assertTrue(plan.limits.contains(LimitNote.PORT_853_BLOCKED))
        assertEquals(ActionId.NO_CHANGE_NEEDED, plan.actions.single().id)
        assertEquals(ActionReason.NO_RESOLVER_VALIDATED, plan.actions.single().reason)
    }

    @Test
    fun `an unreliable provider is reported as unstable instead of blocked`() {
        val plan = OptimizerEngine.plan(
            context(
                dnsMedian = 400.0,
                probes = listOf(
                    ResolverProbe(
                        host = "1dot1dot1dot1.cloudflare-dns.com",
                        providerId = "cloudflare",
                        reachable = true,
                        rttMillis = 30.0,
                        attempts = 3,
                        successes = 1,
                        timeouts = 2,
                    ),
                ),
            ),
        )

        assertNull(plan.primary)
        assertTrue(plan.limits.contains(LimitNote.RESOLVER_UNSTABLE))
        assertTrue(!plan.limits.contains(LimitNote.PORT_853_BLOCKED))
        assertEquals(ActionReason.NO_RESOLVER_VALIDATED, plan.actions.last().reason)
    }

    @Test
    fun `device pinned to a broken resolver is told to go back to automatic`() {
        val plan = OptimizerEngine.plan(
            context(
                privateDns = PrivateDnsState(PrivateDnsMode.HOSTNAME, "dns.example.invalid"),
                probes = listOf(
                    probe("dns.example.invalid", null, "custom", current = true),
                    probe("1dot1dot1dot1.cloudflare-dns.com", 40.0),
                ),
            ),
        )

        val action = plan.primary
        assertNotNull(action)
        assertEquals(ActionId.SET_PRIVATE_DNS, action!!.id)
        assertEquals(ActionReason.CURRENT_RESOLVER_BROKEN, action.reason)
        assertEquals("1dot1dot1dot1.cloudflare-dns.com", action.resolverHost)
    }

    @Test
    fun `all providers blocked while pinned to one suggests turning private dns off`() {
        val plan = OptimizerEngine.plan(
            context(
                privateDns = PrivateDnsState(PrivateDnsMode.HOSTNAME, "dns.google"),
                probes = listOf(probe("dns.google", null, "google", current = true)),
            ),
        )

        val action = plan.primary
        assertNotNull(action)
        assertEquals(ActionId.RESTORE_PRIVATE_DNS, action!!.id)
        assertEquals(ActionReason.NO_RESOLVER_VALIDATED, action.reason)
        assertNull(action.resolverHost)
    }

    @Test
    fun `already using the fastest validated provider reports no change`() {
        val plan = OptimizerEngine.plan(
            context(
                dnsMedian = 200.0,
                privateDns = PrivateDnsState(PrivateDnsMode.HOSTNAME, "1dot1dot1dot1.cloudflare-dns.com"),
                probes = listOf(
                    probe("1dot1dot1dot1.cloudflare-dns.com", 30.0, current = true),
                    probe("dns.google", 60.0, "google"),
                ),
            ),
        )

        assertNull(plan.primary)
        assertEquals(ActionReason.ALREADY_BEST_RESOLVER, plan.actions.last().reason)
    }

    @Test
    fun `unvalidated network asks for a radio refresh first`() {
        val plan = OptimizerEngine.plan(
            context(network = network(validated = false), dnsMedian = 500.0),
        )

        assertEquals(ActionId.REFRESH_RADIO, plan.actions.first().id)
        assertEquals(ActionReason.NETWORK_NOT_VALIDATED, plan.actions.first().reason)
        assertTrue(plan.actions.any { it.id == ActionId.SET_PRIVATE_DNS })
    }

    @Test
    fun `a total dns failure asks for a connection refresh, not a resolver switch`() {
        val plan = OptimizerEngine.plan(context(dnsFailureRate = 1.0, dnsMedian = null))

        val refresh = plan.actions.first { it.id == ActionId.REFRESH_RADIO }
        assertEquals(ActionReason.HIGH_PROBE_FAILURE, refresh.reason)
        assertEquals(100.0, refresh.measuredValue!!, 0.001)
        // The resolver-switch card keeps its own reason; only the refresh card must not borrow it.
        assertTrue(
            plan.actions.filter { it.id == ActionId.REFRESH_RADIO }
                .none { it.reason == ActionReason.DNS_FAILURES },
        )
    }

    @Test
    fun `metered slow connection suggests restricting background data`() {
        val plan = OptimizerEngine.plan(context(latency = 260.0))

        val dataSaver = plan.actions.firstOrNull { it.id == ActionId.RESTRICT_BACKGROUND_DATA }
        assertNotNull(dataSaver)
        assertEquals(SettingTarget.DATA_SAVER, dataSaver!!.target)
        assertEquals(260.0, dataSaver.measuredValue!!, 0.001)
    }

    @Test
    fun `data saver already enabled is not suggested again`() {
        val plan = OptimizerEngine.plan(
            context(latency = 260.0, dataSaver = DataSaverState.ENABLED),
        )

        assertTrue(plan.actions.none { it.id == ActionId.RESTRICT_BACKGROUND_DATA })
    }

    @Test
    fun `missing phone permission is offered when the device has telephony`() {
        val plan = OptimizerEngine.plan(
            context(permissionGranted = false, signal = signal(available = false)),
        )

        val permission = plan.actions.firstOrNull { it.id == ActionId.GRANT_SIGNAL_PERMISSION }
        assertNotNull(permission)
        assertEquals(SettingTarget.PHONE_PERMISSION, permission!!.target)
    }

    @Test
    fun `no telephony means no permission request`() {
        val plan = OptimizerEngine.plan(
            context(permissionGranted = false, telephonySupported = false, signal = null),
        )

        assertTrue(plan.actions.none { it.id == ActionId.GRANT_SIGNAL_PERMISSION })
    }

    @Test
    fun `weak lte signal suggests checking the preferred network mode`() {
        val plan = OptimizerEngine.plan(context(signal = signal(rsrp = -114)))

        val mode = plan.actions.firstOrNull { it.id == ActionId.CHECK_NETWORK_MODE }
        assertNotNull(mode)
        assertEquals(-114.0, mode!!.measuredValue!!, 0.001)
    }

    @Test
    fun `weak signal on 5g does not suggest a network mode change`() {
        val plan = OptimizerEngine.plan(
            context(signal = signal(rsrp = -114), network = network(generation = "5G NR")),
        )

        assertTrue(plan.actions.none { it.id == ActionId.CHECK_NETWORK_MODE })
    }

    @Test
    fun `automatic actions never touch a system setting`() {
        val plans = listOf(
            OptimizerEngine.plan(context(dnsMedian = 300.0, latency = 300.0, signal = signal(-118))),
            OptimizerEngine.plan(context(network = network(connected = false))),
            OptimizerEngine.plan(context(probes = emptyList(), dnsMedian = 500.0)),
            OptimizerEngine.plan(context(dnsMedian = 40.0)),
        )

        plans.flatMap { it.actions }.forEach { action ->
            if (action.capability == Capability.AUTOMATIC) {
                assertEquals(
                    "automatic action ${action.id} must not target a system setting",
                    SettingTarget.NONE,
                    action.target,
                )
            } else if (action.target != SettingTarget.NONE) {
                assertEquals(
                    "action ${action.id} targets a setting, so the user must confirm it",
                    Capability.USER_CONFIRMED,
                    action.capability,
                )
            }
        }
    }

    @Test
    fun `resolver validation is reported as a real automatic action`() {
        val plan = OptimizerEngine.plan(context(dnsMedian = 180.0))

        val validation = plan.actions.first()
        assertEquals(ActionId.VALIDATE_RESOLVERS, validation.id)
        assertEquals(Capability.AUTOMATIC, validation.capability)
        assertEquals(SettingTarget.NONE, validation.target)
        assertEquals("1dot1dot1dot1.cloudflare-dns.com", validation.resolverHost)
        assertEquals(35.0, validation.measuredValue!!, 0.001)
    }

    @Test
    fun `private dns is not suggested below api 28`() {
        val plan = OptimizerEngine.plan(context(apiLevel = 27, dnsMedian = 400.0))

        assertNull(plan.primary)
        assertTrue(plan.limits.contains(LimitNote.PRIVATE_DNS_UNSUPPORTED))
        assertEquals(ActionId.NO_CHANGE_NEEDED, plan.actions.last().id)
    }

    @Test
    fun `private dns is suggested from api 28 upwards`() {
        val plan = OptimizerEngine.plan(context(apiLevel = 28, dnsMedian = 400.0))

        assertEquals(ActionId.SET_PRIVATE_DNS, plan.primary?.id)
        assertTrue(!plan.limits.contains(LimitNote.PRIVATE_DNS_UNSUPPORTED))
    }

    @Test
    fun `every plan states the system write limit`() {
        val plan = OptimizerEngine.plan(context())

        assertTrue(plan.limits.contains(LimitNote.NO_SYSTEM_NETWORK_WRITES))
        assertTrue(plan.limits.contains(LimitNote.NO_GUARANTEE))
        assertTrue(plan.limits.contains(LimitNote.NO_RADIO_TUNING))
    }
}
