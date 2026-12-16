package com.auroranet.app.core.optimizer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DnsWireQueryTest {

    private fun response(id: Int, rcode: Int = 0, answers: Int = 1): ByteArray {
        val out = ByteArray(12)
        out[0] = (id shr 8).toByte()
        out[1] = id.toByte()
        out[2] = 0x81.toByte() // response, recursion available
        out[3] = rcode.toByte()
        out[6] = (answers shr 8).toByte()
        out[7] = answers.toByte()
        return out
    }

    @Test
    fun `query encodes a single A question`() {
        val query = DnsWireQuery.build(0x1234, "example.com")

        assertEquals(12 + (1 + 7) + (1 + 3) + 1 + 4, query.size)
        assertEquals(0x12, query[0].toInt() and 0xFF)
        assertEquals(0x34, query[1].toInt() and 0xFF)
        assertEquals(0x01, query[2].toInt() and 0xFF)
        assertEquals(0x00, query[3].toInt() and 0xFF)
        assertEquals(0x01, query[5].toInt() and 0xFF)
        assertEquals(7, query[12].toInt())
        assertEquals("example".toByteArray().toList(), query.copyOfRange(13, 20).toList())
        assertEquals(3, query[20].toInt())
        assertEquals("com".toByteArray().toList(), query.copyOfRange(21, 24).toList())
        assertEquals(0, query[24].toInt())
        assertEquals(0, query[25].toInt())
        assertEquals(DnsWireQuery.TYPE_A, query[26].toInt())
        assertEquals(0, query[27].toInt())
        assertEquals(DnsWireQuery.CLASS_IN, query[28].toInt())
    }

    @Test
    fun `trailing dot and whitespace do not change the encoding`() {
        assertEquals(
            DnsWireQuery.build(7, "example.com").toList(),
            DnsWireQuery.build(7, " example.com. ").toList(),
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun `empty host is rejected`() {
        DnsWireQuery.build(1, "")
    }

    @Test
    fun `length prefix round trips`() {
        val message = DnsWireQuery.build(1, "example.com")
        val prefix = DnsWireQuery.lengthPrefix(message)

        assertEquals(2, prefix.size - message.size)
        assertEquals(message.size, DnsWireQuery.expectedLength(prefix))
    }

    @Test
    fun `length prefix rejects impossible sizes`() {
        assertNull(DnsWireQuery.expectedLength(byteArrayOf(0x00)))
        assertNull(DnsWireQuery.expectedLength(byteArrayOf(0x00, 0x05)))
        assertNull(DnsWireQuery.expectedLength(byteArrayOf(0x20, 0x00)))
    }

    @Test
    fun `only a matching successful answer counts`() {
        assertTrue(DnsWireQuery.isSuccessResponse(response(9), 9))
    }

    @Test
    fun `mismatched id is not an answer to our query`() {
        assertFalse(DnsWireQuery.isSuccessResponse(response(9), 10))
    }

    @Test
    fun `error rcodes and empty answers are failures`() {
        assertFalse(DnsWireQuery.isSuccessResponse(response(9, rcode = 3), 9))
        assertFalse(DnsWireQuery.isSuccessResponse(response(9, answers = 0), 9))
    }

    @Test
    fun `a truncated or non-response packet is rejected`() {
        assertFalse(DnsWireQuery.isSuccessResponse(ByteArray(4), 1))
        val query = DnsWireQuery.build(1, "example.com")
        assertFalse(DnsWireQuery.isSuccessResponse(query, 1))
    }
}
