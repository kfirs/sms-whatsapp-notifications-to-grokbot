package io.github.kfirs.notificationstogrokbot.filter

class FilterEngine {
    fun evaluate(
        message: Incoming,
        settings: MonitorSettings,
        book: ContactBook,
        localMinuteOfDay: Int,
    ): Decision {
        val categories = categories(message, settings, book)
        val hold = firstHold(message, settings, book, localMinuteOfDay)
        return Decision(forward = hold == null, reason = hold, categories = categories)
    }

    fun categories(message: Incoming, settings: MonitorSettings, book: ContactBook): Set<Category> {
        val found = linkedSetOf<Category>()
        val onBusinessList = Match.onBusinessList(message, settings.businessEntries)
        if (isBusiness(message, settings)) found += Category.BUSINESS
        val unknown = unknownStatus(message, settings, book)
        if (unknown == true && !onBusinessList) found += Category.UNKNOWN
        if (Links.containsLink(message.text)) found += Category.LINK
        if (keywordHit(message.text, settings.keywords)) found += Category.KEYWORD
        if (message.source == Source.WHATSAPP) {
            when (message.waKind) {
                WaKind.GROUP -> found += Category.GROUP_CHAT
                WaKind.DIRECT -> found += Category.DIRECT_CHAT
                else -> Unit
            }
        }
        return found
    }

    private fun firstHold(
        message: Incoming,
        settings: MonitorSettings,
        book: ContactBook,
        localMinuteOfDay: Int,
    ): HoldReason? {
        if (message.source == Source.SMS && !settings.smsEnabled) return HoldReason.CHANNEL_OFF
        if (message.source == Source.WHATSAPP && !settings.whatsappEnabled) return HoldReason.CHANNEL_OFF

        if (settings.blocklistEnabled && Match.contactsMatch(message, settings.blockContacts)) {
            return HoldReason.BLOCK_CONTACT
        }
        if (settings.groupBlockEnabled && book.canRead) {
            val groups = Match.senderGroups(message, book)
            if (groups.intersect(settings.blockGroupIds.toSet()).isNotEmpty()) {
                return HoldReason.BLOCK_GROUP
            }
        }
        if (settings.allowlistEnabled && !Match.contactsMatch(message, settings.allowContacts)) {
            return HoldReason.NOT_ON_ALLOWLIST
        }
        if (settings.groupAllowEnabled && book.canRead) {
            val groups = Match.senderGroups(message, book)
            if (groups.intersect(settings.allowGroupIds.toSet()).isEmpty()) {
                return HoldReason.NOT_IN_ALLOW_GROUP
            }
        }

        val unknown = unknownStatus(message, settings, book)
        tri(
            settings.unknownMode,
            matches = unknown == true,
            uncertain = unknown == null,
            excludeReason = HoldReason.UNKNOWN_SENDER,
            onlyReason = HoldReason.NOT_UNKNOWN,
        )?.let { return it }

        tri(
            settings.linksMode,
            matches = Links.containsLink(message.text),
            uncertain = false,
            excludeReason = HoldReason.HAS_LINK,
            onlyReason = HoldReason.NO_LINK,
        )?.let { return it }

        tri(
            settings.businessMode,
            matches = isBusiness(message, settings),
            uncertain = false,
            excludeReason = HoldReason.BUSINESS,
            onlyReason = HoldReason.NOT_BUSINESS,
        )?.let { return it }

        val keyword = keywordHit(message.text, settings.keywords)
        tri(
            settings.keywordMode,
            matches = keyword,
            uncertain = false,
            excludeReason = HoldReason.KEYWORD,
            onlyReason = HoldReason.NO_KEYWORD,
        )?.let { return it }

        if (message.source == Source.WHATSAPP && settings.waChatMode != WaChatMode.OFF) {
            when (message.waKind) {
                WaKind.UNKNOWN, WaKind.NOT_WHATSAPP -> Unit
                WaKind.DIRECT -> if (settings.waChatMode == WaChatMode.ONLY_GROUP) return HoldReason.WA_NOT_GROUP
                WaKind.GROUP -> if (settings.waChatMode == WaChatMode.ONLY_DIRECT) return HoldReason.WA_NOT_DIRECT
            }
        }

        if (message.source == Source.WHATSAPP && settings.waGroupMode != WaGroupMode.OFF && isWaGroupMessage(message)) {
            val choice = WaGroups.choiceFor(settings.seenWaGroups, message.groupName)
            if (choice == WaGroupChoice.BLOCK) return HoldReason.WA_GROUP_BLOCKED
            if (settings.waGroupMode == WaGroupMode.ONLY_SELECTED && choice != WaGroupChoice.FORWARD) {
                return HoldReason.WA_GROUP_NOT_SELECTED
            }
        }

        if (settings.quietMode != QuietMode.OFF) {
            val inside = inWindow(localMinuteOfDay, settings.quietStartMinute, settings.quietEndMinute)
            if (settings.quietMode == QuietMode.ONLY_DURING && !inside) return HoldReason.QUIET_OUTSIDE
            if (settings.quietMode == QuietMode.PAUSE_DURING && inside) return HoldReason.QUIET_INSIDE
        }
        return null
    }

    /** A WhatsApp group chat, also when only the conversation title tells it. Direct chats never match. */
    fun isWaGroupMessage(message: Incoming): Boolean =
        message.waKind == WaKind.GROUP || (message.waKind == WaKind.UNKNOWN && !message.groupName.isNullOrBlank())

    /**
     * true when the sender is not in contacts, false when they are (or they are on the
     * business list), null when the address book cannot answer.
     */
    fun unknownStatus(message: Incoming, settings: MonitorSettings, book: ContactBook): Boolean? {
        if (Match.onBusinessList(message, settings.businessEntries)) return false
        // Letter sender IDs are not personal numbers, so the unknown-number filter does not apply.
        if (message.source == Source.SMS && Phone.isAlphanumericSender(message.fromRaw)) return false
        if (!book.canRead) return null
        if (knownInBook(message, book)) return false
        if (message.source == Source.SMS) return true
        if (message.waKind == WaKind.GROUP) {
            val people = message.senderNames.map { Match.cleanName(it) }.filter { it.isNotEmpty() }
            if (people.isEmpty()) return null
            return people.none { it in book.names }
        }
        val hasName = Match.namesOf(message).isNotEmpty()
        val hasNumber = Match.numbersOf(message).isNotEmpty()
        if (!hasName && !hasNumber) return null
        return true
    }

    fun isBusiness(message: Incoming, settings: MonitorSettings): Boolean {
        if (Match.onBusinessList(message, settings.businessEntries)) return true
        if (message.packageName == WHATSAPP_BUSINESS_PACKAGE) return true
        if (message.source == Source.SMS) {
            if (Phone.isAlphanumericSender(message.fromRaw) || Phone.isShortCode(message.fromRaw)) return true
        }
        return false
    }

    private fun knownInBook(message: Incoming, book: ContactBook): Boolean {
        if (Match.namesOf(message).any { Match.cleanName(it) in book.names }) return true
        return Match.numbersOf(message).any { Phone.inBook(it, book.numberKeys) }
    }

    private fun tri(
        mode: TriMode,
        matches: Boolean,
        uncertain: Boolean,
        excludeReason: HoldReason,
        onlyReason: HoldReason,
    ): HoldReason? {
        if (mode == TriMode.OFF || uncertain) return null
        if (mode == TriMode.EXCLUDE && matches) return excludeReason
        if (mode == TriMode.ONLY && !matches) return onlyReason
        return null
    }

    companion object {
        fun keywordHit(text: String, keywords: List<String>): Boolean {
            if (text.isEmpty()) return false
            val haystack = text.lowercase()
            return keywords.any { phrase ->
                val needle = phrase.trim().lowercase()
                needle.isNotEmpty() && haystack.contains(needle)
            }
        }

        fun inWindow(minuteOfDay: Int, start: Int, end: Int): Boolean {
            val minute = floorMod(minuteOfDay, MINUTES_PER_DAY)
            val startMinute = floorMod(start, MINUTES_PER_DAY)
            val endMinute = floorMod(end, MINUTES_PER_DAY)
            if (startMinute == endMinute) return true
            return if (startMinute < endMinute) {
                minute in startMinute until endMinute
            } else {
                minute >= startMinute || minute < endMinute
            }
        }

        private fun floorMod(value: Int, mod: Int): Int = ((value % mod) + mod) % mod

        private const val MINUTES_PER_DAY = 24 * 60
    }
}

object Match {
    fun cleanName(raw: String): String =
        raw.replace(Regex("[\\u200B-\\u200F\\u202A-\\u202E\\u2066-\\u2069\\uFEFF]"), "")
            .trim()
            .lowercase()

    fun namesOf(message: Incoming): List<String> {
        val raw = buildList {
            if (message.title.isNotBlank()) add(message.title)
            addAll(message.senderNames)
        }
        return raw.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
    }

    fun numbersOf(message: Incoming): List<String> {
        val raw = buildList {
            if (message.source == Source.SMS && message.fromRaw.isNotBlank()) add(message.fromRaw)
            addAll(message.senderNumbers)
            if (message.title.any { it.isDigit() }) add(message.title)
            message.senderNames.filter { name -> name.any { it.isDigit() } }.forEach { add(it) }
        }
        return raw.distinct()
    }

    fun contactsMatch(message: Incoming, entries: List<SavedContact>): Boolean {
        if (entries.isEmpty()) return false
        val names = namesOf(message).map { cleanName(it) }
        val numbers = numbersOf(message)
        return entries.any { entry ->
            val entryName = cleanName(entry.name)
            if (entryName.isNotEmpty() && names.any { it == entryName }) return@any true
            entry.numbers.any { stored -> numbers.any { Phone.same(it, stored) } }
        }
    }

    fun onBusinessList(message: Incoming, entries: List<SavedContact>): Boolean =
        contactsMatch(message, entries)

    fun senderGroups(message: Incoming, book: ContactBook): Set<Long> {
        val groups = mutableSetOf<Long>()
        for (name in namesOf(message)) {
            book.groupsByName[cleanName(name)]?.let { groups += it }
        }
        for (number in numbersOf(message)) {
            for (key in Phone.keys(number)) {
                book.groupsByKey[key]?.let { groups += it }
            }
        }
        return groups
    }
}

class Deduper(private val windowMs: Long = 12_000L) {
    private val seen = LinkedHashMap<String, Long>()

    @Synchronized
    fun isDuplicate(key: String, nowMs: Long): Boolean {
        val cutoff = nowMs - windowMs
        val iterator = seen.entries.iterator()
        while (iterator.hasNext()) {
            if (iterator.next().value < cutoff) iterator.remove()
        }
        val previous = seen[key]
        if (previous != null && nowMs - previous < windowMs) return true
        seen[key] = nowMs
        return false
    }

    @Synchronized
    fun forget(key: String) {
        seen.remove(key)
    }
}

fun entryFromText(raw: String): SavedContact? {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return null
    val digits = trimmed.filter { it.isDigit() }
    val hasLetter = trimmed.any { it.isLetter() }
    return if (!hasLetter && digits.length >= 3) {
        SavedContact(name = trimmed, numbers = listOf(trimmed))
    } else {
        SavedContact(
            name = trimmed,
            numbers = if (digits.length >= 7) listOf(trimmed) else emptyList(),
        )
    }
}
