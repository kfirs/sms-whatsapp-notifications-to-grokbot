package io.github.kfirs.notificationstogrokbot

import io.github.kfirs.notificationstogrokbot.filter.ContactBook
import io.github.kfirs.notificationstogrokbot.filter.FilterEngine
import io.github.kfirs.notificationstogrokbot.filter.HoldReason
import io.github.kfirs.notificationstogrokbot.filter.Incoming
import io.github.kfirs.notificationstogrokbot.filter.MonitorSettings
import io.github.kfirs.notificationstogrokbot.filter.SeenWaGroup
import io.github.kfirs.notificationstogrokbot.filter.Source
import io.github.kfirs.notificationstogrokbot.filter.WaChatMode
import io.github.kfirs.notificationstogrokbot.filter.WaGroupChoice
import io.github.kfirs.notificationstogrokbot.filter.WaGroupMode
import io.github.kfirs.notificationstogrokbot.filter.WaGroups
import io.github.kfirs.notificationstogrokbot.filter.WaKind
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WaGroupsTest {
    private val engine = FilterEngine()
    private val book = ContactBook(canRead = true)
    private val noon = 12 * 60

    private fun group(name: String?, kind: WaKind = WaKind.GROUP) = Incoming(
        source = Source.WHATSAPP,
        fromRaw = "Dan",
        title = "Dan",
        text = "hello",
        packageName = "com.whatsapp",
        waKind = kind,
        senderNames = listOf("Dan"),
        groupName = name,
        atEpochMs = 0,
    )

    private fun settings(mode: WaGroupMode, vararg marks: Pair<String, WaGroupChoice>) = MonitorSettings(
        waGroupMode = mode,
        seenWaGroups = marks.map { (name, choice) ->
            SeenWaGroup(key = WaGroups.key(name), name = name, lastSeen = 1, choice = choice)
        },
    )

    // ---- collection ----

    @Test
    fun recordAddsAndDedupesByNormalizedName() {
        var list = WaGroups.record(emptyList(), "Family", 100)
        list = WaGroups.record(list, "  family  ", 200)
        list = WaGroups.record(list, "FAMILY (3 messages)", 300)
        assertEquals(1, list.size)
        assertEquals(3, list[0].count)
        assertEquals(300, list[0].lastSeen)
        assertEquals("FAMILY", list[0].name)
        assertEquals("family", list[0].key)
    }

    @Test
    fun suffixAndInvisibleMarksAreStripped() {
        assertEquals("Family", WaGroups.displayName("Family (3 messages)"))
        assertEquals("משפחה", WaGroups.displayName("משפחה (3 הודעות)"))
        assertEquals("Work", WaGroups.displayName("Work (12 new messages):"))
        assertEquals("A B", WaGroups.displayName("\u200FA   B\u200E"))
        assertEquals("Project (alpha)", WaGroups.displayName("Project (alpha)"))
        assertEquals(WaGroups.key("Family"), WaGroups.key("family (2 messages)"))
    }

    @Test
    fun blankNamesAreIgnored() {
        assertTrue(WaGroups.record(emptyList(), "   ", 1).isEmpty())
        assertTrue(WaGroups.record(emptyList(), "(3 messages)", 1).isEmpty())
    }

    @Test
    fun listIsNewestFirstAndKeepsChoiceOnRefresh() {
        var list = WaGroups.record(emptyList(), "A", 1)
        list = WaGroups.record(list, "B", 2)
        list = WaGroups.setChoice(list, "a", WaGroupChoice.BLOCK)
        list = WaGroups.record(list, "A", 3)
        assertEquals(listOf("a", "b"), list.map { it.key })
        assertEquals(WaGroupChoice.BLOCK, list[0].choice)
        assertEquals(2, list[0].count)
    }

    @Test
    fun capDropsTheOldestEntries() {
        var list = emptyList<SeenWaGroup>()
        for (i in 1..250) list = WaGroups.record(list, "Group $i", i.toLong())
        assertEquals(WaGroups.MAX_ENTRIES, list.size)
        assertEquals("group 250", list.first().key)
        assertEquals("group 51", list.last().key)
        assertTrue(list.none { it.key == "group 50" })
    }

    @Test
    fun capKeepsMarkedGroupsWhileUnmarkedOnesExist() {
        var list = WaGroups.record(emptyList(), "Old but marked", 1)
        list = WaGroups.setChoice(list, "old but marked", WaGroupChoice.BLOCK)
        for (i in 2..5) list = WaGroups.record(list, "G$i", i.toLong(), max = 3)
        assertEquals(3, list.size)
        assertTrue(list.any { it.key == "old but marked" })
        assertTrue(list.none { it.key == "g2" })
    }

    @Test
    fun removeAndChoiceHelpers() {
        val list = WaGroups.record(WaGroups.record(emptyList(), "A", 1), "B", 2)
        assertEquals(listOf("b"), WaGroups.remove(list, "a").map { it.key })
        assertEquals(WaGroupChoice.UNSET, WaGroups.choiceFor(list, "A"))
        assertEquals(WaGroupChoice.UNSET, WaGroups.choiceFor(list, null))
        val marked = WaGroups.setChoice(list, "a", WaGroupChoice.FORWARD)
        assertEquals(WaGroupChoice.FORWARD, WaGroups.choiceFor(marked, "a (2 messages)"))
    }

    @Test
    fun settingsSurviveJsonAndOldSettingsStillDecode() {
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        val original = settings(WaGroupMode.ONLY_SELECTED, "Family" to WaGroupChoice.FORWARD)
        val back = json.decodeFromString(MonitorSettings.serializer(), json.encodeToString(MonitorSettings.serializer(), original))
        assertEquals(original, back)
        val old = json.decodeFromString(MonitorSettings.serializer(), """{"webhookUrl":"https://x","monitorEnabled":true}""")
        assertEquals(WaGroupMode.OFF, old.waGroupMode)
        assertTrue(old.seenWaGroups.isEmpty())
    }

    // ---- filter decisions ----

    @Test
    fun modeOffForwardsEverything() {
        val s = settings(WaGroupMode.OFF, "Spam" to WaGroupChoice.BLOCK)
        assertTrue(engine.evaluate(group("Spam"), s, book, noon).forward)
    }

    @Test
    fun blockSelectedHoldsOnlyBlockedGroups() {
        val s = settings(WaGroupMode.BLOCK_SELECTED, "Spam" to WaGroupChoice.BLOCK, "Family" to WaGroupChoice.FORWARD)
        val blocked = engine.evaluate(group("spam (4 messages)"), s, book, noon)
        assertFalse(blocked.forward)
        assertEquals(HoldReason.WA_GROUP_BLOCKED, blocked.reason)
        assertTrue(engine.evaluate(group("Family"), s, book, noon).forward)
        assertTrue(engine.evaluate(group("Never seen"), s, book, noon).forward)
        assertTrue(engine.evaluate(group(null), s, book, noon).forward)
    }

    @Test
    fun onlySelectedForwardsOnlyMarkedForward() {
        val s = settings(
            WaGroupMode.ONLY_SELECTED,
            "Family" to WaGroupChoice.FORWARD,
            "Spam" to WaGroupChoice.BLOCK,
            "Maybe" to WaGroupChoice.UNSET,
        )
        assertTrue(engine.evaluate(group("Family"), s, book, noon).forward)
        assertEquals(HoldReason.WA_GROUP_BLOCKED, engine.evaluate(group("Spam"), s, book, noon).reason)
        assertEquals(HoldReason.WA_GROUP_NOT_SELECTED, engine.evaluate(group("Maybe"), s, book, noon).reason)
        assertEquals(HoldReason.WA_GROUP_NOT_SELECTED, engine.evaluate(group("Never seen"), s, book, noon).reason)
        assertEquals(HoldReason.WA_GROUP_NOT_SELECTED, engine.evaluate(group(null), s, book, noon).reason)
    }

    @Test
    fun directChatsAndSmsAreNeverAffected() {
        val s = settings(WaGroupMode.ONLY_SELECTED)
        val direct = group(null, WaKind.DIRECT)
        assertTrue(engine.evaluate(direct, s, book, noon).forward)
        val directWithName = group("Spam", WaKind.DIRECT)
        assertTrue(engine.evaluate(directWithName, settings(WaGroupMode.BLOCK_SELECTED, "Spam" to WaGroupChoice.BLOCK), book, noon).forward)
        val sms = Incoming(source = Source.SMS, fromRaw = "050", title = "050", text = "x", senderNumbers = listOf("050"), atEpochMs = 0)
        assertTrue(engine.evaluate(sms, s, book, noon).forward)
    }

    @Test
    fun unknownChatTypeWithConversationTitleCountsAsGroup() {
        val s = settings(WaGroupMode.BLOCK_SELECTED, "Spam" to WaGroupChoice.BLOCK)
        assertEquals(HoldReason.WA_GROUP_BLOCKED, engine.evaluate(group("Spam", WaKind.UNKNOWN), s, book, noon).reason)
        assertTrue(engine.evaluate(group(null, WaKind.UNKNOWN), s, book, noon).forward)
    }

    @Test
    fun groupFilterWorksTogetherWithTheChatTypeFilter() {
        val s = settings(WaGroupMode.BLOCK_SELECTED, "Spam" to WaGroupChoice.BLOCK).copy(waChatMode = WaChatMode.ONLY_GROUP)
        assertEquals(HoldReason.WA_GROUP_BLOCKED, engine.evaluate(group("Spam"), s, book, noon).reason)
        assertTrue(engine.evaluate(group("Family"), s, book, noon).forward)
        assertEquals(HoldReason.WA_NOT_GROUP, engine.evaluate(group(null, WaKind.DIRECT), s, book, noon).reason)
        assertNull(engine.evaluate(group("Family"), s, book, noon).reason)
    }
}
