package com.danielealbano.androidremotecontrolmcp.services.sms

import java.io.ByteArrayOutputStream

// Header fields (OMA-TS-MMS_ENC-V1_3, section 7.4), each code with its high bit set
private const val FIELD_CONTENT_TYPE = 0x84
private const val FIELD_DELIVERY_REPORT = 0x86
private const val FIELD_FROM = 0x89
private const val FIELD_MESSAGE_CLASS = 0x8A
private const val FIELD_MESSAGE_TYPE = 0x8C
private const val FIELD_MMS_VERSION = 0x8D
private const val FIELD_READ_REPORT = 0x90
private const val FIELD_SUBJECT = 0x96
private const val FIELD_TO = 0x97
private const val FIELD_TRANSACTION_ID = 0x98

// Header values: m-send-req, version 1.2, the From the MMS center fills in, personal, no
private const val MESSAGE_TYPE_SEND_REQ = 0x80
private const val MMS_VERSION_1_2 = 0x92
private const val FROM_INSERT_ADDRESS_TOKEN = 0x81
private const val MESSAGE_CLASS_PERSONAL = 0x80
private const val VALUE_NO = 0x81

// WSP encoding (WAP-230-WSP, section 8.4): application/vnd.wap.multipart.related, its parameters and part headers
private const val MULTIPART_RELATED = 0xB3
private const val PARAM_TYPE = 0x89
private const val PARAM_START = 0x8A
private const val PARAM_NAME = 0x85
private const val PARAM_CHARSET = 0x81
private const val CHARSET_UTF8 = 0xEA
private const val HEADER_CONTENT_LOCATION = 0x8E
private const val HEADER_CONTENT_ID = 0xC0

// WSP primitives: the quote of a text starting above 0x7F, the quoted string, the long length and the uintvar bits
private const val TEXT_QUOTE = 0x7F
private const val QUOTED_STRING = 0x22
private const val LENGTH_QUOTE = 0x1F
private const val SHORT_LENGTH_MAX = 30
private const val UINTVAR_BITS = 7
private const val UINTVAR_MASK = 0x7F
private const val UINTVAR_MORE = 0x80
private const val BYTE_MASK = 0xFF
private const val TEXT_QUOTE_FROM = 0x80

private const val SMIL_TYPE = "application/smil"
private const val SMIL_NAME = "smil.xml"
private const val TEXT_TYPE = "text/plain"
private const val TEXT_NAME = "text.txt"
private const val NAME_MAX_LENGTH = 40
private val UNSAFE_NAME_CHARACTERS = Regex("[^A-Za-z0-9._-]")

/** One body part of the PDU; [utf8] adds the UTF-8 charset parameter (the text part). */
private class PduPart(
    val contentType: String,
    val name: String,
    val data: ByteArray,
    val utf8: Boolean,
)

/**
 * Composes the M-Send.req PDU `SmsManager.sendMultimediaMessage` reads, as Android's own messaging app writes it:
 * multipart/related with a generated SMIL first, then each attachment, then the text (UTF-8). The From is left to the
 * MMS center (insert-address token), each recipient is a PLMN address, and no delivery or read report is asked for.
 * The SDK has no public composer, so this one is limited to what the SMS tools send: one text and common media files.
 */
internal object MmsPduComposer {
    fun compose(
        request: MmsSendRequest,
        transactionId: String,
    ): ByteArray {
        val out = ByteArrayOutputStream()
        out.octets(FIELD_MESSAGE_TYPE, MESSAGE_TYPE_SEND_REQ)
        out.write(FIELD_TRANSACTION_ID)
        out.textString(transactionId)
        out.octets(FIELD_MMS_VERSION, MMS_VERSION_1_2)
        out.octets(FIELD_FROM, 1, FROM_INSERT_ADDRESS_TOKEN)
        request.recipients.forEach { number ->
            out.write(FIELD_TO)
            out.textString("$number/TYPE=PLMN")
        }
        request.subject?.let { subject ->
            out.write(FIELD_SUBJECT)
            out.withLength {
                write(CHARSET_UTF8)
                textString(subject)
            }
        }
        out.octets(FIELD_MESSAGE_CLASS, MESSAGE_CLASS_PERSONAL)
        out.octets(FIELD_DELIVERY_REPORT, VALUE_NO)
        out.octets(FIELD_READ_REPORT, VALUE_NO)
        out.write(FIELD_CONTENT_TYPE)
        out.withLength {
            write(MULTIPART_RELATED)
            write(PARAM_START)
            textString("<$SMIL_NAME>")
            write(PARAM_TYPE)
            textString(SMIL_TYPE)
        }
        out.body(partsOf(request))
        return out.toByteArray()
    }

    /** The WSP uintvar of [value]: 7 bits per octet, most significant first, the high bit on all but the last. */
    fun uintvar(value: Int): ByteArray {
        val octets = ArrayDeque<Int>()
        octets.addFirst(value and UINTVAR_MASK)
        var rest = value ushr UINTVAR_BITS
        while (rest > 0) {
            octets.addFirst((rest and UINTVAR_MASK) or UINTVAR_MORE)
            rest = rest ushr UINTVAR_BITS
        }
        return ByteArray(octets.size) { octets[it].toByte() }
    }

    private fun partsOf(request: MmsSendRequest): List<PduPart> {
        val media =
            request.attachments.mapIndexed { index, attachment ->
                PduPart(attachment.contentType.lowercase(), nameOf(index, attachment.name), attachment.bytes, false)
            }
        val text = request.text?.let { PduPart(TEXT_TYPE, TEXT_NAME, it.toByteArray(Charsets.UTF_8), true) }
        val content = media + listOfNotNull(text)
        return listOf(PduPart(SMIL_TYPE, SMIL_NAME, smilOf(content).toByteArray(Charsets.UTF_8), false)) + content
    }

    /** A name safe in the SMIL and the part headers, unique by its index prefix. */
    private fun nameOf(
        index: Int,
        name: String,
    ): String {
        val safe = name.replace(UNSAFE_NAME_CHARACTERS, "_").takeLast(NAME_MAX_LENGTH).ifEmpty { "part" }
        return "${index}_$safe"
    }

    private fun smilOf(parts: List<PduPart>): String {
        val elements = parts.joinToString("") { part -> smilElementOf(part) }
        return "<smil><head><layout><root-layout/>" +
            """<region id="Image" top="0" left="0" height="80%" width="100%" fit="meet"/>""" +
            """<region id="Text" top="80%" left="0" height="20%" width="100%" fit="scroll"/>""" +
            """</layout></head><body><par dur="5000ms">$elements</par></body></smil>"""
    }

    private fun smilElementOf(part: PduPart): String {
        val type = part.contentType
        return when {
            type.startsWith("image/") -> """<img src="${part.name}" region="Image"/>"""
            type.startsWith("video/") -> """<video src="${part.name}" region="Image"/>"""
            type.startsWith("audio/") -> """<audio src="${part.name}"/>"""
            type == TEXT_TYPE -> """<text src="${part.name}" region="Text"/>"""
            else -> """<ref src="${part.name}"/>"""
        }
    }
}

// The multipart body (WAP-230-WSP, section 8.5): the part count, then each part's header and data lengths, its
// content type with its parameters, its Content-ID and Content-Location, and its data
private fun ByteArrayOutputStream.body(parts: List<PduPart>) {
    bytes(MmsPduComposer.uintvar(parts.size))
    parts.forEach { part ->
        val headers = ByteArrayOutputStream()
        headers.withLength {
            textString(part.contentType)
            write(PARAM_NAME)
            textString(part.name)
            if (part.utf8) octets(PARAM_CHARSET, CHARSET_UTF8)
        }
        headers.write(HEADER_CONTENT_ID)
        headers.quotedString("<${part.name}>")
        headers.write(HEADER_CONTENT_LOCATION)
        headers.textString(part.name)
        val headerBytes = headers.toByteArray()
        bytes(MmsPduComposer.uintvar(headerBytes.size))
        bytes(MmsPduComposer.uintvar(part.data.size))
        bytes(headerBytes)
        bytes(part.data)
    }
}

private fun ByteArrayOutputStream.octets(vararg values: Int) {
    values.forEach { write(it) }
}

private fun ByteArrayOutputStream.bytes(values: ByteArray) {
    write(values, 0, values.size)
}

/** A WSP text string: quoted when its first octet is above 0x7F, ended by a zero octet. */
private fun ByteArrayOutputStream.textString(text: String) {
    val encoded = text.toByteArray(Charsets.UTF_8)
    if (encoded.isNotEmpty() && (encoded[0].toInt() and BYTE_MASK) >= TEXT_QUOTE_FROM) write(TEXT_QUOTE)
    bytes(encoded)
    write(0)
}

private fun ByteArrayOutputStream.quotedString(text: String) {
    write(QUOTED_STRING)
    bytes(text.toByteArray(Charsets.US_ASCII))
    write(0)
}

/** What [block] writes, after its WSP value length (one octet up to 30, else the length quote and a uintvar). */
private fun ByteArrayOutputStream.withLength(block: ByteArrayOutputStream.() -> Unit) {
    val inner = ByteArrayOutputStream().apply(block).toByteArray()
    if (inner.size <= SHORT_LENGTH_MAX) {
        write(inner.size)
    } else {
        write(LENGTH_QUOTE)
        bytes(MmsPduComposer.uintvar(inner.size))
    }
    bytes(inner)
}
