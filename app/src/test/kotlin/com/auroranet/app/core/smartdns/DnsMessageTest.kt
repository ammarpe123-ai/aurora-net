package com.auroranet.app.core.smartdns

import com.auroranet.app.core.optimizer.DnsWireQuery
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DnsMessageTest {

    private val query = DnsWireQuery.build(0x1234, "example.com")

    @Test
    fun `reads and rewrites the query id`() {
        assertEquals(0x1234, DnsMessage.queryId(query))
        val rewritten = DnsMessage.withId(query, 0xBEEF)!!
        assertEquals(0xBEEF, DnsMessage.queryId(rewritten))
        assertEquals(0x1234, DnsMessage.queryId(query))
    }

    @Test
    fun `question end covers a single A question`() {
        assertEquals(query.size, DnsMessage.questionEnd(query))
    }

    @Test
    fun `servfail echoes the question and carries rcode 2`() {
        val response = DnsMessage.errorResponse(query)!!

        assertTrue(DnsMessage.isResponse(response))
        assertEquals(2, response[3].toInt() and 0x0F)
        assertEquals(query.size, response.size)
        assertArrayEquals(query.copyOfRange(12, query.size), response.copyOfRange(12, response.size))
        assertEquals(1, ((response[4].toInt() and 0xFF) shl 8) or (response[5].toInt() and 0xFF))
    }

    @Test
    fun `truncated response sets TC so the client retries over TCP`() {
        val response = DnsMessage.truncatedResponse(query)!!

        assertTrue(DnsMessage.isTruncated(response))
        assertTrue(DnsMessage.isResponse(response))
        assertEquals(0, ((response[6].toInt() and 0xFF) shl 8) or (response[7].toInt() and 0xFF))
    }

    @Test
    fun `malformed input never produces a fake reply`() {
        assertNull(DnsMessage.queryId(ByteArray(4)))
        assertNull(DnsMessage.errorResponse(ByteArray(4)))
        assertNull(DnsMessage.truncatedResponse(ByteArray(4)))
        assertNull(DnsMessage.withId(ByteArray(4), 1))
        assertFalse(DnsMessage.isResponse(ByteArray(4)))
    }

    @Test
    fun `TCP framing round trips and rejects out-of-range lengths`() {
        val frame = DnsMessage.frame(query)!!
        assertEquals(query.size, DnsMessage.framedLength(frame.copyOfRange(0, 2)))
        assertArrayEquals(query, frame.copyOfRange(2, frame.size))
        assertNull(DnsMessage.framedLength(byteArrayOf(0, 0)))
        assertNull(DnsMessage.framedLength(byteArrayOf(0, 3)))
    }

    @Test
    fun `a compressed question name ends after the pointer, not inside its target`() {
        val compressed = query.copyOf()
        // A pointer to a zero-length label (the root name) is valid and must end after the pointer,
        // not at the pointer target.
        compressed[12] = 0xC0.toByte()
        compressed[13] = 0x18
        assertEquals(18, DnsMessage.questionEnd(compressed))
    }

    @Test
    fun `a compression pointer loop is rejected instead of spinning`() {
        val loop = query.copyOf()
        // Point the QNAME start at itself.
        loop[12] = 0xC0.toByte()
        loop[13] = 0x0C
        assertNull(DnsMessage.questionEnd(loop))
    }
}
