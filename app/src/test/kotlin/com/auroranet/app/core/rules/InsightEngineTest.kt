package com.auroranet.app.core.rules

import com.auroranet.app.core.model.DnsReport
import com.auroranet.app.core.model.DnsSummary
import com.auroranet.app.core.model.InsightInput
import com.auroranet.app.core.model.InsightSeverity
import com.auroranet.app.core.model.InsightType
import com.auroranet.app.core.model.LatencyReport
import com.auroranet.app.core.model.LatencySummary
import com.auroranet.app.core.model.NetworkSnapshot
import com.auroranet.app.core.model.ProbeEndpoint
import com.auroranet.app.core.model.ProbeMethod
import com.auroranet.app.core.model.SignalAvailability
import com.auroranet.app.core.model.SignalSnapshot
import com.auroranet.app.core.model.SpeedTestReport
import com.auroranet.app.core.model.StopReason
import com.auroranet.app.core.model.TransferDirection
import com.auroranet.app.core.model.TransferResult
import com.auroranet.app.core.model.Transport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InsightEngineTest {

    private val online = NetworkSnapshot(
        timestampMillis = 0,
        connected = true,
        transport = Transport.CELLULAR,
        vpnActive = false,
        validated = true,
        internetCapable = true,
        metered = true,
    )

    private fun input(
        network: NetworkSnapshot? = online,
        signal: SignalSnapshot? = null,
        latency: LatencyReport? = null,
        dns: DnsReport? = null,
        speed: SpeedTestReport? = null,
        speedEndpointConfigured: Boolean = false,
    ) = InsightInput(network, signal, latency, dns, speed, speedEndpointConfigured, true)

    private fun latency(median: Double, jitter: Double, failureRate: Double, successes: Int = 5): LatencyReport {
        val summary = LatencySummary(
            attempts = successes,
            successes = successes,
            failures = 0,
            failureRate = failureRate,
            minMillis = median / 2,
            medianMillis = median,
            p95Millis = median * 1.2,
            maxMillis = median * 1.5,
            jitterMillis = jitter,
        )
        return LatencyReport(
            id = "l1",
            endpoint = ProbeEndpoint("test", "example.com", method = ProbeMethod.HTTPS_HEAD),
            startedAtMillis = 0,
            finishedAtMillis = 1,
            samples = emptyList(),
            summary = summary,
            vpnActive = false,
            transport = Transport.CELLULAR,
        )
    }

    private fun dns(median: Double, failureRate: Double = 0.0): DnsReport = DnsReport(
        id = "d1",
        startedAtMillis = 0,
        finishedAtMillis = 1,
        hosts = listOf("example.com"),
        samples = emptyList(),
        summary = DnsSummary(6, 6, 0, failureRate, 5.0, median, median * 1.1, median * 1.2),
        vpnActive = false,
        transport = Transport.CELLULAR,
        resolverLabel = "test",
    )

    @Test
    fun `no snapshot yet yields collecting info`() {
        val insights = InsightEngine.evaluate(input(network = null))
        assertEquals(listOf(InsightType.COLLECTING), insights.map { it.type })
    }

    @Test
    fun `offline network produces a warning`() {
        val offline = online.copy(connected = false, validated = false, internetCapable = false)
        val insights = InsightEngine.evaluate(input(network = offline))
        assertTrue(insights.any { it.type == InsightType.OFFLINE && it.severity == InsightSeverity.WARNING })
    }

    @Test
    fun `unvalidated network produces a caution`() {
        val insights = InsightEngine.evaluate(input(network = online.copy(validated = false)))
        assertTrue(insights.any { it.type == InsightType.NO_VALIDATED_INTERNET && it.severity == InsightSeverity.CAUTION })
    }

    @Test
    fun `wifi transport is reported as informational`() {
        val insights = InsightEngine.evaluate(input(network = online.copy(transport = Transport.WIFI)))
        assertTrue(insights.any { it.type == InsightType.WIFI_TRANSPORT_NOTICE && it.severity == InsightSeverity.INFO })
    }

    @Test
    fun `vpn and metering are informational, not errors`() {
        val insights = InsightEngine.evaluate(input(network = online.copy(vpnActive = true, metered = true)))
        assertTrue(insights.any { it.type == InsightType.VPN_ACTIVE })
        assertTrue(insights.any { it.type == InsightType.METERED_CONNECTION })
        assertFalse(insights.any { it.severity == InsightSeverity.WARNING })
    }

    @Test
    fun `roaming is a warning`() {
        val insights = InsightEngine.evaluate(input(network = online.copy(roaming = true)))
        assertTrue(insights.any { it.type == InsightType.ROAMING_ACTIVE && it.severity == InsightSeverity.WARNING })
    }

    @Test
    fun `no sim and airplane mode are reported`() {
        val noSim = InsightEngine.evaluate(
            input(signal = SignalSnapshot(0, SignalAvailability.NO_SIM)),
        )
        assertTrue(noSim.any { it.type == InsightType.NO_SIM })

        val airplane = InsightEngine.evaluate(
            input(signal = SignalSnapshot(0, SignalAvailability.AIRPLANE_MODE)),
        )
        assertTrue(airplane.any { it.type == InsightType.AIRPLANE_MODE })
    }

    @Test
    fun `missing permission is info, not an error`() {
        val insights = InsightEngine.evaluate(
            input(signal = SignalSnapshot(0, SignalAvailability.PERMISSION_REQUIRED)),
        )
        assertTrue(insights.any { it.type == InsightType.SIGNAL_PERMISSION_MISSING && it.severity == InsightSeverity.INFO })
    }

    @Test
    fun `weak signal carries the measured rsrp`() {
        val insights = InsightEngine.evaluate(
            input(
                signal = SignalSnapshot(
                    timestampMillis = 0,
                    availability = SignalAvailability.AVAILABLE,
                    rsrp = -118,
                    level = 1,
                ),
            ),
        )
        val weak = insights.first { it.type == InsightType.WEAK_SIGNAL }
        assertEquals(-118.0, weak.value!!, 1e-9)
    }

    @Test
    fun `latency thresholds escalate from caution to warning`() {
        val caution = InsightEngine.evaluate(input(latency = latency(180.0, 10.0, 0.0)))
        val cautionInsight = caution.first { it.type == InsightType.HIGH_LATENCY }
        assertEquals(InsightSeverity.CAUTION, cautionInsight.severity)

        val warning = InsightEngine.evaluate(input(latency = latency(420.0, 10.0, 0.0)))
        val warningInsight = warning.first { it.type == InsightType.HIGH_LATENCY }
        assertEquals(InsightSeverity.WARNING, warningInsight.severity)
    }

    @Test
    fun `jitter and failure rate each trigger their own insight`() {
        val insights = InsightEngine.evaluate(input(latency = latency(90.0, 75.0, 0.4)))
        assertTrue(insights.any { it.type == InsightType.ELEVATED_JITTER })
        assertTrue(insights.any { it.type == InsightType.HIGH_FAILURE_RATE && it.severity == InsightSeverity.WARNING })
    }

    @Test
    fun `healthy measurements yield a stable path insight`() {
        val insights = InsightEngine.evaluate(input(latency = latency(40.0, 5.0, 0.0)))
        assertTrue(insights.any { it.type == InsightType.STABLE_CONNECTION && it.severity == InsightSeverity.POSITIVE })
    }

    @Test
    fun `slow dns triggers a caution`() {
        val insights = InsightEngine.evaluate(input(dns = dns(220.0)))
        assertTrue(insights.any { it.type == InsightType.DNS_SLOW && it.severity == InsightSeverity.CAUTION })
    }

    @Test
    fun `dns failures trigger a caution`() {
        val insights = InsightEngine.evaluate(input(dns = dns(20.0, failureRate = 0.5)))
        assertTrue(insights.any { it.type == InsightType.DNS_FAILURES })
    }

    @Test
    fun `missing speed endpoint is informational, not a failure`() {
        val insights = InsightEngine.evaluate(input(speedEndpointConfigured = false))
        assertTrue(insights.any { it.type == InsightType.SPEED_ENDPOINT_NOT_CONFIGURED })
        assertFalse(insights.any { it.type == InsightType.LOW_THROUGHPUT })
    }

    @Test
    fun `low and healthy throughput produce different severities`() {
        fun speed(mbps: Double): SpeedTestReport = SpeedTestReport(
            id = "s1",
            timestampMillis = 0,
            download = TransferResult(
                direction = TransferDirection.DOWNLOAD,
                host = "example.com",
                bytes = 1_000_000,
                durationMillis = 1_000,
                bitsPerSecond = mbps * 1_000_000,
                stopReason = StopReason.COMPLETED,
            ),
            upload = null,
            vpnActive = false,
            transport = Transport.CELLULAR,
            metered = true,
        )
        val low = InsightEngine.evaluate(input(speed = speed(2.0), speedEndpointConfigured = true))
        assertTrue(low.any { it.type == InsightType.LOW_THROUGHPUT && it.severity == InsightSeverity.CAUTION })

        val good = InsightEngine.evaluate(input(speed = speed(60.0), speedEndpointConfigured = true))
        assertTrue(good.any { it.type == InsightType.GOOD_THROUGHPUT && it.severity == InsightSeverity.POSITIVE })
    }

    @Test
    fun `insights are sorted with warnings before informational items`() {
        val offline = online.copy(connected = false, validated = false)
        val insights = InsightEngine.evaluate(
            input(network = offline, signal = SignalSnapshot(0, SignalAvailability.PERMISSION_REQUIRED)),
        )
        assertEquals(InsightSeverity.WARNING, insights.first().severity)
        assertTrue(insights.indexOfFirst { it.severity == InsightSeverity.WARNING } <
            insights.indexOfFirst { it.severity == InsightSeverity.INFO })
    }
}
