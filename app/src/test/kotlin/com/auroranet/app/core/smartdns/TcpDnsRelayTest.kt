package com.auroranet.app.core.smartdns

import com.auroranet.app.core.optimizer.DnsWireQuery
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TcpDnsRelayTest {

    private val relay = TcpDnsRelay(maxFlows = 4, idleTimeoutMillis = 10_000, closingTimeoutMillis = 1_000)
    private val client = byteArrayOf(10.toByte(), 0, 0, 2)
    private val query = DnsWireQuery.build(0x1234, "example.com")

    private fun packet(
        flags: Int,
        sequence: Long,
        acknowledgment: Long = 0,
        payload: ByteArray = ByteArray(0),
        port: Int = 40000,
    ) = DnsPacket(
        version = IpVersion.V4,
        transport = DnsTransport.TCP,
        source = client,
        destination = SmartDnsTunnelPlan.IPV4_DNS,
        sourcePort = port,
        destinationPort = 53,
        payload = payload,
        tcpFlags = flags,
        sequence = sequence,
        acknowledgment = acknowledgment,
    )

    private fun establish(): Triple<TcpFlowKey, Long, Long> {
        val syn = relay.handle(packet(TcpFlags.SYN, 1_000), nowMillis = 1_000)
        val synAck = syn.segments.single()
        assertEquals(TcpFlags.SYN or TcpFlags.ACK, synAck.flags)
        assertEquals(1_001L, synAck.acknowledgment)
        val key = syn.key!!
        relay.handle(packet(TcpFlags.ACK, 1_001, synAck.sequence + 1), nowMillis = 1_100)
        return Triple(key, synAck.sequence + 1, 1_001)
    }

    @Test
    fun `SYN is answered with SYN ACK and tracked as one flow`() {
        val result = relay.handle(packet(TcpFlags.SYN, 1_000), nowMillis = 1_000)

        assertEquals(1, result.segments.size)
        assertEquals(1, relay.flowCount())
        assertNotNull(result.key)
    }

    @Test
    fun `DNS frame over TCP is extracted for forwarding`() {
        val (_, _, clientSeq) = establish()
        val frame = DnsMessage.frame(query)!!
        val result = relay.handle(
            packet(TcpFlags.PSH or TcpFlags.ACK, clientSeq, payload = frame),
            nowMillis = 1_200,
        )

        assertEquals(1, result.queries.size)
        assertArrayEquals(query, result.queries.single())
        assertTrue(result.segments.any { it.flags and TcpFlags.ACK != 0 })
    }

    @Test
    fun `response is framed and segmented with increasing sequence numbers`() {
        val (key, serverSeq, clientSeq) = establish()
        val response = ByteArray(3_000) { 0x41 }
        response[0] = 0x12
        response[1] = 0x34
        val segments = relay.onResponse(key, response, nowMillis = 1_300)

        assertEquals(3, segments.size)
        val stream = segments.map { it.payload }.reduce { a, b -> a + b }
        assertEquals(3_002, stream.size) // 2-byte length prefix + message
        assertEquals(0x0B, stream[0].toInt() and 0xFF)
        assertEquals(0xB8, stream[1].toInt() and 0xFF)
        assertEquals(0x12, stream[2].toInt() and 0xFF)
        assertEquals(0x34, stream[3].toInt() and 0xFF)
        assertEquals(serverSeq, segments.first().sequence)
        assertEquals(clientSeq, segments.first().acknowledgment)
        assertEquals(1, relay.flowCount())
    }

    @Test
    fun `a duplicate data segment resends the last response`() {
        val (key, _, clientSeq) = establish()
        val frame = DnsMessage.frame(query)!!
        relay.handle(packet(TcpFlags.PSH or TcpFlags.ACK, clientSeq, payload = frame), 1_200)
        relay.onResponse(key, query, 1_250)
        val duplicate = relay.handle(
            packet(TcpFlags.PSH or TcpFlags.ACK, clientSeq, payload = frame),
            nowMillis = 1_300,
        )

        assertEquals(TcpRelayError.OUT_OF_ORDER, duplicate.error)
        assertTrue(duplicate.segments.isNotEmpty())
    }

    @Test
    fun `FIN is acknowledged and a following ACK closes the flow`() {
        val (key, _, clientSeq) = establish()
        val fin = relay.handle(
            packet(TcpFlags.FIN or TcpFlags.ACK, clientSeq),
            nowMillis = 1_400,
        )
        assertEquals(TcpFlags.FIN or TcpFlags.ACK, fin.segments.last().flags)

        relay.handle(packet(TcpFlags.ACK, clientSeq + 1), nowMillis = 1_500)
        assertEquals(0, relay.flowCount())
    }

    @Test
    fun `unknown flow is reset instead of silently accepted`() {
        val result = relay.handle(packet(TcpFlags.PSH or TcpFlags.ACK, 5), nowMillis = 1_000)

        assertEquals(TcpRelayError.UNKNOWN_FLOW, result.error)
        assertEquals(TcpFlags.RST or TcpFlags.ACK, result.segments.single().flags)
    }

    @Test
    fun `flow count is capped`() {
        val small = TcpDnsRelay(maxFlows = 1)
        small.handle(packet(TcpFlags.SYN, 1_000, port = 40001), 1_000)
        val second = small.handle(packet(TcpFlags.SYN, 1_000, port = 40002), 1_000)

        assertEquals(TcpRelayError.MAX_FLOWS, second.error)
        assertEquals(TcpFlags.RST or TcpFlags.ACK, second.segments.single().flags)
    }

    @Test
    fun `idle flows expire without leaving hidden state`() {
        relay.handle(packet(TcpFlags.SYN, 1_000), nowMillis = 1_000)
        val removed = relay.expire(20_000)

        assertEquals(1, removed.size)
        assertEquals(0, relay.flowCount())
    }

    @Test
    fun `a zero-length DNS frame is rejected`() {
        val (_, _, clientSeq) = establish()
        val result = relay.handle(
            packet(TcpFlags.PSH or TcpFlags.ACK, clientSeq, payload = byteArrayOf(0, 0)),
            nowMillis = 1_200,
        )

        assertEquals(TcpRelayError.BAD_FRAME, result.error)
    }

    @Test
    fun `an out-of-order sequence resets the flow`() {
        val (_, _, clientSeq) = establish()
        val frame = DnsMessage.frame(query)!!
        val result = relay.handle(
            packet(TcpFlags.PSH or TcpFlags.ACK, clientSeq + 100, payload = frame),
            nowMillis = 1_200,
        )

        assertEquals(TcpRelayError.OUT_OF_ORDER, result.error)
    }
}
