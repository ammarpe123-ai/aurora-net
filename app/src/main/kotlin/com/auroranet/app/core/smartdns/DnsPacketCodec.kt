package com.auroranet.app.core.smartdns

enum class IpVersion { V4, V6 }

enum class DnsTransport { UDP, TCP }

object TcpFlags {
    const val FIN = 0x01
    const val SYN = 0x02
    const val RST = 0x04
    const val PSH = 0x08
    const val ACK = 0x10
}

enum class PacketDropReason {
    TOO_SHORT,
    NOT_IP,
    FRAGMENTED,
    BAD_IP_HEADER,
    BAD_LENGTH,
    UNSUPPORTED_PROTOCOL,
    BAD_TRANSPORT_HEADER,
}

sealed interface PacketParse {
    data class Success(val packet: DnsPacket) : PacketParse
    data class Dropped(val reason: PacketDropReason) : PacketParse
}

data class DnsPacket(
    val version: IpVersion,
    val transport: DnsTransport,
    val source: ByteArray,
    val destination: ByteArray,
    val sourcePort: Int,
    val destinationPort: Int,
    val payload: ByteArray,
    val tcpFlags: Int = 0,
    val sequence: Long = 0,
    val acknowledgment: Long = 0,
)

data class TcpSegment(
    val sequence: Long,
    val acknowledgment: Long,
    val flags: Int,
    val payload: ByteArray = ByteArray(0),
)

/**
 * IPv4/IPv6 + UDP/TCP codec for the DNS-only tunnel.
 *
 * Inbound packets come from the kernel through the TUN device and already have valid checksums, so
 * inbound checksum verification is skipped (some builds hand partially offloaded checksums to TUN).
 * Outbound packets are built from scratch with correct IPv4 and TCP/UDP checksums. Fragmented IPv4,
 * IPv6 extension headers and non-UDP/TCP protocols are dropped: the tunnel only carries DNS.
 */
object DnsPacketCodec {

    private const val IPV4_HEADER = 20
    private const val IPV6_HEADER = 40
    private const val UDP_HEADER = 8
    private const val TCP_HEADER = 20
    private const val PROTO_UDP = 17
    private const val PROTO_TCP = 6
    private const val TTL = 64
    private const val TCP_WINDOW = 0xFFFF

    fun parse(buffer: ByteArray, length: Int = buffer.size): PacketParse {
        if (length <= 0 || length > buffer.size) return PacketParse.Dropped(PacketDropReason.TOO_SHORT)
        if (length < IPV4_HEADER) return PacketParse.Dropped(PacketDropReason.TOO_SHORT)
        return when ((buffer[0].toInt() ushr 4) and 0x0F) {
            4 -> parseIpv4(buffer, length)
            6 -> parseIpv6(buffer, length)
            else -> PacketParse.Dropped(PacketDropReason.NOT_IP)
        }
    }

    fun buildUdpResponse(query: DnsPacket, dnsResponse: ByteArray): ByteArray? {
        if (query.transport != DnsTransport.UDP) return null
        if (dnsResponse.size > DnsMessage.MAX_MESSAGE_BYTES) return null
        val udpLength = UDP_HEADER + dnsResponse.size
        if (udpLength > 0xFFFF) return null
        val udp = ByteArray(udpLength)
        putU16(udp, 0, query.destinationPort)
        putU16(udp, 2, query.sourcePort)
        putU16(udp, 4, udpLength)
        putU16(udp, 6, 0)
        dnsResponse.copyInto(udp, UDP_HEADER)
        val checksum = transportChecksum(
            version = query.version,
            source = query.destination,
            destination = query.source,
            protocol = PROTO_UDP,
            payload = udp,
        )
        putU16(udp, 6, if (checksum == 0) 0xFFFF else checksum)
        return wrap(query.version, PROTO_UDP, query.destination, query.source, udp)
    }

    fun buildTcpPacket(template: DnsPacket, segment: TcpSegment): ByteArray? {
        if (template.transport != DnsTransport.TCP) return null
        if (segment.payload.size + TCP_HEADER > 0xFFFF) return null
        val tcp = ByteArray(TCP_HEADER + segment.payload.size)
        putU16(tcp, 0, template.destinationPort)
        putU16(tcp, 2, template.sourcePort)
        putU32(tcp, 4, segment.sequence)
        putU32(tcp, 8, segment.acknowledgment)
        tcp[12] = (5 shl 4).toByte()
        tcp[13] = (segment.flags and 0x3F).toByte()
        putU16(tcp, 14, TCP_WINDOW)
        putU16(tcp, 16, 0)
        putU16(tcp, 18, 0)
        segment.payload.copyInto(tcp, TCP_HEADER)
        val checksum = transportChecksum(
            version = template.version,
            source = template.destination,
            destination = template.source,
            protocol = PROTO_TCP,
            payload = tcp,
        )
        putU16(tcp, 16, checksum)
        return wrap(template.version, PROTO_TCP, template.destination, template.source, tcp)
    }

    private fun parseIpv4(buffer: ByteArray, length: Int): PacketParse {
        val ihl = (buffer[0].toInt() and 0x0F) * 4
        if (ihl < IPV4_HEADER || ihl > length) return PacketParse.Dropped(PacketDropReason.BAD_IP_HEADER)
        val totalLength = u16(buffer, 2)
        if (totalLength < ihl || totalLength > length) return PacketParse.Dropped(PacketDropReason.BAD_LENGTH)
        val flagsAndFragment = u16(buffer, 6)
        if (flagsAndFragment and 0x2000 != 0 || flagsAndFragment and 0x1FFF != 0) {
            return PacketParse.Dropped(PacketDropReason.FRAGMENTED)
        }
        val source = buffer.copyOfRange(12, 16)
        val destination = buffer.copyOfRange(16, 20)
        return parseTransport(
            version = IpVersion.V4,
            protocol = buffer[9].toInt() and 0xFF,
            buffer = buffer,
            start = ihl,
            end = totalLength,
            source = source,
            destination = destination,
        )
    }

    private fun parseIpv6(buffer: ByteArray, length: Int): PacketParse {
        if (length < IPV6_HEADER) return PacketParse.Dropped(PacketDropReason.TOO_SHORT)
        val payloadLength = u16(buffer, 4)
        val totalLength = IPV6_HEADER + payloadLength
        if (totalLength > length || totalLength < IPV6_HEADER) {
            return PacketParse.Dropped(PacketDropReason.BAD_LENGTH)
        }
        val nextHeader = buffer[6].toInt() and 0xFF
        val source = buffer.copyOfRange(8, 24)
        val destination = buffer.copyOfRange(24, 40)
        return parseTransport(
            version = IpVersion.V6,
            protocol = nextHeader,
            buffer = buffer,
            start = IPV6_HEADER,
            end = totalLength,
            source = source,
            destination = destination,
        )
    }

    private fun parseTransport(
        version: IpVersion,
        protocol: Int,
        buffer: ByteArray,
        start: Int,
        end: Int,
        source: ByteArray,
        destination: ByteArray,
    ): PacketParse = when (protocol) {
        PROTO_UDP -> parseUdp(version, buffer, start, end, source, destination)
        PROTO_TCP -> parseTcp(version, buffer, start, end, source, destination)
        else -> PacketParse.Dropped(PacketDropReason.UNSUPPORTED_PROTOCOL)
    }

    private fun parseUdp(
        version: IpVersion,
        buffer: ByteArray,
        start: Int,
        end: Int,
        source: ByteArray,
        destination: ByteArray,
    ): PacketParse {
        val region = end - start
        if (region < UDP_HEADER) return PacketParse.Dropped(PacketDropReason.BAD_TRANSPORT_HEADER)
        val udpLength = u16(buffer, start + 4)
        if (udpLength < UDP_HEADER || udpLength > region) {
            return PacketParse.Dropped(PacketDropReason.BAD_LENGTH)
        }
        return PacketParse.Success(
            DnsPacket(
                version = version,
                transport = DnsTransport.UDP,
                source = source,
                destination = destination,
                sourcePort = u16(buffer, start),
                destinationPort = u16(buffer, start + 2),
                payload = buffer.copyOfRange(start + UDP_HEADER, start + udpLength),
            ),
        )
    }

    private fun parseTcp(
        version: IpVersion,
        buffer: ByteArray,
        start: Int,
        end: Int,
        source: ByteArray,
        destination: ByteArray,
    ): PacketParse {
        val region = end - start
        if (region < TCP_HEADER) return PacketParse.Dropped(PacketDropReason.BAD_TRANSPORT_HEADER)
        val dataOffset = ((buffer[start + 12].toInt() ushr 4) and 0x0F) * 4
        if (dataOffset < TCP_HEADER || dataOffset > region) {
            return PacketParse.Dropped(PacketDropReason.BAD_TRANSPORT_HEADER)
        }
        return PacketParse.Success(
            DnsPacket(
                version = version,
                transport = DnsTransport.TCP,
                source = source,
                destination = destination,
                sourcePort = u16(buffer, start),
                destinationPort = u16(buffer, start + 2),
                payload = buffer.copyOfRange(start + dataOffset, end),
                tcpFlags = buffer[start + 13].toInt() and 0x3F,
                sequence = u32(buffer, start + 4),
                acknowledgment = u32(buffer, start + 8),
            ),
        )
    }

    private fun wrap(
        version: IpVersion,
        protocol: Int,
        source: ByteArray,
        destination: ByteArray,
        transport: ByteArray,
    ): ByteArray? = when (version) {
        IpVersion.V4 -> wrapIpv4(protocol, source, destination, transport)
        IpVersion.V6 -> wrapIpv6(protocol, source, destination, transport)
    }

    private fun wrapIpv4(
        protocol: Int,
        source: ByteArray,
        destination: ByteArray,
        transport: ByteArray,
    ): ByteArray? {
        if (source.size != 4 || destination.size != 4) return null
        val total = IPV4_HEADER + transport.size
        if (total > 0xFFFF) return null
        val out = ByteArray(total)
        out[0] = 0x45
        putU16(out, 2, total)
        putU16(out, 4, 0)
        putU16(out, 6, 0x4000)
        out[8] = TTL.toByte()
        out[9] = protocol.toByte()
        source.copyInto(out, 12)
        destination.copyInto(out, 16)
        val checksum = ipv4HeaderChecksum(out)
        putU16(out, 10, checksum)
        transport.copyInto(out, IPV4_HEADER)
        return out
    }

    private fun wrapIpv6(
        protocol: Int,
        source: ByteArray,
        destination: ByteArray,
        transport: ByteArray,
    ): ByteArray? {
        if (source.size != 16 || destination.size != 16) return null
        if (transport.size > 0xFFFF) return null
        val out = ByteArray(IPV6_HEADER + transport.size)
        out[0] = 0x60
        putU16(out, 4, transport.size)
        out[6] = protocol.toByte()
        out[7] = TTL.toByte()
        source.copyInto(out, 8)
        destination.copyInto(out, 24)
        transport.copyInto(out, IPV6_HEADER)
        return out
    }

    private fun ipv4HeaderChecksum(header: ByteArray): Int {
        var sum = 0L
        var index = 0
        while (index < IPV4_HEADER) {
            sum += u16(header, index).toLong()
            index += 2
        }
        while (sum shr 16 != 0L) sum = (sum and 0xFFFF) + (sum shr 16)
        return (sum.inv() and 0xFFFF).toInt()
    }

    private fun transportChecksum(
        version: IpVersion,
        source: ByteArray,
        destination: ByteArray,
        protocol: Int,
        payload: ByteArray,
    ): Int {
        var sum = 0L
        var index = 0
        while (index < source.size) {
            sum += u16(source, index).toLong()
            index += 2
        }
        index = 0
        while (index < destination.size) {
            sum += u16(destination, index).toLong()
            index += 2
        }
        // IPv4 packs the protocol into the high byte of a 16-bit pseudo-header word; IPv6 uses a
        // full 32-bit next-header field, which folds to the low word here.
        sum += if (version == IpVersion.V4) protocol.toLong() shl 8 else protocol.toLong()
        sum += payload.size.toLong()
        index = 0
        while (index + 1 < payload.size) {
            sum += u16(payload, index).toLong()
            index += 2
        }
        if (index < payload.size) {
            sum += (payload[index].toInt() and 0xFF).toLong() shl 8
        }
        while (sum shr 16 != 0L) sum = (sum and 0xFFFF) + (sum shr 16)
        val checksum = (sum.inv() and 0xFFFF).toInt()
        return if (checksum == 0) 0xFFFF else checksum
    }

    private fun u16(bytes: ByteArray, offset: Int): Int =
        ((bytes[offset].toInt() and 0xFF) shl 8) or (bytes[offset + 1].toInt() and 0xFF)

    private fun u32(bytes: ByteArray, offset: Int): Long =
        ((bytes[offset].toLong() and 0xFF) shl 24) or
            ((bytes[offset + 1].toLong() and 0xFF) shl 16) or
            ((bytes[offset + 2].toLong() and 0xFF) shl 8) or
            (bytes[offset + 3].toLong() and 0xFF)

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
