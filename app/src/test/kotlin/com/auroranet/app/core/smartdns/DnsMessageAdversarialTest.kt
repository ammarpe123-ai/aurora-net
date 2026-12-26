package com.auroranet.app.core.smartdns

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

/** Adversarial framing and question-section bounds for the DNS message helper. */
class DnsMessageAdversarialTest {

    private fun header(questionCount: Int): ByteArray = ByteArray(DnsMessage.HEADER_BYTES).apply {
        this[4] = (questionCount shr 8).toByte()
        this[5] = questionCount.toByte()
    }

    @Test
    fun `a header with too many questions is rejected instead of walked`() {
        assertNull(DnsMessage.questionEnd(header(9)))
        assertEquals(DnsMessage.HEADER_BYTES, DnsMessage.questionEnd(header(0)))
    }

    @Test
    fun `a label longer than 63 bytes is rejected`() {
        val message = header(1) + byteArrayOf(0x40) + ByteArray(10)
        assertNull(DnsMessage.questionEnd(message))
    }

    @Test
    fun `a label that runs past the end of the buffer is rejected`() {
        val message = header(1) + byteArrayOf(0x05, 0x61, 0x62)
        assertNull(DnsMessage.questionEnd(message))
    }

    @Test
    fun `framing enforces the DNS message bounds`() {
        assertNull(DnsMessage.frame(ByteArray(DnsMessage.MIN_MESSAGE_BYTES - 1)))
        assertNull(DnsMessage.frame(ByteArray(DnsMessage.MAX_MESSAGE_BYTES + 1)))
        assertEquals(DnsMessage.MIN_MESSAGE_BYTES, DnsMessage.frame(ByteArray(DnsMessage.MIN_MESSAGE_BYTES))?.size?.minus(2))
    }

    @Test
    fun `framed length accepts the protocol bounds and rejects everything else`() {
        assertEquals(DnsMessage.MIN_MESSAGE_BYTES, DnsMessage.framedLength(byteArrayOf(0x00, 0x0C)))
        assertEquals(DnsMessage.MAX_MESSAGE_BYTES, DnsMessage.framedLength(byteArrayOf(0xFF.toByte(), 0xFF.toByte())))
        assertNull(DnsMessage.framedLength(byteArrayOf(0x00, 0x00)))
        assertNull(DnsMessage.framedLength(byteArrayOf(0x00, 0x0B)))
        assertNull(DnsMessage.framedLength(byteArrayOf(0x00)))
    }

    @Test
    fun `id rewrite and response detection are safe at the header boundary`() {
        val exact = header(0)
        assertEquals(0, DnsMessage.queryId(exact))
        assertFalse(DnsMessage.isResponse(exact))
        val rewritten = DnsMessage.withId(exact, 0xABCD)!!
        assertEquals(0xABCD, DnsMessage.queryId(rewritten))
        assertNull(DnsMessage.withId(ByteArray(DnsMessage.HEADER_BYTES - 1), 1))
    }

    @Test
    fun `error and truncated responses refuse a malformed question`() {
        assertNull(DnsMessage.errorResponse(header(1))) // QDCOUNT says one question but none follows
        assertNull(DnsMessage.truncatedResponse(header(9)))
    }
}
