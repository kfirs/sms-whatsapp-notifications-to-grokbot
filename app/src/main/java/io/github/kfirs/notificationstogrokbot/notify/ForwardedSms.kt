package io.github.kfirs.notificationstogrokbot.notify

import io.github.kfirs.notificationstogrokbot.filter.Phone

/**
 * Recently forwarded SMS bodies (HTTP 2xx only). The default SMS app's notification is removed
 * only when every line in it matches one of these, so unforwarded messages are never removed.
 *
 * A line matches only when its sender is the same as the forwarded message's sender. A line that the
 * notification cut off with "…" matches only when its visible part is long, matches exactly one
 * forwarded body from that sender, and the hidden rest of that body holds no digit. Otherwise two
 * messages from one sender with a shared template (an OTP, for example) could be mistaken for each other.
 */
object ForwardedSms {
    private const val TTL_MS = 30 * 60_000L
    private const val MAX = 100
    internal const val MIN_PREFIX = 24

    private class Entry(val at: Long, val body: String, val senders: Set<String>, val numbers: Set<String>)

    private val bodies = ArrayList<Entry>()

    /** [sender] is the SMS address, [names] other labels the notification may show for it, such as a contact name. */
    @Synchronized
    fun add(body: String, sender: String, names: Collection<String> = emptyList()) {
        val now = System.currentTimeMillis()
        bodies.removeAll { now - it.at > TTL_MS }
        val labels = (names + sender).map(::label).filter { it.isNotEmpty() }.toSet()
        val numbers = if (Phone.isAlphanumericSender(sender)) emptySet() else setOf(sender)
        bodies += Entry(now, normalize(body), labels, numbers)
        while (bodies.size > MAX) bodies.removeAt(0)
    }

    @Synchronized
    fun covers(line: String, sender: String?): Boolean {
        val now = System.currentTimeMillis()
        val wanted = normalize(line)
        if (wanted.isEmpty() || sender.isNullOrBlank()) return false
        val same = bodies.filter { now - it.at <= TTL_MS && senderMatches(it, sender) }
        val trimmed = line.trimEnd()
        val truncated = trimmed.endsWith("…") || trimmed.endsWith("...")
        if (same.any { it.body == wanted }) return true
        if (!truncated) return false
        val prefix = wanted.trimEnd('…', '.', ' ')
        if (prefix.length < MIN_PREFIX) return false
        val matches = same.map { it.body }.filter { it.length > prefix.length && it.startsWith(prefix) }.distinct()
        return matches.size == 1 && matches[0].substring(prefix.length).none { it.isDigit() }
    }

    fun clear() = synchronized(this) { bodies.clear() }

    private fun senderMatches(entry: Entry, sender: String): Boolean =
        label(sender) in entry.senders || entry.numbers.any { Phone.same(it, sender) }

    private fun label(text: String): String = normalize(text).lowercase()

    fun normalize(text: String): String = text.trim().replace(Regex("\\s+"), " ")
}
