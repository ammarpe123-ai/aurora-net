package com.auroranet.app.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class SignalQualityMapperTest {

    @Test
    fun `rsrp thresholds classify at their boundaries`() {
        assertEquals(SignalQuality.EXCELLENT, SignalQualityMapper.fromRsrp(-80))
        assertEquals(SignalQuality.GOOD, SignalQualityMapper.fromRsrp(-81))
        assertEquals(SignalQuality.GOOD, SignalQualityMapper.fromRsrp(-95))
        assertEquals(SignalQuality.FAIR, SignalQualityMapper.fromRsrp(-96))
        assertEquals(SignalQuality.FAIR, SignalQualityMapper.fromRsrp(-105))
        assertEquals(SignalQuality.WEAK, SignalQualityMapper.fromRsrp(-106))
        assertEquals(SignalQuality.WEAK, SignalQualityMapper.fromRsrp(-115))
        assertEquals(SignalQuality.VERY_WEAK, SignalQualityMapper.fromRsrp(-116))
    }

    @Test
    fun `legacy dbm thresholds classify`() {
        assertEquals(SignalQuality.EXCELLENT, SignalQualityMapper.fromDbm(-75))
        assertEquals(SignalQuality.GOOD, SignalQualityMapper.fromDbm(-85))
        assertEquals(SignalQuality.FAIR, SignalQualityMapper.fromDbm(-100))
        assertEquals(SignalQuality.WEAK, SignalQualityMapper.fromDbm(-110))
        assertEquals(SignalQuality.VERY_WEAK, SignalQualityMapper.fromDbm(-111))
    }

    @Test
    fun `level fallback maps 0 to very weak and max to excellent`() {
        assertEquals(SignalQuality.EXCELLENT, SignalQualityMapper.fromLevel(4))
        assertEquals(SignalQuality.GOOD, SignalQualityMapper.fromLevel(3))
        assertEquals(SignalQuality.FAIR, SignalQualityMapper.fromLevel(2))
        assertEquals(SignalQuality.WEAK, SignalQualityMapper.fromLevel(1))
        assertEquals(SignalQuality.VERY_WEAK, SignalQualityMapper.fromLevel(0))
    }

    @Test
    fun `unknown and positive values never become a quality claim`() {
        assertEquals(SignalQuality.UNKNOWN, SignalQualityMapper.fromRsrp(null))
        assertEquals(SignalQuality.UNKNOWN, SignalQualityMapper.fromRsrp(0))
        assertEquals(SignalQuality.UNKNOWN, SignalQualityMapper.fromDbm(Int.MAX_VALUE))
        assertEquals(SignalQuality.UNKNOWN, SignalQualityMapper.fromLevel(null))
        assertEquals(SignalQuality.UNKNOWN, SignalQualityMapper.classify(null, null, null))
    }

    @Test
    fun `classify prefers rsrp over dbm and level`() {
        assertEquals(SignalQuality.WEAK, SignalQualityMapper.classify(-110, -70, 4))
        assertEquals(SignalQuality.EXCELLENT, SignalQualityMapper.classify(null, -70, 1))
        assertEquals(SignalQuality.WEAK, SignalQualityMapper.classify(null, null, 1))
    }

    @Test
    fun `snapshot quality follows available values`() {
        val snapshot = SignalSnapshot(
            timestampMillis = 0,
            availability = SignalAvailability.AVAILABLE,
            rsrp = -118,
            level = 4,
        )
        assertEquals(SignalQuality.VERY_WEAK, snapshot.quality)
    }
}

class NetworkStatusMapperTest {

    private fun snapshot(
        connected: Boolean = true,
        validated: Boolean = true,
        internet: Boolean = true,
    ) = NetworkSnapshot(
        timestampMillis = 0,
        connected = connected,
        transport = Transport.CELLULAR,
        vpnActive = false,
        validated = validated,
        internetCapable = internet,
    )

    @Test
    fun `validated internet is online`() {
        assertEquals(ConnectionStatus.ONLINE, NetworkStatusMapper.map(snapshot()))
    }

    @Test
    fun `connected without validation is limited`() {
        assertEquals(ConnectionStatus.LIMITED, NetworkStatusMapper.map(snapshot(validated = false)))
    }

    @Test
    fun `connected without internet capability has no internet`() {
        assertEquals(
            ConnectionStatus.NO_INTERNET,
            NetworkStatusMapper.map(snapshot(validated = false, internet = false)),
        )
    }

    @Test
    fun `disconnected is offline even if capabilities look fine`() {
        assertEquals(ConnectionStatus.OFFLINE, NetworkStatusMapper.map(snapshot(connected = false)))
    }

    @Test
    fun `settings sanitizer clamps numeric bounds`() {
        val sanitized = AuroraSettings(
            sampleCount = 500,
            speedMaxMegabytes = 9_999,
            speedMaxSeconds = 1,
        ).sanitized()
        assertEquals(AuroraSettings.MAX_SAMPLES, sanitized.sampleCount)
        assertEquals(AuroraSettings.MAX_SPEED_MB, sanitized.speedMaxMegabytes)
        assertEquals(AuroraSettings.MIN_SPEED_SECONDS, sanitized.speedMaxSeconds)
        assertFalse(sanitized.speedConsent)
    }
}
