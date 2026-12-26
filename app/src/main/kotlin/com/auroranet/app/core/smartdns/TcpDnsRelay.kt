package com.auroranet.app.core.smartdns

import java.util.LinkedHashMap

enum class TcpRelayError { MAX_FLOWS, UNKNOWN_FLOW, OUT_OF_ORDER, FRAME_TOO_LARGE, BAD_FRAME }

data class TcpFlowKey(
    val version: IpVersion,
    val clientAddress: String,
    val clientPort: Int,
)

data class TcpRelayResult(
    val key: TcpFlowKey? = null,
    val segments: List<TcpSegment> = emptyList(),
    val queries: List<ByteArray> = emptyList(),
    val error: TcpRelayError? = null,
)

private enum class FlowState { SYN_RECEIVED, ESTABLISHED, CLOSING }

private class Flow(
    val key: TcpFlowKey,
    var state: FlowState,
    var clientNextSeq: Long,
    var serverNextSeq: Long,
    var pending: ByteArray,
    var lastActivityMillis: Long,
    var synAck: TcpSegment?,
    var lastResponse: List<TcpSegment>,
    /** Queries extracted from the client stream that have not had a response written back yet. */
    var outstandingQueries: Int,
    /** The client half-closed (sent FIN) while at least one query was still being answered. */
    var clientFinPending: Boolean,
)

/**
 * Minimal TCP endpoint for DNS-over-TCP fallback to the **virtual** resolver only.
 *
 * This is not a TCP proxy: it accepts a connection that the Android resolver opens to the tunnel's
 * virtual DNS address, extracts length-prefixed DNS messages, and writes the replies back. It uses a
 * simple sequence model with no congestion control and no retransmission timer, which is sufficient
 * for a local kernel client on a TUN interface. Flow count, buffered bytes and idle time are bounded.
 */
class TcpDnsRelay(
    private val maxFlows: Int = 8,
    private val idleTimeoutMillis: Long = 15_000,
    private val closingTimeoutMillis: Long = 5_000,
    private val maxSegmentPayload: Int = 1_200,
) {
    private val flows = LinkedHashMap<TcpFlowKey, Flow>()

    fun flowCount(): Int = flows.size

    fun handle(packet: DnsPacket, nowMillis: Long): TcpRelayResult {
        if (packet.transport != DnsTransport.TCP) return TcpRelayResult()
        val key = TcpFlowKey(packet.version, addressKey(packet.source), packet.sourcePort)
        val flags = packet.tcpFlags

        if (flags and TcpFlags.RST != 0) {
            flows.remove(key)
            return TcpRelayResult(key = key)
        }

        if (flags and TcpFlags.SYN != 0 && flags and TcpFlags.ACK == 0) {
            val existing = flows[key]
            if (existing != null && existing.synAck != null) {
                existing.lastActivityMillis = nowMillis
                return TcpRelayResult(key = key, segments = listOf(existing.synAck!!))
            }
            if (flows.size >= maxFlows) {
                return TcpRelayResult(
                    key = key,
                    segments = listOf(rstFor(packet)),
                    error = TcpRelayError.MAX_FLOWS,
                )
            }
            val clientNext = add(packet.sequence, 1)
            val serverSeq = initialSequence(key, nowMillis)
            val synAck = TcpSegment(
                sequence = serverSeq,
                acknowledgment = clientNext,
                flags = TcpFlags.SYN or TcpFlags.ACK,
            )
            flows[key] = Flow(
                key = key,
                state = FlowState.SYN_RECEIVED,
                clientNextSeq = clientNext,
                serverNextSeq = add(serverSeq, 1),
                pending = ByteArray(0),
                lastActivityMillis = nowMillis,
                synAck = synAck,
                lastResponse = emptyList(),
                outstandingQueries = 0,
                clientFinPending = false,
            )
            return TcpRelayResult(key = key, segments = listOf(synAck))
        }

        val flow = flows[key] ?: return TcpRelayResult(
            key = key,
            segments = listOf(rstFor(packet)),
            error = TcpRelayError.UNKNOWN_FLOW,
        )
        flow.lastActivityMillis = nowMillis
        if (flow.state == FlowState.SYN_RECEIVED && flags and TcpFlags.ACK != 0) {
            flow.state = FlowState.ESTABLISHED
        }
        if (flow.state == FlowState.CLOSING && packet.payload.isEmpty()) {
            flows.remove(key)
            return TcpRelayResult(key = key)
        }

        val segments = mutableListOf<TcpSegment>()
        val queries = mutableListOf<ByteArray>()

        if (packet.payload.isNotEmpty()) {
            if (packet.sequence != flow.clientNextSeq) {
                if (isBefore(packet.sequence, flow.clientNextSeq) && flow.lastResponse.isNotEmpty()) {
                    return TcpRelayResult(
                        key = key,
                        segments = flow.lastResponse,
                        error = TcpRelayError.OUT_OF_ORDER,
                    )
                }
                flows.remove(key)
                return TcpRelayResult(
                    key = key,
                    segments = listOf(rstFor(packet)),
                    error = TcpRelayError.OUT_OF_ORDER,
                )
            }
            if (flow.pending.size + packet.payload.size > DnsMessage.MAX_MESSAGE_BYTES + 2) {
                flows.remove(key)
                return TcpRelayResult(
                    key = key,
                    segments = listOf(rstFor(packet)),
                    error = TcpRelayError.FRAME_TOO_LARGE,
                )
            }
            flow.pending += packet.payload
            flow.clientNextSeq = add(flow.clientNextSeq, packet.payload.size.toLong())
            segments += TcpSegment(
                sequence = flow.serverNextSeq,
                acknowledgment = flow.clientNextSeq,
                flags = TcpFlags.ACK,
            )

            while (flow.pending.size >= 2) {
                val length = ((flow.pending[0].toInt() and 0xFF) shl 8) or
                    (flow.pending[1].toInt() and 0xFF)
                if (length !in DnsMessage.MIN_MESSAGE_BYTES..DnsMessage.MAX_MESSAGE_BYTES) {
                    flows.remove(key)
                    return TcpRelayResult(
                        key = key,
                        segments = segments + rstFor(packet),
                        error = TcpRelayError.BAD_FRAME,
                    )
                }
                if (flow.pending.size < length + 2) break
                queries += flow.pending.copyOfRange(2, 2 + length)
                flow.outstandingQueries += 1
                flow.pending = flow.pending.copyOfRange(2 + length, flow.pending.size)
            }
        }

        if (flags and TcpFlags.FIN != 0) {
            // The FIN consumes one sequence number in the client→server direction.
            flow.clientNextSeq = add(flow.clientNextSeq, 1)
            if (flow.outstandingQueries > 0) {
                // A client may half-close right after its query (write, shutdown(WR), read). Sending our
                // FIN now would put the answer *after* the FIN, where the peer's stack discards it, so the
                // FIN is deferred until every outstanding query has been answered (see onResponse).
                flow.clientFinPending = true
            } else {
                segments += TcpSegment(
                    sequence = flow.serverNextSeq,
                    acknowledgment = flow.clientNextSeq,
                    flags = TcpFlags.FIN or TcpFlags.ACK,
                )
                flow.state = FlowState.CLOSING
                flow.serverNextSeq = add(flow.serverNextSeq, 1)
            }
        }

        return TcpRelayResult(key = key, segments = segments, queries = queries)
    }

    fun onResponse(key: TcpFlowKey, dnsMessage: ByteArray, nowMillis: Long): List<TcpSegment> {
        val flow = flows[key] ?: return emptyList()
        val framed = DnsMessage.frame(dnsMessage) ?: return emptyList()
        val segments = mutableListOf<TcpSegment>()
        var offset = 0
        val max = maxSegmentPayload.coerceAtLeast(256)
        while (offset < framed.size) {
            val end = minOf(offset + max, framed.size)
            val payload = framed.copyOfRange(offset, end)
            segments += TcpSegment(
                sequence = flow.serverNextSeq,
                acknowledgment = flow.clientNextSeq,
                flags = TcpFlags.ACK or TcpFlags.PSH,
                payload = payload,
            )
            flow.serverNextSeq = add(flow.serverNextSeq, payload.size.toLong())
            offset = end
        }
        if (flow.outstandingQueries > 0) flow.outstandingQueries -= 1
        if (flow.outstandingQueries == 0 && flow.clientFinPending) {
            // Last answer for a half-closed client: the FIN now follows the data it acknowledges.
            flow.clientFinPending = false
            segments += TcpSegment(
                sequence = flow.serverNextSeq,
                acknowledgment = flow.clientNextSeq,
                flags = TcpFlags.FIN or TcpFlags.ACK,
            )
            flow.state = FlowState.CLOSING
            flow.serverNextSeq = add(flow.serverNextSeq, 1)
        }
        flow.lastResponse = segments.toList()
        flow.lastActivityMillis = nowMillis
        return segments
    }

    fun expire(nowMillis: Long): List<TcpFlowKey> {
        val removed = mutableListOf<TcpFlowKey>()
        val iterator = flows.entries.iterator()
        while (iterator.hasNext()) {
            val entry = iterator.next()
            val flow = entry.value
            val timeout = if (flow.state == FlowState.CLOSING) closingTimeoutMillis else idleTimeoutMillis
            if (nowMillis - flow.lastActivityMillis > timeout) {
                removed += entry.key
                iterator.remove()
            }
        }
        return removed
    }

    private fun rstFor(packet: DnsPacket): TcpSegment {
        var ack = packet.sequence
        if (packet.tcpFlags and TcpFlags.SYN != 0) ack = add(ack, 1)
        if (packet.tcpFlags and TcpFlags.FIN != 0) ack = add(ack, 1)
        ack = add(ack, packet.payload.size.toLong())
        return TcpSegment(
            sequence = 0,
            acknowledgment = ack,
            flags = TcpFlags.RST or TcpFlags.ACK,
        )
    }

    private fun initialSequence(key: TcpFlowKey, nowMillis: Long): Long =
        ((nowMillis * 31) + key.hashCode()) and 0xFFFFFFFFL

    private fun add(sequence: Long, delta: Long): Long = (sequence + delta) and 0xFFFFFFFFL

    private fun isBefore(a: Long, b: Long): Boolean =
        a != b && ((b - a) and 0xFFFFFFFFL) < 0x80000000L

    private fun addressKey(address: ByteArray): String =
        address.joinToString("") { "%02x".format(it.toInt() and 0xFF) }
}
