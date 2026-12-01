package app.awwab.filter

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class DnsFilterTest {
    private val matcher = DomainMatcher.fromDomains(sequenceOf("bad.com"))

    /** Fake upstream that answers every A query with 216.239.38.120 and records what it was asked. */
    private val asked = mutableListOf<String>()
    private val upstream: (ByteArray) -> ByteArray? = { q ->
        val question = DnsMessage.parseQuestion(q)!!
        asked += question.name
        DnsMessage.response(q, question, listOf(DnsMessage.Record(DnsMessage.TYPE_A, 300, byteArrayOf(216.toByte(), 239.toByte(), 38, 120))))
    }
    private val filter = DnsFilter(matcher, upstream)

    @Test
    fun parsesQueryWeBuild() {
        val q = DnsMessage.parseQuestion(DnsMessage.buildQuery(0x1234, "www.Example.com", DnsMessage.TYPE_AAAA))!!
        assertEquals(0x1234, q.id)
        assertEquals("www.example.com", q.name)
        assertEquals(DnsMessage.TYPE_AAAA, q.type)
    }

    @Test
    fun blockedDomainGetsZeroAddressWithoutAskingUpstream() {
        val resp = filter.handle(DnsMessage.buildQuery(7, "img.bad.com", DnsMessage.TYPE_A))!!
        val records = DnsMessage.addressRecords(resp)
        assertEquals(1, records.size)
        assertArrayEquals(ByteArray(4), records[0].data)
        assertEquals(7, IpPacket.u16(resp, 0)) // same ID as the query
        assertEquals(0, asked.size)
    }

    @Test
    fun blockedDomainGetsNoHttpsRecords() {
        val resp = filter.handle(DnsMessage.buildQuery(7, "bad.com", 65))!!
        assertEquals(0, IpPacket.u16(resp, 6)) // answer count
    }

    @Test
    fun googleIsAnsweredWithSafeSearchAddresses() {
        val resp = filter.handle(DnsMessage.buildQuery(9, "www.google.com.eg", DnsMessage.TYPE_A))!!
        assertEquals(listOf("forcesafesearch.google.com"), asked)
        val q = DnsMessage.parseQuestion(DnsMessage.buildQuery(9, "www.google.com.eg", DnsMessage.TYPE_A))!!
        assertEquals("www.google.com.eg", q.name)
        assertEquals(1, DnsMessage.addressRecords(resp).size)
    }

    @Test
    fun youtubeIsRestricted() {
        filter.handle(DnsMessage.buildQuery(1, "m.youtube.com", DnsMessage.TYPE_A))
        assertEquals(listOf("restrict.youtube.com"), asked)
    }

    @Test
    fun ordinaryDomainIsForwardedUnchanged() {
        val query = DnsMessage.buildQuery(3, "quran.com", DnsMessage.TYPE_A)
        assertNotNull(filter.handle(query))
        assertEquals(listOf("quran.com"), asked)
    }

    @Test
    fun garbageIsIgnored() {
        assertNull(filter.handle(byteArrayOf(1, 2, 3)))
    }

    @Test
    fun safeSearchTargetsDoNotLoop() {
        assertNull(SafeSearch.targetFor("forcesafesearch.google.com"))
        assertNull(SafeSearch.targetFor("mail.google.com"))
        assertSame("forcesafesearch.google.com", SafeSearch.targetFor("google.co.uk"))
    }
}
