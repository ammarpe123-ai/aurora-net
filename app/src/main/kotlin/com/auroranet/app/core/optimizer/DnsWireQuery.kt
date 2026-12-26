package com.auroranet.app.core.optimizer

/**
 * Minimal DNS wire format used by the encrypted-DNS probe: one A-record question, length-prefixed as
 * RFC 7858 requires. Pure functions so the encoding and response validation are unit-tested without
 * a socket.
 */
object DnsWireQuery {

    const val TYPE_A = 1
    const val CLASS_IN = 1
    private const val HEADER_BYTES = 12
    private const val MAX_RESPONSE_BYTES = 4096

    fun build(queryId: Int, host: String, type: Int = TYPE_A): ByteArray {
        val labels = host.trim().trimEnd('.').split('.').filter { it.isNotEmpty() }
        require(labels.isNotEmpty()) { "host must contain at least one label" }
        require(labels.all { it.length in 1..63 }) { "label length out of range" }

        val nameBytes = labels.sumOf { it.length + 1 } + 1
        val out = ByteArray(HEADER_BYTES + nameBytes + 4)
        out[0] = (queryId shr 8).toByte()
        out[1] = queryId.toByte()
        out[2] = 0x01 // recursion desired
        out[3] = 0x00
        out[5] = 0x01 // QDCOUNT = 1
        var index = HEADER_BYTES
        labels.forEach { label ->
            out[index++] = label.length.toByte()
            label.forEach { char -> out[index++] = char.code.toByte() }
        }
        out[index++] = 0x00
        out[index++] = (type shr 8).toByte()
        out[index++] = type.toByte()
        out[index++] = (CLASS_IN shr 8).toByte()
        out[index] = CLASS_IN.toByte()
        return out
    }

    fun lengthPrefix(message: ByteArray): ByteArray {
        require(message.size <= 0xFFFF) { "message too large" }
        return byteArrayOf((message.size shr 8).toByte(), message.size.toByte()) + message
    }

    fun expectedLength(prefix: ByteArray): Int? {
        if (prefix.size < 2) return null
        val length = ((prefix[0].toInt() and 0xFF) shl 8) or (prefix[1].toInt() and 0xFF)
        return length.takeIf { it in HEADER_BYTES..MAX_RESPONSE_BYTES }
    }

    /** True only for a well-formed reply to this query with a success rcode and at least one answer. */
    fun isSuccessResponse(response: ByteArray, expectedId: Int): Boolean {
        if (response.size < HEADER_BYTES) return false
        val id = ((response[0].toInt() and 0xFF) shl 8) or (response[1].toInt() and 0xFF)
        if (id != expectedId) return false
        val isResponse = (response[2].toInt() and 0x80) != 0
        if (!isResponse) return false
        val rcode = response[3].toInt() and 0x0F
        if (rcode != 0) return false
        val answerCount = ((response[6].toInt() and 0xFF) shl 8) or (response[7].toInt() and 0xFF)
        return answerCount > 0
    }
}
