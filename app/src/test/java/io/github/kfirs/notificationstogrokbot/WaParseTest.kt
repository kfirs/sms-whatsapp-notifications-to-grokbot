package io.github.kfirs.notificationstogrokbot

import io.github.kfirs.notificationstogrokbot.filter.WaKind
import io.github.kfirs.notificationstogrokbot.notify.WaParse
import io.github.kfirs.notificationstogrokbot.notify.WaParse.RawMessage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class WaParseTest {
    private fun msg(text: String, sender: String? = null, time: Long? = null) = RawMessage(text, sender, time)

    @Test
    fun directChatHasNoGroup() {
        val chat = WaParse.parse(
            WaParse.Raw(title = "Dana", isGroup = false, messages = listOf(msg("hi", "Dana", 1)), postTime = 5),
        )!!
        assertEquals(WaKind.DIRECT, chat.kind)
        assertNull(chat.group)
        assertEquals("Dana", chat.title)
        assertEquals("hi", chat.latest?.text)
        assertEquals("Dana", chat.latest?.sender)
    }

    @Test
    fun directChatIgnoresAStrayConversationTitle() {
        val chat = WaParse.parse(
            WaParse.Raw(title = "Dana", conversationTitle = "Dana", isGroup = false, messages = listOf(msg("hi", "Dana"))),
        )!!
        assertNull(chat.group)
    }

    @Test
    fun groupNameComesFromConversationTitleWhenTitleIsTheSender() {
        val chat = WaParse.parse(
            WaParse.Raw(
                title = "Dan",
                conversationTitle = "משפחה 👨‍👩‍👧",
                isGroup = true,
                messages = listOf(msg("מי בא?", "Dan", 10)),
            ),
        )!!
        assertEquals(WaKind.GROUP, chat.kind)
        assertEquals("משפחה 👨‍👩‍👧", chat.group)
        assertEquals("Dan", chat.latest?.sender)
        assertEquals("Dan", chat.title)
    }

    @Test
    fun groupNameFromTitleWhenNoConversationTitle() {
        val chat = WaParse.parse(
            WaParse.Raw(title = "Family", isGroup = true, messages = listOf(msg("hello", "Dan"))),
        )!!
        assertEquals("Family", chat.group)
        assertEquals("Dan", chat.latest?.sender)
    }

    @Test
    fun messageCountSuffixIsRemovedFromGroupName() {
        val chat = WaParse.parse(
            WaParse.Raw(title = "Family (3 messages)", isGroup = true, messages = listOf(msg("a", "Dan"), msg("b", "Eli"))),
        )!!
        assertEquals("Family", chat.group)
        val hebrew = WaParse.parse(
            WaParse.Raw(title = "משפחה (3 הודעות)", isGroup = true, messages = listOf(msg("a", "Dan"))),
        )!!
        assertEquals("משפחה", hebrew.group)
        val conv = WaParse.parse(
            WaParse.Raw(title = "Dan", conversationTitle = "Work (2 messages)", isGroup = true, messages = listOf(msg("a", "Dan"))),
        )!!
        assertEquals("Work", conv.group)
    }

    @Test
    fun senderAtGroupTitleIsSplit() {
        val chat = WaParse.parse(
            WaParse.Raw(title = "Dan @ Family", isGroup = true, text = "hello"),
        )!!
        assertEquals("Family", chat.group)
        assertEquals("Dan", chat.latest?.sender)
    }

    @Test
    fun groupColonSenderTitleIsSplitWhenSenderIsKnown() {
        val chat = WaParse.parse(
            WaParse.Raw(title = "Family: Dan", isGroup = true, messages = listOf(msg("hello", "Dan"))),
        )!!
        assertEquals("Family", chat.group)
        val colonInName = WaParse.parse(
            WaParse.Raw(title = "Project: Alpha", isGroup = true, messages = listOf(msg("hello", "Dan"))),
        )!!
        assertEquals("Project: Alpha", colonInName.group)
    }

    @Test
    fun groupFlagWithTitleEqualToSenderGivesNoGroupName() {
        val chat = WaParse.parse(
            WaParse.Raw(title = "Dan", isGroup = true, messages = listOf(msg("hello", "Dan"))),
        )!!
        assertEquals(WaKind.GROUP, chat.kind)
        assertNull(chat.group)
    }

    @Test
    fun unknownChatTypeOnlyHasGroupWhenConversationTitleExists() {
        val plain = WaParse.parse(WaParse.Raw(title = "Dana", text = "hi"))!!
        assertEquals(WaKind.UNKNOWN, plain.kind)
        assertNull(plain.group)
        val titled = WaParse.parse(WaParse.Raw(title = "Dan", conversationTitle = "Family", text = "hi"))!!
        assertEquals("Family", titled.group)
    }

    @Test
    fun everyLineIsKeptInOrderWithItsOwnSender() {
        val chat = WaParse.parse(
            WaParse.Raw(
                title = "Dan",
                conversationTitle = "Family",
                isGroup = true,
                messages = listOf(msg("one", "Dan", 1), msg("two", "Eli", 2), msg("three", "Dan", 3)),
            ),
        )!!
        assertEquals(listOf("one", "two", "three"), chat.lines.map { it.text })
        assertEquals(listOf("Dan", "Eli", "Dan"), chat.lines.map { it.sender })
        assertEquals(3, chat.lines.map { it.sig }.toSet().size)
        assertEquals("three", chat.latest?.text)
    }

    @Test
    fun sameTextFromDifferentSendersOrTimesHasDifferentSignatures() {
        val lines = WaParse.lines(
            WaParse.Raw(title = "x", messages = listOf(msg("ok", "A", 1), msg("ok", "B", 1), msg("ok", "A", 2))),
        )
        assertEquals(3, lines.map { it.sig }.toSet().size)
    }

    @Test
    fun summariesCallsAndAppLevelNoiseAreDropped() {
        assertNull(WaParse.parse(WaParse.Raw(title = "WhatsApp", text = "5 messages from 2 chats", isSummary = true)))
        assertNull(WaParse.parse(WaParse.Raw(title = "WhatsApp", text = "3 new messages")))
        assertNull(WaParse.parse(WaParse.Raw(title = "WhatsApp Business", text = "Checking for new messages")))
        assertNull(WaParse.parse(WaParse.Raw(title = "Dana", text = "Incoming voice call", isCall = true)))
        assertNull(WaParse.parse(WaParse.Raw(title = "", text = "hi")))
        assertNull(WaParse.parse(WaParse.Raw(title = "Dana", text = "  ")))
        assertNotNull(WaParse.parse(WaParse.Raw(title = "WhatsApp", messages = listOf(msg("real", "X")))))
    }

    @Test
    fun fallbackTextIsUsedWithoutMessages() {
        val chat = WaParse.parse(WaParse.Raw(title = "Dana", text = "short", bigText = "longer text"))!!
        assertEquals("longer text", chat.latest?.text)
        assertNull(chat.latest?.sender)
        assertNotEquals("", chat.latest?.sig)
    }

    /** Same inputs as 1.1.1 would see: title and latest line text are unchanged for 1:1 chats. */
    @Test
    fun titleAndLatestTextMatchVersion111ForDirectChats() {
        val chat = WaParse.parse(
            WaParse.Raw(title = "Dana", isGroup = false, messages = listOf(msg("a", "Dana", 1), msg("b", "Dana", 2))),
        )!!
        assertEquals("Dana", chat.title)
        assertEquals("b", chat.latest?.text)
        assertEquals(WaKind.DIRECT, chat.kind)
    }
}
