package com.auroranet.app.core.smartdns

import com.auroranet.app.core.optimizer.DnsWireQuery
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DnsPacketCodecTest {

    private val clientV4 = byteArrayOf(10.toByte(), 0, 0, 2)
    private val clientV6 = byteArrayOf(
        0xFD.toByte(), 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 9,
    )
    private val dns = DnsWireQuery.build(0x1234, "example.com")

    private fun ipv4Udp(
        source: ByteArray = clientV4,
        destination: ByteArray = SmartDnsTunnelPlan.IPV4_DNS,
        payload: ByteArray = dns,
        flagsAndFragment: Int = 0x4000,
        protocol: Int = 17,
    ): ByteArray {
        val total = 20 + 8 + payload.size
        val out = ByteArray(total)
        out[0] = 0x45
        putU16(out, 2, total)
        putU16(out, 6, flagsAndFragment)
        out[8] = 64
        out[9] = protocol.toByte()
        source.copyInto(out, 12)
        destination.copyInto(out, 16)
        putU16(out, 20, 40000)
        putU16(out, 22, 53)
        putU16(out, 24, 8 + payload.size)
        payload.copyInto(out, 28)
        return out
    }

    private fun ipv6Udp(payload: ByteArray = dns): ByteArray {
        val out = ByteArray(40 + 8 + payload.size)
        out[0] = 0x60
        putU16(out, 4, 8 + payload.size)
        out[6] = 17
        out[7] = 64
        clientV6.copyInto(out, 8)
        SmartDnsTunnelPlan.IPV6_DNS.copyInto(out, 24)
        putU16(out, 40, 40000)
        putU16(out, 42, 53)
        putU16(out, 44, 8 + payload.size)
        payload.copyInto(out, 48)
        return out
    }

    private fun ipv4Tcp(payload: ByteArray, flags: Int, seq: Long, ack: Long): ByteArray {
        val total = 20 + 20 + payload.size
        val out = ByteArray(total)
        out[0] = 0x45
        putU16(out, 2, total)
        putU16(out, 6, 0x4000)
        out[8] = 64
        out[9] = 6
        clientV4.copyInto(out, 12)
        SmartDnsTunnelPlan.IPV4_DNS.copyInto(out, 16)
        putU16(out, 20, 40000)
        putU16(out, 22, 53)
        putU32(out, 24, seq)
        putU32(out, 28, ack)
        out[32] = (5 shl 4).toByte()
        out[33] = flags.toByte()
        putU16(out, 34, 65535)
        payload.copyInto(out, 40)
        return out
    }

    @Test
    fun `parses an IPv4 UDP DNS query`() {
        val parsed = DnsPacketCodec.parse(ipv4Udp()) as PacketParse.Success
        val packet = parsed.packet

        assertEquals(IpVersion.V4, packet.version)
        assertEquals(DnsTransport.UDP, packet.transport)
        assertEquals(40000, packet.sourcePort)
        assertEquals(53, packet.destinationPort)
        assertArrayEquals(clientV4, packet.source)
        assertArrayEquals(SmartDnsTunnelPlan.IPV4_DNS, packet.destination)
        assertArrayEquals(dns, packet.payload)
    }

    @Test
    fun `parses an IPv6 UDP DNS query`() {
        val parsed = DnsPacketCodec.parse(ipv6Udp()) as PacketParse.Success
        val packet = parsed.packet

        assertEquals(IpVersion.V6, packet.version)
        assertEquals(DnsTransport.UDP, packet.transport)
        assertArrayEquals(clientV6, packet.source)
        assertArrayEquals(SmartDnsTunnelPlan.IPV6_DNS, packet.destination)
        assertArrayEquals(dns, packet.payload)
    }

    @Test
    fun `drops fragmented and unsupported packets instead of guessing`() {
        val fragmented = DnsPacketCodec.parse(ipv4Udp(flagsAndFragment = 0x2000)) as PacketParse.Dropped
        assertEquals(PacketDropReason.FRAGMENTED, fragmented.reason)

        val icmp = DnsPacketCodec.parse(ipv4Udp(protocol = 1)) as PacketParse.Dropped
        assertEquals(PacketDropReason.UNSUPPORTED_PROTOCOL, icmp.reason)

        val truncated = DnsPacketCodec.parse(ipv4Udp().copyOf(24)) as PacketParse.Dropped
        assertEquals(PacketDropReason.BAD_LENGTH, truncated.reason)

        val short = DnsPacketCodec.parse(ByteArray(4)) as PacketParse.Dropped
        assertEquals(PacketDropReason.TOO_SHORT, short.reason)
    }

    @Test
    fun `builds an IPv4 UDP response with swapped endpoints and valid header checksum`() {
        val request = (DnsPacketCodec.parse(ipv4Udp()) as PacketParse.Success).packet
        val answer = ByteArray(dns.size) { dns[it] }
        answer[2] = 0x80.toByte()
        val response = DnsPacketCodec.buildUdpResponse(request, answer)!!
        val parsed = (DnsPacketCodec.parse(response) as PacketParse.Success).packet

        assertEquals(53, parsed.sourcePort)
        assertEquals(40000, parsed.destinationPort)
        assertArrayEquals(SmartDnsTunnelPlan.IPV4_DNS, parsed.source)
        assertArrayEquals(clientV4, parsed.destination)
        assertArrayEquals(answer, parsed.payload)
        assertEquals(0xFFFF, ipv4ChecksumSum(response))
    }

    @Test
    fun `builds an IPv6 UDP response with a non-zero transport checksum`() {
        val request = (DnsPacketCodec.parse(ipv6Udp()) as PacketParse.Success).packet
        val response = DnsPacketCodec.buildUdpResponse(request, dns)!!
        val parsed = (DnsPacketCodec.parse(response) as PacketParse.Success).packet

        assertEquals(IpVersion.V6, parsed.version)
        assertEquals(53, parsed.sourcePort)
        assertEquals(40000, parsed.destinationPort)
        val checksum = ((response[46].toInt() and 0xFF) shl 8) or (response[47].toInt() and 0xFF)
        assertTrue("UDP checksum must not be zero over IPv6", checksum != 0)
    }

    @Test
    fun `parses a TCP DNS segment including flags and sequence numbers`() {
        val frame = DnsMessage.frame(dns)!!
        val parsed = DnsPacketCodec.parse(
            ipv4Tcp(frame, TcpFlags.PSH or TcpFlags.ACK, seq = 0x10, ack = 0x20),
        ) as PacketParse.Success
        val packet = parsed.packet

        assertEquals(DnsTransport.TCP, packet.transport)
        assertEquals(TcpFlags.PSH or TcpFlags.ACK, packet.tcpFlags)
        assertEquals(0x10L, packet.sequence)
        assertEquals(0x20L, packet.acknowledgment)
        assertArrayEquals(frame, packet.payload)
    }

    @Test
    fun `drops a TCP segment with an invalid data offset`() {
        val packet = ipv4Tcp(ByteArray(0), TcpFlags.SYN, seq = 1, ack = 0)
        packet[32] = 0x10 // data offset 1, less than the 20-byte minimum
        val dropped = DnsPacketCodec.parse(packet) as PacketParse.Dropped
        assertEquals(PacketDropReason.BAD_TRANSPORT_HEADER, dropped.reason)
    }

    @Test
    fun `IPv4 UDP response checksum validates against the IPv4 pseudo-header`() {
        val request = (DnsPacketCodec.parse(ipv4Udp()) as PacketParse.Success).packet
        val answer = ByteArray(dns.size) { dns[it] }
        answer[2] = 0x80.toByte()
        val response = DnsPacketCodec.buildUdpResponse(request, answer)!!
        assertEquals(0xFFFF, pseudoHeaderChecksumSum(response))
    }

    @Test
    fun `IPv6 UDP response checksum validates against the IPv6 pseudo-header`() {
        val request = (DnsPacketCodec.parse(ipv6Udp()) as PacketParse.Success).packet
        val response = DnsPacketCodec.buildUdpResponse(request, dns)!!
        assertEquals(0xFFFF, pseudoHeaderChecksumSum(response))
    }

    @Test
    fun `IPv4 TCP response checksum validates against the IPv4 pseudo-header`() {
        val request = (DnsPacketCodec.parse(
            ipv4Tcp(DnsMessage.frame(dns)!!, TcpFlags.PSH or TcpFlags.ACK, seq = 10, ack = 20),
        ) as PacketParse.Success).packet
        val response = DnsPacketCodec.buildTcpPacket(
            request,
            TcpSegment(sequence = 100, acknowledgment = 10, flags = TcpFlags.ACK, payload = dns),
        )!!
        assertEquals(0xFFFF, pseudoHeaderChecksumSum(response))
    }

    @Test
    fun `builds a TCP segment that parses back with the same sequence and flags`() {
        val request = (DnsPacketCodec.parse(
            ipv4Tcp(ByteArray(0), TcpFlags.SYN, seq = 9, ack = 0),
        ) as PacketParse.Success).packet
        val segment = TcpSegment(
            sequence = 100,
            acknowledgment = 10,
            flags = TcpFlags.SYN or TcpFlags.ACK,
        )
        val response = DnsPacketCodec.buildTcpPacket(request, segment)
        assertNotNull(response)
        val parsed = (DnsPacketCodec.parse(response!!) as PacketParse.Success).packet
        assertEquals(DnsTransport.TCP, parsed.transport)
        assertEquals(100L, parsed.sequence)
        assertEquals(10L, parsed.acknowledgment)
        assertEquals(TcpFlags.SYN or TcpFlags.ACK, parsed.tcpFlags)
    }

    private fun pseudoHeaderChecksumSum(packet: ByteArray): Int {
        val version = (packet[0].toInt() ushr 4) and 0x0F
        val ipHeader = if (version == 4) 20 else 40
        val sourceOffset = if (version == 4) 12 else 8
        val destinationOffset = if (version == 4) 16 else 24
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

    private fun ipv4ChecksumSum(packet: ByteArray): Int {
        var sum = 0
        var index = 0
        while (index < 20) {
            sum += ((packet[index].toInt() and 0xFF) shl 8) or (packet[index + 1].toInt() and 0xFF)
            index += 2
        }
        while (sum shr 16 != 0) sum = (sum and 0xFFFF) + (sum shr 16)
        return sum
    }

    private fun putU16(bytes: ByteArray, offset: Int, value: Int) {
        bytes[offset] = (value shr 8).toByte()
        bytes[offset + 1] = value.toByte()
    }

    private fun putU32(bytes: ByteArray, offset: Int, value: Long) {
        bytes[offset] = (value shr 24).toByte()
        bytes[offset + 1] = (value shr 16).toByte()
        bytes[offset + 2] = (value shr 8).toByte()
        bytes[offset + 3] = value.toByte()
    }
}
