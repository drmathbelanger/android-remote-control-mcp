package com.danielealbano.androidremotecontrolmcp.services.sms

import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

/** Reads back the WSP multipart body the composer writes. */
private class PduReader(
    private val bytes: ByteArray,
    var position: Int,
) {
    fun uintvar(): Int {
        var value = 0
        do {
            val octet = bytes[position++].toInt() and 0xFF
            value = (value shl 7) or (octet and 0x7F)
        } while (octet and 0x80 != 0)
        return value
    }

    fun take(count: Int): ByteArray = bytes.copyOfRange(position, position + count).also { position += count }
}

private fun ascii(text: String): List<Int> = text.toByteArray(Charsets.US_ASCII).map { it.toInt() } + 0

@DisplayName("MmsPduComposer")
class MmsPduComposerTest {
    private fun request(
        subject: String?,
        text: String?,
        attachments: List<MmsAttachment>,
    ) = MmsSendRequest(listOf("+15555550100"), subject, text, attachments, null, 1_000)

    @Test
    fun `uintvar encodes seven bits per octet`() {
        assertArrayEquals(byteArrayOf(0x00), MmsPduComposer.uintvar(0))
        assertArrayEquals(byteArrayOf(0x7F), MmsPduComposer.uintvar(127))
        assertArrayEquals(byteArrayOf(0x81.toByte(), 0x00), MmsPduComposer.uintvar(128))
        assertArrayEquals(byteArrayOf(0x82.toByte(), 0x2C), MmsPduComposer.uintvar(300))
        assertArrayEquals(byteArrayOf(0x81.toByte(), 0x80.toByte(), 0x00), MmsPduComposer.uintvar(16_384))
    }

    @Test
    fun `headers of an m-send-req`() {
        val pdu = MmsPduComposer.compose(request("Hi", "Hello", emptyList()), "T1").map { it.toInt() and 0xFF }
        val expected =
            listOf(0x8C, 0x80, 0x98) + ascii("T1") + listOf(0x8D, 0x92, 0x89, 0x01, 0x81, 0x97) +
                ascii("+15555550100/TYPE=PLMN") + listOf(0x96, 0x04, 0xEA) + ascii("Hi") +
                listOf(0x8A, 0x80, 0x86, 0x81, 0x90, 0x81, 0x84, 0x1F, 0x1F, 0xB3, 0x8A) + ascii("<smil.xml>") +
                listOf(0x89) + ascii("application/smil")
        assertEquals(expected, pdu.take(expected.size))
    }

    @Test
    fun `a subject above ASCII is quoted`() {
        val pdu = MmsPduComposer.compose(request("Émile", null, emptyList()), "T1").map { it.toInt() and 0xFF }
        val subject = pdu.indexOf(0x96)
        assertEquals(listOf(0x96, 0x09, 0xEA, 0x7F, 0xC3, 0x89), pdu.subList(subject, subject + 6))
    }

    @Test
    fun `body holds the SMIL, the attachments, then the text`() {
        val image = MmsAttachment(byteArrayOf(1, 2, 3), "IMAGE/JPEG", "my photo.jpg")
        val pdu = MmsPduComposer.compose(request(null, "Hello", listOf(image)), "T1")
        val contentType = pdu.indexOf(0x84.toByte())
        // Content-Type: the length quote, its uintvar length, then that many octets
        val reader = PduReader(pdu, contentType + 2)
        val length = reader.uintvar()
        reader.position += length
        assertEquals(3, reader.uintvar())
        val parts =
            List(3) {
                val headerLength = reader.uintvar()
                val dataLength = reader.uintvar()
                String(reader.take(headerLength), Charsets.ISO_8859_1) to reader.take(dataLength)
            }
        assertEquals(pdu.size, reader.position)
        val smil = String(parts[0].second, Charsets.UTF_8)
        assertTrue(parts[0].first.contains("application/smil"))
        assertTrue(smil.contains("""<img src="0_my_photo.jpg" region="Image"/>"""), smil)
        assertTrue(smil.contains("""<text src="text.txt" region="Text"/>"""), smil)
        assertTrue(parts[1].first.contains("image/jpeg\u0000"))
        assertTrue(parts[1].first.contains("\"<0_my_photo.jpg>\u0000"))
        assertArrayEquals(byteArrayOf(1, 2, 3), parts[1].second)
        assertTrue(parts[2].first.contains("text/plain\u0000"))
        assertTrue(parts[2].first.contains("\u0081ê"))
        assertEquals("Hello", String(parts[2].second, Charsets.UTF_8))
    }
}
