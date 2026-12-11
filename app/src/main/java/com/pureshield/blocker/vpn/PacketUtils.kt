package com.pureshield.blocker.vpn

data class UdpPacketInfo(
    val ipVersion: Int,
    val srcAddress: ByteArray,
    val dstAddress: ByteArray,
    val srcPort: Int,
    val dstPort: Int,
    val payloadOffset: Int,
    val payloadLength: Int
)

object PacketUtils {

    const val PROTO_TCP = 6
    const val PROTO_UDP = 17

    fun parseUdpPacket(packet: ByteArray, totalLength: Int): UdpPacketInfo? {
        if (totalLength < 28) return null
        val version = (packet[0].toInt() ushr 4) and 0x0F

        return when (version) {
            4 -> parseIpv4Udp(packet, totalLength)
            6 -> parseIpv6Udp(packet, totalLength)
            else -> null
        }
    }

    fun isTcpPort853(packet: ByteArray, totalLength: Int): Boolean {
        if (totalLength < 40) return false
        val version = (packet[0].toInt() ushr 4) and 0x0F
        return when (version) {
            4 -> {
                val ihl = (packet[0].toInt() and 0x0F) * 4
                val proto = packet[9].toInt() and 0xFF
                if (proto != PROTO_TCP || totalLength < ihl + 4) return false
                val dstPort = ((packet[ihl + 2].toInt() and 0xFF) shl 8) or (packet[ihl + 3].toInt() and 0xFF)
                dstPort == 853
            }
            6 -> {
                val nextHeader = packet[6].toInt() and 0xFF
                if (nextHeader != PROTO_TCP || totalLength < 44) return false
                val dstPort = ((packet[42].toInt() and 0xFF) shl 8) or (packet[43].toInt() and 0xFF)
                dstPort == 853
            }
            else -> false
        }
    }

    /**
     * Builds an immediate TCP RST/ACK packet for blocked DoH (443) / DoT (853) connections
     * to hardcoded DNS IPs (e.g. 8.8.8.8, 1.1.1.1) so Chrome fails fast and falls back
     * to BeSafe's filtered VPN DNS instead of hanging or bypassing.
     */
    fun buildTcpRstForBlockedDns(packet: ByteArray, totalLength: Int): ByteArray? {
        if (totalLength < 40) return null
        val version = (packet[0].toInt() ushr 4) and 0x0F
        if (version != 4) return null

        val ihl = (packet[0].toInt() and 0x0F) * 4
        if (ihl < 20 || totalLength < ihl + 20) return null
        val proto = packet[9].toInt() and 0xFF
        if (proto != PROTO_TCP) return null

        val dstPort = ((packet[ihl + 2].toInt() and 0xFF) shl 8) or (packet[ihl + 3].toInt() and 0xFF)
        if (dstPort != 443 && dstPort != 853) return null

        val tcpFlags = packet[ihl + 13].toInt() and 0xFF
        if ((tcpFlags and 0x04) != 0) return null // Already RST

        val srcIp = packet.copyOfRange(12, 16)
        val dstIp = packet.copyOfRange(16, 20)
        val srcPort = ((packet[ihl].toInt() and 0xFF) shl 8) or (packet[ihl + 1].toInt() and 0xFF)

        val inSeq = readUInt32(packet, ihl + 4)
        val inAck = readUInt32(packet, ihl + 8)
        val isSyn = (tcpFlags and 0x02) != 0

        val outSeq = if (isSyn) 0L else inAck
        val outAck = if (isSyn) (inSeq + 1L) and 0xFFFFFFFFL else 0L
        val outFlags = if (isSyn) 0x14 else 0x04 // RST+ACK for SYN, else RST

        val totalLen = 40
        val out = ByteArray(totalLen)
        out[0] = 0x45.toByte()
        out[2] = 0x00
        out[3] = 40.toByte()
        out[6] = 0x40.toByte()
        out[8] = 64.toByte()
        out[9] = PROTO_TCP.toByte()
        System.arraycopy(dstIp, 0, out, 12, 4)
        System.arraycopy(srcIp, 0, out, 16, 4)

        val ipChecksum = computeChecksum(out, 0, 20)
        out[10] = ((ipChecksum ushr 8) and 0xFF).toByte()
        out[11] = (ipChecksum and 0xFF).toByte()

        // TCP header at offset 20
        out[20] = ((dstPort ushr 8) and 0xFF).toByte()
        out[21] = (dstPort and 0xFF).toByte()
        out[22] = ((srcPort ushr 8) and 0xFF).toByte()
        out[23] = (srcPort and 0xFF).toByte()
        writeUInt32(out, 24, outSeq)
        writeUInt32(out, 28, outAck)
        out[32] = 0x50.toByte() // Data offset = 5 (20 bytes)
        out[33] = outFlags.toByte()

        var sum = sumBytes(dstIp, 0, 4)
        sum += sumBytes(srcIp, 0, 4)
        sum += PROTO_TCP
        sum += 20
        sum += sumBytes(out, 20, 20)
        val tcpChecksum = finalizeChecksum(sum)
        out[36] = ((tcpChecksum ushr 8) and 0xFF).toByte()
        out[37] = (tcpChecksum and 0xFF).toByte()

        return out
    }

    private fun readUInt32(data: ByteArray, offset: Int): Long {
        return ((data[offset].toLong() and 0xFF) shl 24) or
            ((data[offset + 1].toLong() and 0xFF) shl 16) or
            ((data[offset + 2].toLong() and 0xFF) shl 8) or
            (data[offset + 3].toLong() and 0xFF)
    }

    private fun writeUInt32(data: ByteArray, offset: Int, value: Long) {
        data[offset] = ((value ushr 24) and 0xFF).toByte()
        data[offset + 1] = ((value ushr 16) and 0xFF).toByte()
        data[offset + 2] = ((value ushr 8) and 0xFF).toByte()
        data[offset + 3] = (value and 0xFF).toByte()
    }

    private fun parseIpv4Udp(packet: ByteArray, totalLength: Int): UdpPacketInfo? {
        val ihl = (packet[0].toInt() and 0x0F) * 4
        if (ihl < 20 || totalLength < ihl + 8) return null
        val ipTotalLen = ((packet[2].toInt() and 0xFF) shl 8) or (packet[3].toInt() and 0xFF)
        val effectiveTotal = minOf(totalLength, ipTotalLen)
        if (effectiveTotal < ihl + 8) return null

        val protocol = packet[9].toInt() and 0xFF
        if (protocol != PROTO_UDP) return null

        val srcIp = packet.copyOfRange(12, 16)
        val dstIp = packet.copyOfRange(16, 20)

        val srcPort = ((packet[ihl].toInt() and 0xFF) shl 8) or (packet[ihl + 1].toInt() and 0xFF)
        val dstPort = ((packet[ihl + 2].toInt() and 0xFF) shl 8) or (packet[ihl + 3].toInt() and 0xFF)
        val udpLen = ((packet[ihl + 4].toInt() and 0xFF) shl 8) or (packet[ihl + 5].toInt() and 0xFF)
        val payloadLen = minOf(udpLen - 8, effectiveTotal - (ihl + 8))
        if (payloadLen <= 0) return null

        return UdpPacketInfo(
            ipVersion = 4,
            srcAddress = srcIp,
            dstAddress = dstIp,
            srcPort = srcPort,
            dstPort = dstPort,
            payloadOffset = ihl + 8,
            payloadLength = payloadLen
        )
    }

    private fun parseIpv6Udp(packet: ByteArray, totalLength: Int): UdpPacketInfo? {
        if (totalLength < 48) return null
        val nextHeader = packet[6].toInt() and 0xFF
        if (nextHeader != PROTO_UDP) return null

        val payloadLenField = ((packet[4].toInt() and 0xFF) shl 8) or (packet[5].toInt() and 0xFF)
        val effectiveTotal = minOf(totalLength, 40 + payloadLenField)
        if (effectiveTotal < 48) return null

        val srcIp = packet.copyOfRange(8, 24)
        val dstIp = packet.copyOfRange(24, 40)

        val srcPort = ((packet[40].toInt() and 0xFF) shl 8) or (packet[41].toInt() and 0xFF)
        val dstPort = ((packet[42].toInt() and 0xFF) shl 8) or (packet[43].toInt() and 0xFF)
        val udpLen = ((packet[44].toInt() and 0xFF) shl 8) or (packet[45].toInt() and 0xFF)
        val payloadLen = minOf(udpLen - 8, effectiveTotal - 48)
        if (payloadLen <= 0) return null

        return UdpPacketInfo(
            ipVersion = 6,
            srcAddress = srcIp,
            dstAddress = dstIp,
            srcPort = srcPort,
            dstPort = dstPort,
            payloadOffset = 48,
            payloadLength = payloadLen
        )
    }

    fun buildUdpResponsePacket(request: UdpPacketInfo, dnsResponse: ByteArray): ByteArray {
        return if (request.ipVersion == 4) {
            buildIpv4UdpPacket(
                srcIp = request.dstAddress,
                dstIp = request.srcAddress,
                srcPort = request.dstPort,
                dstPort = request.srcPort,
                payload = dnsResponse
            )
        } else {
            buildIpv6UdpPacket(
                srcIp = request.dstAddress,
                dstIp = request.srcAddress,
                srcPort = request.dstPort,
                dstPort = request.srcPort,
                payload = dnsResponse
            )
        }
    }

    private fun buildIpv4UdpPacket(
        srcIp: ByteArray,
        dstIp: ByteArray,
        srcPort: Int,
        dstPort: Int,
        payload: ByteArray
    ): ByteArray {
        val udpLen = 8 + payload.size
        val totalLen = 20 + udpLen
        val packet = ByteArray(totalLen)

        // IPv4 Header
        packet[0] = 0x45.toByte() // Version 4, IHL 5
        packet[1] = 0x00
        packet[2] = ((totalLen ushr 8) and 0xFF).toByte()
        packet[3] = (totalLen and 0xFF).toByte()
        packet[4] = 0x00
        packet[5] = 0x00
        packet[6] = 0x40.toByte() // Don't fragment
        packet[7] = 0x00
        packet[8] = 64.toByte() // TTL
        packet[9] = PROTO_UDP.toByte()
        packet[10] = 0x00
        packet[11] = 0x00
        System.arraycopy(srcIp, 0, packet, 12, 4)
        System.arraycopy(dstIp, 0, packet, 16, 4)

        val ipChecksum = computeChecksum(packet, 0, 20)
        packet[10] = ((ipChecksum ushr 8) and 0xFF).toByte()
        packet[11] = (ipChecksum and 0xFF).toByte()

        // UDP Header
        writeUdpHeaderAndPayload(packet, 20, srcPort, dstPort, udpLen, payload)

        // IPv4 UDP Pseudo-header checksum
        var sum = sumBytes(srcIp, 0, 4)
        sum += sumBytes(dstIp, 0, 4)
        sum += PROTO_UDP
        sum += udpLen
        sum += sumBytes(packet, 20, udpLen)
        val udpChecksum = finalizeChecksum(sum)
        val finalChecksum = if (udpChecksum == 0) 0xFFFF else udpChecksum
        packet[26] = ((finalChecksum ushr 8) and 0xFF).toByte()
        packet[27] = (finalChecksum and 0xFF).toByte()

        return packet
    }

    private fun buildIpv6UdpPacket(
        srcIp: ByteArray,
        dstIp: ByteArray,
        srcPort: Int,
        dstPort: Int,
        payload: ByteArray
    ): ByteArray {
        val udpLen = 8 + payload.size
        val totalLen = 40 + udpLen
        val packet = ByteArray(totalLen)

        // IPv6 Header
        packet[0] = 0x60.toByte() // Version 6
        packet[1] = 0x00
        packet[2] = 0x00
        packet[3] = 0x00
        packet[4] = ((udpLen ushr 8) and 0xFF).toByte()
        packet[5] = (udpLen and 0xFF).toByte()
        packet[6] = PROTO_UDP.toByte()
        packet[7] = 64.toByte() // Hop limit
        System.arraycopy(srcIp, 0, packet, 8, 16)
        System.arraycopy(dstIp, 0, packet, 24, 16)

        // UDP Header
        writeUdpHeaderAndPayload(packet, 40, srcPort, dstPort, udpLen, payload)

        // IPv6 UDP Pseudo-header checksum (mandatory in IPv6)
        var sum = sumBytes(srcIp, 0, 16)
        sum += sumBytes(dstIp, 0, 16)
        sum += (udpLen ushr 16) and 0xFFFF
        sum += udpLen and 0xFFFF
        sum += PROTO_UDP
        sum += sumBytes(packet, 40, udpLen)
        val udpChecksum = finalizeChecksum(sum)
        val finalChecksum = if (udpChecksum == 0) 0xFFFF else udpChecksum
        packet[46] = ((finalChecksum ushr 8) and 0xFF).toByte()
        packet[47] = (finalChecksum and 0xFF).toByte()

        return packet
    }

    private fun writeUdpHeaderAndPayload(
        packet: ByteArray,
        udpOffset: Int,
        srcPort: Int,
        dstPort: Int,
        udpLen: Int,
        payload: ByteArray
    ) {
        packet[udpOffset] = ((srcPort ushr 8) and 0xFF).toByte()
        packet[udpOffset + 1] = (srcPort and 0xFF).toByte()
        packet[udpOffset + 2] = ((dstPort ushr 8) and 0xFF).toByte()
        packet[udpOffset + 3] = (dstPort and 0xFF).toByte()
        packet[udpOffset + 4] = ((udpLen ushr 8) and 0xFF).toByte()
        packet[udpOffset + 5] = (udpLen and 0xFF).toByte()
        packet[udpOffset + 6] = 0x00
        packet[udpOffset + 7] = 0x00
        System.arraycopy(payload, 0, packet, udpOffset + 8, payload.size)
    }

    private fun computeChecksum(data: ByteArray, offset: Int, length: Int): Int {
        return finalizeChecksum(sumBytes(data, offset, length))
    }

    private fun sumBytes(data: ByteArray, offset: Int, length: Int): Int {
        var sum = 0
        var i = offset
        val end = offset + length
        while (i + 1 < end) {
            val word = ((data[i].toInt() and 0xFF) shl 8) or (data[i + 1].toInt() and 0xFF)
            sum += word
            i += 2
        }
        if (i < end) {
            sum += (data[i].toInt() and 0xFF) shl 8
        }
        return sum
    }

    private fun finalizeChecksum(rawSum: Int): Int {
        var sum = rawSum
        while ((sum ushr 16) != 0) {
            sum = (sum and 0xFFFF) + (sum ushr 16)
        }
        return sum.inv() and 0xFFFF
    }
}
