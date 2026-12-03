package io.github.kfirs.notificationstogrokbot.notify

import io.github.kfirs.notificationstogrokbot.filter.WaKind

/**
 * Pure parsing of a WhatsApp notification, kept free of Android types so it can be unit tested.
 * The service copies the notification extras into [Raw]; this object decides chat type,
 * group name, sender and the message lines.
 */
object WaParse {
    data class RawMessage(val text: String, val sender: String?, val time: Long?)

    data class Raw(
        val title: String,
        /** Notification.EXTRA_CONVERSATION_TITLE, set by MessagingStyle for group chats. */
        val conversationTitle: String? = null,
        /** Notification.EXTRA_IS_GROUP_CONVERSATION, null when the extra is absent. */
        val isGroup: Boolean? = null,
        val text: String? = null,
        val bigText: String? = null,
        val messages: List<RawMessage> = emptyList(),
        val isSummary: Boolean = false,
        val isCall: Boolean = false,
        val postTime: Long = 0L,
    )

    /** One message line. [sig] identifies it across updates of the same notification. */
    data class Line(val sig: String, val text: String, val sender: String?, val time: Long?)

    data class Chat(
        val title: String,
        val kind: WaKind,
        /** Group name when the chat is a group and the name could be determined. */
        val group: String?,
        val lines: List<Line>,
        val postedAt: Long,
    ) {
        val latest: Line? get() = lines.lastOrNull()
    }

    private val countSuffix = Regex("""\s*\(\d+[^)]*\)\s*:?\s*$""")
    private val generic = setOf("whatsapp", "whatsapp business")

    fun lines(raw: Raw): List<Line> {
        val out = raw.messages.mapNotNull { m ->
            val text = m.text.trim()
            if (text.isEmpty()) return@mapNotNull null
            val sender = m.sender?.trim().orEmpty()
            Line("${m.time ?: 0}|$sender|$text", text, sender.ifEmpty { null }, m.time)
        }
        if (out.isNotEmpty()) return out
        val text = (raw.bigText?.trim().orEmpty()).ifEmpty { raw.text?.trim().orEmpty() }
        if (text.isEmpty()) return emptyList()
        return listOf(Line("${raw.postTime}|${raw.title.trim()}|$text", text, null, null))
    }

    /** Returns null for summaries, calls, app-level noise and notifications without text. */
    fun parse(raw: Raw): Chat? {
        if (raw.isSummary || raw.isCall) return null
        val title = raw.title.trim()
        if (title.isEmpty()) return null
        val parsed = lines(raw)
        val hasMessage = raw.messages.any { it.text.isNotBlank() }
        if (parsed.isEmpty()) return null
        if (title.lowercase() in generic && !hasMessage) return null
        val kind = when (raw.isGroup) {
            null -> WaKind.UNKNOWN
            true -> WaKind.GROUP
            false -> WaKind.DIRECT
        }
        val sender = parsed.lastOrNull()?.sender
        val resolved = resolveGroup(title, raw.conversationTitle, raw.isGroup, sender)
        val withSender = parsed.map { line ->
            if (line.sender == null && resolved?.sender != null) line.copy(sender = resolved.sender) else line
        }
        return Chat(
            title = title,
            kind = kind,
            group = resolved?.group,
            lines = withSender,
            postedAt = raw.postTime,
        )
    }

    data class Resolved(val group: String, val sender: String?)

    /**
     * Group name sources, in order:
     * 1. the MessagingStyle conversation title,
     * 2. the title, which WhatsApp formats as "Group", "Group (3 messages)", "Sender @ Group"
     *    or "Group: Sender". The known message sender decides which part is the group.
     * A 1:1 chat (isGroup == false) never has a group.
     */
    fun resolveGroup(title: String, conversationTitle: String?, isGroup: Boolean?, sender: String?): Resolved? {
        if (isGroup == false) return null
        val conv = conversationTitle?.let(::stripCount)?.takeIf { it.isNotEmpty() }
        if (conv != null) return Resolved(conv, null)
        if (isGroup != true) return null
        val clean = stripCount(title)
        if (clean.isEmpty()) return null
        val at = clean.lastIndexOf(" @ ")
        if (at > 0 && at + 3 < clean.length) {
            return Resolved(clean.substring(at + 3).trim(), clean.substring(0, at).trim())
        }
        if (!sender.isNullOrBlank()) {
            val s = sender.trim()
            if (clean.endsWith(": $s") && clean.length > s.length + 2) {
                return Resolved(clean.removeSuffix(": $s").trim(), null)
            }
            if (clean.equals(s, ignoreCase = true)) return null
        }
        return Resolved(clean, null)
    }

    private fun stripCount(value: String): String = value.trim().replace(countSuffix, "").trim()
}
