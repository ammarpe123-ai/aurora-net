package com.auroranet.app.core.smartdns

import com.auroranet.app.core.optimizer.DnsWireQuery
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Adversarial IPv4/IPv6 + UDP/TCP parsing and framing cases for the DNS-only tunnel codec. These target
 * the inputs a hostile or broken kernel/client could hand the relay: options, bad lengths, extension
 * headers, oversized answers and odd-length payloads that stress the checksum.
 */
class DnsPacketCodecAdversarialTest {

    private val clientV4 = byteArrayOf(10.toByte(), 0, 0, 2)
    private val clientV6 = byteArrayOf(
        0xFD.toByte(), 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 9,
    )
    private val dns = DnsWireQuery.build(0x4321, "example.com")

    private fun ipv4Udp(
        payload: ByteArray = dns,
        ihlWords: Int = 5,
        totalLengthOverride: Int? = null,
        udpLengthOverride: Int? = null,
        protocol: Int = 17,
    ): ByteArray {
        val headerBytes = ihlWords * 4
        val total = headerBytes + 8 + payload.size
        val out = ByteArray(total)
        out[0] = (0x40 or ihlWords).toByte()
        putU16(out, 2, totalLengthOverride ?: total)
        putU16(out, 6, 0x4000)
        out[8] = 64
        out[9] = protocol.toByte()
        clientV4.copyInto(out, 12)
        SmartDnsTunnelPlan.IPV4_DNS.copyInto(out, 16)
        putU16(out, headerBytes, 40000)
        putU16(out, headerBytes + 2, 53)
        putU16(out, headerBytes + 4, udpLengthOverride ?: (8 + payload.size))
        payload.copyInto(out, headerBytes + 8)
        return out
    }

    private fun ipv6(
        payload: ByteArray = dns,
        nextHeader: Int = 17,
        payloadLengthOverride: Int? = null,
    ): ByteArray {
        val out = ByteArray(40 + 8 + payload.size)
        out[0] = 0x60
        putU16(out, 4, payloadLengthOverride ?: (8 + payload.size))
        out[6] = nextHeader.toByte()
        out[7] = 64
        clientV6.copyInto(out, 8)
        SmartDnsTunnelPlan.IPV6_DNS.copyInto(out, 24)
        putU16(out, 40, 40000)
        putU16(out, 42, 53)
        putU16(out, 44, 8 + payload.size)
        payload.copyInto(out, 48)
        return out
    }

    @Test
    fun `an IPv4 header with options is parsed using the header length field`() {
        val packet = ipv4Udp(ihlWords = 6)
        val parsed = DnsPacketCodec.parse(packet) as PacketParse.Success
        assertArrayEquals(dns, parsed.packet.payload)
        assertEquals(40000, parsed.packet.sourcePort)
    }

    @Test
    fun `an IPv4 total length shorter than the header is dropped`() {
        val dropped = DnsPacketCodec.parse(ipv4Udp(totalLengthOverride = 10)) as PacketParse.Dropped
        assertEquals(PacketDropReason.BAD_LENGTH, dropped.reason)
    }

    @Test
    fun `a UDP length larger than the IP payload is dropped`() {
        val dropped = DnsPacketCodec.parse(ipv4Udp(udpLengthOverride = 9_999)) as PacketParse.Dropped
        assertEquals(PacketDropReason.BAD_LENGTH, dropped.reason)
    }

    @Test
    fun `a UDP length below the header size is dropped`() {
        val dropped = DnsPacketCodec.parse(ipv4Udp(udpLengthOverride = 4)) as PacketParse.Dropped
        assertEquals(PacketDropReason.BAD_LENGTH, dropped.reason)
    }

    @Test
    fun `an IPv6 extension header is dropped rather than mis-parsed as UDP`() {
        // nextHeader 0 is a hop-by-hop options header; the tunnel only carries plain UDP/TCP.
        val dropped = DnsPacketCodec.parse(ipv6(nextHeader = 0)) as PacketParse.Dropped
        assertEquals(PacketDropReason.UNSUPPORTED_PROTOCOL, dropped.reason)
    }

    @Test
    fun `an empty IPv6 payload is dropped as a bad transport header`() {
        val header = ByteArray(40)
        header[0] = 0x60
        putU16(header, 4, 0)
        header[6] = 17
        clientV6.copyInto(header, 8)
        SmartDnsTunnelPlan.IPV6_DNS.copyInto(header, 24)
        val dropped = DnsPacketCodec.parse(header) as PacketParse.Dropped
        assertEquals(PacketDropReason.BAD_TRANSPORT_HEADER, dropped.reason)
    }

    @Test
    fun `buildUdpResponse refuses a TCP query and an oversized answer`() {
        val tcpQuery = DnsPacket(
            version = IpVersion.V4,
            transport = DnsTransport.TCP,
            source = clientV4,
            destination = SmartDnsTunnelPlan.IPV4_DNS,
            sourcePort = 40000,
            destinationPort = 53,
            payload = dns,
        )
        assertNull(DnsPacketCodec.buildUdpResponse(tcpQuery, dns))

        val udpQuery = (DnsPacketCodec.parse(ipv4Udp()) as PacketParse.Success).packet
        // 8 + 65535 exceeds the 16-bit UDP length field, so no packet can carry it.
        assertNull(DnsPacketCodec.buildUdpResponse(udpQuery, ByteArray(DnsMessage.MAX_MESSAGE_BYTES)))
    }

    @Test
    fun `a UDP response with an odd-length payload still validates its checksum`() {
        val oddDns = dns + byteArrayOf(0x7F) // force an odd payload length
        val request = (DnsPacketCodec.parse(ipv4Udp()) as PacketParse.Success).packet
        val response = DnsPacketCodec.buildUdpResponse(request, oddDns)!!
        assertEquals(0xFFFF, pseudoHeaderChecksumSum(response))
    }

    @Test
    fun `a buildTcpPacket refuses a UDP template`() {
        val udpQuery = (DnsPacketCodec.parse(ipv4Udp()) as PacketParse.Success).packet
        assertNull(DnsPacketCodec.buildTcpPacket(udpQuery, TcpSegment(sequence = 1, acknowledgment = 1, flags = TcpFlags.ACK)))
    }

    @Test
    fun `a non-IP first nibble is dropped, not guessed`() {
        val junk = ByteArray(40) { 0x11 }
        junk[0] = 0x71
        val dropped = DnsPacketCodec.parse(junk) as PacketParse.Dropped
        assertEquals(PacketDropReason.NOT_IP, dropped.reason)
    }

    @Test
    fun `parse rejects a length larger than the buffer`() {
        val dropped = DnsPacketCodec.parse(ipv4Udp(), length = 5_000) as PacketParse.Dropped
        assertEquals(PacketDropReason.TOO_SHORT, dropped.reason)
    }

    private fun pseudoHeaderChecksumSum(packet: ByteArray): Int {
        val version = (packet[0].toInt() ushr 4) and 0x0F
        val ipHeader = if (version == 4) 20 else 40
        val sourceOffset = if (version == 4) 12 else 8
        val protocol = if (version == 4) packet[9].toInt() and 0xFF else packet[6].toInt() and 0xFF
        var sum = 0
        for (index in sourceOffset until sourceOffset + (if (version == 4) 8 else 32) step 2) {
            sum += ((packet[index].toInt() and 0xFF) shl 8) or (packet[index + 1].toInt() and 0xFF)
        }
        sum += if (version == 4) protocol shl 8 else protocol
        sum += packet.size - ipHeader
        var index = ipHeader
        while (index < packet.size) {
            val high = (packet[index].toInt() and 0xFF) shl 8
            val low = if (index + 1 < packet.size) packet[index + 1].toInt() and 0xFF else 0
            sum += high or low
            index += 2
        }
        while (sum shr 16 != 0) sum = (sum and 0xFFFF) + (sum shr 16)
        return sum
    }

    private fun putU16(bytes: ByteArray, offset: Int, value: Int) {
        bytes[offset] = (value shr 8).toByte()
        bytes[offset + 1] = value.toByte()
    }
}
