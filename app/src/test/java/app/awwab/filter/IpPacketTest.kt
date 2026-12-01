package app.awwab.filter

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class IpPacketTest {
    private fun ipv4Udp(payload: ByteArray): ByteArray {
        val p = ByteArray(28 + payload.size)
        p[0] = 0x45; p[2] = (p.size shr 8).toByte(); p[3] = p.size.toByte(); p[8] = 64; p[9] = 17
        byteArrayOf(10, 111, 0, 1).copyInto(p, 12); byteArrayOf(10, 111, 0, 2).copyInto(p, 16)
        p[20] = 0xC3.toByte(); p[21] = 0x50; p[23] = 53 // 50000 -> 53
        p[24] = ((8 + payload.size) shr 8).toByte(); p[25] = (8 + payload.size).toByte()
        payload.copyInto(p, 28)
        return p
    }

    @Test
    fun udpReplySwapsEndsAndHasValidChecksums() {
        val pkt = IpPacket.parse(ipv4Udp(byteArrayOf(1, 2, 3)).let { it }, 31)!!
        assertArrayEquals(byteArrayOf(1, 2, 3), pkt.udpPayload())
        val reply = pkt.udpReply(byteArrayOf(9, 8, 7, 6))
        val r = IpPacket.parse(reply, reply.size)!!
        assertArrayEquals(byteArrayOf(10, 111, 0, 2), r.srcAddress)
        assertEquals(53, r.srcPort)
        assertEquals(50000, r.dstPort)
        assertEquals("IPv4 header checksum", 0, IpPacket.checksum(reply, 0, 20, 0))
        // UDP checksum verifies to zero including the pseudo-header.
        val pseudo = IpPacket.checksum(reply, 12, 8, 0).inv() and 0xFFFF
        val sum = IpPacket.checksum(reply, 20, reply.size - 20, (pseudo + 17 + (reply.size - 20)).toLong())
        assertEquals("UDP checksum", 0, sum)
    }

    @Test
    fun tcpSynGetsReset() {
        val p = ByteArray(40)
        p[0] = 0x45; p[3] = 40; p[8] = 64; p[9] = 6
        byteArrayOf(10, 111, 0, 1).copyInto(p, 12); byteArrayOf(8, 8, 8, 8).copyInto(p, 16)
        p[21] = 0x50; p[22] = 1; p[23] = 0xBB.toByte() // 80 -> 443
        p[27] = 100 // seq = 100
        p[32] = 0x50; p[33] = 0x02 // data offset 5, SYN
        val rst = IpPacket.parse(p, 40)!!.tcpReset()
        assertNotNull(rst)
        assertEquals(0x14, rst!![33].toInt() and 0xFF) // RST + ACK
        assertEquals(101, IpPacket.u16(rst, 30)) // ack = seq + 1 (low 16 bits)
    }
}
