package io.github.kfirs.notificationstogrokbot.filter

import java.text.Normalizer
import java.util.Locale

/** Pure helpers for the list of WhatsApp groups seen in notifications. */
object WaGroups {
    const val MAX_ENTRIES = 200

    private val countSuffix = Regex("""\s*\(\d+[^)]*\)\s*:?\s*$""")
    private val invisible = Regex("[\\u200B-\\u200F\\u202A-\\u202E\\u2060\\uFEFF]")
    private val spaces = Regex("\\s+")

    /** Group name as shown: no "(N messages)" suffix, no invisible marks, single spaces. */
    fun displayName(raw: String): String {
        var value = Normalizer.normalize(raw, Normalizer.Form.NFC)
        value = invisible.replace(value, "")
        value = value.trim().replace(countSuffix, "")
        return spaces.replace(value, " ").trim()
    }

    /** Key used to match and dedupe groups: the display name, lower case. */
    fun key(raw: String): String = displayName(raw).lowercase(Locale.ROOT)

    /**
     * Adds or refreshes a group. A known group keeps its choice, gets the latest spelling,
     * a new lastSeen and count + 1. The result is newest first. When it is over [max], the
     * oldest entry without a choice is dropped first, then the oldest one.
     */
    fun record(
        list: List<SeenWaGroup>,
        rawName: String,
        nowMs: Long,
        max: Int = MAX_ENTRIES,
    ): List<SeenWaGroup> {
        val name = displayName(rawName)
        val key = name.lowercase(Locale.ROOT)
        if (key.isEmpty()) return list
        val existing = list.firstOrNull { it.key == key }
        val updated = existing?.copy(name = name, lastSeen = nowMs, count = existing.count + 1)
            ?: SeenWaGroup(key = key, name = name, lastSeen = nowMs, count = 1)
        val next = (list.filter { it.key != key } + updated).sortedByDescending { it.lastSeen }.toMutableList()
        while (next.size > max) {
            val drop = next.lastOrNull { it.choice == WaGroupChoice.UNSET } ?: next.last()
            next.remove(drop)
        }
        return next
    }

    fun setChoice(list: List<SeenWaGroup>, key: String, choice: WaGroupChoice): List<SeenWaGroup> =
        list.map { if (it.key == key) it.copy(choice = choice) else it }

    fun remove(list: List<SeenWaGroup>, key: String): List<SeenWaGroup> = list.filter { it.key != key }

    /** The choice saved for a group name, or UNSET when the group is not in the list. */
    fun choiceFor(list: List<SeenWaGroup>, rawName: String?): WaGroupChoice {
        val key = rawName?.let(::key).orEmpty()
        if (key.isEmpty()) return WaGroupChoice.UNSET
        return list.firstOrNull { it.key == key }?.choice ?: WaGroupChoice.UNSET
    }
}
