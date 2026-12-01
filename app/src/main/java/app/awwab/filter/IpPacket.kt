package app.awwab.filter

/**
 * The few IPv4/IPv6 packet shapes the DNS filter reads from and writes to the VPN tunnel:
 * UDP (DNS), TCP (only to reset connections to encrypted-DNS servers) and ICMP echo (ping).
 */
class IpPacket private constructor(
    val raw: ByteArray,
    val length: Int,
    val version: Int,
    val protocol: Int,
    val headerLength: Int,
) {
    val srcAddress: ByteArray get() = if (version == 4) raw.copyOfRange(12, 16) else raw.copyOfRange(8, 24)
    val dstAddress: ByteArray get() = if (version == 4) raw.copyOfRange(16, 20) else raw.copyOfRange(24, 40)

    val srcPort: Int get() = u16(raw, headerLength)
    val dstPort: Int get() = u16(raw, headerLength + 2)

    /** UDP payload (e.g. the DNS message), copied so it can be used after the read buffer is reused. */
    fun udpPayload(): ByteArray? {
        if (protocol != UDP || length < headerLength + 8) return null
        val udpLen = u16(raw, headerLength + 4)
        val end = minOf(length, headerLength + udpLen)
        if (end < headerLength + 8) return null
        return raw.copyOfRange(headerLength + 8, end)
    }

    /** A UDP packet going back the other way with [payload], e.g. a DNS answer. */
    fun udpReply(payload: ByteArray): ByteArray {
        val udpLen = 8 + payload.size
        val pkt = newHeader(UDP, udpLen)
        val h = headerSize(version)
        put16(pkt, h, dstPort); put16(pkt, h + 2, srcPort); put16(pkt, h + 4, udpLen)
        payload.copyInto(pkt, h + 8)
        put16(pkt, h + 6, transportChecksum(pkt, h, udpLen, UDP).let { if (it == 0) 0xFFFF else it })
        return pkt
    }

    /** A TCP RST answering this segment, so clients give up on the connection at once instead of timing out. */
    fun tcpReset(): ByteArray? {
        if (protocol != TCP || length < headerLength + 20) return null
        val flags = raw[headerLength + 13].toInt() and 0xFF
        if (flags and RST != 0) return null
        val seq = u32(raw, headerLength + 4)
        val ack = u32(raw, headerLength + 8)
        val dataOffset = (raw[headerLength + 12].toInt() shr 4 and 0xF) * 4
        var segLen = length - headerLength - dataOffset
        if (flags and SYN != 0) segLen++
        if (flags and FIN != 0) segLen++
        val pkt = newHeader(TCP, 20)
        val h = headerSize(version)
        put16(pkt, h, dstPort); put16(pkt, h + 2, srcPort)
        if (flags and ACK != 0) {
            put32(pkt, h + 4, ack); put32(pkt, h + 8, 0); pkt[h + 13] = RST.toByte()
        } else {
            put32(pkt, h + 4, 0); put32(pkt, h + 8, (seq + segLen) and 0xFFFFFFFFL); pkt[h + 13] = (RST or ACK).toByte()
        }
        pkt[h + 12] = (5 shl 4).toByte()
        put16(pkt, h + 16, transportChecksum(pkt, h, 20, TCP))
        return pkt
    }

    /** Replies to a ping, so apps that ping a public DNS server to test connectivity still see "online". */
    fun echoReply(): ByteArray? {
        val icmpLen = length - headerLength
        if (icmpLen < 8) return null
        val type = raw[headerLength].toInt() and 0xFF
        val proto = if (version == 4) ICMP else ICMPV6
        if (protocol != proto) return null
        if (version == 4 && type != 8) return null
        if (version == 6 && type != 128) return null
        val pkt = newHeader(proto, icmpLen)
        val h = headerSize(version)
        raw.copyInto(pkt, h, headerLength, length)
        pkt[h] = (if (version == 4) 0 else 129).toByte()
        put16(pkt, h + 2, 0)
        val sum = if (version == 4) checksum(pkt, h, icmpLen, 0) else transportChecksum(pkt, h, icmpLen, ICMPV6)
        put16(pkt, h + 2, sum)
        return pkt
    }

    /** New packet with addresses swapped and an IP header for [proto] carrying [payloadLen] bytes. */
    private fun newHeader(proto: Int, payloadLen: Int): ByteArray {
        val h = headerSize(version)
        val pkt = ByteArray(h + payloadLen)
        if (version == 4) {
            pkt[0] = 0x45
            put16(pkt, 2, h + payloadLen)
            pkt[8] = 64 // TTL
            pkt[9] = proto.toByte()
            dstAddress.copyInto(pkt, 12)
            srcAddress.copyInto(pkt, 16)
            put16(pkt, 10, checksum(pkt, 0, 20, 0))
        } else {
            pkt[0] = 0x60
            put16(pkt, 4, payloadLen)
            pkt[6] = proto.toByte()
            pkt[7] = 64 // hop limit
            dstAddress.copyInto(pkt, 8)
            srcAddress.copyInto(pkt, 24)
        }
        return pkt
    }

    /** Checksum over the IPv4/IPv6 pseudo-header plus the transport segment at [off]. */
    private fun transportChecksum(pkt: ByteArray, off: Int, len: Int, proto: Int): Int {
        var sum = 0L
        if (version == 4) {
            sum += sum16(pkt, 12, 8) // src + dst
            sum += proto + len
        } else {
            sum += sum16(pkt, 8, 32)
            sum += len.toLong() + proto
        }
        return checksum(pkt, off, len, sum)
    }

    companion object {
        const val ICMP = 1
        const val TCP = 6
        const val UDP = 17
        const val ICMPV6 = 58
        private const val FIN = 0x01
        private const val SYN = 0x02
        private const val RST = 0x04
        private const val ACK = 0x10

        fun parse(buf: ByteArray, len: Int): IpPacket? {
            if (len < 20) return null
            return when (buf[0].toInt() shr 4 and 0xF) {
                4 -> {
                    val ihl = (buf[0].toInt() and 0xF) * 4
                    val total = u16(buf, 2)
                    if (ihl < 20 || total > len || total < ihl) return null
                    val fragOffset = u16(buf, 6) and 0x1FFF
                    if (fragOffset != 0) return null // ignore non-first fragments
                    IpPacket(buf.copyOf(total), total, 4, buf[9].toInt() and 0xFF, ihl)
                }
                6 -> {
                    if (len < 40) return null
                    val total = 40 + u16(buf, 4)
                    if (total > len) return null
                    // Extension headers are rare for DNS; treat the next header as the transport.
                    IpPacket(buf.copyOf(total), total, 6, buf[6].toInt() and 0xFF, 40)
                }
                else -> null
            }
        }

        private fun headerSize(version: Int) = if (version == 4) 20 else 40

        internal fun u16(b: ByteArray, i: Int) = ((b[i].toInt() and 0xFF) shl 8) or (b[i + 1].toInt() and 0xFF)
        private fun u32(b: ByteArray, i: Int) = (u16(b, i).toLong() shl 16) or u16(b, i + 2).toLong()
        private fun put16(b: ByteArray, i: Int, v: Int) { b[i] = (v shr 8).toByte(); b[i + 1] = v.toByte() }
        private fun put32(b: ByteArray, i: Int, v: Long) { put16(b, i, (v shr 16).toInt()); put16(b, i + 2, v.toInt()) }

        private fun sum16(b: ByteArray, off: Int, len: Int): Long {
            var sum = 0L
            var i = off
            while (i + 1 < off + len) { sum += u16(b, i); i += 2 }
            if (i < off + len) sum += (b[i].toInt() and 0xFF) shl 8
            return sum
        }

        /** Internet checksum (RFC 1071) over [len] bytes at [off], starting from [initial]. */
        internal fun checksum(b: ByteArray, off: Int, len: Int, initial: Long): Int {
            var sum = initial + sum16(b, off, len)
            while (sum shr 16 != 0L) sum = (sum and 0xFFFF) + (sum shr 16)
            return sum.inv().toInt() and 0xFFFF
        }
    }
}
