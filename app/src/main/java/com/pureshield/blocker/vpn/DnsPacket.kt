package com.pureshield.blocker.vpn

import java.io.ByteArrayOutputStream
import java.util.Locale

data class ParsedDnsQuery(
    val domain: String,
    val qtype: Int,
    val qclass: Int,
    val questionEndOffset: Int
)

object DnsPacket {

    const val TYPE_A = 1
    const val TYPE_AAAA = 28

    fun parseQuery(bytes: ByteArray, length: Int): ParsedDnsQuery? {
        if (length < 17) return null
        val flags = ((bytes[2].toInt() and 0xFF) shl 8) or (bytes[3].toInt() and 0xFF)
        val isResponse = (flags and 0x8000) != 0
        if (isResponse) return null

        val qdCount = ((bytes[4].toInt() and 0xFF) shl 8) or (bytes[5].toInt() and 0xFF)
        if (qdCount < 1) return null

        var offset = 12
        val sb = StringBuilder()
        var steps = 0

        while (offset < length && steps < 128) {
            val labelLen = bytes[offset].toInt() and 0xFF
            if (labelLen == 0) {
                offset += 1
                break
            }
            // Reject compressed pointer in question or invalid label length
            if ((labelLen and 0xC0) != 0) return null
            offset += 1
            if (offset + labelLen > length) return null
            if (sb.isNotEmpty()) sb.append('.')
            for (i in 0 until labelLen) {
                val c = (bytes[offset + i].toInt() and 0xFF).toChar()
                sb.append(c)
            }
            offset += labelLen
            steps++
        }

        if (offset + 4 > length) return null
        val qtype = ((bytes[offset].toInt() and 0xFF) shl 8) or (bytes[offset + 1].toInt() and 0xFF)
        val qclass = ((bytes[offset + 2].toInt() and 0xFF) shl 8) or (bytes[offset + 3].toInt() and 0xFF)
        val questionEndOffset = offset + 4

        val domain = sb.toString().lowercase(Locale.US).trim('.')
        if (domain.isEmpty()) return null

        return ParsedDnsQuery(
            domain = domain,
            qtype = qtype,
            qclass = qclass,
            questionEndOffset = questionEndOffset
        )
    }

    fun buildBlockedResponse(queryBytes: ByteArray, query: ParsedDnsQuery): ByteArray {
        val returnZeroIp = (query.qtype == TYPE_A || query.qtype == TYPE_AAAA)
        val out = ByteArrayOutputStream(query.questionEndOffset + 36)

        // Transaction ID
        out.write(queryBytes[0].toInt() and 0xFF)
        out.write(queryBytes[1].toInt() and 0xFF)

        // Flags byte 1: QR=1, keep OPCODE & RD
        val byte2 = 0x80 or (queryBytes[2].toInt() and 0x79)
        // Flags byte 2: RA=1, RCODE = 0 (NOERROR) for A/AAAA sinkhole or 3 (NXDOMAIN) for others
        val rcode = if (returnZeroIp) 0 else 3
        val byte3 = 0x80 or rcode
        out.write(byte2)
        out.write(byte3)

        // QDCOUNT = 1
        out.write(0x00)
        out.write(0x01)

        // ANCOUNT = 1 if returning 0.0.0.0 / ::, else 0
        out.write(0x00)
        out.write(if (returnZeroIp) 0x01 else 0x00)

        // NSCOUNT = 0, ARCOUNT = 0
        out.write(0x00); out.write(0x00)
        out.write(0x00); out.write(0x00)

        // Copy Question section verbatim
        out.write(queryBytes, 12, query.questionEndOffset - 12)

        if (returnZeroIp) {
            // Pointer to QNAME at offset 12 (0xC00C)
            out.write(0xC0)
            out.write(0x0C)
            // TYPE
            out.write((query.qtype ushr 8) and 0xFF)
            out.write(query.qtype and 0xFF)
            // CLASS IN (1)
            out.write(0x00)
            out.write(0x01)
            // TTL = 60s
            out.write(0x00); out.write(0x00); out.write(0x00); out.write(0x3C)

            if (query.qtype == TYPE_A) {
                // RDLENGTH = 4, RDATA = 0.0.0.0
                out.write(0x00); out.write(0x04)
                out.write(0); out.write(0); out.write(0); out.write(0)
            } else {
                // RDLENGTH = 16, RDATA = ::
                out.write(0x00); out.write(0x10)
                repeat(16) { out.write(0) }
            }
        }

        return out.toByteArray()
    }

    fun buildServFailResponse(queryBytes: ByteArray, query: ParsedDnsQuery): ByteArray {
        val out = java.io.ByteArrayOutputStream(query.questionEndOffset)
        out.write(queryBytes[0].toInt() and 0xFF)
        out.write(queryBytes[1].toInt() and 0xFF)
        out.write(0x80 or (queryBytes[2].toInt() and 0x79))
        out.write(0x82) // RA=1, RCODE=2 (SERVFAIL)
        out.write(0x00); out.write(0x01) // QDCOUNT=1
        out.write(0x00); out.write(0x00)
        out.write(0x00); out.write(0x00)
        out.write(0x00); out.write(0x00)
        out.write(queryBytes, 12, query.questionEndOffset - 12)
        return out.toByteArray()
    }

    /**
     * Checks whether an upstream Family DNS (e.g. AdGuard Family / Cloudflare Family)
     * sinkholed the query by returning NXDOMAIN or a 0.0.0.0 / :: answer.
     */
    fun isUpstreamSinkholed(response: ByteArray, length: Int, qtype: Int): Boolean {
        if (length < 12) return false
        val rcode = response[3].toInt() and 0x0F
        if (rcode == 3) return true // NXDOMAIN

        if (rcode != 0 || (qtype != TYPE_A && qtype != TYPE_AAAA)) return false
        val anCount = ((response[6].toInt() and 0xFF) shl 8) or (response[7].toInt() and 0xFF)
        if (anCount == 0) return false

        // Skip header + question to check first answer RDATA
        var offset = 12
        val qdCount = ((response[4].toInt() and 0xFF) shl 8) or (response[5].toInt() and 0xFF)
        repeat(qdCount) {
            offset = skipName(response, length, offset) ?: return false
            offset += 4
            if (offset > length) return false
        }

        // First answer record
        offset = skipName(response, length, offset) ?: return false
        if (offset + 10 > length) return false
        val ansType = ((response[offset].toInt() and 0xFF) shl 8) or (response[offset + 1].toInt() and 0xFF)
        val rdLen = ((response[offset + 8].toInt() and 0xFF) shl 8) or (response[offset + 9].toInt() and 0xFF)
        val rdataStart = offset + 10
        if (rdataStart + rdLen > length) return false

        if (ansType == TYPE_A && rdLen == 4) {
            return response[rdataStart] == 0.toByte() &&
                response[rdataStart + 1] == 0.toByte() &&
                response[rdataStart + 2] == 0.toByte() &&
                response[rdataStart + 3] == 0.toByte()
        }
        if (ansType == TYPE_AAAA && rdLen == 16) {
            for (i in 0 until 16) {
                if (response[rdataStart + i] != 0.toByte()) return false
            }
            return true
        }
        return false
    }

    private fun skipName(packet: ByteArray, length: Int, start: Int): Int? {
        var offset = start
        var steps = 0
        while (offset < length && steps < 128) {
            val b = packet[offset].toInt() and 0xFF
            if (b == 0) return offset + 1
            if ((b and 0xC0) == 0xC0) {
                return if (offset + 2 <= length) offset + 2 else null
            }
            offset += 1 + b
            steps++
        }
        return null
    }
}
