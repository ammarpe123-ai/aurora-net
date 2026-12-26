package com.auroranet.app.core.smartdns

/**
 * Small, defensive DNS message helper for the DNS-only forwarder.
 *
 * It only needs the header and the question section: the app forwards the full query upstream and
 * relays the response unchanged, so it never parses records or invents answers. Every offset is
 * bounds-checked and compression pointers are followed with a hard hop limit.
 */
object DnsMessage {

    const val HEADER_BYTES = 12
    const val MAX_MESSAGE_BYTES = 65_535
    const val MIN_MESSAGE_BYTES = HEADER_BYTES

    private const val FLAG_QR = 0x8000
    private const val FLAG_TC = 0x0200
    private const val FLAG_RD = 0x0100
    private const val RCODE_SERVFAIL = 2

    fun queryId(message: ByteArray): Int? {
        if (message.size < HEADER_BYTES) return null
        return u16(message, 0)
    }

    fun isResponse(message: ByteArray): Boolean =
        message.size >= HEADER_BYTES && (u16(message, 2) and FLAG_QR) != 0

    fun responseId(message: ByteArray): Int? = if (isResponse(message)) u16(message, 0) else null

    fun withId(message: ByteArray, id: Int): ByteArray? {
        if (message.size < HEADER_BYTES) return null
        val copy = message.copyOf()
        copy[0] = (id shr 8).toByte()
        copy[1] = id.toByte()
        return copy
    }

    /** End offset of the question section, or null when the message is malformed. */
    fun questionEnd(message: ByteArray): Int? {
        if (message.size < HEADER_BYTES) return null
        val questions = u16(message, 4)
        if (questions == 0) return HEADER_BYTES
        if (questions > 8) return null
        var offset = HEADER_BYTES
        repeat(questions) {
            offset = skipName(message, offset) ?: return null
            if (offset + 4 > message.size) return null
            offset += 4
        }
        return offset
    }

    /**
     * Builds an error reply with no records. It is used when the upstream cannot answer, so clients
     * fail fast instead of waiting for their own timeout. The question is echoed unchanged.
     */
    fun errorResponse(query: ByteArray, rcode: Int = RCODE_SERVFAIL): ByteArray? {
        if (query.size < HEADER_BYTES) return null
        val questionEnd = questionEnd(query) ?: return null
        val out = ByteArray(questionEnd)
        query.copyInto(out, 0, 0, questionEnd)
        val rd = u16(query, 2) and FLAG_RD
        setU16(out, 2, FLAG_QR or rd or (rcode and 0x0F))
        setU16(out, 4, u16(query, 4))
        setU16(out, 6, 0)
        setU16(out, 8, 0)
        setU16(out, 10, 0)
        return out
    }

    /** Truncated reply that tells the client to retry over TCP, which this app also relays. */
    fun truncatedResponse(query: ByteArray): ByteArray? {
        if (query.size < HEADER_BYTES) return null
        val questionEnd = questionEnd(query) ?: return null
        val out = ByteArray(questionEnd)
        query.copyInto(out, 0, 0, questionEnd)
        val rd = u16(query, 2) and FLAG_RD
        setU16(out, 2, FLAG_QR or FLAG_TC or rd)
        setU16(out, 4, u16(query, 4))
        setU16(out, 6, 0)
        setU16(out, 8, 0)
        setU16(out, 10, 0)
        return out
    }

    fun isTruncated(message: ByteArray): Boolean =
        message.size >= HEADER_BYTES && (u16(message, 2) and FLAG_TC) != 0

    fun frame(message: ByteArray): ByteArray? {
        if (message.size < MIN_MESSAGE_BYTES || message.size > MAX_MESSAGE_BYTES) return null
        return byteArrayOf((message.size shr 8).toByte(), message.size.toByte()) + message
    }

    /** Length from a TCP DNS length prefix, or null when it is outside the protocol bounds. */
    fun framedLength(prefix: ByteArray): Int? {
        if (prefix.size < 2) return null
        val length = u16(prefix, 0)
        return length.takeIf { it in MIN_MESSAGE_BYTES..MAX_MESSAGE_BYTES }
    }

    private fun skipName(message: ByteArray, start: Int): Int? {
        var offset = start
        var end: Int? = null
        var hops = 0
        while (true) {
            if (offset >= message.size) return null
            val length = message[offset].toInt() and 0xFF
            when {
                length == 0 -> return end ?: (offset + 1)
                length and 0xC0 == 0xC0 -> {
                    if (offset + 1 >= message.size) return null
                    if (end == null) end = offset + 2
                    hops += 1
                    if (hops > MAX_POINTER_HOPS) return null
                    val pointer = ((length and 0x3F) shl 8) or (message[offset + 1].toInt() and 0xFF)
                    if (pointer >= message.size) return null
                    offset = pointer
                }
                length > 63 -> return null
                offset + 1 + length > message.size -> return null
                else -> offset += 1 + length
            }
        }
    }

    private fun u16(bytes: ByteArray, offset: Int): Int =
        ((bytes[offset].toInt() and 0xFF) shl 8) or (bytes[offset + 1].toInt() and 0xFF)

    private fun setU16(bytes: ByteArray, offset: Int, value: Int) {
        bytes[offset] = (value shr 8).toByte()
        bytes[offset + 1] = value.toByte()
    }

    private const val MAX_POINTER_HOPS = 16
}
