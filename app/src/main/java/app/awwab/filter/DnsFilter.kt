package app.awwab.filter

import kotlin.random.Random

/**
 * Decides what to answer for one DNS query:
 * blocked → 0.0.0.0, a search engine → its safe endpoint's addresses, anything else → upstream as is.
 * [upstream] sends a raw DNS query and returns the raw response, or null on failure.
 */
class DnsFilter(
    private val matcher: DomainMatcher,
    private val upstream: (ByteArray) -> ByteArray?,
    private val onBlocked: (String) -> Unit = {},
) {
    fun handle(query: ByteArray): ByteArray? {
        val q = DnsMessage.parseQuestion(query) ?: return null
        if (matcher.isBlocked(q.name)) {
            onBlocked(q.name)
            return DnsMessage.blockedResponse(query, q)
        }
        val target = SafeSearch.targetFor(q.name)
        if (target != null) {
            if (q.type != DnsMessage.TYPE_A && q.type != DnsMessage.TYPE_AAAA) {
                // e.g. HTTPS records could carry the unsafe server's address hints: answer with nothing.
                return DnsMessage.response(query, q, emptyList())
            }
            val resp = upstream(DnsMessage.buildQuery(Random.nextInt(0x10000), target, q.type)) ?: return null
            return DnsMessage.response(query, q, DnsMessage.addressRecords(resp))
        }
        return upstream(query)
    }
}
